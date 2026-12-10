package soy.engindearing.omnitak.mobile.domain

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * What the connection notification says while the service is up.
 *
 * The service is kept through a drop and the dials that follow it, so for
 * that time its notification has to stop saying "Sharing position". And
 * nothing may be posted under its id while the service is not running: such
 * a notification would have no service behind it to take it away again.
 */
@RunWith(AndroidJUnit4::class)
// A plain Application: the app's own starts the map's native library, which has no JVM build.
@Config(sdk = [35], application = Application::class)
class TAKConnectionServiceNoticeTest {

    private val sharing = "OmniTAK active" to "Sharing position over Alpha"
    private val reconnecting = "OmniTAK reconnecting" to "Not connected to Alpha. Trying again."

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private var service: ServiceController<TAKConnectionService>? = null

    /** What Android does after `startForegroundService()`: create the service if need be and hand it that start. */
    private fun deliverStart() {
        val start = shadowOf(context).nextStartedService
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
    }

    @Test
    fun a_link_that_is_up_says_sharing_position() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        assertEquals(sharing, words())
    }

    @Test
    fun while_a_dropped_server_is_dialed_again_it_no_longer_says_sharing() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        TAKConnectionService.showReconnecting(context, listOf("Alpha"))

        assertEquals(reconnecting, words())
    }

    @Test
    fun it_says_sharing_again_once_the_link_is_back() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()
        TAKConnectionService.showReconnecting(context, listOf("Alpha"))

        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        assertEquals(sharing, words())
    }

    @Test
    fun a_drop_that_comes_before_the_start_is_delivered_is_not_overwritten_by_it() {
        TAKConnectionService.start(context, "Alpha")
        TAKConnectionService.showReconnecting(context, listOf("Alpha"))
        assertNull("the service is not up yet, so nothing is shown", words())

        deliverStart()

        assertEquals(reconnecting, words())
    }

    @Test
    fun nothing_is_posted_while_the_service_is_not_running() {
        TAKConnectionService.showReconnecting(context, listOf("Alpha"))

        assertNull(words())
    }

    @Test
    fun nothing_is_posted_once_the_service_has_been_stopped() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()
        TAKConnectionService.stop(context)

        // The stop has been asked for and the service has not been destroyed yet.
        TAKConnectionService.showReconnecting(context, listOf("Alpha"))
        assertEquals("still the words from before the stop", sharing, words())

        deliverStop()
        TAKConnectionService.showReconnecting(context, listOf("Alpha"))
        assertNull(words())
    }

    @Test
    fun with_no_server_waiting_the_words_stay_as_they_are() {
        TAKConnectionService.start(context, "Alpha")
        deliverStart()

        TAKConnectionService.showReconnecting(context, emptyList())

        assertEquals(sharing, words())
    }
}
