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
 * Android 15 sees it: the platform has its own fused provider, which is the one listened to, and
 * asking for a fix right now goes through getCurrentLocation. [LocationProviderPlatformTest] covers
 * Android 9, where it is GPS and network. (Android 15 is the platform the geofence banner test already
 * runs on, so no further platform image has to be fetched for it.)
 */
@RunWith(AndroidJUnit4::class)
// A plain Application: the app's own starts the map's native library, which has no JVM build.
@Config(sdk = [35], application = Application::class)
class LocationProviderPlatformModernTest {

    private val fused = "fused"

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val manager: LocationManager get() = context.getSystemService(LocationManager::class.java)
    private val platform get() = shadowOf(manager)

    private lateinit var tracking: LocationProvider

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        // A phone of this age always has the fused provider listed, on or off.
        platform.setProviderEnabled(fused, true)
        tracking = LocationProvider(context)
    }

    @After fun tearDown() {
        tracking.stop()
    }

    /** Runs what the platform has posted to the main thread (listener callbacks arrive there). */
    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun locationFrom(provider: String, lat: Double, lon: Double) = Location(provider).apply {
        latitude = lat
        longitude = lon
        accuracy = 5f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    @Test fun `location off when tracking starts still gives a fix once it is switched on`() {
        platform.setLocationEnabled(false)
        assertFalse("setup: the fused provider should be off", manager.isProviderEnabled(fused))

        assertTrue(tracking.start())
        settle()
        assertNull("there is no fix while location is off", tracking.fix.value)

        // The operator switches location on. Nothing restarts tracking.
        platform.setLocationEnabled(true)
        settle()
        platform.simulateLocation(locationFrom(fused, 47.6588, -117.4260))
        settle()

        val fix = tracking.fix.value
        assertNotNull("a fix delivered once location is switched on should reach the fix flow without a restart", fix)
        assertEquals(47.6588, fix!!.lat, 1e-9)
        assertEquals(-117.4260, fix.lon, 1e-9)
    }

    @Test fun `switching location off and on while tracking does not end the app, and fixes keep arriving`() {
        assertTrue(tracking.start())
        settle()

        platform.setLocationEnabled(false)
        settle()
        platform.setLocationEnabled(true)
        settle()

        platform.simulateLocation(locationFrom(fused, 47.6588, -117.4260))
        settle()
        assertNotNull("a fix delivered after the switch should reach the fix flow", tracking.fix.value)
    }

    @Test fun `asking for an immediate fix with location off gives no fix and no error`() {
        platform.setLocationEnabled(false)

        assertTrue("the request is accepted even though there is nothing to read yet", tracking.requestImmediateFix())
        settle()

        assertNull(tracking.fix.value)
    }

    @Test fun `asking for an immediate fix with location on gives the fix`() {
        assertTrue(tracking.requestImmediateFix())
        platform.simulateLocation(locationFrom(fused, 47.6588, -117.4260))
        settle()

        assertNotNull(tracking.fix.value)
    }
}
