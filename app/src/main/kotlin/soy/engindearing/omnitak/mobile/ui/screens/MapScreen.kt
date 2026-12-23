package soy.engindearing.omnitak.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.AddLocation
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Fence
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent
import soy.engindearing.omnitak.mobile.ui.theme.TacticalBackground
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.data.CoTAffiliation
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.DistanceUnit
import soy.engindearing.omnitak.mobile.data.Drawing
import soy.engindearing.omnitak.mobile.data.DrawingKind
import soy.engindearing.omnitak.mobile.data.GeoMath
import soy.engindearing.omnitak.mobile.data.LabelSize
import soy.engindearing.omnitak.mobile.data.ShapeXml
import soy.engindearing.omnitak.mobile.data.geofence.GeoBounds
import soy.engindearing.omnitak.mobile.data.geofence.GeofenceDrawings
import soy.engindearing.omnitak.mobile.data.geofence.GeofenceFraming
import soy.engindearing.omnitak.mobile.data.geofence.LatLon
import soy.engindearing.omnitak.mobile.domain.NotificationPermission
import soy.engindearing.omnitak.mobile.domain.GeofenceNotifier
import soy.engindearing.omnitak.mobile.domain.ConnectionState
import soy.engindearing.omnitak.mobile.domain.CotBuilders
import soy.engindearing.omnitak.mobile.domain.ServerHealthProjection
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.components.ATAKStatusBar
import soy.engindearing.omnitak.mobile.ui.components.CompassOverlay
import soy.engindearing.omnitak.mobile.ui.components.ContactsPanel
import soy.engindearing.omnitak.mobile.ui.components.GeofenceBannerHost
import soy.engindearing.omnitak.mobile.ui.components.GeofenceLabelOverlay
import soy.engindearing.omnitak.mobile.ui.components.GeofenceLabels
import soy.engindearing.omnitak.mobile.ui.components.GeofenceSheet
import soy.engindearing.omnitak.mobile.ui.components.GeofenceSheetEvents
import soy.engindearing.omnitak.mobile.ui.components.LayersDialog
import soy.engindearing.omnitak.mobile.ui.components.MapOrnamentLayout
import soy.engindearing.omnitak.mobile.ui.components.MapScaleBar
import soy.engindearing.omnitak.mobile.ui.components.MapScaleSource
import soy.engindearing.omnitak.mobile.ui.components.RetainedMapView
import soy.engindearing.omnitak.mobile.ui.components.MarkerEditSheet
import soy.engindearing.omnitak.mobile.ui.components.OnRequest
import soy.engindearing.omnitak.mobile.ui.components.RadialAction
import soy.engindearing.omnitak.mobile.ui.components.RadialMenu
import soy.engindearing.omnitak.mobile.ui.components.SelfPositionCard
import soy.engindearing.omnitak.mobile.ui.components.positionCardMaxWidthDp
import soy.engindearing.omnitak.mobile.ui.components.TacticalMap
import soy.engindearing.omnitak.mobile.ui.components.belowGeofenceBanner
import soy.engindearing.omnitak.mobile.ui.components.liftAboveToolbar
import soy.engindearing.omnitak.mobile.ui.components.mapSafeAreaPadding
import soy.engindearing.omnitak.mobile.ui.components.rememberToolbarClearance
import soy.engindearing.omnitak.mobile.ui.components.styleJsonForProvider
import soy.engindearing.omnitak.mobile.ui.components.ToolEntry
import soy.engindearing.omnitak.mobile.ui.components.ToolsDrawer
import soy.engindearing.omnitak.mobile.ui.components.rememberLocationPermission
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Cold-start fallback when there is no persisted camera and no GPS fix yet.
// World-level zoom centered on 0°N 0°E — neutral for every operator globally.
private val FALLBACK_GLOBAL_VIEW = LatLng(0.0, 0.0)
private const val FALLBACK_GLOBAL_ZOOM = 2.0

// Issue #76 — screen-space tolerance for tapping a drawing's outline/rim.
// ~24px ≈ finger-tip slack on a mid-density device; lines/rims are thin so
// this keeps a 3px stroke comfortably grabbable.
private const val DRAWING_TAP_TOLERANCE_PX = 24f

// Issue #76 — if a contact is within this screen radius of the tap, the
// drawing hit-test defers so the marker's edit sheet wins. Matches
// TacticalMap.TAP_HIT_RADIUS_PX (the contact hit radius).
private const val CONTACT_TAP_DEFER_PX = 72.0

@Composable
fun MapScreen(
    onOpenTab: (String) -> Unit = {},
    /**
     * How many dp the floating toolbar reaches above the safe area's bottom edge right now (its tip
     * and a larger font included), 0 while it is hidden. Read outside composition: the controls
     * along the bottom move above it, in about 150 ms, without recomposing this screen.
     */
    toolbarOccupiedDp: () -> Int = { 0 },
) {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    // #182 — landscape is the plate-carrier orientation (Pixel 9/10 Pro) and
    // has little vertical room. The map chrome (tools drawer, zoom/center
    // control stack) lays out compactly there so it doesn't eat the short map.
    val isLandscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // The room the floating toolbar takes at the bottom of the map, animated. The controls along
    // the bottom are lifted above it (liftAboveToolbar) while it shows and come back down when
    // it hides. Only ever read while laying out, so a toolbar that comes and goes does not
    // recompose this screen.
    val toolbarClearance = rememberToolbarClearance(toolbarOccupiedDp)
    val active by app.serverManager.activeServer.collectAsState()
    val connState by app.serverManager.connectionState.collectAsState()
    val allServers by app.serverManager.servers.collectAsState()
    val connectedIds by app.serverManager.connectedServerIds.collectAsState()
    // #209: the same per-server states the Servers screen reads, folded
    // through the one health projection so the bar and the rows can't disagree.
    val serverStates by app.serverManager.serverStates.collectAsState()
    val serverHealth = remember(allServers, serverStates) {
        ServerHealthProjection.summarize(allServers, serverStates)
    }
    val msgReceived by app.serverManager.messagesReceived.collectAsState()
    val msgSent by app.serverManager.messagesSent.collectAsState()
    val contacts by app.contactStore.contacts.collectAsState()
    // #215: which contacts have gone quiet. Decided once in ContactAging; the map below and the
    // Teams list further down both read this, so they cannot disagree.
    val agingState by app.contactAging.state.collectAsState()
    // Start from the preferences the app already has, not from the defaults.
    // This screen is composed again on every return to the map tab, onto a map
    // view that is already running: one pass with the default basemap, marker
    // style and "marker visible" reloaded the style to the default and back,
    // and let the map's long-lived listeners act on settings the operator
    // never chose.
    val userPrefs by app.userPrefsStore.prefs.collectAsState(initial = app.latestPrefs)
    // Layers toggle: mesh-origin contacts are persisted because the
    // operator's last choice should survive a process restart. Default
    // visible — matches iOS.
    val meshNodesVisible = userPrefs.meshNodesLayerVisible
    // Field feedback (PatoG, 2026-08) — split "paired radios" (Meshtastic
    // role TAK: the phone next to them already broadcasts the operator's
    // PLI, so the node dot is a duplicate) from standalone trackers
    // (vehicles / mission objects with no TAK client). Hidden by default.
    val meshPairedVisible = userPrefs.meshPairedNodesVisible
    val meshNodesById by app.activeMeshManager.nodes.collectAsState()
    val pairedMeshUids = remember(meshNodesById) {
        meshNodesById.values
            .filter { it.isTakPaired }
            .map { soy.engindearing.omnitak.mobile.data.MeshtasticCoTConverter.takUid(it.id) }
            .toSet()
    }
    // GAP-110 — persisted UI toggles. These survive relaunch instead of
    // resetting to defaults each time the user opens the app. Aliases so
    // existing read sites stay terse.
    val gridEnabled = userPrefs.gridEnabled
    val drawingsVisible = userPrefs.drawingsVisible
    val aircraftVisible = userPrefs.aircraftVisible
    val contactsVisible = userPrefs.contactsVisible
    val callsignCardVisible = userPrefs.callsignCardVisible
    // #210 - my own marker on the map (UI only; reporting is separate).
    val selfMarkerVisible = userPrefs.selfMarkerVisible
    val followMeActive = userPrefs.followMeActive
    val map3dEnabled = userPrefs.map3dEnabled
    val prefScope = rememberCoroutineScope()
    fun mutatePref(block: (soy.engindearing.omnitak.mobile.data.UserPrefs) -> soy.engindearing.omnitak.mobile.data.UserPrefs) {
        prefScope.launch { app.userPrefsStore.update(block) }
    }

    val headerLabel = when (val s = connState) {
        is ConnectionState.Connected -> s.serverName
        is ConnectionState.Connecting -> "Connecting…"
        is ConnectionState.Failed -> "Failed"
        // #145 — never read "Offline" while a server is actually connected.
        // The dot/badge come from connectedIds and the text used to come only
        // from the active server's connState, so the two could disagree
        // (green badge + "Offline" text). Fall back to a connected server's
        // name before "Offline" so all three signals stay consistent.
        ConnectionState.Disconnected ->
            allServers.firstOrNull { connectedIds.contains(it.id) }?.name
                ?: active?.name
                ?: "Offline"
    }

    var nowLabel by remember { mutableStateOf(timeLabel()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowLabel = timeLabel()
            delay(15_000L)
        }
    }

    val locationGranted by rememberLocationPermission()
    // GAP-030b — start the FusedLocationProviderClient as soon as we have
    // permission. Idempotent, safe to re-invoke on every recomposition.
    val selfFix by app.locationProvider.fix.collectAsState()
    LaunchedEffect(locationGranted) {
        if (locationGranted) app.locationProvider.start()
    }
    var radialAnchor by remember { mutableStateOf<Offset?>(null) }
    var radialLatLng by remember { mutableStateOf<LatLng?>(null) }
    var markerSheetLatLng by remember { mutableStateOf<LatLng?>(null) }
    // #29 — FEMA / IC marker palette. Tap a FEMA action → camera-center is
    // captured here → palette sheet picks an icon → drop emits the CoT
    // event with the FEMA cotType + iconsetpath. Independent of the
    // generic markerSheetLatLng pipeline so the affiliation-based UI
    // doesn't have to know about FEMA-specific fields.
    var femaPaletteLatLng by remember { mutableStateOf<LatLng?>(null) }
    var editingMarker by remember { mutableStateOf<CoTEvent?>(null) }
    var selfMarkerEditOpen by remember { mutableStateOf(false) }
    // #82 — manual self-position override. Stored on LocationProvider (not
    // local state) so it's the single source of truth: the puck + the
    // SelfPositionCard render it AND SelfPositionBroadcaster broadcasts it in
    // PPLI, so teammates see the operator where they placed themselves instead
    // of at live GPS. Collecting the flow keeps the map in lockstep with what
    // goes on the wire; null = live GPS (the "resume GPS" state).
    val manualSelfFix by app.locationProvider.manualFix.collectAsState()
    val effectiveSelfFix: soy.engindearing.omnitak.mobile.data.SelfFix? = manualSelfFix ?: selfFix
    var recenterTick by remember { mutableStateOf(0) }
    var zoomInTick by remember { mutableStateOf(0) }
    var zoomOutTick by remember { mutableStateOf(0) }
    // Issue #95/#96 — snap-to-north trigger (compass tap when lock is off)
    // and live bearing for the compass overlay.
    var snapNorthTick by remember { mutableStateOf(0) }
    var currentBearing by remember { mutableStateOf(0.0) }
    var measurementActive by remember { mutableStateOf(false) }
    // UAS waypoint-add mode — when true, taps on the map drop mission
    // waypoints instead of any other action. Toggled from the mission
    // banner's Done button and entered via Tools → "Add UAS Waypoints".
    var missionMode by remember { mutableStateOf(false) }
    // Multi-drone: bind HUD/commands to the active drone. When operator
    // switches active via the Drones picker, this re-emits and all the
    // inner collectAsState subscriptions tear down + re-bind to the
    // new manager. Inactive drones stay running in the registry.
    val uas by app.uasRegistry.active.collectAsState()
    val mission by uas.mission.collectAsState()
    // Index of the waypoint currently being edited (tap a pin to open
    // the WaypointEditSheet). null = no sheet. Lives at function scope
    // because both onMapSingleTap (hit-test) and the sheet itself need
    // to see/mutate it.
    var editingWaypointIndex by remember { mutableStateOf<Int?>(null) }
    // Mission rehearsal sheet state — held here so both the Rehearse
    // button (MissionBanner) and the sheet itself can read/mutate.
    var rehearsalResult by remember {
        mutableStateOf<soy.engindearing.omnitak.mobile.domain.MissionRehearsal.Result?>(null)
    }
    var rehearsalRunning by remember { mutableStateOf(false) }
    var measurementPoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    // #152 — range-rings tool: tap sets the center, concentric rings draw
    // around it via the native drawing renderer (RangeBearing.ringPoints).
    var rangeRingsActive by remember { mutableStateOf(false) }
    var rangeRingCenter by remember { mutableStateOf<LatLng?>(null) }
    var drawingKind by remember { mutableStateOf<DrawingKind?>(null) }
    var drawingPoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    var drawingPickerOpen by remember { mutableStateOf(false) }
    // The three tools that read taps on the map are never on together: starting one ends the others, as
    // the others' own Cancel / Done buttons would (MapToolRules). Each end is the same code its banner runs.
    fun endDrawing() {
        drawingKind = null
        drawingPoints = emptyList()
    }
    fun endMeasure() {
        measurementActive = false
        measurementPoints = emptyList()
    }
    fun endRangeRings() {
        rangeRingsActive = false
        rangeRingCenter = null
    }
    fun startTool(tool: MapTool) {
        val on = buildSet {
            if (drawingKind != null) add(MapTool.DRAWING)
            if (measurementActive) add(MapTool.MEASURE)
            if (rangeRingsActive) add(MapTool.RANGE_RINGS)
        }
        val ending = MapToolRules.toEnd(tool, on)
        if (MapTool.DRAWING in ending) endDrawing()
        if (MapTool.MEASURE in ending) endMeasure()
        if (MapTool.RANGE_RINGS in ending) endRangeRings()
    }
    // Issue #76 — tap-to-select a placed drawing for edit/move/delete.
    // selectedDrawingId holds the tapped shape (drives the DrawingEditSheet);
    // movingDrawingId, when set, flips the map into drag-to-reposition mode.
    var selectedDrawingId by remember { mutableStateOf<String?>(null) }
    var movingDrawingId by remember { mutableStateOf<String?>(null) }
    var movingDragged by remember { mutableStateOf(false) }
    // GAP-110 — gridEnabled, drawingsVisible, aircraftVisible, contactsVisible,
    // callsignCardVisible, followMeActive are now read from userPrefs (above)
    // so they survive relaunch.
    var layersSheetOpen by remember { mutableStateOf(false) }
    // The tools dial. Open, it hides the position card, which it would be drawn over.
    var toolsOpen by remember { mutableStateOf(false) }
    // #120 — offline map download sheet.
    var offlineMapsOpen by remember { mutableStateOf(false) }
    // #154 — military report entry sheet (MEDEVAC / SALUTE / SPOTREP).
    var reportsSheetOpen by remember { mutableStateOf(false) }
    val offlineRegions by app.offlineRegionStore.regions.collectAsState()
    var teamsPanelOpen by remember { mutableStateOf(false) }
    var panTarget by remember { mutableStateOf<LatLng?>(null) }
    var panTargetTick by remember { mutableStateOf(0) }
    // A zone to show whole ("Show on map" for a geofence, #155). Each engine works the camera out from its own view.
    var frameBounds by remember { mutableStateOf<GeoBounds?>(null) }
    var frameBoundsTick by remember { mutableStateOf(0) }
    // How tall the geofence alert is while it shows (px, 0 while it does not). The pills and banners it would cover
    // read it to start under it. Read only while they are laid out (belowGeofenceBanner), so an alert coming and
    // going does not recompose this screen.
    val geofenceBannerHeightPx = remember { mutableIntStateOf(0) }
    // "Go to Coordinate" sheet (TWD97 / MGRS / Lat-Lon). Opened from the
    // Tools popup via CoordinateEntryEvents; reference coord = map centre
    // so 5+5 TWD97 grid input recovers the right 100 km cell. The request is
    // taken when the sheet opens, so coming back to this tab later does not
    // open it again (#286).
    var coordEntryOpen by remember { mutableStateOf(false) }
    OnRequest(soy.engindearing.omnitak.mobile.ui.components.CoordinateEntryEvents.open) {
        coordEntryOpen = true
    }
    var geofenceSheetOpen by remember { mutableStateOf(false) }
    // The middle of the map when the sheet opened: where a circle at the map center goes.
    var geofenceMapCenter by remember { mutableStateOf<LatLon?>(null) }
    // The geofence sheet opens from the tools dial here and from the Tools popup through a request;
    // the middle of the map is taken at that moment (the camera the map last reported, else where
    // the operator is), so a circle made at the map center goes where the map was centered.
    fun openGeofences() {
        val lat = app.mapCameraStore.lastTargetLat
        val lon = app.mapCameraStore.lastTargetLon
        geofenceMapCenter = when {
            lat != null && lon != null -> LatLon(lat, lon)
            else -> effectiveSelfFix?.let { LatLon(it.lat, it.lon) }
        }
        geofenceSheetOpen = true
    }
    OnRequest(GeofenceSheetEvents.open) { openGeofences() }
    // Android 13 and later ask before a notification can show. A geofence's alert is one, so the
    // question is asked when the first geofence is saved, and never at launch.
    val notificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    fun askForNotificationsIfNeeded() {
        if (NotificationPermission.takeTurnToAsk(app)) notificationPermission.launch(NotificationPermission.PERMISSION)
    }
    // ADS-B is now a plugin (:plugins:example-adsb). The plugin owns its
    // AdsbService, its map overlay (which paints via AircraftLayer on the live
    // MapLibre handle) and its on/off settings toggle. MapScreen no longer
    // plumbs aircraft into TacticalMap — it only renders the plugin's
    // registered overlays (below) and feeds the camera seam the plugin needs
    // (camera-center provider for box seeding + camera-follow recenter).
    val adsbPlugin = app.adsbPlugin
    val adsbActive by adsbPlugin.service.active.collectAsState()

    // Drone telemetry from UASManager — the connected UAS gets its own
    // DroneLayer (programmatic source/layer added at runtime), which
    // pops visually above ADS-B traffic and self so the drone isn't
    // lost in the generic aircraft circle.
    val droneState by uas.state.collectAsState()
    // Pass the drone separately to TacticalMap → DroneLayer renders it
    // as a distinct cyan ring + callsign label, above the aircraft circle.
    val droneForMap = if (droneState.hasFix()) droneState else null
    val drawings by app.drawingStore.drawings.collectAsState()
    // Data Sync: the missions this phone follows, for Add to mission / Remove from mission on the
    // marker and drawing sheets; the picker lists them for the item in hand.
    val missionSubs by app.missionSubscriptions.subscriptions.collectAsState()
    var missionAction by remember { mutableStateOf<MissionItemAction?>(null) }
    // The operator's geofences (#155). What they draw on the map is the same list for both engines:
    // transient drawings with reserved ids, never in the drawing store.
    val geofences by app.geofenceStore.geofences.collectAsState()
    val geofenceDrawings = remember(geofences) { GeofenceDrawings.from(geofences) }
    // KML vector overlays (imported KML/KMZ rendered as GeoJSON sources).
    val kmlOverlays by app.kmlOverlayStore.overlays.collectAsState()
    // MBTiles raster tile overlays (served by the in-app tile server).
    val mbtilesOverlays by app.mbtilesOverlayStore.overlays.collectAsState()
    // Single-image raster overlays (GroundOverlay etc.) via ImageSource.
    val rasterImagery by app.rasterOverlayStore.overlays.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Issue #16 — Lasso freehand multi-select.
    // The MapLibreMap reference is captured via TacticalMap.onMapReady
    // so the lasso overlay can project screen pixels to LatLng on
    // drag end. lassoMode is flipped on by the Tools popup → service
    // event; it flips back automatically when LassoOverlay reports
    // the gesture completed (commits selection on the service).
    var lassoMode by remember { mutableStateOf(false) }
    var mapboxMap by remember { mutableStateOf<org.maplibre.android.maps.MapLibreMap?>(null) }
    val lassoService = remember { soy.engindearing.omnitak.mobile.domain.LassoSelectionService.shared }
    val lassoSelection by lassoService.current.collectAsState()
    var lassoActionsOpen by remember { mutableStateOf(false) }
    var contactPickerOpen by remember { mutableStateOf(false) }
    // Lasso → "Send as Data Package…": who to offer the package to.
    var packageSendOpen by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    // Every "user picked Lasso Select" is one request, taken here when
    // lassoMode flips on. One asked for from another tab is still waiting
    // when this screen is built after the switch to the map, and one already
    // taken is gone, so a rebuilt map neither loses it nor replays it.
    OnRequest(lassoService.activation) { lassoMode = true }

    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg, withDismissAction = true) }
    }

    // A teammate can delete the shape being moved; the move ends with it.
    LaunchedEffect(drawings, movingDrawingId) {
        if (movingDrawingId != null && drawings.none { it.id == movingDrawingId }) {
            movingDrawingId = null
            movingDragged = false
        }
    }

    // A drawing goes to the team as the CoT shape ATAK and WebTAK draw (ShapeXml): when it is drawn and
    // again whenever it changes, under its own uid. Best-effort, like a marker: with no server up it stays
    // on this map. A shape drawn only as an outline here (an ellipse, a route) is never sent.
    fun sendDrawing(drawing: Drawing) {
        val xml = ShapeXml.build(drawing) ?: return
        scope.launch { runCatching { app.serverManager.sendCoT(xml, serverId = drawing.serverId) } }
    }

    // ATAK's delete for a drawing made on this phone; a teammate's drawing only leaves this map.
    fun sendDrawingDeleted(drawing: Drawing) {
        if (drawing.receivedFrom != null) return
        val xml = CotBuilders.buildDeleteEvent(targetUid = drawing.id, targetType = ShapeXml.typeOf(drawing))
        scope.launch { runCatching { app.serverManager.sendCoT(xml) } }
    }

    // #280: upload, rehearsal, survey, circle and orbit count the cruise altitude from the vehicle's altitude above
    // sea level, which it has not reported until its first position arrives. They refuse until then (the manager
    // sends nothing), and this says so rather than announcing a command that did not go out.
    fun cruiseAltitudeReady(): Boolean {
        if (uas.cruiseMslOrNull() != null) return true
        toast(Loc.t("uas.noGpsFix"))
        return false
    }

    // The Cesium globe renders only contacts + self — measurement,
    // drawings and lasso projection live on the MapLibre engine.
    // Activating one of those tools while the globe is up auto-drops to 2D
    // (the KML zoom handlers' proven pattern, and the iOS precedent) instead
    // of letting the tool silently no-op — the documented VC77 "dead buttons
    // on the globe" bug class.
    //
    // ADS-B is NOT in this guard: as a plugin its map overlay self-limits to
    // MapLibre (the handle is null on the globe → it no-ops), exactly as the
    // pre-plugin code never painted aircraft on the globe. So enabling ADS-B
    // does not force a drop to 2D — identical to today's behavior.
    LaunchedEffect(measurementActive, drawingKind, lassoMode, rangeRingsActive) {
        if (!userPrefs.cesiumGlobeEnabled) return@LaunchedEffect
        if (measurementActive || drawingKind != null || lassoMode || rangeRingsActive) {
            app.userPrefsStore.update { it.copy(cesiumGlobeEnabled = false) }
            toast(Loc.t("map.toast.globeTo2d"))
        }
    }
    // When the globe takes over, TacticalMap leaves composition and its
    // MapView comes off screen (it is kept, see RetainedMapView) — drop the
    // handle so auto-follow, center-on-drone and lasso projection no-op
    // cleanly instead of driving a map nobody can see. TacticalMap.onMapReady
    // hands it back when the 2D engine returns.
    LaunchedEffect(userPrefs.cesiumGlobeEnabled) {
        if (userPrefs.cesiumGlobeEnabled) mapboxMap = null
    }
    // The scale bar shows the scale of the engine that is on screen. When the engine changes the old
    // value means nothing to the new one: it is dropped until the new engine reports its own (the 2D
    // map at once, the globe with its next camera event).
    LaunchedEffect(userPrefs.cesiumGlobeEnabled) {
        RetainedMapView.scale.useEngine(
            if (userPrefs.cesiumGlobeEnabled) MapScaleSource.Engine.GLOBE else MapScaleSource.Engine.MAPLIBRE,
        )
    }

    // Re-apply KML overlays to the live style whenever the set changes.
    // (Re-application after a style RELOAD is handled by TacticalMap.onStyleReady.)
    //
    // This and the three overlay effects below are keyed on mapboxMap as well.
    // The handle is null when this screen is first composed and arrives a
    // moment later, at once when the map view already exists (every return to
    // the map tab). Without the key they ran once against null and never
    // again, so whatever had changed while the map was off screen (an import,
    // a download that finished) was not drawn until the next change.
    LaunchedEffect(kmlOverlays, mapboxMap) {
        mapboxMap?.getStyle { style ->
            soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                .apply(style, kmlOverlays, app.kmlOverlayStore)
        }
    }
    // KML POINT placemarks render as native markers (addMarker) — the GeoJSON
    // SymbolLayer/CircleLayer path silently fails to paint on a subset of GL
    // drivers (see project_omnitak_android_marker_gpu_bug). Keyed on mapboxMap
    // too, so markers add as soon as the map is ready (not just on overlay change).
    LaunchedEffect(kmlOverlays, mapboxMap) {
        mapboxMap?.let { m ->
            soy.engindearing.omnitak.mobile.ui.components.KmlMarkerRenderer
                .apply(m, appContext, kmlOverlays, app.kmlOverlayStore)
        }
    }
    // KML lines/polygons render as native annotations (addPolyline/addPolygon),
    // same GL-paint workaround as points — the GeoJSON Line/Fill path is invisible
    // on Adreno/Mali/emulator (see KmlShapeRenderer, project_omnitak_android_marker_gpu_bug).
    LaunchedEffect(kmlOverlays, mapboxMap) {
        mapboxMap?.let { m ->
            soy.engindearing.omnitak.mobile.ui.components.KmlShapeRenderer
                .apply(m, kmlOverlays, app.kmlOverlayStore)
        }
    }
    // Re-apply MBTiles raster overlays when the set changes, and re-clamp
    // the camera's max zoom to whatever the active basemap + visible
    // MBTiles overlays actually serve (#206 — a ceiling above a provider's
    // real max makes MapLibre request tiles that don't exist, which reads
    // as "the map goes blank" when the operator zooms in). Also keyed on
    // the basemap provider/custom URL so a basemap swap re-widens (or
    // narrows) the clamp to account for whatever MBTiles overlays are
    // CURRENTLY visible — TacticalMap's own style-loaded clamp can't see
    // the overlay list, so this effect is the authoritative, full
    // recompute (basemap max AND overlay maxes together).
    LaunchedEffect(mbtilesOverlays, userPrefs.mapProvider, userPrefs.customTileUrl, mapboxMap) {
        val map = mapboxMap
        map?.getStyle { style ->
            soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                .applyMBTiles(style, mbtilesOverlays, app.mbtilesOverlayStore)
        }
        if (map != null) {
            val basemapMax = soy.engindearing.omnitak.mobile.ui.components
                .basemapMaxZoomFor(userPrefs.mapProvider).toDouble()
            val mbtilesMaxes = mbtilesOverlays.filter { it.visible }.map { it.maxZoom.toDouble() }
            map.setMaxZoomPreference(
                soy.engindearing.omnitak.mobile.ui.components.zoomClampFor(basemapMax, mbtilesMaxes),
            )
        }
    }
    // Re-apply single-image raster overlays when the set changes.
    LaunchedEffect(rasterImagery, mapboxMap) {
        mapboxMap?.getStyle { style ->
            soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                .applyRaster(style, rasterImagery, app.rasterOverlayStore)
        }
    }
    // #120 — re-apply downloaded offline regions (cached MBTiles) when the
    // set changes. OfflineTilePolicy decides whether cache wins (offline) or
    // simply layers in (online). Device-pending: the on-map render itself.
    LaunchedEffect(offlineRegions, mapboxMap) {
        mapboxMap?.getStyle { style ->
            val decision = soy.engindearing.omnitak.mobile.data.offline.OfflineTilePolicy.decide(
                offlineRegions, app.offlineRegionStore.networkAvailable(),
            )
            soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                .applyOfflineRegions(style, offlineRegions, app.offlineRegionStore, decision)
        }
    }
    // Frame raster/MBTiles bounds on request.
    val mbZoomBounds by soy.engindearing.omnitak.mobile.ui.components.KmlOverlayEvents.zoomBounds.collectAsState()
    LaunchedEffect(mbZoomBounds) {
        val b = mbZoomBounds ?: return@LaunchedEffect
        if (userPrefs.cesiumGlobeEnabled) {
            app.userPrefsStore.update { it.copy(cesiumGlobeEnabled = false) }
        }
        mapboxMap?.let { m ->
            val bounds = org.maplibre.android.geometry.LatLngBounds.from(b[0], b[2], b[1], b[3])
            runCatching {
                m.easeCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(bounds, 100), 800)
            }
        }
        soy.engindearing.omnitak.mobile.ui.components.KmlOverlayEvents.boundsConsumed()
    }
    // Frame an overlay's bounds when the Map Overlays sheet requests it.
    val kmlZoom by soy.engindearing.omnitak.mobile.ui.components.KmlOverlayEvents.zoomTo.collectAsState()
    LaunchedEffect(kmlZoom) {
        val o = kmlZoom ?: return@LaunchedEffect
        if (userPrefs.cesiumGlobeEnabled) {
            app.userPrefsStore.update { it.copy(cesiumGlobeEnabled = false) }
        }
        mapboxMap?.let { m ->
            val bounds = org.maplibre.android.geometry.LatLngBounds.from(o.maxLat, o.maxLon, o.minLat, o.minLon)
            runCatching {
                m.easeCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(bounds, 100), 800)
            }
        }
        soy.engindearing.omnitak.mobile.ui.components.KmlOverlayEvents.consumed()
    }

    // Shared engine inputs — Cesium and MapLibre consume the SAME filtered
    // contact list and gesture handlers, hoisted once so a fix lands on
    // both engines together. Per-engine copies are the documented OmniTAK
    // bug class "wired into one engine but missing from the other" (VC 77's
    // dead 3D zoom buttons came from exactly this split).
    val visibleContacts: List<soy.engindearing.omnitak.mobile.data.CoTEvent> =
        if (contactsVisible) {
            // Mesh-origin contacts share the `MESHTASTIC-` UID prefix
            // produced by `MeshtasticCoTConverter.takUid`. The master mesh
            // toggle hides them all; with it on, paired radios (role TAK —
            // duplicate of the operator's own PLI dot) stay hidden unless
            // the operator opts back in.
            contacts.values.filter { c ->
                when {
                    // #215: not heard from for the max age: off the map (still in the store).
                    agingState.isHidden(c.uid) -> false
                    !c.uid.startsWith("MESHTASTIC-") -> true
                    !meshNodesVisible -> false
                    c.uid in pairedMeshUids -> meshPairedVisible
                    else -> true
                }
            }
        } else {
            emptyList()
        }
    // Native contacts (#77) + drawings (#80) render through the Annotation API,
    // which only re-renders on camera-idle or a style reload — so a marker
    // created/edited/deleted (or a drawing changed) wouldn't show until you
    // panned or toggled 2D/3D. Drive a data-keyed refresh (mirrors the KML
    // renderers) so create/update/delete reflects immediately.
    // #178 — drive a slow tick so the on-map staleness overlay re-renders the
    // age labels/fade as points get older, even with no pan/zoom or CoT update.
    // Only ticks while the overlay is enabled, so the default path is unaffected.
    val stalenessOverlay = userPrefs.stalenessOverlayEnabled
    var stalenessTick by remember { mutableStateOf(0) }
    LaunchedEffect(stalenessOverlay) {
        // #274: the renderer holds the flag (like the label size below) and redraws at
        // once when it changes, so the TacticalMap calls that redraw the pins cannot
        // switch the age suffix off again after the map is shown.
        soy.engindearing.omnitak.mobile.ui.components.ContactMarkerRenderer.setStalenessOverlay(stalenessOverlay)
        while (stalenessOverlay) {
            kotlinx.coroutines.delay(30_000L)
            stalenessTick++
        }
    }
    // #213: Label size x the phone's font size, for the names baked into marker
    // bitmaps (contact / placed / mesh pins and KML pins). The renderers hold the
    // value, so every redraw uses it, and redraw at once when it changes; the
    // position box reads the percent directly below. A font size change rebuilds
    // the Activity, so this composition always sees the current scale.
    val labelFactor = LabelSize.factor(
        LocalConfiguration.current.fontScale,
        userPrefs.labelScalePercent,
    )
    LaunchedEffect(labelFactor) {
        soy.engindearing.omnitak.mobile.ui.components.ContactMarkerRenderer.setLabelFactor(labelFactor)
        soy.engindearing.omnitak.mobile.ui.components.KmlMarkerRenderer.setLabelFactor(labelFactor)
    }
    LaunchedEffect(visibleContacts, mapboxMap, stalenessTick) {
        mapboxMap?.let { m ->
            soy.engindearing.omnitak.mobile.ui.components.ContactMarkerRenderer
                .update(m, appContext, visibleContacts)
        }
    }
    // #152 — render user drawings AND the transient range rings through the
    // single native renderer. apply() clears and redraws the whole set, so the
    // rings must ride in the SAME list; a separate call would wipe the drawings.
    LaunchedEffect(drawings, drawingsVisible, mapboxMap, rangeRingCenter, geofenceDrawings) {
        mapboxMap?.let { m ->
            val base = if (drawingsVisible) drawings else emptyList()
            soy.engindearing.omnitak.mobile.ui.components.DrawingShapeRenderer
                .apply(m, base + buildRangeRingDrawings(rangeRingCenter) + geofenceDrawings)
        }
    }
    val handleMapLongPress: (LatLng, Offset) -> Unit = { latLng, offset ->
        if (!measurementActive && !rangeRingsActive) {
            radialLatLng = latLng
            radialAnchor = offset
        }
    }
    val handleContactTap: (soy.engindearing.omnitak.mobile.data.CoTEvent) -> Unit = { event ->
        if (!measurementActive && !rangeRingsActive) {
            editingMarker = event
            markerSheetLatLng = LatLng(event.lat, event.lon)
        }
    }
    // Compose-observable camera target — MapCameraStore's plain fields
    // don't trigger recomposition, so viewport-dependent layers (grid,
    // ADSB box) hang off this state instead. Seeded from the persisted
    // camera so cold start has a center before the first idle event.
    var cameraTarget by remember {
        mutableStateOf(
            run {
                val lat = app.mapCameraStore.lastTargetLat
                val lon = app.mapCameraStore.lastTargetLon
                if (lat != null && lon != null) LatLng(lat, lon) else null
            }
        )
    }
    val handleCameraChanged: (LatLng, Double, Double) -> Unit = { target, zoom, bearing ->
        cameraTarget = target
        currentBearing = bearing
        app.mapCameraStore.update(target.latitude, target.longitude, zoom, bearing)
    }
    // Keep the ADSB query box following the viewport — significant pans
    // move the box, the next 15s poll picks it up. Routed through the plugin;
    // no-op while the plugin's service is inactive. (The plugin owns the
    // recenter logic; MapScreen only feeds it the live camera target.)
    LaunchedEffect(cameraTarget, adsbActive) {
        val t = cameraTarget ?: return@LaunchedEffect
        if (adsbActive) adsbPlugin.onCameraChanged(t.latitude, t.longitude)
    }
    // Wire the plugin's camera-center provider so its settings toggle seeds the
    // OpenSky box on what the operator is looking at (camera target, else own
    // position) — the exact behavior the old Tools-drawer button had. Re-set
    // whenever the inputs change so the provider always reads the latest view.
    LaunchedEffect(cameraTarget, selfFix) {
        adsbPlugin.cameraCenterProvider = {
            val c = cameraTarget ?: selfFix?.let { LatLng(it.lat, it.lon) }
            c?.let { soy.engindearing.omnitak.plugin.PluginLatLng(it.latitude, it.longitude) }
        }
    }

    // Issue #97 — keep-screen-on now lives at the AppNav / single-Activity
    // scope (see AppNav.kt) so the screen stays awake on every destination
    // while OmniTAK is foreground, not just while the map tab is composed.
    // Scoping it here previously tore the flag down the moment the operator
    // opened another tab — the exact reported failure mode.

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (userPrefs.cesiumGlobeEnabled) {
        // #78 — 2D→3D viewport handoff, captured once per globe activation
        // (the `remember` is forgotten when the 3D branch leaves
        // composition, so every switch re-reads the latest camera).
        // Priority mirrors TacticalMap's cold-start chain below:
        //   1. Last camera (live this session, or persisted) — the operator
        //      was looking somewhere; the globe must open there.
        //   2. Self-fix at zoom 12 — cold start straight into 3D with no
        //      meaningful camera yet (parity with the 2D GPS start).
        //   3. null — nothing to inherit; the scene keeps its legacy (0,0)
        //      world intro flight.
        val cesiumSeed = remember {
            val store = app.mapCameraStore
            val storeLat = store.lastTargetLat
            val storeLon = store.lastTargetLon
            val storeZoom = store.lastZoom
            val fix = selfFix
            when {
                storeLat != null && storeLon != null && storeZoom != null ->
                    soy.engindearing.omnitak.mobile.ui.components.CesiumCameraSeed(
                        storeLat, storeLon, storeZoom, store.lastBearing ?: 0.0,
                    )
                fix != null ->
                    soy.engindearing.omnitak.mobile.ui.components.CesiumCameraSeed(
                        fix.lat, fix.lon, 12.0, 0.0,
                    )
                else -> null
            }
        }
        // 3D Globe — photoreal Cesium WebView engine. Contacts (incl. dropped
        // pins) + self render as entities; long-press surfaces the same radial
        // menu the 2D/terrain engines use, tapping a contact opens its sheet.
        // #83 — device compass heading drives the Cesium triangle self-marker's
        // rotation (parity with the 2D RenderMode.COMPASS puck). Only run the
        // magnetometer while the globe is up AND the triangle style is on, so
        // the 2D engine and disc-marker users pay nothing for it.
        val deviceHeading by app.headingProvider.headingDeg.collectAsState()
        LaunchedEffect(userPrefs.selfMarkerTriangle) {
            if (userPrefs.selfMarkerTriangle) app.headingProvider.start()
            else app.headingProvider.stop()
        }
        DisposableEffect(Unit) {
            onDispose { app.headingProvider.stop() }
        }
        soy.engindearing.omnitak.mobile.ui.components.CesiumMapView(
            modifier = Modifier.fillMaxSize(),
            contacts = visibleContacts,
            // #82 — show the manual override on the globe too (effectiveSelfFix),
            // so the 3D puck and the broadcast agree with the 2D engine.
            selfLat = effectiveSelfFix?.lat,
            selfLon = effectiveSelfFix?.lon,
            selfCallsign = userPrefs.callsign,
            onLongPress = handleMapLongPress,
            onContactTap = handleContactTap,
            // #82 — tap self entity on the globe opens the reposition sheet too.
            onSelfMarkerTap = { selfMarkerEditOpen = true },
            // #83 — triangle self-marker style + heading parity on the globe.
            selfMarkerTriangle = userPrefs.selfMarkerTriangle,
            selfHeadingDeg = deviceHeading,
            // #210 - hide my entity on the globe; Center on me still uses selfLat/selfLon.
            selfMarkerVisible = selfMarkerVisible,
            onCameraChanged = handleCameraChanged,
            // Issue #79 — render saved drawings on the globe too (parity with
            // the 2D engine). The in-progress draft lives only during 2D
            // drawing input, so the globe just shows committed shapes.
            drawings = (if (drawingsVisible) drawings.map { it.withNameLabel() } else emptyList()) + geofenceDrawings,
            initialCamera = cesiumSeed,
            // Same control ticks the 2D map uses — make +/- and "center on
            // me" drive the globe (VC 77: buttons did nothing on 3D).
            zoomInTrigger = zoomInTick,
            zoomOutTrigger = zoomOutTick,
            recenterTrigger = recenterTick,
            // Pan requests (Go-to-Coordinate, ContactsPanel, radial
            // Center) fly the globe instead of being silently eaten.
            panTarget = panTarget,
            panTargetTick = panTargetTick,
            frameBounds = frameBounds,
            frameBoundsTick = frameBoundsTick,
            // Issue #95 — north-up lock + compass snap for the globe.
            northUpLocked = userPrefs.northUpLocked,
            snapNorthTrigger = snapNorthTick,
            scaleSource = RetainedMapView.scale,
        )
        // Plugin map overlays on the GLOBE engine. The handle is null here
        // (no MapLibreMap on Cesium), so an overlay that can only draw on
        // MapLibre — like ADS-B — no-ops, matching today's behavior. The loop
        // STILL runs on both engines so a future Cesium-capable plugin isn't
        // silently dropped on the globe (the documented VC77 bug class).
        androidx.compose.runtime.CompositionLocalProvider(
            soy.engindearing.omnitak.plugin.LocalMapEngineHandle provides null,
        ) {
            // A plugin that draws controls of its own gets the safe area, as it had
            // before the map filled the window.
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().mapSafeAreaPadding()) {
                app.pluginHost.mapOverlays.forEach { it.content() }
            }
        }
        } else {
        TacticalMap(
            modifier = Modifier.fillMaxSize(),
            // Cold-start camera priority:
            //   1. Persisted view (DataStore via MapCameraStore) — operator's last pan/zoom.
            //   2. Self-fix — center on GPS position if available and no saved view.
            //   3. Neutral global fallback — world-level zoom, no developer home-town.
            // Spokane hardcode removed (P-E TAK Discord report 2026-05-27).
            initialCenter = run {
                val camLat = app.mapCameraStore.lastTargetLat
                val camLon = app.mapCameraStore.lastTargetLon
                when {
                    camLat != null && camLon != null -> LatLng(camLat, camLon)
                    selfFix != null -> LatLng(selfFix!!.lat, selfFix!!.lon)
                    else -> FALLBACK_GLOBAL_VIEW
                }
            },
            initialZoom = app.mapCameraStore.lastZoom
                ?: if (selfFix != null) 12.0 else FALLBACK_GLOBAL_ZOOM,
            // #78 — 3D→2D handoff: restore the rotation the globe (or the
            // prior 2D view this session) had. Session-memory only, so
            // cold start stays north-up exactly as before.
            initialBearing = app.mapCameraStore.lastBearing ?: 0.0,
            onCameraIdle = handleCameraChanged,
            onMapReady = { map -> mapboxMap = map },
            // GAP-101 / GAP-107 — react to the basemap selection from Settings.
            // WMTS_CUSTOM uses the operator-pasted XYZ tile URL.
            styleJson = styleJsonForProvider(userPrefs.mapProvider, userPrefs.customTileUrl, terrain3d = map3dEnabled),
            terrain3d = map3dEnabled,
            onMapLongPress = handleMapLongPress,
            onContactTap = handleContactTap,
            onMapSingleTap = onMapSingleTap@ { latLng ->
                // #152 — range-rings mode owns the tap: it just (re)sets the
                // center, so it wins before any waypoint/placement hit-test.
                if (rangeRingsActive) {
                    rangeRingCenter = latLng
                    return@onMapSingleTap true
                }
                // Hit-test existing mission waypoints first so a tap on
                // a pin opens its edit sheet instead of adding a new
                // waypoint on top of it. ~80 m radius covers both
                // missionMode (adding) and view-only modes — pins are
                // 28dp visual, but operator GPS-tap accuracy isn't
                // pixel-perfect on a moving thumb.
                val waypoints = uas.mission.value.waypoints
                val hitIdx = waypoints.indexOfFirst { wp ->
                    val dLat = wp.latDeg - latLng.latitude
                    val dLon = wp.lonDeg - latLng.longitude
                    val metersPerDegLat = 111_320.0
                    val metersPerDegLon = 111_320.0 * kotlin.math.cos(Math.toRadians(latLng.latitude))
                    kotlin.math.hypot(dLat * metersPerDegLat, dLon * metersPerDegLon) < 80.0
                }
                if (hitIdx >= 0) {
                    editingWaypointIndex = hitIdx
                    return@onMapSingleTap true
                }
                when {
                    missionMode -> {
                        uas.missionStore.addWaypoint(latLng.latitude, latLng.longitude)
                        true
                    }
                    measurementActive -> {
                        measurementPoints = measurementPoints + latLng
                        true
                    }
                    drawingKind != null -> {
                        drawingPoints = drawingPoints + latLng
                        true
                    }
                    // Issue #76 — a tap that didn't hit a waypoint and isn't in
                    // a placement mode hit-tests placed drawings so the operator
                    // can select one to edit / move / delete. Skip while moving.
                    movingDrawingId == null && drawingsVisible -> {
                        val map = mapboxMap
                        if (map == null) {
                            false
                        } else {
                            val tap = map.projection.toScreenLocation(latLng)
                            // Defer to markers: if a visible contact sits under
                            // the tap, let the contact handler open its sheet
                            // (markers are the more precise target and own the
                            // single-tap → edit flow).
                            val contactUnderTap = visibleContacts.any { c ->
                                val p = map.projection.toScreenLocation(LatLng(c.lat, c.lon))
                                kotlin.math.hypot(
                                    (p.x - tap.x).toDouble(),
                                    (p.y - tap.y).toDouble(),
                                ) < CONTACT_TAP_DEFER_PX
                            }
                            val hit = if (contactUnderTap) {
                                null
                            } else {
                                val projected = drawings.map { d ->
                                    soy.engindearing.omnitak.mobile.domain.DrawingHitTest.Projected(
                                        id = d.id,
                                        kind = d.kind,
                                        points = d.points.map { (lat, lon) ->
                                            val p = map.projection.toScreenLocation(LatLng(lat, lon))
                                            p.x to p.y
                                        },
                                    )
                                }
                                soy.engindearing.omnitak.mobile.domain.DrawingHitTest.hitId(
                                    drawings = projected,
                                    px = tap.x,
                                    py = tap.y,
                                    tolerancePx = DRAWING_TAP_TOLERANCE_PX,
                                )
                            }
                            if (hit != null) {
                                selectedDrawingId = hit
                                true
                            } else {
                                false
                            }
                        }
                    }
                    else -> false
                }
            },
            locationEnabled = locationGranted,
            recenterTrigger = recenterTick,
            zoomInTrigger = zoomInTick,
            zoomOutTrigger = zoomOutTick,
            contacts = visibleContacts,
            measurementPoints = measurementPoints,
            // #152 — range rings ride the drawing list so they survive style
            // reloads (TacticalMap re-applies this param after every reload).
            drawings = (if (drawingsVisible) {
                drawings + buildInProgressDrawing(drawingKind, drawingPoints)
            } else {
                emptyList()
            }) + buildRangeRingDrawings(rangeRingCenter) + geofenceDrawings,
            // Graticule follows the viewport (was hardcoded to Mountain
            // View — invisible for any user outside ±2° of the
            // Googleplex). Quantized to 0.5° so micro-pans don't re-push
            // the GeoJSON; the ±2° box still covers the view with ≤0.25°
            // of drift before the next camera-idle refresh.
            gridCenter = if (gridEnabled) {
                val c = cameraTarget
                    ?: selfFix?.let { LatLng(it.lat, it.lon) }
                    ?: FALLBACK_GLOBAL_VIEW
                LatLng(
                    kotlin.math.round(c.latitude * 2.0) / 2.0,
                    kotlin.math.round(c.longitude * 2.0) / 2.0,
                )
            } else null,
            panTarget = panTarget,
            panTargetTick = panTargetTick,
            frameBounds = frameBounds,
            frameBoundsTick = frameBoundsTick,
            followMeActive = followMeActive,
            useMilStdSelfSymbol = userPrefs.useMilStdSelfSymbol,
            selfTeamColor = userPrefs.team,
            selfEchelon = userPrefs.echelon,
            selfMarkerTriangle = userPrefs.selfMarkerTriangle,
            // Issue #75 — feeds the puck so a restored fix renders
            // immediately on cold start (dimmed when stale) and the
            // forced foreground-resume fix lands without waiting on the
            // LocationComponent's internal engine.
            selfFix = effectiveSelfFix,
            // #210 - hide the puck (UI only). Follow-me and Center on me keep
            // working from selfFix while it is hidden.
            selfMarkerVisible = selfMarkerVisible,
            // No marker on screen, nothing to tap: the invisible hit area must
            // not open the reposition sheet.
            onSelfMarkerTap = if (selfMarkerVisible) ({ selfMarkerEditOpen = true }) else null,
            onStyleReady = { _, style ->
                soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                    .apply(style, kmlOverlays, app.kmlOverlayStore)
                soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                    .applyMBTiles(style, mbtilesOverlays, app.mbtilesOverlayStore)
                soy.engindearing.omnitak.mobile.ui.components.KmlOverlayRenderer
                    .applyRaster(style, rasterImagery, app.rasterOverlayStore)
            },
            // Issue #95 — north-up lock + tap-to-reset support.
            northUpLocked = userPrefs.northUpLocked,
            snapNorthTrigger = snapNorthTick,
            // These need the map to stay where the operator put it: the first fix of a first
            // run does not slide it away while one is active.
            mapToolActive = measurementActive || rangeRingsActive || drawingKind != null || lassoMode,
            toolbarClearanceDp = toolbarClearance,
        )
        // The names of the geofences (#155), written on the north edge of each zone. Over the map, under
        // every control, and they take no touches.
        // A shape from the team whose name is written on it (<labels_on>) rides the same overlay.
        GeofenceLabelOverlay(
            map = mapboxMap,
            labels = remember(geofenceDrawings, drawings, drawingsVisible) {
                GeofenceLabels.of((if (drawingsVisible) drawings.map { it.withNameLabel() } else emptyList()) + geofenceDrawings)
            },
            labelFactor = labelFactor,
        )
        // Plugin map overlays on the MAPLIBRE engine. The handle is the live
        // MapLibreMap (captured via onMapReady above; null briefly until the
        // map is ready). The ADS-B plugin's overlay casts it to MapLibreMap
        // and feeds AircraftLayer — the exact GL render path the pre-plugin
        // code used, byte-for-byte.
        androidx.compose.runtime.CompositionLocalProvider(
            soy.engindearing.omnitak.plugin.LocalMapEngineHandle provides mapboxMap,
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().mapSafeAreaPadding()) {
                app.pluginHost.mapOverlays.forEach { it.content() }
            }
        }
        }

        // The map is drawn under the system bars; this keeps their light icons readable
        // over a bright map. Under the controls below, and it takes no touches.
        soy.engindearing.omnitak.mobile.ui.components.SystemBarScrims()

        // Issue #16 — lasso freehand multi-select overlay. Renders
        // ABOVE the map so the dashed orange path stays on top of
        // marker layers (the Android equivalent of the iOS
        // CAShapeLayer fix). Inert when `active = false` — pan/zoom
        // continue to land on TacticalMap.
        // Drawing → LassoDrawing adapter. Drawing.id is a String (TAK
        // UID style); LassoDrawing.id is UUID for parity with the iOS
        // service shape. We project the string onto a deterministic
        // UUID via nameUUIDFromBytes so the same drawing always maps
        // to the same UUID across recompositions and we can reverse
        // the mapping during bulk delete.
        val lassoDrawingIdMap = remember(drawings) {
            drawings.associate {
                java.util.UUID.nameUUIDFromBytes(it.id.toByteArray()) to it.id
            }
        }
        val lassoDrawings = remember(drawings) {
            drawings.map { d ->
                soy.engindearing.omnitak.mobile.domain.LassoDrawing(
                    id = java.util.UUID.nameUUIDFromBytes(d.id.toByteArray()),
                    coordinates = d.points.map { (lat, lon) ->
                        soy.engindearing.omnitak.mobile.domain.LassoLatLng(latitude = lat, longitude = lon)
                    },
                )
            }
        }

        // Link line operator → drone + drone trail. Rendered BEFORE the
        // drone overlay so the cyan marker lands on top of its own tail.
        val opFix by app.locationProvider.fix.collectAsState()
        soy.engindearing.omnitak.mobile.ui.components.UasLinkAndTrail(
            drone = droneState,
            operator = opFix,
            mapboxMap = mapboxMap,
        )

        // FAA UAS Facility Map overlay — rendered BELOW the drone /
        // mission overlays so the polygons sit behind operator pins.
        // Visible only when a UAS is connected (cuts the noise for
        // non-drone operators).
        soy.engindearing.omnitak.mobile.ui.components.FaaNfzOverlay(
            visible = droneState.isConnected(),
            centerLatDeg = (droneState.homeLatDeg ?: selfFix?.lat),
            centerLonDeg = (droneState.homeLonDeg ?: selfFix?.lon),
            mapboxMap = mapboxMap,
        )

        soy.engindearing.omnitak.mobile.ui.components.HomePositionOverlay(
            homeLatDeg = droneState.homeLatDeg,
            homeLonDeg = droneState.homeLonDeg,
            mapboxMap = mapboxMap,
        )

        // Soft geofence ring around HOME (drone-set takeoff point).
        val geofenceM by uas.geofenceMeters.collectAsState()
        soy.engindearing.omnitak.mobile.ui.components.GeofenceOverlay(
            centerLatDeg = droneState.homeLatDeg,
            centerLonDeg = droneState.homeLonDeg,
            radiusMeters = geofenceM,
            mapboxMap = mapboxMap,
        )

        soy.engindearing.omnitak.mobile.ui.components.DroneOverlay(
            drone = droneForMap,
            mapboxMap = mapboxMap,
        )

        // Multi-drone: render markers for every other connected drone
        // (smaller, dimmer than the active marker so operator can't
        // confuse them with the command target).
        val allDrones by app.uasRegistry.drones.collectAsState()
        soy.engindearing.omnitak.mobile.ui.components.InactiveDronesOverlay(
            drones = allDrones,
            activeManager = uas,
            mapboxMap = mapboxMap,
        )

        soy.engindearing.omnitak.mobile.ui.components.MissionOverlay(
            mission = mission,
            mapboxMap = mapboxMap,
            onWaypointClick = { idx -> editingWaypointIndex = idx },
        )
        editingWaypointIndex?.let { idx ->
            mission.waypoints.getOrNull(idx)?.let { wp ->
                val cruise = uas.cruiseAlt.value
                // #280: no hint, rather than one counted from sea level, until the vehicle has reported an altitude.
                val cruiseMsl = cruise.toMslOrNull(droneState.altMslMeters)
                soy.engindearing.omnitak.mobile.ui.components.WaypointEditSheet(
                    index = idx,
                    waypoint = wp,
                    cruiseHintMsl = cruiseMsl,
                    onApply = { updated -> uas.missionStore.updateWaypoint(idx, updated) },
                    onDelete = { uas.missionStore.removeWaypoint(idx) },
                    onDismiss = { editingWaypointIndex = null },
                )
            }
        }

        // -------- UAS HUD: cruise altitude pill + Follow-Me toggle --------
        val cruiseAlt by uas.cruiseAlt.collectAsState()
        val followActive by uas.followMeActive.collectAsState()
        val followHealth by uas.followHealth.collectAsState()
        val followingWhat by uas.followingWhat.collectAsState()
        // #249 - the follow stream gave up on its own (GPS fix too old, a pursued
        // contact's position lost, or no altitude reference) and parked the
        // drone. Say so once, then clear it so coming back to the map does not
        // repeat it. If the map was not on screen when it happened, this runs
        // when it comes back.
        LaunchedEffect(uas, followHealth) {
            val stopped = followHealth as? soy.engindearing.omnitak.mobile.domain.FollowHealth.Stopped
                ?: return@LaunchedEffect
            // The subject comes with the stop: the follow state is already cleared.
            toast(soy.engindearing.omnitak.mobile.ui.components.followStoppedMessage(stopped.reason, stopped.subject))
            uas.acknowledgeFollowStop()
        }
        var altSheetOpen by remember { mutableStateOf(false) }
        // The top right, under the status strip: the lasso's "N selected" pill over the drone's pills. One column, so
        // the layout stacks them whatever size the font makes them (they used to be drawn on each other), and it
        // starts under a geofence alert while one shows (#155).
        val lassoPillCount = lassoSelection.totalCount
        val dronePillsShowing = droneState.isConnected()
        if (dronePillsShowing || lassoPillCount > 0) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .padding(top = MapOrnamentLayout.TOP_RIGHT_PILLS_DP.dp, end = 12.dp)
                    .belowGeofenceBanner(geofenceBannerHeightPx, MapOrnamentLayout.TOP_RIGHT_PILLS_DP, isLandscape),
                contentAlignment = Alignment.TopEnd,
            ) {
                val operatorFix by app.locationProvider.fix.collectAsState()
                val terrainBelowDrone by uas.terrainBelowDroneMsl.collectAsState()
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    // Issue #16 — selection pill. Surfaces "N selected" whenever
                    // there's an active lasso selection. Tap → action sheet.
                    if (lassoPillCount > 0) {
                        soy.engindearing.omnitak.mobile.ui.components.LassoSelectionPill(
                            count = lassoPillCount,
                            onShowActions = { lassoActionsOpen = true },
                        )
                    }
                    // The rest of the column is the drone's.
                    if (!dronePillsShowing) return@Column
                    // Drones picker — visible whenever ≥1 drone is in
                    // the registry, regardless of which is active.
                    var dronesSheetOpen by remember { mutableStateOf(false) }
                    val activeEntry = allDrones.firstOrNull { it.manager === uas }
                    soy.engindearing.omnitak.mobile.ui.components.UasDronesPill(
                        droneCount = allDrones.size,
                        activeCallsign = activeEntry?.callsign,
                        onClick = { dronesSheetOpen = true },
                    )
                    if (dronesSheetOpen) {
                        soy.engindearing.omnitak.mobile.ui.components.UasDronesPickerSheet(
                            drones = allDrones,
                            activeManager = uas,
                            onPick = { id -> app.uasRegistry.setActive(id) },
                            onDisconnect = { id -> app.uasRegistry.disconnect(id) },
                            onDismiss = { dronesSheetOpen = false },
                        )
                    }
                    // Pre-flight readiness — only shown when disarmed.
                    // Component handles the auto-hide on armed=true.
                    soy.engindearing.omnitak.mobile.ui.components.UasPreflightCard(
                        drone = droneState,
                    )
                    soy.engindearing.omnitak.mobile.ui.components.UasAltitudePill(
                        cruise = cruiseAlt,
                        onClick = { altSheetOpen = true },
                    )
                    soy.engindearing.omnitak.mobile.ui.components.UasSituationCard(
                        drone = droneState,
                        operator = operatorFix,
                        terrainBelowDroneMsl = terrainBelowDrone,
                    )
                    var autoFollow by remember { mutableStateOf(false) }
                    // Auto-follow loop — re-pans camera to drone every 2s
                    // while toggle is on. 2s is the sweet spot: long enough
                    // that operator-initiated map drags aren't instantly
                    // yanked back; short enough that drone stays visible.
                    androidx.compose.runtime.LaunchedEffect(autoFollow, droneState.latDeg, droneState.lonDeg) {
                        if (!autoFollow) return@LaunchedEffect
                        while (autoFollow) {
                            val lat = droneState.latDeg
                            val lon = droneState.lonDeg
                            val m = mapboxMap
                            if (lat != null && lon != null && m != null) {
                                val pos = m.cameraPosition
                                m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                                    .target(LatLng(lat, lon))
                                    .zoom(pos.zoom)
                                    .build()
                            }
                            kotlinx.coroutines.delay(2_000)
                        }
                    }
                    soy.engindearing.omnitak.mobile.ui.components.UasAutoFollowPill(
                        active = autoFollow,
                        onToggle = { autoFollow = !autoFollow },
                    )
                    soy.engindearing.omnitak.mobile.ui.components.UasFollowMePill(
                        active = followActive,
                        health = followHealth,
                        subject = followingWhat,
                        onToggle = {
                            scope.launch {
                                if (followActive) {
                                    uas.stopFollowMe()
                                    toast("Follow-Me OFF — drone parked in LOITER")
                                } else {
                                    val r = uas.startFollowMe()
                                    val msg = when (r) {
                                        soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.Started ->
                                            "Following you at ${cruiseAlt.meters.toInt()} m above"
                                        soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NoGpsFix ->
                                            "Need your GPS fix first — open the map a moment"
                                        soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NotConnected ->
                                            "UAS link down"
                                        is soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.AutopilotNotSupported ->
                                            "Follow-Me requires PX4 (autopilot=${r.autopilot ?: "unknown"})"
                                        soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NoAltitudeReference ->
                                            "No altitude reference — Follow-Me needs your GPS altitude or terrain data"
                                    }
                                    toast(msg)
                                }
                            }
                        },
                    )
                }
            }
        }
        if (altSheetOpen) {
            soy.engindearing.omnitak.mobile.ui.components.UasAltitudeSheet(
                current = cruiseAlt,
                onApply = { newCruise ->
                    uas.setCruiseAltitude(newCruise.meters, newCruise.frame)
                },
                onDismiss = { altSheetOpen = false },
            )
        }

        // STATUSTEXT alert banner — top-center, auto-dismisses after 6s.
        // Placed above the mission banner so a CRITICAL alert always
        // wins the operator's attention even when a mission is queued.
        if (droneState.latestAlert != null) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .padding(top = MapOrnamentLayout.UAS_ALERT_TOP_DP.dp)
                    .belowGeofenceBanner(
                        geofenceBannerHeightPx, MapOrnamentLayout.UAS_ALERT_TOP_DP, isLandscape, reachesTheLeftHalf = true,
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                soy.engindearing.omnitak.mobile.ui.components.UasAlertBanner(
                    alert = droneState.latestAlert,
                )
            }
        }

        if (missionMode || mission.waypoints.isNotEmpty()) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .padding(top = MapOrnamentLayout.MISSION_BANNER_TOP_DP.dp)
                    // The same shift as the alert above it (both rest in the band that starts at the alert's top).
                    .belowGeofenceBanner(
                        geofenceBannerHeightPx, MapOrnamentLayout.UAS_ALERT_TOP_DP, isLandscape, reachesTheLeftHalf = true,
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                soy.engindearing.omnitak.mobile.ui.components.MissionBanner(
                    missionMode = missionMode,
                    mission = mission,
                    onUploadAndStart = {
                        if (cruiseAltitudeReady()) scope.launch { uas.uploadAndStartMission() }
                    },
                    onUndo = { uas.missionStore.undoWaypoint() },
                    onCancel = { uas.cancelMission() },
                    onExitMissionMode = { missionMode = false },
                    onRehearse = {
                        if (cruiseAltitudeReady()) {
                            rehearsalRunning = true
                            scope.launch {
                                rehearsalResult = uas.rehearseCurrentMission()
                                rehearsalRunning = false
                            }
                        }
                    },
                )
            }
        }

        // Mission rehearsal sheet — opens on "Rehearse" button.
        if (rehearsalResult != null || rehearsalRunning) {
            soy.engindearing.omnitak.mobile.ui.components.MissionRehearsalSheet(
                result = rehearsalResult,
                running = rehearsalRunning,
                onUploadAnyway = {
                    rehearsalResult = null
                    if (cruiseAltitudeReady()) {
                        scope.launch { uas.uploadAndStartMission() }
                        toast("Mission uploading (rehearsal warning overridden)")
                    }
                },
                onUploadAndStart = {
                    rehearsalResult = null
                    if (cruiseAltitudeReady()) {
                        scope.launch { uas.uploadAndStartMission() }
                        toast("Mission uploading")
                    }
                },
                onDismiss = { rehearsalResult = null },
            )
        }

        // -------- Live video PIP — bottom-right when a video source is set + connected --------
        val videoSource by uas.videoSource.collectAsState()
        var videoVisible by remember { mutableStateOf(true) }
        if (droneState.isConnected() && videoSource.isActive && videoVisible) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .liftAboveToolbar(toolbarClearance, 90f)
                    .padding(end = 12.dp, bottom = 90.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                soy.engindearing.omnitak.mobile.ui.components.UasVideoPip(
                    source = videoSource,
                    onDismiss = { videoVisible = false },
                    onPhoto = {
                        scope.launch { uas.takePhoto() }
                        toast("📷 Photo captured")
                    },
                    onToggleRecord = { rec ->
                        scope.launch {
                            if (rec) uas.startVideoRecording()
                            else uas.stopVideoRecording()
                        }
                        toast(if (rec) "🔴 Video REC" else "⏹ Video stopped")
                    },
                    onGimbalForward = {
                        scope.launch { uas.setGimbalPitch(0f) }
                    },
                    onGimbalNadir = {
                        scope.launch { uas.setGimbalPitch(-90f) }
                    },
                )
            }
        }

        // -------- In-flight control bar (armed only) — bottom-center --------
        if (droneState.isConnected() && droneState.armed == true) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .liftAboveToolbar(toolbarClearance, 24f)
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                soy.engindearing.omnitak.mobile.ui.components.UasControlBar(
                    drone = droneState,
                    mission = mission,
                    onLand = {
                        scope.launch { uas.landHere() }
                        toast("LAND HERE — drone descending at current position")
                    },
                    onPause = {
                        scope.launch { uas.pauseMission() }
                        toast("Mission PAUSED — hovering in place")
                    },
                    onResume = {
                        scope.launch { uas.resumeMission() }
                        toast("Mission RESUMED")
                    },
                    onRtl = {
                        scope.launch { uas.returnToLaunch() }
                        toast("RTL — returning to launch")
                    },
                    onEmergencyStop = {
                        scope.launch { uas.emergencyStop() }
                        toast("EMERGENCY STOP — motors cut")
                    },
                )
            }
        }

        soy.engindearing.omnitak.mobile.ui.components.LassoOverlay(
            active = lassoMode,
            mapboxMap = mapboxMap,
            // #215: a contact hidden as not heard from is not on screen, so the lasso must not catch it.
            markers = (contacts.values).filterNot { agingState.isHidden(it.uid) }.map { c ->
                soy.engindearing.omnitak.mobile.domain.LassoMarker(
                    id = c.uid,
                    coordinate = soy.engindearing.omnitak.mobile.domain.LassoLatLng(
                        latitude = c.lat,
                        longitude = c.lon,
                    ),
                )
            },
            drawings = lassoDrawings,
            onCompleted = { lassoMode = false },
            onCancelled = { lassoMode = false },
        )

        // Issue #76 — drag-to-reposition the selected drawing. Rendered above
        // the map (like the lasso) so it owns the drag while active; inert
        // (returns immediately) when no drawing is being moved.
        soy.engindearing.omnitak.mobile.ui.components.DrawingMoveOverlay(
            drawing = movingDrawingId?.let { id -> drawings.firstOrNull { it.id == id } },
            current = { movingDrawingId?.let { id -> app.drawingStore.drawings.value.firstOrNull { it.id == id } } },
            mapboxMap = mapboxMap,
            onMoved = { moved ->
                movingDragged = true
                app.drawingStore.update(moved)
            },
            onDone = {
                // Sent once, where it was let go, not on every step of the drag.
                if (movingDragged) {
                    movingDrawingId?.let { id -> app.drawingStore.drawings.value.firstOrNull { it.id == id } }
                        ?.let { sendDrawing(it) }
                }
                movingDragged = false
                movingDrawingId = null
            },
        )

        // (The "N selected" pill is in the column of pills at the top right, above.)
        if (lassoActionsOpen) {
            // Resolve the selection's UIDs back to the live CoTEvent
            // objects in the contact store. Filters out anything
            // that's already been removed since the lasso closed.
            val selectedEvents = lassoSelection.markerIDs.mapNotNull { contacts[it] }

            soy.engindearing.omnitak.mobile.ui.components.LassoActionsSheet(
                selectionCount = lassoSelection.totalCount,
                onDismiss = { lassoActionsOpen = false },
                onAddToDataPackage = {
                    lassoActionsOpen = false
                    if (selectedEvents.isEmpty()) {
                        toast("Selection is empty")
                    } else {
                        val ctx = appContext
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                soy.engindearing.omnitak.mobile.domain.LassoExporters.writeMissionPackage(
                                    context = ctx,
                                    name = "Lasso selection (${selectedEvents.size})",
                                    events = selectedEvents,
                                )
                            }
                            val shared = soy.engindearing.omnitak.mobile.domain.LassoExporters.shareFile(
                                context = ctx,
                                file = file,
                                mimeType = "application/zip",
                                title = "Lasso data package",
                            )
                            toast(
                                if (shared) "Mission package built · share sheet open"
                                else "Saved package to ${file.parentFile?.name}/${file.name}"
                            )
                        }
                    }
                },
                onUploadToServer = run {
                    val anyEnabledTls = app.serverManager.servers.collectAsState().value
                        .any { it.enabled && it.useTLS && it.certificateName != null }
                    if (!anyEnabledTls || selectedEvents.isEmpty()) {
                        null
                    } else {
                        {
                            lassoActionsOpen = false
                            val ctx = appContext
                            val ts = System.currentTimeMillis()
                            val pkgName = "lasso-${selectedEvents.size}-$ts"
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    soy.engindearing.omnitak.mobile.domain.LassoExporters
                                        .writeMissionPackage(
                                            context = ctx,
                                            name = pkgName,
                                            events = selectedEvents,
                                        )
                                }
                                val creator = app.userPrefsStore.ensureSelfUid()
                                val outcome = app.missionSyncManager.uploadDataPackage(
                                    zipBytes = file.readBytes(),
                                    filename = file.name,
                                    creatorUid = creator,
                                )
                                val msg = when (outcome) {
                                    is soy.engindearing.omnitak.mobile.domain.UploadOutcome.Hash ->
                                        "Uploaded → ${outcome.serverName} · hash ${outcome.hash.take(10)}…"
                                    soy.engindearing.omnitak.mobile.domain.UploadOutcome.NoServer ->
                                        "No enrolled TAK server to upload to"
                                    is soy.engindearing.omnitak.mobile.domain.UploadOutcome.Failed ->
                                        "Upload failed: ${outcome.reason}"
                                }
                                toast(msg)
                            }
                        }
                    }
                },
                onSendToPeople = run {
                    val anyEnabledTls = app.serverManager.servers.collectAsState().value
                        .any { it.enabled && it.useTLS && it.certificateName != null }
                    if (!anyEnabledTls || selectedEvents.isEmpty()) {
                        null
                    } else {
                        {
                            lassoActionsOpen = false
                            packageSendOpen = true
                        }
                    }
                },
                onExportKML = {
                    lassoActionsOpen = false
                    if (selectedEvents.isEmpty()) {
                        toast("Selection is empty")
                    } else {
                        val ctx = appContext
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                soy.engindearing.omnitak.mobile.domain.LassoExporters.writeKml(
                                    context = ctx,
                                    name = "Lasso selection (${selectedEvents.size})",
                                    events = selectedEvents,
                                )
                            }
                            val shared = soy.engindearing.omnitak.mobile.domain.LassoExporters.shareFile(
                                context = ctx,
                                file = file,
                                mimeType = "application/vnd.google-earth.kml+xml",
                                title = "Lasso KML",
                            )
                            toast(
                                if (shared) "KML built · share sheet open"
                                else "Saved KML to ${file.parentFile?.name}/${file.name}"
                            )
                        }
                    }
                },
                onSendToContacts = {
                    lassoActionsOpen = false
                    if (selectedEvents.isEmpty()) {
                        toast("Selection is empty")
                    } else {
                        contactPickerOpen = true
                    }
                },
                onBulkDelete = {
                    val n = lassoSelection.totalCount
                    // Wire identity is the persisted EUD UID (#9) — the
                    // callsign is a display label and never matches real
                    // ContactStore uids, so guarding on it was a no-op.
                    val mySelfUid = userPrefs.selfUid.takeIf { it.isNotBlank() }
                    val targetEvents = selectedEvents
                    // Self-marker guard: never accidentally delete our
                    // own CoT — that would propagate "delete me" to
                    // every peer.
                    val protected = setOfNotNull(mySelfUid)
                    val toRemove = targetEvents.filterNot { it.uid in protected }

                    // 1) Local removal — ContactStore is the source of
                    //    truth for the map renderer; drop them
                    //    immediately so the operator sees the result.
                    toRemove.forEach { app.contactStore.remove(it.uid) }
                    // 2) Drawings: project selection UUIDs back to the
                    //    drawing.id String via the side-map built when
                    //    we adapted Drawings → LassoDrawings.
                    val deletedDrawingIds = lassoSelection.drawingIDs
                        .mapNotNull { lassoDrawingIdMap[it] }
                        .toSet()
                    val deletedDrawings = app.drawingStore.drawings.value
                        .filter { it.id in deletedDrawingIds }
                    deletedDrawings.forEach { app.drawingStore.remove(it.id) }
                    // 3) Broadcast — for each deleted marker this phone
                    //    sent, fire a t-x-d-d tombstone (ATAK's form) on
                    //    the active server so other EUDs propagate the
                    //    removal. A teammate's marker or drawing only
                    //    leaves this map. Best-effort: if the connection
                    //    is down the local removal still stands.
                    val toBroadcast = toRemove.filter {
                        soy.engindearing.omnitak.mobile.domain.ContactStore.sentFromHere(it)
                    }
                    scope.launch {
                        toBroadcast.forEach { e ->
                            val xml = CotBuilders.buildDeleteEvent(targetUid = e.uid, targetType = e.type)
                            runCatching { app.serverManager.sendCoT(xml) }
                        }
                    }
                    deletedDrawings.forEach { sendDrawingDeleted(it) }
                    lassoService.clear()
                    lassoActionsOpen = false
                    val drawingNote = if (deletedDrawings.isNotEmpty())
                        " + ${deletedDrawings.size} drawing(s)" else ""
                    val broadcastNote = if (toBroadcast.isNotEmpty() || deletedDrawings.any { it.receivedFrom == null })
                        " + broadcast" else ""
                    toast(
                        if (toRemove.size == targetEvents.size)
                            "Deleted ${toRemove.size} marker(s)$drawingNote$broadcastNote"
                        else
                            "Deleted ${toRemove.size}/$n (self skipped)$drawingNote"
                    )
                },
                onClear = {
                    lassoService.clear()
                    lassoActionsOpen = false
                },
            )
        }
        if (packageSendOpen) {
            // The people a package can go to: each reachable through a server that holds
            // packages (TLS, with a certificate or a login), as ATAK sends through a server.
            // Taken once as the picker opens: each position report changes the contacts, and
            // a new list would clear the people already ticked.
            val recipients = remember {
                soy.engindearing.omnitak.mobile.domain.PackageSend.recipients(
                    contacts.values,
                    app.missionSyncManager.enabledServers(),
                    userPrefs.selfUid.takeIf { it.isNotBlank() },
                )
            }
            val byUid = remember(recipients) { recipients.associateBy { it.uid } }
            val candidates = remember(byUid) { contacts.values.filter { it.uid in byUid } }
            val selected = lassoSelection.markerIDs
            soy.engindearing.omnitak.mobile.ui.components.ContactPickerDialog(
                title = Loc.t("send.title", "${lassoSelection.totalCount} item(s)"),
                candidates = candidates,
                excludeUids = selected,
                onDismiss = { packageSendOpen = false },
                onConfirm = { destUids ->
                    packageSendOpen = false
                    val people = destUids.mapNotNull { byUid[it] }
                    val events = selected.mapNotNull { contacts[it] }
                    if (people.isEmpty() || events.isEmpty()) {
                        toast("No recipients selected")
                        return@ContactPickerDialog
                    }
                    val ctx = appContext
                    scope.launch {
                        val name = "lasso-${events.size}-${System.currentTimeMillis()}"
                        val file = withContext(Dispatchers.IO) {
                            soy.engindearing.omnitak.mobile.domain.LassoExporters.writeMissionPackage(
                                context = ctx,
                                name = name,
                                events = events,
                            )
                        }
                        val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                        val me = app.userPrefsStore.ensureSelfUid()
                        val fix = app.locationProvider.effectiveFix()
                        var sent = 0
                        var problem: String? = null
                        people.groupBy { it.serverId }.forEach { (serverId, group) ->
                            val outcome = app.missionSyncManager.uploadPackageForPeople(serverId, bytes, file.name, me)
                            val server = app.serverManager.servers.value.firstOrNull { it.id == serverId }
                            if (outcome !is soy.engindearing.omnitak.mobile.domain.UploadOutcome.Hash || server == null) {
                                val why = (outcome as? soy.engindearing.omnitak.mobile.domain.UploadOutcome.Failed)?.reason
                                problem = "Upload failed: ${why ?: "no server"}"
                                return@forEach
                            }
                            val url = soy.engindearing.omnitak.mobile.domain.PackageSend.packageUrl(server, outcome.hash, outcome.url)
                            group.forEach { person ->
                                val ackUid = java.util.UUID.randomUUID().toString()
                                val xml = soy.engindearing.omnitak.mobile.data.FileShareXml.buildRequest(
                                    filename = file.name,
                                    name = name,
                                    senderUrl = url,
                                    sizeInBytes = bytes.size.toLong(),
                                    sha256 = outcome.hash,
                                    selfUid = me,
                                    selfCallsign = userPrefs.callsign,
                                    recipientCallsign = person.callsign,
                                    ackUid = ackUid,
                                    lat = fix?.lat ?: 0.0,
                                    lon = fix?.lon ?: 0.0,
                                    hae = fix?.altitudeM ?: soy.engindearing.omnitak.mobile.data.CotXml.UNKNOWN_METERS,
                                )
                                if (app.serverManager.sendCoT(xml, serverId)) {
                                    app.fileShares.sent(ackUid, person.callsign, name)
                                    sent++
                                } else {
                                    problem = "Not offered to ${person.callsign}: ${server.name} isn't connected"
                                }
                            }
                        }
                        if (sent > 0) toast(Loc.t("send.sent", sent)) else problem?.let { toast(it) }
                    }
                },
            )
        }

        if (contactPickerOpen) {
            // Snapshot the events the lasso captured AND the rest of
            // ContactStore so the picker has someone to send TO. We
            // exclude the selection itself — sending markers to
            // themselves makes no sense.
            val selected = lassoSelection.markerIDs
            soy.engindearing.omnitak.mobile.ui.components.ContactPickerDialog(
                title = "Send ${lassoSelection.totalCount} item(s) to…",
                candidates = contacts.values.toList(),
                excludeUids = selected,
                onDismiss = { contactPickerOpen = false },
                onConfirm = { destUids ->
                    contactPickerOpen = false
                    if (destUids.isEmpty()) {
                        toast("No recipients selected")
                        return@ContactPickerDialog
                    }
                    val selectedEvents = selected.mapNotNull { contacts[it] }
                    scope.launch {
                        var sent = 0
                        selectedEvents.forEach { e ->
                            val xml = soy.engindearing.omnitak.mobile.domain.CotBuilders
                                .rebuildEvent(e, destUids.toList())
                            if (runCatching { app.serverManager.sendCoT(xml) }
                                    .getOrDefault(false)
                            ) sent++
                        }
                        toast("Sent $sent/${selectedEvents.size} → ${destUids.size} recipient(s)")
                    }
                },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                // MainActivity uses enableEdgeToEdge and the map fills the whole window,
                // so this top chrome starts below the status bar (and a cutout): the
                // ATAKStatusBar clears the clock / notch on every device instead of
                // being occluded.
                .mapSafeAreaPadding(),
        ) {
            ATAKStatusBar(
                serverName = headerLabel,
                // #209: one projection (ServerHealthProjection) shared with the
                // Servers screen: green when every enabled server is up, amber when
                // only some are, red when none are. Replaces the #145 rule that
                // turned the bar green as soon as ANY server was connected.
                health = serverHealth,
                messagesReceived = msgReceived,
                messagesSent = msgSent,
                // Pass null (not 0) with no fix so the status bar hides the
                // GPS readout instead of showing a false "±0m" lock.
                gpsAccuracyMeters = effectiveSelfFix?.accuracyM?.toInt(),
                timeLabel = nowLabel,
                // GAP-102 — wire the previously dead status-bar taps to
                // their natural destinations. Server icon goes to the
                // Servers tab (also helps GAP-105 — server auth lives
                // there). Hamburger goes to Settings.
                onServerTap = { onOpenTab("servers") },
                onMenuTap = { onOpenTab("settings") },
                showDetails = userPrefs.topInfoBarVisible,
                // #211 - amber "PPLI OFF" chip while "Report my position" is off.
                positionReportingOff = !userPrefs.positionReportingEnabled,
            )
        }

        // PPLI self-position card — bottom-right, mirrors iOS layout.
        // GAP-030b — coordinates pull from FusedLocationProviderClient
        // (LocationProvider). Until a fix arrives we show "Acquiring
        // fix…" so users in Germany don't see San Francisco (issue #10).
        if (callsignCardVisible && !toolsOpen) {
            val fix = effectiveSelfFix
            SelfPositionCard(
                callsign = userPrefs.callsign,
                coordinateLabel = if (fix != null) {
                    soy.engindearing.omnitak.mobile.data.CoordFormatter.position(
                        fix.lat, fix.lon, userPrefs.coordFormat,
                    )
                } else {
                    "Acquiring fix…"
                },
                // Show "—" (not formatted zeros) until a real fix lands, so the
                // card can't read "Acquiring fix…" next to a perfect 0 m / 0
                // km/h / ±0 m telemetry block.
                altitudeLabel = fix?.altitudeM?.let {
                    soy.engindearing.omnitak.mobile.data.CoordFormatter.altitude(it, userPrefs.distanceUnit)
                } ?: "—",
                speedLabel = fix?.speedKmh?.let {
                    soy.engindearing.omnitak.mobile.data.CoordFormatter.speed(it, userPrefs.distanceUnit)
                } ?: "—",
                accuracyLabel = fix?.accuracyM?.let {
                    soy.engindearing.omnitak.mobile.data.CoordFormatter.accuracy(it.toInt(), userPrefs.distanceUnit)
                } ?: "—",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .mapSafeAreaPadding()
                    // Lifts with the tools button under it, by the same distance, so it
                    // keeps its place above the button.
                    .liftAboveToolbar(toolbarClearance, MapOrnamentLayout.toolsButtonBottomDp(isLandscape).toFloat())
                    .padding(end = 12.dp, bottom = MapOrnamentLayout.POSITION_CARD_BOTTOM_DP.dp)
                    // #213 - wrap rather than run under the map buttons at the left
                    // when the label size and the phone font are both large.
                    .widthIn(max = positionCardMaxWidthDp(LocalConfiguration.current.screenWidthDp).dp),
                labelScalePercent = userPrefs.labelScalePercent,
            )
        }

        if (manualSelfFix != null) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mapSafeAreaPadding()
                    .padding(top = 48.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                androidx.compose.material3.Surface(
                    modifier = Modifier
                        .clickable { app.locationProvider.setManualFix(null) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    color = soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent.copy(alpha = 0.15f),
                    tonalElevation = 2.dp,
                ) {
                    androidx.compose.material3.Text(
                        "Manual position · tap to resume GPS",
                        color = soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        ToolsDrawer(
            tools = listOf(
                ToolEntry("draw", Icons.Filled.Brush, "Drawing"),
                ToolEntry("measure", Icons.Filled.Straighten, "Measure"),
                ToolEntry("rangerings", Icons.Filled.TrackChanges, "Range rings"),
                ToolEntry("geofences", Icons.Filled.Fence, Loc.t("tools.geofence")),
                ToolEntry("reports", Icons.Filled.Description, "Reports"),
                ToolEntry("layers", Icons.Filled.Layers, "Layers"),
                // ADS-B moved to the ADS-B plugin — its on/off control now
                // lives in Settings → Plugins → ADS-B (the plugin's
                // settingsContent), not the Tools drawer.
                ToolEntry("chat", Icons.Filled.Chat, "Chat"),
                ToolEntry("missionsync", Icons.Filled.Sync, "Mission sync"),
                ToolEntry("fema", Icons.Filled.LocalFireDepartment, "FEMA / IC"),
                ToolEntry("teams", Icons.Filled.Groups, "Teams"),
                ToolEntry(
                    "nav",
                    Icons.Filled.Navigation,
                    if (followMeActive) "Following" else "Follow me",
                ),
            ),
            onSelect = { tool ->
                when (tool.id) {
                    "measure" -> {
                        startTool(MapTool.MEASURE)
                        measurementActive = true
                        measurementPoints = emptyList()
                        toast("Measure mode — tap map to add points")
                    }
                    "rangerings" -> {
                        startTool(MapTool.RANGE_RINGS)
                        rangeRingsActive = true
                        rangeRingCenter = null
                        toast("Range rings — tap map to set center")
                    }
                    "geofences" -> openGeofences()
                    "reports" -> reportsSheetOpen = true
                    // The drawing starts when its kind is picked (below), not when the picker opens:
                    // backing out of the picker leaves the tool that is on as it was.
                    "draw" -> drawingPickerOpen = true
                    "layers" -> layersSheetOpen = true
                    "chat" -> onOpenTab("chat")
                    "missionsync" -> onOpenTab("missionsync")
                    "fema" -> {
                        val lat = app.mapCameraStore.lastTargetLat
                        val lon = app.mapCameraStore.lastTargetLon
                        femaPaletteLatLng = if (lat != null && lon != null) LatLng(lat, lon)
                        else selfFix?.let { LatLng(it.lat, it.lon) } ?: FALLBACK_GLOBAL_VIEW
                    }
                    "teams" -> teamsPanelOpen = true
                    "nav" -> {
                        if (!locationGranted) {
                            toast("Follow-me needs location permission")
                        } else {
                            val next = !followMeActive
                            mutatePref { it.copy(followMeActive = next) }
                            toast(if (next) "Follow me ON" else "Follow me OFF")
                        }
                    }
                }
            },
            expanded = toolsOpen,
            onExpandedChange = { toolsOpen = it },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .mapSafeAreaPadding()
                .liftAboveToolbar(toolbarClearance, MapOrnamentLayout.toolsButtonBottomDp(isLandscape).toFloat()),
        )

        // Map control stack — zoom in / zoom out / center-on-me — at the
        // BottomStart corner so it stays reachable one-handed without
        // opening the tools drawer. Mirrors the iOS map controls layout.
        // #182 — in landscape the short height can't spare a tall column, so
        // the same buttons lay out in a horizontal row hugging the bottom edge.
        val mapControlButtons: @Composable () -> Unit = {
            MapControlFab(
                icon = Icons.Filled.Add,
                contentDescription = "Zoom in",
                tint = TacticalAccent,
                onClick = { zoomInTick++ },
            )
            MapControlFab(
                icon = Icons.Filled.Remove,
                contentDescription = "Zoom out",
                tint = TacticalAccent,
                onClick = { zoomOutTick++ },
            )
            MapControlFab(
                icon = Icons.Filled.MyLocation,
                contentDescription = "Center on me",
                tint = if (locationGranted) TacticalAccent else androidx.compose.ui.graphics.Color.Gray,
                enabled = locationGranted,
                onClick = { recenterTick++ },
            )
            // Recenter on the drone — only when UAS is connected with a
            // fix. Tap to jump camera to drone's current position at the
            // operator's current zoom (don't change zoom — pilot may have
            // intentionally zoomed for context).
            if (droneState.isConnected() && droneState.latDeg != null && droneState.lonDeg != null) {
                MapControlFab(
                    icon = Icons.Filled.FlightTakeoff,
                    contentDescription = "Center on drone",
                    tint = androidx.compose.ui.graphics.Color(0xFF00E5FF),
                    onClick = {
                        val m = mapboxMap
                        if (m != null) {
                            val pos = m.cameraPosition
                            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                                .target(LatLng(droneState.latDeg!!, droneState.lonDeg!!))
                                .zoom(pos.zoom.coerceAtLeast(15.0))
                                .build()
                        } else {
                            // Globe engine active (no MapLibre handle) —
                            // route through the engine-agnostic pan target.
                            panTarget = LatLng(droneState.latDeg!!, droneState.lonDeg!!)
                            panTargetTick += 1
                        }
                    },
                )
            }
        }
        if (isLandscape) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Lower bottom inset than portrait: the bottom toolbar is a
                    // single compact row in landscape, so the controls sit just
                    // above the safe area instead of clearing a tall bar.
                    .mapSafeAreaPadding()
                    .liftAboveToolbar(toolbarClearance, MapOrnamentLayout.ZOOM_ROW_BOTTOM_DP.toFloat())
                    .padding(start = 16.dp, bottom = MapOrnamentLayout.ZOOM_ROW_BOTTOM_DP.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                mapControlButtons()
                // To the right of the row, on the same baseline: the bar's line is level with the buttons' foot.
                MapScaleBar(RetainedMapView.scale, userPrefs.distanceUnit, Modifier.align(Alignment.Bottom))
            }
        } else {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .mapSafeAreaPadding()
                    .liftAboveToolbar(toolbarClearance, MapOrnamentLayout.ZOOM_STACK_BOTTOM_DP.toFloat())
                    .padding(start = 16.dp, bottom = MapOrnamentLayout.ZOOM_STACK_BOTTOM_DP.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                // Directly above the zoom and centre buttons, so it lifts and insets with them.
                MapScaleBar(RetainedMapView.scale, userPrefs.distanceUnit)
                mapControlButtons()
            }
        }

        // Surface a "Fly UAS here" action in the radial menu only when a
        // drone is actually connected — keeps the menu clean for users
        // who never touch a UAS.
        val uasConnected = droneState.isConnected()
        RadialMenu(
            visible = radialAnchor != null,
            anchor = radialAnchor ?: Offset.Zero,
            actions = buildList {
                add(RadialAction("drop", Icons.Filled.Place, "Drop Marker"))
                add(RadialAction("measure", Icons.Filled.Straighten, "Measure"))
                // "Navigate" removed — Android has no route-planning /
                // turn-by-turn engine yet (iOS executeNavigate rides
                // routePlanningService). Re-add when that engine lands;
                // an action that does nothing is worse than no action.
                add(RadialAction("layers", Icons.Filled.Layers, "Layers"))
                add(RadialAction("copy", Icons.Filled.LocationOn, "Copy Coords"))
                if (uasConnected) {
                    // Ground/surface vehicles drive rather than fly — swap
                    // the verb so the menu reads naturally for a UGV/USV.
                    val isGround = droneState.vehicleClass ==
                        soy.engindearing.omnitak.mobile.data.uas.VehicleClass.GROUND ||
                        droneState.vehicleClass ==
                        soy.engindearing.omnitak.mobile.data.uas.VehicleClass.SURFACE
                    val goVerb = if (isGround) "Drive Here" else "Fly UAS Here"
                    add(RadialAction("uas_fly_here", Icons.Filled.FlightTakeoff, goVerb))
                    add(RadialAction("uas_waypoint", Icons.Filled.AddLocation, "Add Waypoint"))
                    add(RadialAction("uas_orbit", Icons.Filled.Refresh, "Orbit Here"))
                    add(RadialAction("uas_circle", Icons.Filled.RadioButtonUnchecked, "Circle Mission"))
                    add(RadialAction("uas_survey", Icons.Filled.GridOn, "Survey Area"))
                }
                add(RadialAction("center", Icons.Filled.Explore, "Center"))
                add(RadialAction("add", Icons.Filled.Add, "Add"))
                // Plugin-contributed radial actions (none from the bundled
                // ADS-B plugin; exercised by the probe plugin + unit tests).
                app.pluginHost.radialActions.forEach { r ->
                    add(RadialAction(r.action.id, r.action.icon, r.action.label))
                }
            },
            onSelect = { action ->
                val ll = radialLatLng
                radialAnchor = null
                radialLatLng = null
                when (action.id) {
                    "drop" -> if (ll != null) markerSheetLatLng = ll
                    // "Add" = quick-add at the long-press point — same
                    // marker-creation sheet as Drop (GAP-052 parity with
                    // iOS RadialMenuActionExecutor).
                    "add" -> if (ll != null) markerSheetLatLng = ll
                    "layers" -> layersSheetOpen = true
                    "measure" -> {
                        // Enter measure mode seeded with the long-press
                        // point — matches iOS executeMeasure.
                        startTool(MapTool.MEASURE)
                        measurementActive = true
                        measurementPoints = ll?.let { listOf(it) } ?: emptyList()
                        toast(Loc.t("map.toast.measure"))
                    }
                    "copy" -> if (ll != null) {
                        val coord = soy.engindearing.omnitak.mobile.data.CoordFormatter
                            .position(ll.latitude, ll.longitude, userPrefs.coordFormat)
                        // Issue #92 — verified platform write; the toast
                        // only claims "Copied" when the clip read back
                        // intact, so an OEM-side silent drop reports
                        // failure instead of lying to the operator.
                        if (soy.engindearing.omnitak.mobile.data.CoordClipboard.copy(appContext, coord)) {
                            toast(Loc.t("map.toast.copied", coord))
                        } else {
                            toast(Loc.t("map.toast.copyFailed"))
                        }
                    }
                    "center" -> if (ll != null) {
                        panTarget = ll
                        panTargetTick += 1
                        if (followMeActive) mutatePref { it.copy(followMeActive = false) }
                        toast(
                            Loc.t(
                                "map.toast.panning",
                                soy.engindearing.omnitak.mobile.data.CoordFormatter
                                    .position(ll.latitude, ll.longitude, userPrefs.coordFormat),
                            )
                        )
                    }
                    "uas_fly_here" -> if (ll != null) {
                        // MAV_CMD_DO_REPOSITION at the operator's cruise
                        // altitude, after a TAK Terrain safety check.
                        // Result is surfaced as a toast — blocked
                        // commands include the exact clearance number
                        // so the operator knows what to change.
                        scope.launch {
                            val result = uas.flyTo(ll.latitude, ll.longitude)
                            val msg = when (result) {
                                is soy.engindearing.omnitak.mobile.domain.UASManager.FlyHereResult.Sent ->
                                    soy.engindearing.omnitak.mobile.data.CoordFormatter
                                        .position(ll.latitude, ll.longitude, userPrefs.coordFormat)
                                        .let { coordText ->
                                            if (result.clearance != null)
                                                "UAS → $coordText " +
                                                    "(${result.targetMsl.toInt()}m MSL, ${result.clearance.toInt()}m AGL)"
                                            else
                                                "UAS → $coordText (${result.targetMsl.toInt()}m MSL)"
                                        }
                                is soy.engindearing.omnitak.mobile.domain.UASManager.FlyHereResult.WouldHitTerrain ->
                                    "BLOCKED: target ${result.targetMsl.toInt()}m would clip terrain at " +
                                        "${result.terrainMsl.toInt()}m (clearance ${result.clearance.toInt()}m). Raise cruise alt."
                                is soy.engindearing.omnitak.mobile.domain.UASManager.FlyHereResult.OutsideGeofence ->
                                    "BLOCKED: ${result.distanceFromHome.toInt()} m from home — exceeds ${result.maxAllowed} m geofence"
                                soy.engindearing.omnitak.mobile.domain.UASManager.FlyHereResult.NoGpsFix ->
                                    Loc.t("uas.noGpsFix")
                                soy.engindearing.omnitak.mobile.domain.UASManager.FlyHereResult.NotConnected ->
                                    "UAS link down — reconnect first"
                            }
                            toast(msg)
                        }
                    }
                    "uas_waypoint" -> if (ll != null) {
                        // Seed the mission with this waypoint AND enter
                        // missionMode so further taps keep dropping pins.
                        uas.missionStore.addWaypoint(ll.latitude, ll.longitude)
                        missionMode = true
                        toast("WP${mission.waypoints.size + 1} dropped — tap more or hit Upload")
                    }
                    "uas_orbit" -> if (ll != null && cruiseAltitudeReady()) {
                        // MAV_CMD_DO_ORBIT at cruise altitude, default 50 m radius.
                        // Fast-follow: radius slider on the orbit action.
                        scope.launch { uas.orbitPoint(ll.latitude, ll.longitude) }
                        toast(
                            "Orbiting " + soy.engindearing.omnitak.mobile.data.CoordFormatter
                                .position(ll.latitude, ll.longitude, userPrefs.coordFormat) +
                                " @ 50 m radius"
                        )
                    }
                    "uas_circle" -> if (ll != null && cruiseAltitudeReady()) {
                        // Persistent circle as a real mission upload —
                        // survives mode changes / link blips.
                        scope.launch {
                            uas.uploadCircleMission(ll.latitude, ll.longitude)
                        }
                        toast("Circle mission uploading — 12 pts @ 50 m radius")
                    }
                    "uas_survey" -> if (ll != null && cruiseAltitudeReady()) {
                        // Lawnmower over a 200 m × 200 m box centred on the
                        // tapped point. Fast-follow: box-size slider.
                        scope.launch {
                            uas.uploadSurveyMission(ll.latitude, ll.longitude)
                        }
                        toast("Survey mission uploading — 200 m box, 30 m spacing")
                    }
                    // Plugin-contributed radial actions: dispatch to the
                    // registered onSelect with the long-press coordinate.
                    // Every built-in action is wired above, so an id that
                    // isn't a plugin's is a programming error (no silent
                    // coordinate-toast stub).
                    else -> {
                        val plugin = app.pluginHost.radialActions
                            .firstOrNull { it.action.id == action.id }
                        if (plugin != null && ll != null) {
                            plugin.onSelect(
                                soy.engindearing.omnitak.plugin.PluginLatLng(
                                    ll.latitude, ll.longitude,
                                )
                            )
                        }
                    }
                }
            },
            onDismiss = {
                radialAnchor = null
                radialLatLng = null
            },
        )

        MarkerEditSheet(
            visible = markerSheetLatLng != null,
            latLng = markerSheetLatLng,
            initialCallsign = editingMarker?.callsign ?: "Marker ${contacts.size + 1}",
            initialAffiliation = editingMarker?.affiliation ?: CoTAffiliation.FRIEND,
            initialAltitude = editingMarker?.hae?.takeIf { it != 0.0 },
            initialRemarks = editingMarker?.remarks ?: "",
            // Issue #98 — re-open an existing marker on the symbol it carries.
            initialCotType = editingMarker?.type,
            initialIconsetPath = editingMarker?.iconsetPath,
            initialCourseHeading = editingMarker?.courseHeading,
            // #178 / #180 — pass the live contact so the sheet can show point
            // age + data source. Null when dropping a brand-new marker.
            contact = editingMarker,
            editing = editingMarker != null,
            onSave = { result ->
                val ll = markerSheetLatLng
                if (ll != null) {
                    val uid = editingMarker?.uid ?: "local-${System.currentTimeMillis()}"
                    val event = CoTEvent(
                        uid = uid,
                        // Issue #98 — use the picked MIL-STD symbol when the
                        // operator chose one; otherwise keep the generic
                        // per-affiliation point so the pre-icon-suite default
                        // is preserved.
                        type = result.cotType ?: "a-${result.affiliation.code}-G-U-C",
                        lat = ll.latitude,
                        lon = ll.longitude,
                        hae = result.altitudeMeters ?: 0.0,
                        callsign = result.callsign,
                        remarks = result.remarks,
                        // Issue #98 — Spot Map (or other TAK-suite) glyph. The
                        // iconset path + colour ride the wire so peers render
                        // the identical dot; null for MIL-STD picks.
                        iconsetPath = result.iconsetPath,
                        colorArgb = result.argbHex?.toLong(16)?.toInt(),
                        courseHeading = result.courseHeading ?: editingMarker?.courseHeading,
                        // #180 — operator-created marker; tag the transport as
                        // local so the detail sheet doesn't mislabel its origin.
                        source = soy.engindearing.omnitak.mobile.data.CoTSource.LOCAL,
                        // Editing a teammate's marker doesn't make it this phone's.
                        ownedHere = editingMarker?.ownedHere ?: true,
                    )
                    app.contactStore.ingest(event)
                    val verb = if (editingMarker != null) Loc.t("marker.verb.updated")
                    else Loc.t("marker.verb.saved")
                    // Broadcast the marker to every connected server so
                    // teammates actually see it — same path the FEMA
                    // palette uses. The local ingest above stands on its
                    // own for offline work; the toast tells the operator
                    // which of the two actually happened.
                    scope.launch {
                        val xml = soy.engindearing.omnitak.mobile.domain.CotBuilders
                            .rebuildEvent(
                                event,
                                destUids = emptyList(),
                                staleSecondsIfUnset = soy.engindearing.omnitak.mobile.domain.CotBuilders.MARKER_STALE_SECONDS,
                            )
                        val sent = runCatching { app.serverManager.sendCoT(xml) }
                            .getOrDefault(false)
                        // #171 — also fan the marker out over the active mesh
                        // (TAKPacketV2 on port 78) so off-grid peers see it.
                        runCatching { app.activeMeshManager.sendCoTOverMesh(event) }
                        toast(
                            if (sent) Loc.t("marker.toast.sent", verb, result.callsign)
                            else Loc.t("marker.toast.local", verb, result.callsign)
                        )
                    }
                }
                markerSheetLatLng = null
                editingMarker = null
            },
            onDelete = editingMarker?.let {
                {
                    app.contactStore.remove(it.uid)
                    // A marker this phone sent tells the team it's gone (ATAK's delete); a teammate's
                    // marker only leaves this map.
                    if (soy.engindearing.omnitak.mobile.domain.ContactStore.sentFromHere(it)) {
                        val xml = CotBuilders.buildDeleteEvent(targetUid = it.uid, targetType = it.type)
                        scope.launch { runCatching { app.serverManager.sendCoT(xml) } }
                    }
                    toast("Deleted marker “${it.callsign ?: it.uid}”")
                    markerSheetLatLng = null
                    editingMarker = null
                }
            },
            onPursueWithUas = editingMarker?.takeIf { droneState.isConnected() }?.let { mk ->
                {
                    val uid = mk.uid
                    val callsign = mk.callsign ?: uid.takeLast(6)
                    scope.launch {
                        val r = uas.startPursueContact(uid, callsign) {
                            // Re-read each tick so we track the contact as it moves.
                            val live = app.contactStore.contacts.value[uid] ?: return@startPursueContact null
                            // #249 - no time, on purpose: a contact has no age rule.
                            // Its position is its last report and a dropped marker is
                            // never repeated, so pursuing one keeps going to that point.
                            // The contact max-age setting is what removes a silent
                            // teammate.
                            soy.engindearing.omnitak.mobile.domain.FollowTargetPoint(
                                lat = live.lat,
                                lon = live.lon,
                                timeMs = null,
                            )
                        }
                        val msg = when (r) {
                            soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.Started ->
                                "Pursuing “$callsign” at ${uas.cruiseAlt.value.meters.toInt()} m above terrain"
                            soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NoGpsFix ->
                                "Contact has no position fix"
                            soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NotConnected ->
                                "UAS link down"
                            is soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.AutopilotNotSupported ->
                                "Pursue requires PX4 (autopilot=${r.autopilot ?: "unknown"})"
                            soy.engindearing.omnitak.mobile.domain.UASManager.FollowMeResult.NoAltitudeReference ->
                                "No altitude reference — pursue needs your GPS altitude or terrain data at the contact"
                        }
                        toast(msg)
                    }
                    markerSheetLatLng = null
                    editingMarker = null
                }
            },
            missionNames = editingMarker?.let { mk -> missionSubs.filter { mk.uid in it.items }.map { it.name } }.orEmpty(),
            // Data Sync: a marker made on this phone can go into a mission it may add to.
            onAddToMission = editingMarker
                ?.takeIf { mk ->
                    soy.engindearing.omnitak.mobile.domain.ContactStore.sentFromHere(mk) &&
                        missionSubs.any { it.canWrite && mk.uid !in it.items }
                }
                ?.let { mk ->
                    {
                        missionAction = MissionItemAction(
                            uid = mk.uid,
                            title = mk.callsign ?: mk.uid,
                            // Sent afresh: its time is now, and it stays on the mission's maps an hour, as a dropped marker does.
                            xml = CotBuilders.rebuildEvent(
                                mk.copy(timeIso = null, staleIso = null),
                                destUids = emptyList(),
                                staleSecondsIfUnset = CotBuilders.MARKER_STALE_SECONDS,
                            ),
                            info = soy.engindearing.omnitak.mobile.data.MissionItemInfo(
                                uid = mk.uid, type = mk.type, callsign = mk.callsign, lat = mk.lat, lon = mk.lon,
                            ),
                            remove = false,
                        )
                        markerSheetLatLng = null
                        editingMarker = null
                    }
                },
            onRemoveFromMission = editingMarker
                ?.takeIf { mk -> missionSubs.any { it.canWrite && mk.uid in it.items } }
                ?.let { mk ->
                    {
                        missionAction = MissionItemAction(
                            uid = mk.uid,
                            title = mk.callsign ?: mk.uid,
                            xml = null,
                            info = soy.engindearing.omnitak.mobile.data.MissionItemInfo(uid = mk.uid),
                            remove = true,
                        )
                        markerSheetLatLng = null
                        editingMarker = null
                    }
                },
            onDismiss = {
                markerSheetLatLng = null
                editingMarker = null
            },
        )

        if (selfMarkerEditOpen) {
            MarkerEditSheet(
                visible = true,
                latLng = effectiveSelfFix?.let { org.maplibre.android.geometry.LatLng(it.lat, it.lon) },
                initialCallsign = userPrefs.callsign,
                initialAffiliation = soy.engindearing.omnitak.mobile.data.CoTAffiliation.FRIEND,
                editing = true,
                editingSelf = true,
                initialSelfLat = effectiveSelfFix?.lat,
                initialSelfLon = effectiveSelfFix?.lon,
                onSave = { result ->
                    prefScope.launch { app.userPrefsStore.update { it.copy(callsign = result.callsign) } }
                    val newLat = result.selfLatOverride
                    val newLon = result.selfLonOverride
                    if (newLat != null && newLon != null) {
                        // #82 — push the manual position into LocationProvider so
                        // the puck, the card, and the PPLI broadcast all use it.
                        // accuracyM = NaN marks it as a manual drop (unknown CE on
                        // the wire); altitude inherits the last GPS fix's HAE.
                        app.locationProvider.setManualFix(
                            soy.engindearing.omnitak.mobile.data.SelfFix(
                                lat = newLat,
                                lon = newLon,
                                altitudeM = selfFix?.altitudeM ?: 0.0,
                                speedKmh = 0.0,
                                accuracyM = Float.NaN,
                                timeMs = System.currentTimeMillis(),
                            )
                        )
                    }
                    selfMarkerEditOpen = false
                },
                onDismiss = { selfMarkerEditOpen = false },
            )
        }

        // "Go to Coordinate" — TWD97 (7+7 / 5+5) / MGRS / Lat-Lon entry.
        if (coordEntryOpen) {
            soy.engindearing.omnitak.mobile.ui.components.CoordinateEntrySheet(
                // Reference for 5+5 TWD97: last camera centre, else self-fix.
                refLat = app.mapCameraStore.lastTargetLat ?: selfFix?.lat,
                refLon = app.mapCameraStore.lastTargetLon ?: selfFix?.lon,
                onGo = { lat, lon, drop ->
                    coordEntryOpen = false
                    panTarget = LatLng(lat, lon)
                    panTargetTick += 1
                    if (followMeActive) mutatePref { it.copy(followMeActive = false) }
                    // Honor the operator's coordinate-format pref (#3/#4),
                    // matching the radial "Add @ …" toast above.
                    val coordText = soy.engindearing.omnitak.mobile.data.CoordFormatter
                        .position(lat, lon, userPrefs.coordFormat)
                    if (drop) {
                        val uid = "local-${System.currentTimeMillis()}"
                        val event = CoTEvent(
                            uid = uid,
                            type = "a-f-G-U-C",
                            lat = lat,
                            lon = lon,
                            hae = 0.0,
                            callsign = "Marker ${contacts.size + 1}",
                            remarks = "",
                            source = soy.engindearing.omnitak.mobile.data.CoTSource.LOCAL,
                            ownedHere = true,
                        )
                        app.contactStore.ingest(event)
                        // Same broadcast contract as MarkerEditSheet —
                        // peers see the dropped marker, offline stays local.
                        scope.launch {
                            val xml = soy.engindearing.omnitak.mobile.domain.CotBuilders
                                .rebuildEvent(
                                event,
                                destUids = emptyList(),
                                staleSecondsIfUnset = soy.engindearing.omnitak.mobile.domain.CotBuilders.MARKER_STALE_SECONDS,
                            )
                            val sent = runCatching { app.serverManager.sendCoT(xml) }
                                .getOrDefault(false)
                            // #171 — fan out over the active mesh too.
                            runCatching { app.activeMeshManager.sendCoTOverMesh(event) }
                            toast(
                                if (sent) Loc.t("marker.toast.droppedSent", coordText)
                                else Loc.t("marker.toast.droppedLocal", coordText)
                            )
                        }
                    } else {
                        toast(Loc.t("map.toast.panning", coordText))
                    }
                },
                onDismiss = { coordEntryOpen = false },
            )
        }

        soy.engindearing.omnitak.mobile.ui.components.FemaMarkerPaletteSheet(
            visible = femaPaletteLatLng != null,
            latLng = femaPaletteLatLng,
            onConfirm = { picked ->
                val ll = femaPaletteLatLng
                if (ll != null) {
                    val uid = "local-fema-${System.currentTimeMillis()}"
                    app.contactStore.ingest(
                        soy.engindearing.omnitak.mobile.data.CoTEvent(
                            uid = uid,
                            type = picked.icon.cotType,
                            lat = ll.latitude,
                            lon = ll.longitude,
                            hae = 0.0,
                            callsign = picked.name,
                            remarks = picked.remarks,
                            iconsetPath = picked.icon.iconsetPath,
                            source = soy.engindearing.omnitak.mobile.data.CoTSource.LOCAL,
                            ownedHere = true,
                        )
                    )
                    // Broadcast to every enabled server so peers with the
                    // FEMA catalog see the right glyph; receivers without
                    // it fall back to the friendly-installation render
                    // ATAK/iTAK does for `a-f-G-I-*`.
                    val femaEvent = soy.engindearing.omnitak.mobile.data.CoTEvent(
                        uid = uid,
                        type = picked.icon.cotType,
                        lat = ll.latitude,
                        lon = ll.longitude,
                        callsign = picked.name,
                        remarks = picked.remarks,
                        iconsetPath = picked.icon.iconsetPath,
                    )
                    scope.launch {
                        val xml = soy.engindearing.omnitak.mobile.domain.CotBuilders
                            .rebuildEvent(
                                femaEvent,
                                destUids = emptyList(),
                                staleSecondsIfUnset = soy.engindearing.omnitak.mobile.domain.CotBuilders.MARKER_STALE_SECONDS,
                            )
                        runCatching { app.serverManager.sendCoT(xml) }
                        // #171 — fan the FEMA marker out over the active mesh
                        // (TAKPacketV2 carries the iconset so peers render it).
                        runCatching { app.activeMeshManager.sendCoTOverMesh(femaEvent) }
                    }
                    toast("Dropped ${picked.icon.label} “${picked.name}”")
                }
                femaPaletteLatLng = null
            },
            onDismiss = { femaPaletteLatLng = null },
        )

        if (drawingPickerOpen) {
            DrawingKindPicker(
                onPick = { kind ->
                    drawingPickerOpen = false
                    startTool(MapTool.DRAWING)
                    drawingKind = kind
                    drawingPoints = emptyList()
                    toast("Drawing ${kind.name.lowercase()} — tap to add points")
                },
                onDismiss = { drawingPickerOpen = false },
            )
        }

        // Issue #76 — edit / move / delete sheet for a tapped drawing. Resolves
        // the live drawing each recomposition so an external change (lasso
        // delete) closes the sheet instead of editing a ghost.
        val selectedDrawing = selectedDrawingId?.let { id -> drawings.firstOrNull { it.id == id } }
        if (selectedDrawing != null) {
            soy.engindearing.omnitak.mobile.ui.components.DrawingEditSheet(
                drawing = selectedDrawing,
                editable = ShapeXml.canSend(selectedDrawing),
                onApply = { updated ->
                    val before = app.drawingStore.drawings.value.firstOrNull { it.id == updated.id }
                    app.drawingStore.update(updated)
                    // Sent when something changed (Move saves the sheet as it is first).
                    if (before != null && before != updated) sendDrawing(updated)
                },
                onMove = {
                    movingDragged = false
                    movingDrawingId = selectedDrawing.id
                    toast("Drag the ${selectedDrawing.kind.name.lowercase()} to move it")
                },
                onDelete = {
                    app.drawingStore.remove(selectedDrawing.id)
                    sendDrawingDeleted(selectedDrawing)
                    val kind = soy.engindearing.omnitak.mobile.ui.components.kindTitle(selectedDrawing).lowercase()
                    toast(if (selectedDrawing.receivedFrom == null) "Deleted $kind" else "Removed the $kind from this map")
                },
                onDismiss = { selectedDrawingId = null },
                missionNames = missionSubs.filter { selectedDrawing.id in it.items }.map { it.name },
                // Data Sync: a shape drawn on this phone can go into a mission it may add to.
                onAddToMission = selectedDrawing
                    .takeIf { d ->
                        d.receivedFrom == null && ShapeXml.canSend(d) && missionSubs.any { it.canWrite && d.id !in it.items }
                    }
                    ?.let { d ->
                        val xml = ShapeXml.build(d)
                        if (xml == null) null else {
                            {
                                missionAction = MissionItemAction(
                                    uid = d.id,
                                    title = d.name.ifBlank { soy.engindearing.omnitak.mobile.ui.components.kindTitle(d) },
                                    xml = xml,
                                    info = soy.engindearing.omnitak.mobile.data.MissionItemInfo(
                                        uid = d.id,
                                        type = ShapeXml.typeOf(d),
                                        callsign = d.name.ifBlank { null },
                                        lat = d.points.firstOrNull()?.first,
                                        lon = d.points.firstOrNull()?.second,
                                    ),
                                    remove = false,
                                )
                            }
                        }
                    },
                onRemoveFromMission = if (missionSubs.any { it.canWrite && selectedDrawing.id in it.items }) {
                    {
                        missionAction = MissionItemAction(
                            uid = selectedDrawing.id,
                            title = selectedDrawing.name.ifBlank { soy.engindearing.omnitak.mobile.ui.components.kindTitle(selectedDrawing) },
                            xml = null,
                            info = soy.engindearing.omnitak.mobile.data.MissionItemInfo(uid = selectedDrawing.id),
                            remove = true,
                        )
                    }
                } else null,
            )
        }

        // Data Sync: pick the mission a marker or shape goes into, or comes out of.
        missionAction?.let { action ->
            val targets = missionSubs.filter { it.canWrite && (action.uid in it.items) == action.remove }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { missionAction = null },
                title = {
                    androidx.compose.material3.Text(Loc.t(if (action.remove) "mission.removeFrom.title" else "mission.add.title", action.title))
                },
                text = {
                    Column {
                        targets.forEach { target ->
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    missionAction = null
                                    scope.launch {
                                        if (action.remove) {
                                            app.missionSubscriptions.removeItem(target.serverId, target.name, action.uid).fold(
                                                onSuccess = { toast(Loc.t("mission.removed", target.name)) },
                                                onFailure = { toast(Loc.t("mission.remove.failed", it.message ?: it.javaClass.simpleName)) },
                                            )
                                        } else {
                                            val sent = action.xml != null && app.missionSubscriptions
                                                .addItem(target.serverId, target.name, action.uid, action.xml, action.info)
                                            toast(
                                                if (sent) Loc.t("mission.add.done", target.name)
                                                else Loc.t("mission.add.notSent", target.serverName),
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                androidx.compose.material3.Text("${target.name} · ${target.serverName}", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { missionAction = null }) { androidx.compose.material3.Text(Loc.t("common.cancel")) }
                },
            )
        }

        // The top-left corner under the status strip: the tool banners (Drawing, Measure, Range
        // rings) and the compass. A banner takes the top of the corner and the compass sits under
        // it, so one is never drawn on the other; with no banner the compass is where it always
        // was. One column, so the layout does the stacking whatever height a banner has: a large
        // font or a long range ring list wraps the banner onto more lines.
        //
        // Issue #96 — the compass floats here, shows the live bearing and snaps the map to north
        // when tapped. The MapLibre built-in compass is at top-end (issue #81) and disappears when
        // north-up; this one is always visible and provides the manual snap action.
        val bannerShowing = drawingKind != null || measurementActive || rangeRingsActive
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                // Measured from the safe area, like the ATAKStatusBar above it.
                .mapSafeAreaPadding()
                .padding(top = MapOrnamentLayout.TOP_CHROME_DP.dp),
        ) {
            // A geofence alert (#155) takes the top of the corner while it shows, and everything under
            // it moves down by its height, so it never covers a tool banner or the compass.
            GeofenceBannerHost(
                service = app.geofenceService,
                onOpen = ::openGeofences,
                onHeightPx = { geofenceBannerHeightPx.intValue = it },
            )

            if (drawingKind != null) {
                DrawingOverlay(
                    kind = drawingKind!!,
                    pointCount = drawingPoints.size,
                    onUndo = {
                        if (drawingPoints.isNotEmpty()) {
                            drawingPoints = drawingPoints.dropLast(1)
                        }
                    },
                    onCancel = ::endDrawing,
                    onFinish = {
                        val minPts = when (drawingKind!!) {
                            DrawingKind.LINE -> 2
                            DrawingKind.POLYGON -> 3
                            DrawingKind.CIRCLE -> 2
                        }
                        if (drawingPoints.size >= minPts) {
                            val drawing = Drawing(
                                // The uid it goes to the team under: unique across every device.
                                id = java.util.UUID.randomUUID().toString(),
                                kind = drawingKind!!,
                                points = drawingPoints.map { it.latitude to it.longitude },
                            )
                            app.drawingStore.add(drawing)
                            sendDrawing(drawing)
                            toast("Saved ${drawingKind!!.name.lowercase()}")
                        } else {
                            toast("Need at least $minPts points")
                        }
                        drawingKind = null
                        drawingPoints = emptyList()
                    },
                )
            }

            if (measurementActive) {
                MeasurementOverlay(
                    points = measurementPoints,
                    unit = userPrefs.distanceUnit,
                    onUndo = {
                        if (measurementPoints.isNotEmpty()) {
                            measurementPoints = measurementPoints.dropLast(1)
                        }
                    },
                    onClose = ::endMeasure,
                )
            }

            if (rangeRingsActive) {
                RangeRingsOverlay(
                    center = rangeRingCenter,
                    distancesMeters = soy.engindearing.omnitak.mobile.data.rangebearing.RangeRings.DEFAULT_DISTANCES_M,
                    onClear = { rangeRingCenter = null },
                    onClose = ::endRangeRings,
                )
            }

            CompassOverlay(
                bearingDeg = currentBearing,
                onTapToNorth = {
                    if (userPrefs.northUpLocked) {
                        // Already locked — snap is automatic; just a no-op tap.
                    } else {
                        snapNorthTick++
                    }
                },
                modifier = Modifier.padding(
                    start = 12.dp,
                    top = MapOrnamentLayout.compassTopGapDp(bannerShowing).dp,
                ),
            )
        }

        if (geofenceSheetOpen) {
            GeofenceSheetHost(
                app = app,
                drawings = drawings,
                mapCenter = geofenceMapCenter,
                distanceUnit = userPrefs.distanceUnit,
                coordFormat = userPrefs.coordFormat,
                onSave = { geofence ->
                    app.geofenceStore.add(geofence)
                    // The channel the alerts go through exists from now on, so the operator can see it
                    // (and silence it) in the system settings before the first alert comes.
                    GeofenceNotifier.ensureChannel(app)
                    askForNotificationsIfNeeded()
                    // Saving closes the sheet, so the new geofence is the first thing seen on the map.
                    geofenceSheetOpen = false
                },
                onShowOnMap = { geofence ->
                    val bounds = GeofenceFraming.boundsOf(geofence)
                    geofenceSheetOpen = false
                    if (bounds != null) {
                        // An operator's own camera move: the first fix of a first run must not undo it.
                        RetainedMapView.firstFix.operatorMovedCamera()
                        // The whole zone, not just its middle.
                        frameBounds = bounds
                        frameBoundsTick += 1
                        if (followMeActive) mutatePref { it.copy(followMeActive = false) }
                    }
                },
                onDismiss = { geofenceSheetOpen = false },
            )
        }

        if (layersSheetOpen) {
            LayersDialog(
                gridEnabled = gridEnabled,
                drawingsVisible = drawingsVisible,
                aircraftVisible = aircraftVisible,
                contactsVisible = contactsVisible,
                callsignCardVisible = callsignCardVisible,
                selfMarkerVisible = selfMarkerVisible,
                meshNodesVisible = meshNodesVisible,
                meshPairedVisible = meshPairedVisible,
                map3dEnabled = map3dEnabled,
                onToggleGrid = { v -> mutatePref { it.copy(gridEnabled = v) } },
                onToggleDrawings = { v -> mutatePref { it.copy(drawingsVisible = v) } },
                onToggleAircraft = { v -> mutatePref { it.copy(aircraftVisible = v) } },
                onToggleContacts = { v -> mutatePref { it.copy(contactsVisible = v) } },
                onToggleCallsignCard = { v -> mutatePref { it.copy(callsignCardVisible = v) } },
                onToggleSelfMarker = { v -> mutatePref { it.copy(selfMarkerVisible = v) } },
                onToggleMeshPaired = { v ->
                    mutatePref { it.copy(meshPairedNodesVisible = v) }
                },
                onToggleMeshNodes = { v ->
                    scope.launch { app.userPrefsStore.setMeshNodesLayerVisible(v) }
                },
                onToggle3d = { v -> mutatePref { it.copy(map3dEnabled = v) } },
                onOpenOfflineMaps = {
                    layersSheetOpen = false
                    offlineMapsOpen = true
                },
                onDismiss = { layersSheetOpen = false },
            )
        }

        // #120 — offline map download. The default region is the current
        // viewport (read from the live map projection); null until the map
        // is ready, which the sheet handles gracefully.
        if (offlineMapsOpen) {
            val viewportBbox = remember(offlineMapsOpen) {
                mapboxMap?.projection?.visibleRegion?.latLngBounds?.let { b ->
                    soy.engindearing.omnitak.mobile.data.offline.BoundingBox(
                        north = b.getLatNorth(), south = b.getLatSouth(),
                        east = b.getLonEast(), west = b.getLonWest(),
                    )
                }
            }
            soy.engindearing.omnitak.mobile.ui.components.OfflineMapsSheet(
                initialBbox = viewportBbox,
                provider = userPrefs.mapProvider,
                customTileUrl = userPrefs.customTileUrl,
                onDismiss = { offlineMapsOpen = false },
            )
        }

        // #154 — military report entry. The report drops as a CoT point at the
        // operator's position (the location grid prefills from it, editable),
        // ingests locally so it shows on the map, and broadcasts over the active
        // TAK connection via MilitaryReportCoT.buildReportEvent — the same
        // local-ingest + sendCoT path the marker drop uses.
        if (reportsSheetOpen) {
            val rptPos = effectiveSelfFix?.let { LatLng(it.lat, it.lon) }
                ?: cameraTarget ?: selfFix?.let { LatLng(it.lat, it.lon) }
            val defaultGrid = rptPos?.let {
                soy.engindearing.omnitak.mobile.data.CoordFormatter
                    .position(it.latitude, it.longitude, userPrefs.coordFormat)
            } ?: ""
            soy.engindearing.omnitak.mobile.ui.components.MilitaryReportSheet(
                defaultLocationGrid = defaultGrid,
                onSend = { result ->
                    val pos = rptPos ?: FALLBACK_GLOBAL_VIEW
                    val uid = "report-${result.type.name.lowercase()}-${java.util.UUID.randomUUID()}"
                    val event = soy.engindearing.omnitak.mobile.data.CoTEvent(
                        uid = uid,
                        type = result.type.cot,
                        lat = pos.latitude,
                        lon = pos.longitude,
                        callsign = result.type.name,
                        remarks = result.reportText,
                        source = soy.engindearing.omnitak.mobile.data.CoTSource.LOCAL,
                        ownedHere = true,
                    )
                    app.contactStore.ingest(event)
                    reportsSheetOpen = false
                    scope.launch {
                        val xml = soy.engindearing.omnitak.mobile.data.military.MilitaryReportCoT
                            .buildReportEvent(
                                uid = uid,
                                type = result.type,
                                senderCallsign = userPrefs.callsign,
                                lat = pos.latitude,
                                lon = pos.longitude,
                                reportText = result.reportText,
                            )
                        val sent = runCatching { app.serverManager.sendCoT(xml) }.getOrDefault(false)
                        // #171 — fan the report marker out over the active mesh too.
                        runCatching { app.activeMeshManager.sendCoTOverMesh(event) }
                        toast(
                            if (sent) "${result.type.name} sent to server"
                            else "${result.type.name} saved — local only (no server)",
                        )
                    }
                },
                onDismiss = { reportsSheetOpen = false },
            )
        }

        if (teamsPanelOpen) {
            val agingNowMs by app.contactAging.nowMs.collectAsState()
            ContactsPanel(
                contacts = contacts.values.filterNot { agingState.isHidden(it.uid) },
                // #215: the contacts the map is not showing, with the setting they were decided with.
                notHeardFrom = contacts.values.filter { agingState.isHidden(it.uid) },
                maxAgeMinutes = agingState.maxAgeMinutes,
                nowMs = agingNowMs,
                onSelect = { c ->
                    panTarget = LatLng(c.lat, c.lon)
                    panTargetTick += 1
                    if (followMeActive) mutatePref { it.copy(followMeActive = false) }
                    teamsPanelOpen = false
                    toast("Panning to ${c.callsign ?: c.uid}")
                },
                onDismiss = { teamsPanelOpen = false },
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .mapSafeAreaPadding()
                .liftAboveToolbar(toolbarClearance, 0f),
        )
    }
}

private fun buildInProgressDrawing(kind: DrawingKind?, points: List<LatLng>): List<Drawing> {
    if (kind == null || points.isEmpty()) return emptyList()
    return listOf(
        Drawing(
            id = "__in_progress__",
            kind = kind,
            points = points.map { it.latitude to it.longitude },
            colorHex = "#FFC107",  // amber while drafting
        )
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DrawingKindPicker(
    onPick: (DrawingKind) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = soy.engindearing.omnitak.mobile.ui.theme.TacticalSurface,
        title = { androidx.compose.material3.Text("Drawing tool", color = MaterialTheme.colorScheme.onBackground) },
        text = {
            androidx.compose.foundation.layout.Column {
                listOf(
                    DrawingKind.LINE to "Line — connected segments",
                    DrawingKind.POLYGON to "Polygon — closed shape",
                    DrawingKind.CIRCLE to "Circle — center + edge",
                ).forEach { (kind, label) ->
                    androidx.compose.material3.TextButton(
                        onClick = { onPick(kind) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        androidx.compose.material3.Text(
                            label,
                            color = TacticalAccent,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                androidx.compose.material3.Text("Cancel", color = TacticalAccent)
            }
        },
    )
}

@Composable
private fun DrawingOverlay(
    kind: DrawingKind,
    pointCount: Int,
    onUndo: () -> Unit,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(TacticalBackground.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            "${kind.name.lowercase().replaceFirstChar { it.uppercase() }} · $pointCount pt",
            color = TacticalAccent,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            // The readout gets the width the buttons leave, never the other way round: on a narrow
            // phone with a large font Save was pushed off the end of the banner.
            modifier = Modifier.weight(1f, fill = false),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.material3.TextButton(onClick = onUndo, enabled = pointCount > 0) {
            androidx.compose.material3.Text("Undo", color = TacticalAccent)
        }
        androidx.compose.material3.TextButton(onClick = onCancel) {
            androidx.compose.material3.Text("Cancel", color = TacticalAccent)
        }
        androidx.compose.material3.TextButton(onClick = onFinish) {
            androidx.compose.material3.Text("Save", color = TacticalAccent)
        }
    }
}

@Composable
private fun MeasurementOverlay(
    points: List<LatLng>,
    unit: DistanceUnit,
    onUndo: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var totalMeters = 0.0
    for (i in 1 until points.size) {
        totalMeters += GeoMath.haversineMeters(
            points[i - 1].latitude, points[i - 1].longitude,
            points[i].latitude, points[i].longitude,
        )
    }
    val bearing = if (points.size >= 2) {
        val a = points[points.size - 2]
        val b = points[points.size - 1]
        GeoMath.bearingDegrees(a.latitude, a.longitude, b.latitude, b.longitude)
    } else null

    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(TacticalBackground.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            buildString {
                append("${points.size} pt · ")
                append(GeoMath.formatDistance(totalMeters, unit))
                if (bearing != null) append(" · ${GeoMath.formatBearing(bearing)}")
            },
            color = TacticalAccent,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            // The readout gets the width the buttons leave, never the other way round.
            modifier = Modifier.weight(1f, fill = false),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.material3.TextButton(onClick = onUndo, enabled = points.isNotEmpty()) {
            androidx.compose.material3.Text("Undo", color = TacticalAccent)
        }
        androidx.compose.material3.TextButton(onClick = onClose) {
            androidx.compose.material3.Text("Done", color = TacticalAccent)
        }
    }
}

/** #152 — concentric range rings around [center] as transient native LINE
 *  drawings (no fill). Delegates to [RangeRings] (unit-tested); these never
 *  touch the drawing store, they ride the drawing renderer so they paint on the
 *  GL-buggy Adreno/Mali drivers like every other shape. */
private fun buildRangeRingDrawings(center: LatLng?): List<Drawing> =
    center?.let {
        soy.engindearing.omnitak.mobile.data.rangebearing.RangeRings
            .ringDrawings(it.latitude, it.longitude)
    } ?: emptyList()

/**
 * #152 — range-rings HUD. Mirrors [MeasurementOverlay]: a translucent readout
 * pinned top-start with the center fix + ring legend, a Clear (re-place center)
 * and a Done (exit tool) action.
 */
@Composable
private fun RangeRingsOverlay(
    center: LatLng?,
    distancesMeters: List<Double>,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(TacticalBackground.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            if (center == null) {
                "Range rings · tap map to set center"
            } else {
                "Rings ${"%.5f".format(center.latitude)}, ${"%.5f".format(center.longitude)} · " +
                    distancesMeters.joinToString(" · ") {
                        soy.engindearing.omnitak.mobile.data.rangebearing.RangeRings.label(it)
                    }
            },
            color = TacticalAccent,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            // The ring summary is long. Without a weight it took the whole
            // row on a phone and left Clear and Done no width at all, so the
            // tool could not be closed from its own banner.
            modifier = Modifier.weight(1f, fill = false),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.material3.TextButton(onClick = onClear, enabled = center != null) {
            androidx.compose.material3.Text("Clear", color = TacticalAccent)
        }
        androidx.compose.material3.TextButton(onClick = onClose) {
            androidx.compose.material3.Text("Done", color = TacticalAccent)
        }
    }
}

/**
 * The geofence sheet with what it reads from the app. Its own composable, so the alerts and the
 * positions that change the "who is inside" lines recompose the sheet and not the map screen.
 */
@Composable
private fun GeofenceSheetHost(
    app: OmniTAKApp,
    drawings: List<Drawing>,
    mapCenter: LatLon?,
    distanceUnit: DistanceUnit,
    coordFormat: soy.engindearing.omnitak.mobile.data.CoordFormat,
    onSave: (soy.engindearing.omnitak.mobile.data.geofence.Geofence) -> Unit,
    onShowOnMap: (soy.engindearing.omnitak.mobile.data.geofence.Geofence) -> Unit,
    onDismiss: () -> Unit,
) {
    val geofences by app.geofenceStore.geofences.collectAsState()
    val events by app.geofenceStore.events.collectAsState()
    val occupancy by app.geofenceService.occupancy.collectAsState()
    GeofenceSheet(
        geofences = geofences,
        occupancy = occupancy,
        events = events,
        drawings = drawings,
        mapCenter = mapCenter,
        distanceUnit = distanceUnit,
        coordFormat = coordFormat,
        onSave = onSave,
        onSetActive = { id, active -> app.geofenceStore.setActive(id, active) },
        onDelete = { id -> app.geofenceStore.remove(id) },
        onShowOnMap = onShowOnMap,
        onClearEvents = { app.geofenceStore.clearEvents() },
        onDismiss = onDismiss,
    )
}

private fun timeLabel(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

/**
 * Standard tactical map control button — translucent dark disc with a
 * tactical-accent glyph. Used for zoom +/− and center-on-me; sized to
 * the same 48dp pip so the column reads as a single control stack.
 */
@Composable
private fun MapControlFab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(TacticalBackground.copy(alpha = 0.9f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint)
    }
}

/** Data Sync: a marker or shape on its way into a mission ([remove] false, with its CoT) or out of one. */
private data class MissionItemAction(
    val uid: String,
    val title: String,
    val xml: String?,
    val info: soy.engindearing.omnitak.mobile.data.MissionItemInfo,
    val remove: Boolean,
)
