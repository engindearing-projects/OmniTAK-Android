package soy.engindearing.omnitak.mobile.domain

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * When the connection service is started for a server that is being dialed,
 * and what its notification says while it is up.
 *
 * The service runs from a server's first dial on, through every drop and the
 * dials that follow it. For the time no link is up its notification must not
 * say "Sharing position". And nothing may be posted under its id while the
 * service is not running: such a notification would have no service behind it
 * to take it away again.
 */
@RunWith(AndroidJUnit4::class)
// A plain Application: the app's own starts the map's native library, which has no JVM build.
@Config(sdk = [35], application = Application::class)
class TAKConnectionServiceNoticeTest {

    private val sharing = "OmniTAK active" to "Sharing position over Alpha"
    private val reconnecting = "OmniTAK reconnecting" to "Not connected to Alpha. Trying again."

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private var service: ServiceController<TAKConnectionService>? = null

    /** True when `startForegroundService()` has been called and that start has not been delivered yet. */
    private fun aStartIsOnItsWay(): Boolean = shadowOf(context).peekNextStartedService() != null

    /** What Android does after `startForegroundService()`: create the service if need be and hand it that start. */
    private fun deliverStart() {
        val start = shadowOf(context).nextStartedService
        assertNotNull("no start was asked for", start)
        val controller = service
            ?: Robolectric.buildService(TAKConnectionService::class.java).create().also { service = it }
        controller.withIntent(start).startCommand(0, 1)
    }

    /** What Android does after `stopService()`. */
    private fun deliverStop() {
        service?.destroy()
        service = null
    }

    /** Title and text of the service's notification, or null when there is none. */
    private fun words(): Pair<String, String>? =
        shadowOf(context.getSystemService(NotificationManager::class.java))
            .getNotification(TAKConnectionService.NOTIFICATION_ID)
            ?.let {
                it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() to
                    it.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
            }

    @After
    fun tearDown() {
        // The service keeps what it shows in its companion, which outlives a test.
        TAKConnectionService.stop(context)
        deliverStop()
        shadowOf(context).clearStartedServices()
    }

    @Test
    fun a_link_that_is_up_says_sharing_position() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        assertEquals(sharing, words())
    }

    @Test
    fun a_server_that_has_not_connected_yet_starts_the_service_and_says_so() {
        TAKConnectionService.startWaiting(context, listOf("Alpha"))

        assertNull("nothing is posted before the service is up", words())
        assertEquals("the service was not asked to start", true, aStartIsOnItsWay())

        deliverStart()
        assertEquals(reconnecting, words())
    }

    @Test
    fun it_says_sharing_once_that_server_connects() {
        TAKConnectionService.startWaiting(context, listOf("Alpha"))
        deliverStart()

        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        assertEquals(sharing, words())
    }

    @Test
    fun while_a_dropped_server_is_dialed_again_it_no_longer_says_sharing() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        TAKConnectionService.startWaiting(context, listOf("Alpha"))

        assertEquals(reconnecting, words())
        assertEquals("a service that is up only gets new words", false, aStartIsOnItsWay())
    }

    @Test
    fun it_says_sharing_again_once_the_link_is_back() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()
        TAKConnectionService.startWaiting(context, listOf("Alpha"))

        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        assertEquals(sharing, words())
    }

    @Test
    fun a_restart_starts_a_service_that_is_up_as_well() {
        // Coming back to the app: the one moment a start is always allowed.
        TAKConnectionService.startWaiting(context, listOf("Alpha"))
        deliverStart()

        TAKConnectionService.startWaiting(context, listOf("Alpha"), restart = true)

        assertEquals(true, aStartIsOnItsWay())
        deliverStart()
        assertEquals(reconnecting, words())
    }

    @Test
    fun a_drop_that_comes_before_the_start_is_delivered_is_not_overwritten_by_it() {
        TAKConnectionService.start(context, "Alpha")
        TAKConnectionService.startWaiting(context, listOf("Alpha"))
        assertNull("the service is not up yet, so nothing is shown", words())

        deliverStart()
        assertEquals("the start that was asked for with the link up", reconnecting, words())
        deliverStart()
        assertEquals("the start that was asked for with the link down", reconnecting, words())
    }

    @Test
    fun once_the_service_has_been_stopped_a_waiting_server_starts_it_again() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()
        TAKConnectionService.stop(context)

        // The stop has been asked for and the service has not been destroyed yet.
        TAKConnectionService.startWaiting(context, listOf("Alpha"))
        assertEquals("nothing is posted for a service on its way down", sharing, words())
        assertEquals(true, aStartIsOnItsWay())

        deliverStop()
        assertNull(words())
        deliverStart()
        assertEquals(reconnecting, words())
    }

    @Test
    fun with_no_server_waiting_nothing_is_started_and_the_words_stay() {
        TAKConnectionService.startWaiting(context, emptyList())
        assertEquals(false, aStartIsOnItsWay())
        assertNull(words())

        TAKConnectionService.start(context, "Alpha")
        deliverStart()
        TAKConnectionService.startWaiting(context, emptyList(), restart = true)

        assertEquals(sharing, words())
        assertEquals(false, aStartIsOnItsWay())
    }
}
