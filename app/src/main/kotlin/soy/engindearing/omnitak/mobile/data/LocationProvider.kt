package soy.engindearing.omnitak.mobile.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SelfFix(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedKmh: Double,
    val accuracyM: Float,
    val timeMs: Long,
    /** #205 - true only for the fix replayed from DataStore at cold start
     *  ([SelfFixPersistence.restoredFixOrNull]). The map draws it (stale-marked)
     *  but it must never go out as PPLI: the wire stamps time=now, so a restored
     *  position would read as a fresh one. A live fix always replaces it
     *  ([SelfFixPersistence.newerOf]). Defaults to false so every real GPS fix,
     *  manual drop and test fixture is live without saying so. */
    val restored: Boolean = false,
    /** #249 - false when the source reported no altitude, in which case
     *  [altitudeM] is a 0.0 placeholder and not a measurement. A placeholder
     *  must never be used as a height to measure from (Follow-Me checks this).
     *  Defaults to true so every fixture and caller that never set it keeps
     *  meaning what it did. A restored fix ([restored]) is never used as an
     *  altitude reference whatever this says, so persistence does not carry it. */
    val hasAltitude: Boolean = true,
    /** #249 - when the fix was taken on the device's monotonic clock: the
     *  `SystemClock.elapsedRealtime()` timeline (milliseconds since boot, sleep
     *  included), from [Location.getElapsedRealtimeNanos]. Unlike [timeMs] the
     *  device clock cannot move it, so Follow-Me ages a fix on it when it has it.
     *  Null when the source cannot say (a restored fix, a manual drop, a test
     *  fixture), and [timeMs] is all there is. It means nothing after a reboot,
     *  so it is never persisted. */
    val elapsedRealtimeMs: Long? = null,
)

/**
 * Which of the platform's own location providers to listen to when Google Play
 * services can't give fixes: Android's fused provider where the platform has one
 * (API 31+), else GPS and network together. Pure so it can be unit tested.
 *
 * `available` is every provider the device has, switched on or not: one that is off is
 * listened to as well, so fixes begin on their own once the operator switches location on.
 */
internal object PlatformLocationProviders {
    /** LocationManager.FUSED_PROVIDER, which only exists from API 31 (spelled out for minSdk 26). */
    private const val FUSED = "fused"

    fun pick(sdkInt: Int, available: Collection<String>): List<String> {
        if (sdkInt >= 31 && FUSED in available) {
            return listOf(FUSED)
        }
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in available }
    }
}

class LocationProvider(private val context: Context) {

    // Google Play services' fused provider when the device has a working Play
    // services. Without one (de-Googled ROMs, a work profile whose manager hides
    // Play services, Play services disabled) every call on this client fails,
    // and the map never gets a fix. Those devices use Android's own
    // LocationManager instead (startPlatform).
    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val locationManager by lazy { context.getSystemService(LocationManager::class.java) }
    private var usingPlatform = false

    // Before Android 11 the platform's LocationListener has four abstract methods, not one. The platform
    // calls onProviderDisabled / onProviderEnabled when the operator switches location off or on (and
    // onProviderDisabled as soon as a listener is registered on a provider that is off), and onStatusChanged
    // on a GPS status change. A lambda would only have onLocationChanged, and the first of those calls would
    // end the app with an AbstractMethodError. From Android 11 the other three have empty bodies of their own.
    private val platformListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            offerFix(location.toSelfFix())
        }

        // Nothing to do for these three: the next fix still arrives through onLocationChanged.
        @Suppress("OVERRIDE_DEPRECATION") // never called on Android 10 and later, but abstract before Android 11
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}
    }

    private fun playServicesUsable(): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    private fun platformProviders(): List<String> {
        val lm = locationManager ?: return emptyList()
        // Every provider the device has, switched on or not. The ones that are on right now would leave nothing
        // to listen to when location is off as tracking starts, and switching it on later would give no fix until
        // the app was restarted. A request on a provider that is off just waits: the platform delivers to it
        // once it is on.
        return PlatformLocationProviders.pick(Build.VERSION.SDK_INT, lm.getProviders(false))
    }
    private val _fix = MutableStateFlow<SelfFix?>(null)
    val fix: StateFlow<SelfFix?> = _fix.asStateFlow()

    // #82 — manual self-position override. When the operator taps the
    // self-marker and drops it somewhere (MapScreen's reposition sheet),
    // the chosen coordinate lands here as the single source of truth for
    // "where we say we are." Non-null means manual mode is active:
    //  - the map puck + SelfPositionCard render this instead of GPS, and
    //  - SelfPositionBroadcaster broadcasts THIS in PPLI so teammates and
    //    the TAK server see the operator where they placed themselves, not
    //    at their real GPS spot (iOS PositionBroadcastService parity).
    // Clearing it ("resume GPS") reverts every consumer to the live fix.
    private val _manualFix = MutableStateFlow<SelfFix?>(null)
    val manualFix: StateFlow<SelfFix?> = _manualFix.asStateFlow()

    /** #82 — enter manual mode at [fix] (set) or resume live GPS (null). */
    fun setManualFix(fix: SelfFix?) {
        _manualFix.value = fix
    }

    /** #82 — the position every consumer should treat as authoritative:
     *  the manual override when active, else the live GPS fix. */
    fun effectiveFix(): SelfFix? = _manualFix.value ?: _fix.value

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { offerFix(it.toSelfFix()) }
        }
    }

    private var started = false

    @SuppressLint("MissingPermission")
    fun start(intervalMs: Long = 10_000L): Boolean {
        if (started) return true
        if (!hasPermission()) return false
        started = true
        if (!playServicesUsable()) {
            startPlatform(intervalMs)
            return true
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        client.requestLocationUpdates(req, callback, Looper.getMainLooper())
            // Play services present but refusing (disabled, too old, blocked):
            // the platform still knows where we are.
            .addOnFailureListener { if (started && !usingPlatform) startPlatform(intervalMs) }
        client.lastLocation.addOnSuccessListener { loc ->
            // Suppress fixes older than 5 minutes — better to wait for a fresh
            // one than show last-week's location as LIVE on cold start. (The
            // persisted-fix seed handles older positions, rendered stale —
            // issue #75.)
            if (loc != null && System.currentTimeMillis() - loc.time < 5 * 60_000L) {
                offerFix(loc.toSelfFix())
            }
        }
        return true
    }

    /** Fixes from Android's own LocationManager (no Google Play services needed). */
    @SuppressLint("MissingPermission")
    private fun startPlatform(intervalMs: Long) {
        val lm = locationManager ?: return
        val providers = platformProviders()
        for (provider in providers) {
            try {
                lm.requestLocationUpdates(provider, intervalMs, 0f, platformListener, Looper.getMainLooper())
            } catch (e: IllegalArgumentException) {
                // the provider went away between listing and asking
            } catch (e: SecurityException) {
                // permission revoked meanwhile
            }
        }
        usingPlatform = true
        offerLastKnown(lm, providers)
    }

    @SuppressLint("MissingPermission")
    private fun offerLastKnown(lm: LocationManager, providers: List<String>) {
        for (provider in providers) {
            val loc = try {
                lm.getLastKnownLocation(provider)
            } catch (e: SecurityException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
            // Same rule as the fused cache: nothing older than 5 minutes shows as live.
            if (loc != null && System.currentTimeMillis() - loc.time < 5 * 60_000L) {
                offerFix(loc.toSelfFix())
            }
        }
    }

    fun stop() {
        if (!started) return
        if (usingPlatform) {
            locationManager?.removeUpdates(platformListener)
            usingPlatform = false
        } else {
            client.removeLocationUpdates(callback)
        }
        started = false
    }

    /**
     * Issue #75 — seed the in-memory fix from the persisted one so the
     * self-marker renders immediately on cold start instead of vanishing
     * until GPS reacquires. Newer-wins: a live fix that has already
     * arrived is never replaced by the (older) persisted seed. No
     * permission required — this only replays a position we recorded.
     *
     * #205 - the seed arrives flagged [SelfFix.restored]
     * ([SelfFixPersistence.restoredFixOrNull]): it is drawn, but PPLI holds
     * until a live fix replaces it.
     */
    fun seedFromPersisted(persisted: SelfFix) {
        offerFix(persisted)
    }

    /**
     * Issue #75 — force a location refresh the moment the app regains
     * foreground instead of waiting for the next passive interval tick:
     *  - fused cache ([com.google.android.gms.location.FusedLocationProviderClient.getLastLocation])
     *    for an instant (≤5 min old) answer,
     *  - an active single-shot
     *    [com.google.android.gms.location.FusedLocationProviderClient.getCurrentLocation]
     *    for a fresh fix.
     * Both funnel through the newer-wins gate, so out-of-order results
     * can't regress the marker. Safe no-op without permission.
     */
    @SuppressLint("MissingPermission")
    fun requestImmediateFix(): Boolean {
        if (!hasPermission()) return false
        if (usingPlatform || !playServicesUsable()) {
            val lm = locationManager ?: return false
            val providers = platformProviders()
            offerLastKnown(lm, providers)
            if (Build.VERSION.SDK_INT >= 30) {
                for (provider in providers) {
                    try {
                        lm.getCurrentLocation(provider, null, context.mainExecutor) { loc ->
                            if (loc != null) offerFix(loc.toSelfFix())
                        }
                    } catch (e: IllegalArgumentException) {
                        // the provider went away
                    } catch (e: SecurityException) {
                        // permission revoked meanwhile
                    }
                }
            }
            return true
        }
        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null && System.currentTimeMillis() - loc.time < 5 * 60_000L) {
                offerFix(loc.toSelfFix())
            }
        }
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) offerFix(loc.toSelfFix())
            }
        return true
    }

    /** Single write gate for [_fix]: an incoming fix only lands if it is
     *  at least as recent as the current one (issue #75 newer-wins), and a
     *  live fix always beats a restored one (#205, see
     *  [SelfFixPersistence.newerOf]). update{} makes the read-merge-write
     *  atomic: the restored seed is offered from appScope (Default
     *  dispatcher) while GPS callbacks land on the main looper, and a plain
     *  `value = newerOf(value, ..)` could let the seed overwrite a live fix
     *  that arrived between the read and the write. */
    private fun offerFix(candidate: SelfFix) {
        _fix.update { current -> SelfFixPersistence.newerOf(current, candidate) }
    }

    private fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun Location.toSelfFix() = SelfFix(
        lat = latitude,
        lon = longitude,
        altitudeM = if (hasAltitude()) altitude else 0.0,
        speedKmh = if (hasSpeed()) speed * 3.6 else 0.0,
        accuracyM = if (hasAccuracy()) accuracy else Float.NaN,
        timeMs = time,
        hasAltitude = hasAltitude(),
        // 0 = the source did not stamp it; fall back to timeMs rather than read
        // "taken at boot" as a very old fix.
        elapsedRealtimeMs = elapsedRealtimeNanos.takeIf { it > 0L }?.let { it / 1_000_000L },
    )
}
