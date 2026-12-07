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
import org.junit.Assert.assertNotNull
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

    private fun locationFrom(provider: String, lat: Double, lon: Double) = Location(provider).apply {
        latitude = lat
        longitude = lon
        accuracy = 5f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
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
}
