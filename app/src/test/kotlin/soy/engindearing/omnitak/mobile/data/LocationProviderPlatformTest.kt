package soy.engindearing.omnitak.mobile.data

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [LocationProvider] on the platform path (the device has no working Google Play services), run as
 * Android 9 sees it.
 *
 * Before Android 11 the platform's LocationListener has four abstract methods, not one. The platform
 * calls onProviderDisabled and onProviderEnabled when the operator switches location off or on, and
 * onProviderDisabled as soon as a listener is registered on a provider that is off. A listener that
 * only has onLocationChanged ends the app with an AbstractMethodError the first time that happens.
 * Robolectric stands in for the platform here and supplies the Android 9 interface; with no Google
 * Play services in it, [LocationProvider] takes the platform path by itself.
 *
 * Location can also be off when tracking starts. The providers the device has are listened to even
 * then, so the first fix arrives by itself once the operator switches location on; listening only to
 * the providers that were on at that moment left nothing to hear until the app was restarted.
 */
@RunWith(AndroidJUnit4::class)
// A plain Application: the app's own starts the map's native library, which has no JVM build.
@Config(sdk = [28], application = Application::class)
class LocationProviderPlatformTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val manager: LocationManager get() = context.getSystemService(LocationManager::class.java)
    private val platform get() = shadowOf(manager)

    private lateinit var tracking: LocationProvider

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        tracking = LocationProvider(context)
    }

    @After fun tearDown() {
        tracking.stop()
    }

    /** Runs what the platform has posted to the main thread (listener callbacks arrive there). */
    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun locationFrom(provider: String, lat: Double, lon: Double, ageMs: Long = 0L) = Location(provider).apply {
        latitude = lat
        longitude = lon
        accuracy = 5f
        time = System.currentTimeMillis() - ageMs
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - ageMs * 1_000_000L
    }

    @Test fun `switching location off and on while tracking does not end the app, and fixes keep arriving`() {
        assertTrue(tracking.start())
        settle()
        assertTrue(
            "the platform path should be listening to GPS",
            platform.getLocationRequests(LocationManager.GPS_PROVIDER).isNotEmpty(),
        )

        // What the platform does when the operator switches location off and on again.
        platform.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        settle()
        platform.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        settle()

        platform.simulateLocation(locationFrom(LocationManager.GPS_PROVIDER, 47.6588, -117.4260))
        settle()
        val fix = tracking.fix.value
        assertNotNull("a fix delivered after the switch should reach the fix flow", fix)
        assertEquals(47.6588, fix!!.lat, 1e-9)
        assertEquals(-117.4260, fix.lon, 1e-9)
    }

    @Test fun `location off when tracking starts still gives a fix once it is switched on`() {
        // Every provider off when tracking starts: what the operator has with location switched off.
        platform.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        platform.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        assertFalse("setup: GPS should be off", manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
        assertFalse("setup: network should be off", manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))

        assertTrue(tracking.start())
        settle()
        assertNull("there is no fix while location is off", tracking.fix.value)

        // The operator switches location on. Nothing restarts tracking.
        platform.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        settle()
        platform.simulateLocation(locationFrom(LocationManager.GPS_PROVIDER, 47.6588, -117.4260))
        settle()

        val fix = tracking.fix.value
        assertNotNull("a fix delivered once location is switched on should reach the fix flow without a restart", fix)
        assertEquals(47.6588, fix!!.lat, 1e-9)
        assertEquals(-117.4260, fix.lon, 1e-9)
    }

    @Test fun `location switched off with the system toggle when tracking starts still gives a fix once it is switched on`() {
        platform.setLocationEnabled(false)
        assertFalse("setup: GPS should be off", manager.isProviderEnabled(LocationManager.GPS_PROVIDER))

        assertTrue(tracking.start())
        settle()
        assertNull("there is no fix while location is off", tracking.fix.value)

        platform.setLocationEnabled(true)
        settle()
        platform.simulateLocation(locationFrom(LocationManager.GPS_PROVIDER, 47.6588, -117.4260))
        settle()

        val fix = tracking.fix.value
        assertNotNull("a fix delivered once location is switched on should reach the fix flow without a restart", fix)
        assertEquals(47.6588, fix!!.lat, 1e-9)
    }

    @Test fun `asking for an immediate fix with location off gives no fix and no error`() {
        platform.setLocationEnabled(false)

        assertTrue("the request is accepted even though there is nothing to read yet", tracking.requestImmediateFix())
        settle()

        assertNull(tracking.fix.value)
    }

    @Test fun `a position the platform remembers is shown when it is under five minutes old`() {
        platform.simulateLocation(locationFrom(LocationManager.GPS_PROVIDER, 47.6588, -117.4260, ageMs = 60_000L))

        assertTrue(tracking.start())
        settle()

        assertNotNull("a minute-old position is fresh enough to show", tracking.fix.value)
    }

    @Test fun `a position the platform remembers is not shown as live when it is over five minutes old`() {
        platform.simulateLocation(locationFrom(LocationManager.GPS_PROVIDER, 47.6588, -117.4260, ageMs = 10 * 60_000L))

        assertTrue(tracking.start())
        settle()
        assertTrue(tracking.requestImmediateFix())
        settle()

        assertNull("a ten-minute-old position must wait for a fresh fix", tracking.fix.value)
    }
}
