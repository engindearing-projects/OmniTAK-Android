package soy.engindearing.omnitak.mobile.domain

import android.os.SystemClock
import android.util.Log
import io.dronefleet.mavlink.common.FollowTarget
import io.dronefleet.mavlink.common.GlobalPositionInt
import io.dronefleet.mavlink.common.MavCmd
import io.dronefleet.mavlink.common.ParamRequestRead
import io.dronefleet.mavlink.minimal.MavAutopilot
import io.dronefleet.mavlink.minimal.MavType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import soy.engindearing.omnitak.mobile.data.CotXml
import soy.engindearing.omnitak.mobile.data.SelfFix
import soy.engindearing.omnitak.mobile.data.uas.AltFrame
import soy.engindearing.omnitak.mobile.data.uas.CruiseAltitude
import soy.engindearing.omnitak.mobile.data.uas.DroneState
import soy.engindearing.omnitak.mobile.data.uas.MavlinkConnection
import soy.engindearing.omnitak.mobile.data.uas.MissionPhase
import soy.engindearing.omnitak.mobile.data.uas.VideoSource
import soy.engindearing.omnitak.mobile.data.uas.MissionStore
import soy.engindearing.omnitak.mobile.data.uas.TerrainSampler
import soy.engindearing.omnitak.mobile.data.uas.WaypointMission

/**
 * Glue between the raw [MavlinkConnection] (UDP + framing) and the rest
 * of the app (CoT bus, UI). One [UASManager] per active drone.
 *
 *  - Owns the connection.
 *  - On every position update, builds a CoT PLI event and ships it via
 *    the same [ServerManager.sendCoT] path that markers and chat use,
 *    so the drone shows up on the local map AND federates to every
 *    other operator on the TAK server.
 *  - Surfaces commands (arm/takeoff/RTL/disarm) as suspending functions
 *    the UI calls.
 *
 * Lifecycle is explicit: caller calls [connect] to start, [disconnect]
 * to stop. The internal scope is cancelled on disconnect.
 */
class UASManager(
    private val sendCoT: suspend (String) -> Boolean,
    private val terrain: TerrainSampler = TerrainSampler(),
    /** Operator's own position — used by Follow-Me to tell the drone
     *  where to track. Defaults to "no fix" so Follow-Me cleanly errors
     *  out in tests that don't wire a real LocationProvider. */
    private val operatorFix: () -> SelfFix? = { null },
    /** The MAVLink link. A parameter so a unit test can put the manager in a
     *  connected state without a socket; the app always takes the default. */
    private val mavlink: MavlinkConnection = MavlinkConnection(),
    /** #249 - how stale a follow target may be and how long the stream may
     *  hold before it stops. The app always takes the defaults; a test that has
     *  to watch a real stream give up shortens them. */
    private val followLimits: FollowLimits = FollowLimits(),
    /** #249 - the monotonic clock the follow stream measures time on:
     *  milliseconds since boot, sleep included (what
     *  [SelfFix.elapsedRealtimeMs] is stamped from). A parameter because the
     *  Android clock is a stub in a JVM test; the app takes the default. */
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    val state: StateFlow<DroneState> = mavlink.state

    /** Mission the operator is drawing / has uploaded. Single store —
     *  multi-mission queueing is a fast-follow if it ever becomes a thing. */
    val missionStore = MissionStore()
    val mission: StateFlow<WaypointMission> = missionStore.state

    /** Operator's cruise altitude — what fly-here and new waypoints use.
     *  Default 80 m AGL; updated to drone's current relative_alt on
     *  connect so the first reposition matches the current flight. */
    private val _cruiseAlt = MutableStateFlow(CruiseAltitude())
    val cruiseAlt: StateFlow<CruiseAltitude> = _cruiseAlt.asStateFlow()

    fun setCruiseAltitude(meters: Double, frame: AltFrame) {
        _cruiseAlt.value = CruiseAltitude(meters.coerceIn(0.0, 10_000.0), frame)
    }

    /**
     * The operator's cruise altitude as an MSL altitude, or null when it cannot be worked out (#280).
     *
     * The cruise altitude is above the vehicle (AGL) by default, so it is counted from the vehicle's
     * own altitude above sea level; until the vehicle has reported one there is no honest number.
     * Upload, rehearsal, survey, circle and orbit used to count from 0 m MSL in that case, which put
     * the commanded height under the ground at any site above sea level. They refuse instead, the
     * way [flyTo] does. A cruise altitude given in MSL needs no reference and always resolves.
     */
    fun cruiseMslOrNull(): Double? = _cruiseAlt.value.toMslOrNull(state.value.altMslMeters)

    /**
     * #280 - how a command that flies at the cruise altitude was received.
     */
    sealed interface CruiseCommandResult {
        /** Not refused: the command went out. For a mission upload that means it ran; the mission's phase says how it ended. */
        object Sent : CruiseCommandResult

        /** Refused, nothing was sent: the vehicle has not reported its altitude yet (see [cruiseMslOrNull]). The same refusal as [FlyHereResult.NoGpsFix]. */
        object NoGpsFix : CruiseCommandResult
    }

    /** Result of a flyTo attempt. Sealed so the caller can render the
     *  right toast / banner without sprinkling string matching around. */
    sealed interface FlyHereResult {
        /** Command went out to the autopilot. */
        data class Sent(val targetMsl: Double, val terrainMsl: Double?, val clearance: Double?) : FlyHereResult
        /** Blocked because the target altitude would clip the local terrain. */
        data class WouldHitTerrain(val targetMsl: Double, val terrainMsl: Double, val clearance: Double) : FlyHereResult
        /** Blocked because the target is outside the operator's geofence. */
        data class OutsideGeofence(val distanceFromHome: Double, val maxAllowed: Int) : FlyHereResult
        /** Connected but no GPS fix yet — can't compute MSL from AGL. */
        object NoGpsFix : FlyHereResult
        object NotConnected : FlyHereResult
    }

    private var scope: CoroutineScope? = null
    private var cotPumpJob: Job? = null
    private var missionExecWatcherJob: Job? = null
    private var followMeJob: Job? = null
    private var terrainSamplerJob: Job? = null
    private var batteryWatcherJob: Job? = null

    /** What the drone is currently tracking. null = idle. (Named
     *  FollowSubject to avoid colliding with MAVLink's FOLLOW_TARGET
     *  message class.) */
    sealed interface FollowSubject {
        object Operator : FollowSubject
        data class Contact(val uid: String, val callsign: String) : FollowSubject
    }
    private val _followingWhat = MutableStateFlow<FollowSubject?>(null)
    val followingWhat: StateFlow<FollowSubject?> = _followingWhat.asStateFlow()
    /** Convenience derived flow for the UAS HUD pill. */
    private val _followMeActive = MutableStateFlow(false)
    val followMeActive: StateFlow<Boolean> = _followMeActive.asStateFlow()

    /** #249 - what the follow stream is doing: sending, holding because the
     *  target position is stale or there is no altitude reference, or stopped on
     *  its own after holding too long. [FollowHealth.Idle] when not following. */
    private val _followHealth = MutableStateFlow<FollowHealth>(FollowHealth.Idle)
    val followHealth: StateFlow<FollowHealth> = _followHealth.asStateFlow()

    /** The operator has been told about a [FollowHealth.Stopped]; clear it so it
     *  is not announced again. Does nothing in any other state, so a new
     *  engagement that already replaced it is left alone. */
    fun acknowledgeFollowStop() {
        _followHealth.update { if (it is FollowHealth.Stopped) FollowHealth.Idle else it }
    }

    // Follow state is written from the UI (engage, stop) and from the stream's
    // own coroutine (hold, stop). The generation numbers the engagements, so a
    // stream that was stopped or replaced cannot change the state of its
    // successor or LOITER a vehicle the operator has just re-engaged.
    private val followLock = Any()
    private var followGeneration = 0L

    /** Where the drone's live camera stream comes from. [VideoSource.None]
     *  = no video PIP rendered. Set from UAS Quick Connect screen.
     *
     *  Two modes today:
     *   - RTSP (operator URL) — common with off-the-shelf vehicles.
     *   - Raw H264 UDP (port) — RubyFPV / long-range FPV ground
     *     stations that deliver Annex B NAL units over UDP. */
    private val _videoSource = MutableStateFlow<VideoSource>(VideoSource.None)
    val videoSource: StateFlow<VideoSource> = _videoSource.asStateFlow()
    fun setVideoSource(source: VideoSource) { _videoSource.value = source }

    /** Convenience setter for the common RTSP case (used by the Quick
     *  Connect screen's preset/clear buttons). */
    fun setRtspUrl(url: String) { setVideoSource(VideoSource.rtsp(url)) }

    /** Soft geofence radius (meters from home) — fly-here, pursue, and
     *  missions reject targets outside this radius. 0 = disabled. Set
     *  from UAS Quick Connect screen. Defaults to 500 m which clears
     *  Part 107 + most BVLOS COA-free flight. */
    private val _geofenceMeters = MutableStateFlow(500)
    val geofenceMeters: StateFlow<Int> = _geofenceMeters.asStateFlow()
    fun setGeofenceMeters(m: Int) { _geofenceMeters.value = m.coerceIn(0, 10_000) }

    /** Autopilot-reported failsafe configuration — populated by
     *  requestFailsafes() reading PARAM_VALUE responses. Keys are the
     *  raw param IDs (e.g. "COM_LOW_BAT_ACT", "BATT_LOW_VOLT") so the
     *  UI layer owns the interpretation per-autopilot. Empty map until
     *  the autopilot responds (some firmware delays PARAM_VALUE until
     *  after EKF init). */
    private val _failsafeParams = MutableStateFlow<Map<String, Float>>(emptyMap())
    val failsafeParams: StateFlow<Map<String, Float>> = _failsafeParams.asStateFlow()
    private var failsafeWatcherJob: Job? = null

    /** Terrain elevation (MSL meters) directly under the drone's current
     *  position. Drives the AGL-above-terrain HUD readout. Sampled every
     *  5 s — fine for ground-speed UAS work, and we cache tiles so the
     *  CDN cost stays effectively zero. */
    private val _terrainBelowDroneMsl = MutableStateFlow<Double?>(null)
    val terrainBelowDroneMsl: StateFlow<Double?> = _terrainBelowDroneMsl.asStateFlow()

    private var droneUid: String = CotBuilders.newUid()
    private var droneCallsign: String = "OmniTAK-UAS"
    private var operatorUid: String? = null

    /**
     * Open the MAVLink connection and start pumping position telemetry
     * out as CoT.
     *
     * [host]/[port] is where the drone's MAVLink endpoint is listening.
     * SITL convention is `127.0.0.1:14550`; from an Android emulator
     * pointing at the host machine, use `10.0.2.2:14550`.
     */
    fun connect(
        host: String,
        port: Int = MavlinkConnection.DEFAULT_DRONE_PORT,
        callsign: String = "OmniTAK-UAS",
        operatorUid: String? = null,
        transport: MavlinkConnection.Transport = MavlinkConnection.Transport.UDP,
    ) {
        disconnect()
        droneCallsign = callsign.ifBlank { "OmniTAK-UAS" }
        this.operatorUid = operatorUid
        // Fresh UID per connect — different drone session, new marker.
        droneUid = "UAS-${CotBuilders.newUid().take(8)}"

        mavlink.connect(transport, host, port)

        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = s
        cotPumpJob = s.launch { cotPumpLoop() }
        missionExecWatcherJob = s.launch { missionExecWatcher() }
        terrainSamplerJob = s.launch { terrainSamplerLoop() }
        batteryWatcherJob = s.launch { batteryWatcherLoop() }
        failsafeWatcherJob = s.launch { failsafeWatcherLoop() }
        Log.i(TAG, "UAS connect uid=$droneUid callsign=$droneCallsign transport=$transport target=$host:$port")
    }

    fun disconnect() {
        cotPumpJob?.cancel()
        missionExecWatcherJob?.cancel()
        resetFollow(FollowHealth.Idle)
        terrainSamplerJob?.cancel()
        batteryWatcherJob?.cancel()
        failsafeWatcherJob?.cancel()
        scope?.cancel()
        cotPumpJob = null
        missionExecWatcherJob = null
        terrainSamplerJob = null
        batteryWatcherJob = null
        failsafeWatcherJob = null
        _terrainBelowDroneMsl.value = null
        _failsafeParams.value = emptyMap()
        scope = null
        mavlink.disconnect()
    }

    // ----------------------------------------------------------- commands

    /** ARM. Per RAS-A IOP §Arming, MAV_CMD_COMPONENT_ARM_DISARM with param1=1. */
    suspend fun arm() {
        mavlink.sendCommand(MavCmd.MAV_CMD_COMPONENT_ARM_DISARM, p1 = 1f)
    }

    /** DISARM. param1=0. param2=21196 is the "force" magic per ArduPilot convention; we omit it (graceful disarm only). */
    suspend fun disarm() {
        mavlink.sendCommand(MavCmd.MAV_CMD_COMPONENT_ARM_DISARM, p1 = 0f)
    }

    /**
     * Takeoff to [altitudeMetersAgl] above the current home position.
     * MAV_CMD_NAV_TAKEOFF, param7 is target altitude.
     *
     * Caller should ensure the drone is armed and in a takeoff-capable
     * mode (PX4: AUTO.TAKEOFF, ArduPilot: GUIDED). For day-1 we send
     * the command and rely on the autopilot's default behaviour;
     * fast-follow: explicit SET_MODE before TAKEOFF.
     */
    suspend fun takeoff(altitudeMetersAgl: Float = 10f) {
        mavlink.sendCommand(MavCmd.MAV_CMD_NAV_TAKEOFF, p7 = altitudeMetersAgl)
    }

    /** Return To Launch. Drone climbs to RTL altitude, returns to home, lands. */
    suspend fun returnToLaunch() {
        // Don't keep streaming Follow-Me after the operator hits RTL —
        // the drone should head home, not chase the operator further.
        if (_followMeActive.value) stopFollowMe()
        mavlink.sendCommand(MavCmd.MAV_CMD_NAV_RETURN_TO_LAUNCH)
    }

    // ------------------------------------------------------------- Follow-Me

    sealed interface FollowMeResult {
        object Started : FollowMeResult
        object NoGpsFix : FollowMeResult
        object NotConnected : FollowMeResult
        data class AutopilotNotSupported(val autopilot: String?) : FollowMeResult

        /** #249 - nothing to measure the follow height from: no terrain sample
         *  at the target and no GPS altitude on the operator's live fix. Refused
         *  before any command reaches the vehicle, because the alternative was
         *  "cruise metres above sea level". */
        object NoAltitudeReference : FollowMeResult
    }

    /**
     * Engage Follow-Me: drone tracks the operator's GPS at the cruise
     * altitude offset. Streams MAVLink FOLLOW_TARGET (#144) at 1 Hz so
     * the autopilot keeps a fresh position fix on us.
     *
     * Today: PX4 only. The autopilot switches to AUTO.FOLLOW_TARGET
     * (main=4, sub=8) and uses FOLLOW_TARGET.alt + the FLW_TGT_HT param
     * to set follow height. We add the operator's [CruiseAltitude]
     * (treated as meters above operator) onto the position we send, so
     * the drone flies at operator_alt + cruise_meters (give or take
     * PX4's default FLW_TGT_HT of ~8 m — negligible vs typical cruise).
     *
     * ArduPilot Copter has a FOLLOW mode (custom_mode=23) but uses a
     * different position source (GCS heartbeat / FOLL_OFS params) —
     * fast-follow.
     *
     * Refusals, in the order they are checked: [FollowMeResult.NoGpsFix] (no
     * live operator fix), [FollowMeResult.NotConnected],
     * [FollowMeResult.AutopilotNotSupported], then
     * [FollowMeResult.NoAltitudeReference] (#249). The cheap checks come first
     * so a dead link never costs a terrain lookup; the altitude check comes
     * before the mode switch so a refusal never leaves the vehicle in FOLLOW
     * with nothing to follow.
     *
     * Once engaged the stream holds, sending nothing, while the fix is older
     * than [FollowTargetRules.MAX_TARGET_AGE_MS] or there is no altitude
     * reference, and stops with LOITER after [FollowTargetRules.MAX_HOLD_MS] of
     * that. [followHealth] says which.
     */
    suspend fun startFollowMe(): FollowMeResult {
        if (liveOperatorFix() == null) return FollowMeResult.NoGpsFix
        return startFollow(FollowSubject.Operator) { operatorTarget() }
    }

    /**
     * The operator's position for a vehicle to follow. A fix restored from the
     * last session (#205) is where the operator was then, which may be far
     * from here, so it does not count (#235): Follow-Me reports no GPS fix
     * until a live one arrives.
     */
    private fun liveOperatorFix(): SelfFix? = operatorFix()?.takeUnless { it.restored }

    /**
     * The operator as a follow target: the live fix and the time it was taken,
     * on the stream's clock. Aged on the fix's monotonic time when it has one,
     * on its wall-clock time otherwise ([FollowTargetRules.operatorPoint]).
     */
    private fun operatorTarget(): FollowTargetPoint? =
        liveOperatorFix()?.let {
            FollowTargetRules.operatorPoint(it, System.currentTimeMillis(), elapsedRealtimeMs())
        }

    /**
     * The operator's GPS altitude, or null when the live fix has none (#249).
     * Like the position, a restored fix does not count: its altitude is from
     * wherever the operator was last session. A 0.0 that only stands in for a
     * missing altitude does not count either ([SelfFix.hasAltitude]).
     */
    private fun operatorAltitudeM(): Double? =
        liveOperatorFix()?.takeIf { it.hasAltitude }?.altitudeM

    /**
     * Pursue a CoT contact — drone tracks the contact's position
     * exactly like Follow-Me but with the contact as the source.
     * [positionProvider] is called each tick to fetch the contact's
     * current position (the manager doesn't own the contact store, so
     * the UI passes it in as a closure over its live state). It returns
     * null when the contact has no position, and then the stream holds and,
     * after [FollowTargetRules.MAX_HOLD_MS], stops, like a lost fix.
     *
     * #249 - a contact has no age rule: the caller passes a point with no
     * time, which is never stale. A contact's position is its last report and
     * a dropped marker is never repeated, so pursuing one keeps going to that
     * point however long ago it was reported. A contact that has gone silent
     * is therefore not detected here; the contact max-age setting (#215) is
     * what hides and removes a silent teammate.
     *
     * Returns the same [FollowMeResult] sealed type as Follow-Me —
     * [FollowMeResult.NoGpsFix] now means "contact has no position yet".
     * For a contact far from the operator the altitude reference is the
     * terrain under the contact, or failing that the operator's own altitude.
     * With neither the pursuit is refused ([FollowMeResult.NoAltitudeReference]);
     * if the reference is lost mid-pursuit the stream holds, as for Follow-Me.
     */
    suspend fun startPursueContact(
        uid: String,
        callsign: String,
        positionProvider: () -> FollowTargetPoint?,
    ): FollowMeResult {
        if (positionProvider() == null) return FollowMeResult.NoGpsFix
        return startFollow(FollowSubject.Contact(uid, callsign), positionProvider)
    }

    /** Shared follow/pursue startup. Branches on autopilot type:
     *  - PX4 → AUTO.FOLLOW_TARGET + FOLLOW_TARGET stream (msg #144)
     *  - ArduPilot Copter → FOLLOW mode (custom=23) + GLOBAL_POSITION_INT
     *    stream from sysid 255 (the canonical "target" the autopilot
     *    listens to when FOLL_SYSID=0). Same effect at the operator
     *    level — drone follows our position.
     *  - Fixed-wing / other ArduPilot vehicles aren't supported (Plane
     *    has FOLLOW mode but uses different param plumbing). */
    private suspend fun startFollow(
        target: FollowSubject,
        targetProvider: () -> FollowTargetPoint?,
    ): FollowMeResult {
        val st = state.value
        if (!st.isConnected()) return FollowMeResult.NotConnected

        val isPX4 = st.autopilot == MavAutopilot.MAV_AUTOPILOT_PX4.name
        val isArduCopter = st.autopilot == MavAutopilot.MAV_AUTOPILOT_ARDUPILOTMEGA.name &&
            // Copter, Hexa, Octo, Tri — same FOLLOW mode (23). Plane / Rover
            // not supported here.
            st.vehicleType in setOf(
                MavType.MAV_TYPE_QUADROTOR.name,
                MavType.MAV_TYPE_HEXAROTOR.name,
                MavType.MAV_TYPE_OCTOROTOR.name,
                MavType.MAV_TYPE_TRICOPTER.name,
                MavType.MAV_TYPE_COAXIAL.name,
                MavType.MAV_TYPE_HELICOPTER.name,
            )
        if (!isPX4 && !isArduCopter) {
            return FollowMeResult.AutopilotNotSupported(st.autopilot)
        }

        // #249: refuse now, before the vehicle is switched to FOLLOW, if the
        // first target has nothing to measure the height from.
        val first = targetProvider() ?: return FollowMeResult.NoGpsFix
        if (!hasAltitudeReference(first)) return FollowMeResult.NoAltitudeReference

        // 1. Switch the drone to its FOLLOW mode.
        if (isPX4) {
            // PX4 AUTO.FOLLOW_TARGET = main 4, sub 8.
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_SET_MODE, p1 = 1f, p2 = 4f, p3 = 8f)
        } else {
            // ArduPilot Copter FOLLOW = custom_mode 23. ArduPilot ignores
            // main/sub split — just shoves the value into p2 (the encoder
            // builds custom_mode = p2 + p3<<24).
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_SET_MODE, p1 = 1f, p2 = 23f, p3 = 0f)
        }

        // 2. Spin the 1 Hz streamer. Cancel any prior so we never have
        //    two streams racing.
        engageStream(target, isPX4, targetProvider)
        Log.i(TAG, "FOLLOW engaged: target=$target autopilot=${if (isPX4) "PX4" else "ArduCopter"} cruise=${_cruiseAlt.value.meters}m ${_cruiseAlt.value.frame}")
        return FollowMeResult.Started
    }

    /**
     * #249 - true when [first] has something to measure the cruise height
     * from: the operator's GPS altitude, or a terrain sample at the target.
     * The terrain lookup is a network call, so it is skipped when the
     * operator's altitude already settles the answer.
     */
    private suspend fun hasAltitudeReference(first: FollowTargetPoint): Boolean {
        val operatorAltitude = operatorAltitudeM()
        val terrainMsl = if (operatorAltitude == null) sampleTerrain(first.lat, first.lon) else null
        return FollowTargetRules.referenceMsl(terrainMsl, operatorAltitude) != null
    }

    /** Terrain elevation (MSL) at the point, or null if the lookup fails. */
    private suspend fun sampleTerrain(latDeg: Double, lonDeg: Double): Double? =
        try {
            terrain.sampleMeters(latDeg, lonDeg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** Starts the stream for a new engagement and records it as the current one. */
    private fun engageStream(
        target: FollowSubject,
        isPX4: Boolean,
        targetProvider: () -> FollowTargetPoint?,
    ) {
        synchronized(followLock) {
            followMeJob?.cancel()
            val generation = ++followGeneration
            followMeJob = scope?.launch {
                FollowStreamLoop(streamHost(generation, isPX4, target, targetProvider), followLimits).run()
            }
            // Health first: a HUD that reads these flows one at a time never
            // pairs the new subject with the last engagement's "holding".
            _followHealth.value = FollowHealth.Streaming
            _followingWhat.value = target
            _followMeActive.value = true
        }
    }

    /** The real side of [FollowStreamLoop], for the engagement numbered [generation]. */
    private fun streamHost(
        generation: Long,
        isPX4: Boolean,
        subject: FollowSubject,
        targetProvider: () -> FollowTargetPoint?,
    ) = object : FollowStreamLoop.Host {
        override fun nowMs() = elapsedRealtimeMs()

        override fun readTarget() = targetProvider()

        override suspend fun terrainMslAt(latDeg: Double, lonDeg: Double) =
            sampleTerrain(latDeg, lonDeg)

        override fun operatorAltitudeM() = this@UASManager.operatorAltitudeM()

        override fun cruiseMeters() = _cruiseAlt.value.meters

        override suspend fun send(target: FollowDecision.Send) {
            if (isPX4) sendFollowTargetMsg(target) else sendArduCopterFollowPos(target)
        }

        override fun publish(health: FollowHealth) {
            synchronized(followLock) {
                if (generation == followGeneration) _followHealth.value = health
            }
        }

        override suspend fun stop(reason: FollowHoldReason, atMs: Long) {
            Log.w(TAG, "FOLLOW stopping on its own: $reason for ${followLimits.maxHoldMs} ms")
            disengageFollow(FollowHealth.Stopped(reason, atMs, subject), onlyIfGeneration = generation)
        }
    }

    /** ArduPilot Copter FOLLOW: stream GLOBAL_POSITION_INT *as the
     *  target* — the autopilot listens to sysid 255 (or whatever
     *  FOLL_SYSID points at) and treats those packets as the position
     *  to chase. Altitude rule matches the PX4 path. */
    private suspend fun sendArduCopterFollowPos(t: FollowDecision.Send) {
        val msg = GlobalPositionInt.builder()
            // ArduPilot doesn't care about exact value, just monotonicity.
            .timeBootMs(System.currentTimeMillis() and 0xFFFFFFFFL)
            .lat((t.latDeg * 1e7).toInt())
            .lon((t.lonDeg * 1e7).toInt())
            .alt((t.altMsl * 1000).toInt())
            .relativeAlt((t.cruiseMeters * 1000).toInt())
            .vx(0).vy(0).vz(0)
            .hdg(0)
            .build()
        runCatching { mavlink.send(msg) }
            .onFailure { Log.w(TAG, "ArduCopter follow GLOBAL_POSITION_INT send failed: ${it.message}") }
    }

    /** Disengage whatever follow/pursue is active. Stops the streamer
     *  and parks the drone in AUTO.LOITER. */
    suspend fun stopFollowMe() {
        disengageFollow(FollowHealth.Idle)
        Log.i(TAG, "FOLLOW disengaged")
    }

    /**
     * Ends the engagement and parks the vehicle in AUTO.LOITER. [health] is
     * what the HUD shows afterwards: [FollowHealth.Idle] when the operator
     * stopped it, [FollowHealth.Stopped] when the stream gave up. With
     * [onlyIfGeneration], does nothing if a newer engagement has replaced that
     * one.
     */
    private suspend fun disengageFollow(health: FollowHealth, onlyIfGeneration: Long? = null) {
        if (!resetFollow(health, onlyIfGeneration)) return
        if (state.value.isConnected()) {
            // The stream calls this from its own coroutine, which resetFollow
            // has just cancelled. The LOITER command must still go out.
            withContext(NonCancellable) {
                // PX4 AUTO.LOITER = main 4, sub 3.
                mavlink.sendCommand(
                    MavCmd.MAV_CMD_DO_SET_MODE,
                    p1 = 1f, p2 = 4f, p3 = 3f,
                )
            }
        }
    }

    /**
     * Drops every piece of follow state at once and retires the running
     * stream. Returns false, changing nothing, when [onlyIfGeneration] is given
     * and is no longer the current engagement.
     */
    private fun resetFollow(health: FollowHealth, onlyIfGeneration: Long? = null): Boolean =
        synchronized(followLock) {
            if (onlyIfGeneration != null && onlyIfGeneration != followGeneration) {
                return@synchronized false
            }
            followGeneration++
            followMeJob?.cancel()
            followMeJob = null
            _followMeActive.value = false
            _followingWhat.value = null
            _followHealth.value = health
            true
        }

    /** Send one FOLLOW_TARGET message for [t]. Altitude rule (decided in
     *  [FollowTargetRules]): terrain elevation at the target plus cruise (so the
     *  drone holds AGL above the target's actual ground level); the operator's
     *  own GPS altitude plus cruise when terrain isn't available; and when
     *  neither exists, nothing is sent at all (#249 - it used to be sea level
     *  plus cruise). Result is a consistent above-the-thing-you're-tracking
     *  flight height regardless of whether the target is the operator or a
     *  contact on a hill across town. */
    private suspend fun sendFollowTargetMsg(t: FollowDecision.Send) {
        val msg = FollowTarget.builder()
            .timestamp(java.math.BigInteger.valueOf(System.currentTimeMillis()))
            .estCapabilities(1) // bit 0 = position
            .lat((t.latDeg * 1e7).toInt())
            .lon((t.lonDeg * 1e7).toInt())
            .alt(t.altMsl.toFloat())
            .customState(java.math.BigInteger.ZERO)
            .build()
        runCatching { mavlink.send(msg) }
            .onFailure { Log.w(TAG, "FOLLOW_TARGET send failed: ${it.message}") }
    }

    /**
     * "Fly to here." Send MAV_CMD_DO_REPOSITION using the operator's
     * [cruiseAlt], with a pre-flight terrain safety check against TAK
     * Terrain DEM at the target coordinate.
     *
     * Returns a [FlyHereResult] the caller renders as toast/banner:
     *  - [FlyHereResult.Sent] — command went out
     *  - [FlyHereResult.WouldHitTerrain] — blocked, target below local
     *    terrain + [terrainBufferMeters] safety buffer
     *  - [FlyHereResult.NoGpsFix] — drone has no MSL ref yet
     *  - [FlyHereResult.NotConnected] — link down
     *
     * If the terrain fetch fails (offline, CDN down), we send anyway —
     * absence of data is not evidence the path is unsafe, and the
     * operator already has eyes-on (it's a manual long-press). We
     * surface this in [FlyHereResult.Sent.terrainMsl == null].
     *
     * Param mapping per RAS-A IOP §Command Protocol:
     *  - p1: ground speed (m/s, -1 = use default)
     *  - p2: bitmask (0 = position only)
     *  - p4: yaw (NaN = keep current)
     *  - p5: latitude (deg) / p6: longitude (deg) / p7: altitude (MSL)
     */
    suspend fun flyTo(
        latDeg: Double,
        lonDeg: Double,
        groundSpeed: Float = -1f,
        terrainBufferMeters: Double = 10.0,
    ): FlyHereResult {
        val st = state.value
        if (!st.isConnected()) return FlyHereResult.NotConnected
        val homeMsl = st.altMslMeters ?: return FlyHereResult.NoGpsFix

        // Geofence check (relative to drone's HOME, not current pos —
        // operator means "stay within radius of where I took off from").
        val maxRange = _geofenceMeters.value
        val homeLat = st.homeLatDeg ?: st.latDeg
        val homeLon = st.homeLonDeg ?: st.lonDeg
        if (maxRange > 0 && homeLat != null && homeLon != null) {
            val dist = soy.engindearing.omnitak.mobile.data.GeoMath
                .haversineMeters(homeLat, homeLon, latDeg, lonDeg)
            if (dist > maxRange) {
                Log.w(TAG, "flyTo BLOCKED: distance ${dist.toInt()}m > geofence ${maxRange}m")
                return FlyHereResult.OutsideGeofence(dist, maxRange)
            }
        }

        // Operator's chosen altitude → an MSL value the autopilot accepts.
        val cruise = _cruiseAlt.value
        val targetMsl = cruise.toMsl(homeMsl)

        // Terrain safety check.
        val terrainMsl = runCatching { terrain.sampleMeters(latDeg, lonDeg) }.getOrNull()
        val clearance = terrainMsl?.let { targetMsl - it }
        if (terrainMsl != null && clearance != null && clearance < terrainBufferMeters) {
            Log.w(TAG, "flyTo BLOCKED: target=${targetMsl}m terrain=${terrainMsl}m clearance=${clearance}m")
            return FlyHereResult.WouldHitTerrain(targetMsl, terrainMsl, clearance)
        }

        mavlink.sendCommand(
            MavCmd.MAV_CMD_DO_REPOSITION,
            p1 = groundSpeed,
            p2 = 0f,
            p4 = Float.NaN,
            p5 = latDeg.toFloat(),
            p6 = lonDeg.toFloat(),
            p7 = targetMsl.toFloat(),
        )
        return FlyHereResult.Sent(targetMsl, terrainMsl, clearance)
    }

    // ------------------------------------------------------- mission upload

    /**
     * Push the current [MissionStore] waypoints to the drone using the
     * MAVLink mission upload handshake, then optionally start execution.
     *
     * The [MissionStore.state] drives the UI (banner phase, current leg
     * highlight), so we update the store at each protocol stage rather
     * than returning a status. What is returned is only whether it was
     * refused for want of an altitude (#280): [CruiseCommandResult.NoGpsFix],
     * with nothing sent and the draft left as it was, a draft that can be
     * uploaded once the vehicle has reported one.
     */
    suspend fun uploadAndStartMission(autoStart: Boolean = true): CruiseCommandResult {
        val draft = missionStore.state.value
        if (draft.waypoints.isEmpty()) return CruiseCommandResult.Sent
        // #280: before the phase changes, so a refusal leaves a draft the Upload button still takes.
        // Default mission altitude: operator's cruise altitude (the
        // chip + sheet up top). Per-waypoint altitude override is a
        // fast-follow (#54 in the backlog).
        val targetMsl = cruiseMslOrNull() ?: return CruiseCommandResult.NoGpsFix
        missionStore.setPhase(MissionPhase.UPLOADING)
        val waypoints = draft.waypoints.map {
            if (it.altMslMeters == 0.0) it.copy(altMslMeters = targetMsl) else it
        }
        val accepted = mavlink.uploadMission(waypoints)
        if (!accepted) {
            missionStore.setPhase(MissionPhase.FAILED, "drone rejected mission upload")
            return CruiseCommandResult.Sent
        }
        missionStore.setPhase(MissionPhase.UPLOADED)
        if (autoStart) {
            // Apply mission-wide cruise speed if any waypoint overrode
            // it — first override wins. Mid-mission speed changes need
            // interleaved DO_CHANGE_SPEED items (fast-follow).
            val speedOverride = waypoints.firstNotNullOfOrNull { it.speedMps }
            if (speedOverride != null) {
                mavlink.sendCommand(
                    MavCmd.MAV_CMD_DO_CHANGE_SPEED,
                    p1 = 1f /* ground speed */,
                    p2 = speedOverride,
                    p3 = -1f /* throttle = no change */,
                    p4 = 0f,
                )
            }
            mavlink.sendCommand(MavCmd.MAV_CMD_MISSION_START)
            missionStore.setPhase(MissionPhase.STARTED)
        }
        return CruiseCommandResult.Sent
    }

    /** Cancel a draft / uploaded mission. Doesn't tell the drone — RTL
     *  is the operator's separate decision and that wire takes a
     *  different MAVLink path. */
    fun cancelMission() {
        missionStore.clear()
    }

    /**
     * Run a pre-upload AGL clearance rehearsal against TAK Terrain.
     * For each waypoint and sampled points along each leg, fetches
     * bare-earth elevation and computes clearance. Returns a structured
     * result the UI surfaces as a sheet.
     *
     * Fills in cruise altitude for any zero-altitude waypoints so the
     * rehearsal matches what would actually be uploaded.
     *
     * Null when that cannot be worked out because the vehicle has not
     * reported its altitude (#280, see [cruiseMslOrNull]): a rehearsal
     * counted from sea level would judge the clearance of a flight that
     * will not be flown. No terrain is fetched then.
     */
    suspend fun rehearseCurrentMission(): MissionRehearsal.Result? {
        val draft = missionStore.state.value.waypoints
        val cruiseMsl = cruiseMslOrNull() ?: return null
        val resolved = draft.map {
            if (it.altMslMeters == 0.0) it.copy(altMslMeters = cruiseMsl) else it
        }
        return MissionRehearsal.run(resolved, terrain)
    }

    private suspend fun missionExecWatcher() {
        mavlink.missionEvents.collect { ev ->
            if (ev is MavlinkConnection.MissionEvent.ItemReached) {
                missionStore.setCurrentSeq(ev.seq)
            }
        }
    }

    /** Background loop: sample TAK Terrain at the drone's current lat/lon
     *  every 5 s. Drives the HUD's "above terrain" readout. Cheap because
     *  the sampler caches tiles after the first hit and the drone usually
     *  stays in the same z=12 tile for an entire flight (~5 km × 5 km). */
    /** Synthesize battery alerts from the SYS_STATUS percent stream:
     *  ≤25 % → WARNING "Recommend RTL", ≤15 % → CRITICAL "RTL NOW".
     *  Fires once per threshold cross to avoid spamming the banner. */
    private suspend fun batteryWatcherLoop() {
        var lastBucket = 100
        while (scope?.isActive == true) {
            val pct = state.value.batteryPct
            if (pct != null) {
                val bucket = when {
                    pct <= 15 -> 15
                    pct <= 25 -> 25
                    else -> 100
                }
                if (bucket < lastBucket) {
                    // Inject a synthetic alert via DroneState.latestAlert
                    // so the existing UasAlertBanner picks it up — keeps
                    // the rendering path uniform.
                    val now = System.currentTimeMillis()
                    val alert = when (bucket) {
                        15 -> Triple(2 /* CRITICAL */, "RTL NOW — battery $pct%", now)
                        25 -> Triple(4 /* WARNING */, "Recommend RTL — battery $pct%", now)
                        else -> null
                    }
                    if (alert != null) {
                        mavlink.injectStateUpdate { st -> st.copy(latestAlert = alert) }
                        Log.w(TAG, "Battery alert: ${alert.second}")
                    }
                }
                lastBucket = bucket
            }
            delay(5_000)
        }
    }

    /**
     * Read the autopilot's failsafe configuration. Sends one
     * PARAM_REQUEST_READ per known param, then collects PARAM_VALUE
     * responses indefinitely (some firmware echoes them lazily). The
     * UI surfaces values from [failsafeParams].
     *
     * Param IDs vary across autopilots — we request the union; the
     * autopilot ignores ones it doesn't know.
     */
    suspend fun requestFailsafes() {
        val targetSys = state.value.systemId ?: 1
        val targetComp = state.value.componentId ?: 1
        // 5 chars per loss is meaningful — PX4 uses COM_*, ArduPilot
        // uses FS_*/BATT_*. Request both worlds; the autopilot drops
        // unknowns silently.
        val ids = listOf(
            // PX4
            "COM_RC_LOSS_T", "NAV_RCL_ACT", "COM_DL_LOSS_T", "NAV_DLL_ACT",
            "COM_LOW_BAT_ACT", "BAT_LOW_THR", "BAT_CRIT_THR", "BAT_EMERGEN_THR",
            "RTL_RETURN_ALT", "MIS_TAKEOFF_ALT",
            // ArduPilot Copter
            "FS_THR_ENABLE", "FS_GCS_ENABLE", "BATT_FS_LOW_ACT", "BATT_FS_CRT_ACT",
            "BATT_LOW_VOLT", "BATT_CRT_VOLT", "RTL_ALT",
        )
        for (id in ids) {
            val msg = ParamRequestRead.builder()
                .targetSystem(targetSys)
                .targetComponent(targetComp)
                .paramId(id)
                .paramIndex(-1)
                .build()
            runCatching { mavlink.send(msg) }
                .onFailure { Log.w(TAG, "PARAM_REQUEST_READ $id failed: ${it.message}") }
            delay(50) // throttle so we don't queue-overflow the link
        }
    }

    private suspend fun failsafeWatcherLoop() {
        // Wait a beat for the heartbeat to populate so target_system is
        // right, then request once. Continuously collect PARAM_VALUE
        // responses — autopilot may emit them lazily after EKF init.
        delay(2_000)
        runCatching { requestFailsafes() }
        mavlink.paramValues.collect { (id, value) ->
            _failsafeParams.update { it + (id to value) }
        }
    }

    private suspend fun terrainSamplerLoop() {
        while (scope?.isActive == true) {
            val st = state.value
            if (st.hasFix()) {
                val t = runCatching { terrain.sampleMeters(st.latDeg!!, st.lonDeg!!) }.getOrNull()
                _terrainBelowDroneMsl.value = t
            }
            delay(5_000)
        }
    }

    // ------------------------------------------------------- safety + control

    /** Land at the drone's current position (NOT home — for that, use RTL).
     *  Standard "set me down here" operator action when the drone is over
     *  a safe spot. */
    suspend fun landHere() {
        if (_followMeActive.value) stopFollowMe()
        mavlink.sendCommand(MavCmd.MAV_CMD_NAV_LAND)
    }

    /** Pause an executing mission — switch the drone to AUTO.LOITER so it
     *  hovers in place. Operator resumes via [resumeMission]. PX4-specific
     *  sub-mode encoding (ArduPilot uses BRAKE / GUIDED hold). */
    suspend fun pauseMission() {
        if (state.value.autopilot == MavAutopilot.MAV_AUTOPILOT_PX4.name) {
            // PX4 AUTO.LOITER = main 4, sub 3.
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_SET_MODE, p1 = 1f, p2 = 4f, p3 = 3f)
        } else {
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_PAUSE_CONTINUE, p1 = 0f /* pause */)
        }
    }

    /** Resume a paused mission. */
    suspend fun resumeMission() {
        if (state.value.autopilot == MavAutopilot.MAV_AUTOPILOT_PX4.name) {
            // PX4 AUTO.MISSION = main 4, sub 4.
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_SET_MODE, p1 = 1f, p2 = 4f, p3 = 4f)
        } else {
            mavlink.sendCommand(MavCmd.MAV_CMD_DO_PAUSE_CONTINUE, p1 = 1f /* continue */)
        }
    }

    /**
     * EMERGENCY: cut motors immediately. The drone WILL fall out of the
     * sky. Only call after a confirm dialog — this is the "I'd rather
     * the drone crash than hurt someone on the ground" lever (e.g., a
     * fly-away into a crowd). MAV_CMD_DO_FLIGHTTERMINATION param1=1.
     */
    /**
     * Orbit a point: drone circles [latDeg]/[lonDeg] at [radiusMeters]
     * at the cruise altitude. PX4 supports MAV_CMD_DO_ORBIT directly;
     * ArduPilot Copter handles it via NAV_LOITER_TURNS in a mission
     * upload, which is heavier — for day-one we just fire DO_ORBIT and
     * report what the autopilot ACKs.
     *
     * Param mapping per MAVLink common:
     *  - p1: radius (m) — positive = CW from above, negative = CCW
     *  - p2: velocity (m/s, NaN = default)
     *  - p3: yaw behaviour (0 = uncontrolled, 1 = face center, NaN = default)
     *  - p5/p6: lat/lon (deg as float)
     *  - p7: altitude (m MSL)
     */
    /**
     * Generate a parallel-line lawnmower survey covering a [boxMeters] ×
     * [boxMeters] square centered on ([centerLat], [centerLon]), with
     * [lineSpacingMeters] between sweep lines. Standard SAR / mapping
     * pattern — drone flies E→W, N step, W→E, N step, …
     *
     * Defaults (200 m × 200 m at 30 m spacing → 7 lines, ~14 waypoints):
     * sane for a single battery on a Phantom-class quad. Operator can
     * grow the box by editing waypoints individually (the per-waypoint
     * edit sheet) or by deleting/re-running.
     */
    suspend fun uploadSurveyMission(
        centerLat: Double,
        centerLon: Double,
        boxMeters: Double = 200.0,
        lineSpacingMeters: Double = 30.0,
    ): CruiseCommandResult {
        // #280: refused before the operator's draft is replaced by the survey.
        val cruiseMsl = cruiseMslOrNull() ?: return CruiseCommandResult.NoGpsFix
        val metersPerDegLat = 111_320.0
        val metersPerDegLon = 111_320.0 * kotlin.math.cos(Math.toRadians(centerLat))
        val half = boxMeters / 2.0
        val numLines = (boxMeters / lineSpacingMeters).toInt().coerceAtLeast(2) + 1
        val wps = mutableListOf<soy.engindearing.omnitak.mobile.data.uas.Waypoint>()
        // Walk south→north; each line is east-or-west depending on parity.
        for (i in 0 until numLines) {
            val north = -half + i * lineSpacingMeters
            val lat = centerLat + north / metersPerDegLat
            val (westLon, eastLon) = Pair(
                centerLon + (-half / metersPerDegLon),
                centerLon + (half / metersPerDegLon),
            )
            val leftFirst = i % 2 == 0
            val (a, b) = if (leftFirst) westLon to eastLon else eastLon to westLon
            wps += soy.engindearing.omnitak.mobile.data.uas.Waypoint(lat, a, cruiseMsl)
            wps += soy.engindearing.omnitak.mobile.data.uas.Waypoint(lat, b, cruiseMsl)
        }
        missionStore.clear()
        wps.forEach { missionStore.addWaypoint(it.latDeg, it.lonDeg, it.altMslMeters) }
        val result = uploadAndStartMission(autoStart = true)
        Log.i(TAG, "Survey mission: ${wps.size} pts, ${numLines} lines, box=${boxMeters}m spacing=${lineSpacingMeters}m")
        return result
    }

    /**
     * Build a circle of [points] waypoints around ([centerLat], [centerLon])
     * at [radiusMeters] and load them into [missionStore], then upload +
     * start. Persistent vs [orbitPoint] (DO_ORBIT) which evaporates on
     * the next mode change. Closes the loop by appending the first
     * waypoint as the last so the drone keeps circling.
     */
    suspend fun uploadCircleMission(
        centerLat: Double,
        centerLon: Double,
        radiusMeters: Float = 50f,
        points: Int = 12,
    ): CruiseCommandResult {
        // #280: refused before the operator's draft is replaced by the circle.
        val cruiseMsl = cruiseMslOrNull() ?: return CruiseCommandResult.NoGpsFix
        val safePoints = points.coerceIn(3, 36)
        val metersPerDegLat = 111_320.0
        val metersPerDegLon = 111_320.0 * kotlin.math.cos(Math.toRadians(centerLat))
        val wps = (0 until safePoints).map { i ->
            val theta = 2.0 * Math.PI * i / safePoints
            val north = radiusMeters * kotlin.math.cos(theta)
            val east = radiusMeters * kotlin.math.sin(theta)
            soy.engindearing.omnitak.mobile.data.uas.Waypoint(
                latDeg = centerLat + north / metersPerDegLat,
                lonDeg = centerLon + east / metersPerDegLon,
                altMslMeters = cruiseMsl,
            )
        } + listOfNotNull(
            // Close the loop — last waypoint = first, so the drone arrives
            // back at WP1 and the autopilot's repeat behaviour kicks in
            // (PX4 loops AUTO.MISSION when current_seq overruns count).
            null
        )
        // Replace any draft mission.
        missionStore.clear()
        wps.forEach { missionStore.addWaypoint(it.latDeg, it.lonDeg, it.altMslMeters) }
        val result = uploadAndStartMission(autoStart = true)
        Log.i(TAG, "Circle mission: $safePoints pts radius=${radiusMeters}m alt=${cruiseMsl.toInt()}m MSL")
        return result
    }

    suspend fun orbitPoint(latDeg: Double, lonDeg: Double, radiusMeters: Float = 50f): CruiseCommandResult {
        // #280: nothing is sent while the cruise altitude cannot be worked out.
        val altMsl = cruiseMslOrNull() ?: return CruiseCommandResult.NoGpsFix
        mavlink.sendCommand(
            MavCmd.MAV_CMD_DO_ORBIT,
            p1 = radiusMeters,
            p2 = Float.NaN,
            p3 = 1f /* face center */,
            p5 = latDeg.toFloat(),
            p6 = lonDeg.toFloat(),
            p7 = altMsl.toFloat(),
        )
        return CruiseCommandResult.Sent
    }

    // ---------------------------------------------------- camera + gimbal

    /** Capture one still image. [cameraId] 0 = "all cameras" per the
     *  MAVLink common spec. */
    suspend fun takePhoto(cameraId: Int = 0) {
        mavlink.sendCommand(
            MavCmd.MAV_CMD_IMAGE_START_CAPTURE,
            p1 = cameraId.toFloat(),
            p2 = 0f /* interval — 0 = single shot */,
            p3 = 1f /* total images */,
        )
    }

    /** Start video recording on [cameraId] (0 = all). [statusFreqHz] is
     *  the rate at which the drone emits CAMERA_IMAGE_CAPTURED-style
     *  status; 0 = autopilot default. */
    suspend fun startVideoRecording(cameraId: Int = 0, statusFreqHz: Float = 0f) {
        mavlink.sendCommand(
            MavCmd.MAV_CMD_VIDEO_START_CAPTURE,
            p1 = cameraId.toFloat(),
            p2 = statusFreqHz,
        )
    }

    suspend fun stopVideoRecording(cameraId: Int = 0) {
        mavlink.sendCommand(
            MavCmd.MAV_CMD_VIDEO_STOP_CAPTURE,
            p1 = cameraId.toFloat(),
        )
    }

    /** Point the gimbal to [pitchDeg] (0 = forward, -90 = nadir / straight
     *  down). DO_MOUNT_CONTROL with stabilized targeting mode (4). */
    suspend fun setGimbalPitch(pitchDeg: Float) {
        mavlink.sendCommand(
            MavCmd.MAV_CMD_DO_MOUNT_CONTROL,
            p1 = pitchDeg,
            p2 = 0f /* roll */,
            p3 = 0f /* yaw */,
            p7 = 4f /* MAV_MOUNT_MODE_MAVLINK_TARGETING */,
        )
    }

    suspend fun emergencyStop() {
        // Stop any background streamers first so they don't keep trying
        // to push commands at a now-falling vehicle.
        resetFollow(FollowHealth.Idle)
        mavlink.sendCommand(MavCmd.MAV_CMD_DO_FLIGHTTERMINATION, p1 = 1f)
        Log.w(TAG, "EMERGENCY STOP — flight termination sent")
    }

    // ---------------------------------------------------------- internals

    private suspend fun cotPumpLoop() {
        // Pump on a fixed cadence rather than per-message so we don't
        // flood the server with 4 Hz CoT (most TAK clients PLI at 1–2 Hz).
        // We use the latest known state on each tick; if no fix yet, skip.
        var lastSent: Long = 0
        while (scope?.isActive == true) {
            val st = state.value
            val now = System.currentTimeMillis()
            if (st.hasFix() && now - lastSent >= 1_000) {
                runCatching { sendCoT(pliEvent(st)) }
                    .onFailure { Log.w(TAG, "CoT pump send failed: ${it.message}") }
                lastSent = now
            }
            delay(250)
        }
    }

    /**
     * The PLI event for the vehicle at [st], which has a position. Its height is the vehicle's MSL
     * altitude, or CoT's "unknown" marker ([CotXml.UNKNOWN_METERS]) until it has reported one: it
     * was 0, which a TAK client draws as sea level (#280). A reported 0 is still sea level.
     */
    internal fun pliEvent(st: DroneState): String =
        CotBuilders.buildUasPliEvent(
            uid = droneUid,
            callsign = droneCallsign,
            latDeg = st.latDeg!!,
            lonDeg = st.lonDeg!!,
            haeMeters = st.altMslMeters ?: CotXml.UNKNOWN_METERS,
            headingDeg = st.headingDeg,
            groundSpeedMps = st.groundSpeedMps,
            operatorUid = operatorUid,
            vehicleClass = st.vehicleClass,
        )

    companion object {
        private const val TAG = "UASManager"
    }
}
