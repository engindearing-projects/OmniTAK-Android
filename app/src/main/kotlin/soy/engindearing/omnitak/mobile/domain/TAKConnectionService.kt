package soy.engindearing.omnitak.mobile.domain

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import soy.engindearing.omnitak.mobile.MainActivity
import soy.engindearing.omnitak.mobile.R

/**
 * Foreground service that holds the user-perceivable privilege so
 * Android's Doze / app-standby scheduler doesn't kill the TLS read loop
 * within ~10 seconds of backgrounding.
 *
 * The service does NOT own the [TAKConnection] — that still lives on
 * the application-scoped [ServerManager]. This class only carries the
 * `startForeground` privilege so the OS treats our networking as
 * intentional ongoing work. It runs from the first dial of a server on,
 * through every drop and the dials that follow it, and is stopped once no
 * link is wanted any more ([fgsWant]). Its notification says which of the
 * two it is: sharing position over a link, or dialing a server
 * ([LinkNotice]).
 *
 * Issue #5 — H!rO reported the connection drops after a few seconds in
 * the background and confirmed disabling battery optimisation works
 * around it, which pointed straight at Doze.
 *
 * Issue #223 — the service must never take the process down. Android 15
 * gives a `dataSync` foreground service six hours of background time per
 * day and then calls [onTimeout]; a service that is still running a few
 * seconds later is killed with ForegroundServiceDidNotStopInTimeException,
 * and the START_STICKY restart that follows cannot enter the foreground
 * either ("Time limit already exhausted"). The limit applies to a service
 * that also holds the location type. So the service runs as `location`
 * alone whenever location is granted (no time limit), keeps `dataSync`
 * only as the fallback, stops itself on timeout, and treats every refused
 * foreground start as "not now" instead of a crash.
 */
class TAKConnectionService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The words are the latest the app asked for, not the ones of this
        // start: a drop reported while the start was on its way must show.
        val entered = synchronized(noticeLock) {
            enterForeground(buildNotification(this, notice)).also { showing = it }
        }
        // A stop() that arrived between startForegroundService() and this
        // call was parked (see [stop]); honour it now that the promise to
        // call startForeground() has been kept.
        val stopRequested = gate.startDelivered()
        if (!entered || stopRequested) {
            synchronized(noticeLock) { showing = false }
            if (entered) stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        synchronized(noticeLock) { showing = false }
        super.onDestroy()
    }

    /**
     * Android 15+: a time-limited foreground service type has used up its
     * allowance. The service has a few seconds to stop before the system
     * kills the process, so stop now and tell the operator why the
     * background link is about to go quiet.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "foreground service time limit reached (type=$fgsType); stopping")
        synchronized(noticeLock) { showing = false }
        notifyPaused()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Try each candidate type in turn. Android refuses a foreground start
     * with an exception rather than a result: SecurityException when a
     * type's precondition is not met (the location type cannot be claimed
     * from the background), ForegroundServiceStartNotAllowedException (an
     * IllegalStateException) when the app is in the background or a
     * time-limited type is exhausted.
     */
    private fun enterForeground(notification: Notification): Boolean {
        for (types in foregroundTypeCandidates(Build.VERSION.SDK_INT, hasLocationPermission())) {
            try {
                startForeground(NOTIFICATION_ID, notification, types)
                return true
            } catch (e: SecurityException) {
                Log.w(TAG, "foreground start refused for types=$types: ${e.message}")
            } catch (e: IllegalStateException) {
                Log.w(TAG, "foreground start refused for types=$types: ${e.message}")
            }
        }
        return false
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** One-off notice that Android ended the background service at its time limit. */
    private fun notifyPaused() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(this)
        val tap = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        nm.notify(
            PAUSED_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("OmniTAK paused in the background")
                .setContentText("Android's background time limit was reached. Open OmniTAK to resume.")
                .setSmallIcon(R.mipmap.app_icon)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build(),
        )
    }

    companion object {
        private const val TAG = "TAKConnService"
        private const val CHANNEL_ID = "tak_connection"
        internal const val NOTIFICATION_ID = 1001
        private const val PAUSED_NOTIFICATION_ID = 1002

        private val gate = StartStopGate()

        // What the notification says, and whether the service is up showing
        // it. Both under [noticeLock]: the app sets the words from its own
        // threads, onStartCommand reads them on the main thread.
        private val noticeLock = Any()
        private var notice = LinkNotice.sharing("TAK Server")
        private var showing = false

        /**
         * Foreground service types to try, most preferred first.
         *
         * `location` carries no time limit and keeps GPS flowing with the
         * screen off (background PPLI, field feedback PatoG 2026-08), so it
         * is the only type claimed when location is granted. `dataSync` is
         * limited to six hours of background time per day on Android 15+,
         * and that limit also applies when it is combined with `location`
         * (#223), so it is the fallback: for a user who denied location, and
         * for a start from the background, where the location type is
         * refused with a SecurityException.
         */
        internal fun foregroundTypeCandidates(sdkInt: Int, hasLocation: Boolean): List<Int> = when {
            sdkInt < Build.VERSION_CODES.Q -> listOf(0)
            hasLocation -> listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            else -> listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }

        /** [linkLabel] names what we're holding open — a server name,
         *  "Meshtastic mesh", or both — shown in the persistent chip. */
        fun start(context: Context, linkLabel: String) {
            synchronized(noticeLock) { notice = LinkNotice.sharing(linkLabel) }
            launch(context)
        }

        /** Ask Android to start the service. It shows the words that are current when the start arrives. */
        private fun launch(context: Context) {
            ensureChannel(context)
            val intent = Intent(context, TAKConnectionService::class.java)
            gate.startIssued(SystemClock.elapsedRealtime())
            try {
                ContextCompat.startForegroundService(context, intent)
                context.getSystemService(NotificationManager::class.java)?.cancel(PAUSED_NOTIFICATION_ID)
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException: the app is in
                // the background and the service is not running (a server
                // that was switched on, or an app that was started, with the
                // app not on screen). Without the service a link does not
                // last and a dial does not get through: Android 16 and 17
                // take the app's network away within seconds. The next
                // return to the foreground starts the service again.
                gate.startRefused()
                Log.w(TAG, "startForegroundService refused: ${e.message}")
            }
        }

        /**
         * Stopping a service between startForegroundService() and its
         * startForeground() call is fatal: the system kills the process with
         * ForegroundServiceDidNotStartInTimeException. A server that accepts
         * a connection and drops it at once produces exactly that ordering,
         * however long the start was debounced. So a stop that arrives while
         * a start is pending is parked, and onStartCommand carries it out
         * after it has entered the foreground.
         */
        fun stop(context: Context) {
            if (!gate.stopRequested(SystemClock.elapsedRealtime())) return
            synchronized(noticeLock) { showing = false }
            context.stopService(Intent(context, TAKConnectionService::class.java))
        }

        /**
         * No link is up and the servers named in [waiting] are being dialed:
         * run the service for them, with a notification that says so instead
         * of "Sharing position". The next [start] puts the usual words back.
         *
         * A service that is up only gets the new words. One that is not up is
         * started. A server that has not connected yet needs it as much as one
         * that dropped: once the app has been left, a dial without the service
         * does not get through. [restart] starts it in any case, which is how
         * [start] behaves.
         *
         * Nothing is posted here while the service is not up. A notification
         * under its id would then have no service behind it to take it away
         * again. It appears when the start is delivered.
         */
        fun startWaiting(context: Context, waiting: List<String>, restart: Boolean = false) {
            val words = LinkNotice.reconnecting(waiting) ?: return
            synchronized(noticeLock) {
                notice = words
                if (showing && !restart) {
                    context.getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, buildNotification(context, words))
                    return
                }
            }
            launch(context)
        }

        private fun buildNotification(context: Context, words: LinkNotice): Notification {
            ensureChannel(context)
            val tap = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(words.title)
                .setContentText(words.text)
                .setSmallIcon(R.mipmap.app_icon)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(tap)
                .build()
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "TAK connection",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Persistent indicator while OmniTAK holds an active TAK Server socket."
                    setShowBadge(false)
                },
            )
        }
    }
}


/**
 * Orders stop requests against starts that are still in flight.
 *
 * `startForegroundService()` obliges the service to call `startForeground()`;
 * stopping it before it has done so kills the process. A stop that arrives
 * while a start is undelivered is therefore parked, and the delivery
 * ([startDelivered], from `onStartCommand`) reports when to carry it out.
 * Starts are counted, because the app can issue a second one (returning to
 * the foreground) before the first is delivered. A start that is never
 * delivered stops blocking after [deliveryWindowMs], the system's own
 * deadline for the `startForeground()` call.
 *
 * No Android types, so the ordering rules are unit tested.
 */
internal class StartStopGate(private val deliveryWindowMs: Long = 10_000L) {
    private var pendingStarts = 0
    private var lastIssuedAt = 0L
    private var stopParked = false

    /** `startForegroundService()` is about to be called. A newer start cancels a parked stop. */
    @Synchronized
    fun startIssued(now: Long) {
        pendingStarts++
        lastIssuedAt = now
        stopParked = false
    }

    /** `startForegroundService()` threw; that start will never be delivered. */
    @Synchronized
    fun startRefused() {
        if (pendingStarts > 0) pendingStarts--
    }

    /** True when the service may be stopped now; false when the stop was parked behind a start. */
    @Synchronized
    fun stopRequested(now: Long): Boolean {
        if (pendingStarts > 0 && now - lastIssuedAt < deliveryWindowMs) {
            stopParked = true
            return false
        }
        pendingStarts = 0
        stopParked = false
        return true
    }

    /** A start reached `onStartCommand`. True when a parked stop is due and no other start is in flight. */
    @Synchronized
    fun startDelivered(): Boolean {
        if (pendingStarts > 0) pendingStarts--
        val stop = stopParked && pendingStarts == 0
        if (stop) stopParked = false
        return stop
    }
}


/** What a change in the links asks of [TAKConnectionService]. */
internal enum class FgsWant { START, HOLD, STOP }

/**
 * Whether the connection service should run, from every link the app has.
 *
 * [servers] is the state of each server that [ServerManager] is keeping
 * connected ([ServerManager.serverStates]). A server that was switched off,
 * disconnected by hand or deleted is not in it.
 *
 * A server in that list whose link is not up is being dialed, or about to be,
 * and the service runs for it as it does for a link that is up. Android
 * refuses to start a foreground service from the background, and an app in
 * the background without one does not keep its network. So the service has to
 * be up before the app is left, and it must not be stopped while a dial is
 * still to come:
 *
 * - Stopped at a drop, it could not be started again on a locked phone. Seen on
 *   a Pixel 6a with Android 17 and on an Android 16 emulator: the link came
 *   back, the start of the service was refused, the socket was aborted about
 *   3 s later and every dial after that timed out.
 * - Started only at the first connection, it was never there for a server that
 *   could not be reached while the app was open. Seen on the Android 16
 *   emulator: with the screen off no dial got through in 150 s after the
 *   server was back, and opening the app connected it in 3 s.
 */
internal fun fgsWant(
    servers: Collection<ConnectionState>,
    mesh: ConnectionState,
    meshCore: ConnectionState,
    meshReconnectPending: Boolean,
): FgsWant {
    val radios = listOf(mesh, meshCore)
    return when {
        (servers + radios).any { it is ConnectionState.Connected } -> FgsWant.START
        // A BLE radio dropped and is still being retried: start (or keep) the
        // service so the retry loop survives Doze instead of stalling until
        // the app is opened.
        meshReconnectPending -> FgsWant.START
        // A server that is being kept connected is dialing, or about to:
        // before its first connection as much as after a drop.
        servers.isNotEmpty() -> FgsWant.START
        radios.all { it is ConnectionState.Disconnected } -> FgsWant.STOP
        // A radio that is connecting or has failed: a reconnect in progress
        // must not bounce the service.
        else -> FgsWant.HOLD
    }
}

/** The words of the connection notification. */
internal data class LinkNotice(val title: String, val text: String) {
    companion object {
        /** A link is up. [linkLabel] names it: a server, "mesh radio", or both. */
        fun sharing(linkLabel: String) = LinkNotice("OmniTAK active", "Sharing position over $linkLabel")

        /**
         * No link is up and the servers named in [waiting] are being dialed
         * again. Null when there is none, so there is nothing to say.
         */
        fun reconnecting(waiting: List<String>): LinkNotice? {
            val first = waiting.firstOrNull() ?: return null
            val whom = if (waiting.size == 1) first else "$first and ${waiting.size - 1} more"
            return LinkNotice("OmniTAK reconnecting", "Not connected to $whom. Trying again.")
        }
    }
}

/**
 * Names of the servers that are being kept connected and whose link is not
 * up. [states] is [ServerManager.serverStates], [names] maps a server id to
 * the name the operator gave it.
 */
internal fun waitingServers(states: Map<String, ConnectionState>, names: Map<String, String>): List<String> =
    states.filterValues { it !is ConnectionState.Connected }.keys.mapNotNull { names[it] }

/**
 * What the links ask of [TAKConnectionService] at one moment: whether it
 * should run ([want]) and, while no link is up, the servers its notification
 * names as being dialed ([waiting], empty while a link is up or a radio is
 * being reconnected, because the notification names that instead).
 *
 * The app acts each time this changes. The service keeps running from the
 * first dial of a server to the moment it is switched off, so [want] alone
 * would not tell the app when to change the words.
 */
internal data class FgsOrder(val want: FgsWant, val waiting: List<String>)

/** [FgsOrder] from every link the app has. [servers] and [names] as in [waitingServers]. */
internal fun fgsOrder(
    servers: Map<String, ConnectionState>,
    names: Map<String, String>,
    mesh: ConnectionState,
    meshCore: ConnectionState,
    meshReconnectPending: Boolean,
): FgsOrder {
    val linkUp = (servers.values + mesh + meshCore).any { it is ConnectionState.Connected }
    return FgsOrder(
        want = fgsWant(servers.values, mesh, meshCore, meshReconnectPending),
        waiting = if (linkUp || meshReconnectPending) emptyList() else waitingServers(servers, names),
    )
}
