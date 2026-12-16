package soy.engindearing.omnitak.mobile.ui.navigation

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.graphics.Color
import soy.engindearing.omnitak.mobile.domain.ConnectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.data.ScreenRotation
import soy.engindearing.omnitak.mobile.data.UserPrefs
import soy.engindearing.omnitak.mobile.domain.LassoSelectionService
import soy.engindearing.omnitak.mobile.ui.components.BarCommand
import soy.engindearing.omnitak.mobile.ui.components.BarItem
import soy.engindearing.omnitak.mobile.ui.components.BarKind
import soy.engindearing.omnitak.mobile.ui.components.CustomToolbar
import soy.engindearing.omnitak.mobile.ui.components.MapOrnamentLayout
import soy.engindearing.omnitak.mobile.ui.components.OnRequest
import soy.engindearing.omnitak.mobile.ui.components.ToolbarAddPalette
import soy.engindearing.omnitak.mobile.ui.components.ToolbarCatalog
import soy.engindearing.omnitak.mobile.ui.components.ToolbarEditBus
import soy.engindearing.omnitak.mobile.ui.components.ToolsLauncherSheet
import soy.engindearing.omnitak.mobile.ui.components.mapSafeAreaPx
import soy.engindearing.omnitak.mobile.ui.screens.AboutScreen
import soy.engindearing.omnitak.mobile.ui.screens.AddServerScreen
import soy.engindearing.omnitak.mobile.ui.screens.ChatScreen
import soy.engindearing.omnitak.mobile.ui.screens.EnrollServerScreen
import soy.engindearing.omnitak.mobile.ui.screens.ImportPreviewDialog
import soy.engindearing.omnitak.mobile.ui.screens.MapScreen
import soy.engindearing.omnitak.mobile.ui.screens.MeshDeviceSettingsScreen
import soy.engindearing.omnitak.mobile.ui.screens.MeshTopologyScreen
import soy.engindearing.omnitak.mobile.ui.screens.MeshtasticScreen
import soy.engindearing.omnitak.mobile.ui.screens.ProfilesScreen
import soy.engindearing.omnitak.mobile.ui.screens.ServersScreen
import soy.engindearing.omnitak.mobile.ui.screens.SettingsScreen
import soy.engindearing.omnitak.mobile.ui.screens.UASScreen

@Composable
fun AppNav() {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    val prefs by app.userPrefsStore.prefs.collectAsState(initial = UserPrefs())
    val scope = rememberCoroutineScope()

    // Issue #97 — keep-screen-on, hoisted to the single-Activity / NavHost
    // scope. AppNav hosts every destination, so applying FLAG_KEEP_SCREEN_ON
    // here keeps the screen awake no matter which tab is showing (map, chat,
    // ONVIF camera, mesh topology, …) for as long as OmniTAK is foreground —
    // the acceptance bar in #97. A previous attempt scoped this to MapScreen's
    // own DisposableEffect, so the flag was torn down the instant the operator
    // left the map (the reported failure mode, relocated). FLAG_KEEP_SCREEN_ON
    // is a window flag that the framework stops honoring while backgrounded, so
    // foreground-only behavior is preserved for free; no WakeLock needed.
    //
    // The Compose context under enableEdgeToEdge + MaterialTheme is a
    // ContextThemeWrapper, not the Activity, so walk the ContextWrapper chain
    // to the real window. `decorView.keepScreenOn` is a belt-and-suspenders
    // path that does not depend on resolving the Activity at all.
    val keepScreenOn = prefs.keepScreenOn
    val appNavContext = LocalContext.current
    DisposableEffect(keepScreenOn) {
        val window = appNavContext.findActivity()?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.decorView?.keepScreenOn = true
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.decorView?.keepScreenOn = false
        }
        onDispose {
            // Only fires when AppNav itself leaves composition (process /
            // Activity teardown) — not on tab changes — so the flag persists
            // across navigation while the setting is on.
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.decorView?.keepScreenOn = false
        }
    }

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    var showToolsLauncher by remember { mutableStateOf(false) }
    var showAddPalette by remember { mutableStateOf(false) }
    var showKmlOverlays by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    // Auto-hide toolbar (map tab only, default on) — favors map real
    // estate. Shows on entering the map tab, hides after 3s; tapping the
    // reveal strip at the bottom edge (added below, over the map content)
    // bumps revealTrigger to show it again for another 3s. Every other
    // tab always shows the toolbar unconditionally — it's the only way to
    // navigate elsewhere, so hiding it there would strand the operator.
    var toolbarVisible by remember { mutableStateOf(true) }
    var revealTrigger by remember { mutableIntStateOf(0) }
    val autoHideActive = prefs.autoHideToolbar && currentRoute == "map"

    // How far the floating toolbar reaches up from the safe area's bottom edge while it is on
    // screen over the map (its tip, a larger font and the edit header all make it taller), 0
    // otherwise. The map lifts its bottom controls above it, so none is drawn under the toolbar
    // or its tip. Handed to the map through a State, so the graph below does not capture a value
    // that changes every time the toolbar comes and goes; the map reads it outside composition.
    var toolbarHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    val safeBottomPx = mapSafeAreaPx().bottom
    val toolbarOccupiedDp = rememberUpdatedState(
        if (currentRoute == "map" && toolbarVisible) {
            MapOrnamentLayout.toolbarOccupiedDp(toolbarHeightPx, safeBottomPx, density)
        } else {
            0
        },
    )
    LaunchedEffect(autoHideActive, editing, revealTrigger) {
        if (autoHideActive && !editing) {
            toolbarVisible = true
            delay(3_000)
            toolbarVisible = false
        } else {
            // Off the map tab, feature disabled, or mid-customize edit —
            // always visible, no hide timer.
            toolbarVisible = true
        }
    }

    fun navigateTo(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Working copy of the bar layout. Edits mutate this live (smooth, no
    // DataStore churn); we persist on Done / add / reset. While not editing
    // it tracks the saved config.
    val savedIds = prefs.toolbarItemIds.ifEmpty { ToolbarCatalog.defaultIds }
    val workingIds = remember { mutableStateListOf<String>() }
    LaunchedEffect(savedIds, editing) {
        if (!editing) {
            workingIds.clear()
            workingIds.addAll(savedIds)
        }
    }

    fun persistToolbar() {
        scope.launch { app.userPrefsStore.setToolbarItemIds(workingIds.toList()) }
    }

    fun enterEdit() {
        scope.launch { app.userPrefsStore.setToolbarCoachmarkSeen(true) }
        editing = true
    }

    // #173 follow-up — a mesh-chat notification tap publishes a conversation
    // id to OmniTAKApp.pendingChatConversation; open that thread, then clear
    // the flag so a recomposition doesn't re-navigate.
    val pendingChat by app.pendingChatConversation.collectAsState()
    LaunchedEffect(pendingChat) {
        val convoId = pendingChat ?: return@LaunchedEffect
        navigateTo("chat?convoId=$convoId")
        app.pendingChatConversation.value = null
    }

    // Settings / Tools popup can request edit mode from another screen. The
    // request is taken here, so an Activity rebuilt later does not put the bar
    // back into edit mode by itself.
    OnRequest(ToolbarEditBus.edit) {
        navigateTo("map")
        editing = true
    }

    // DEBUG: auto-import a KML/KMZ staged in filesDir/import/ (mirrors the
    // DataPackageBootstrap sideload) so the real on-device import + render
    // path can be exercised with large files without the document picker.
    LaunchedEffect(Unit) {
        val debuggable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable && app.kmlOverlayStore.overlays.value.isEmpty()) {
            val ext = java.io.File(app.getExternalFilesDir(null) ?: app.filesDir, "import")
            val intl = java.io.File(app.filesDir, "import")
            val candidates = (ext.listFiles()?.toList() ?: emptyList()) +
                (intl.listFiles()?.toList() ?: emptyList())
            val kml = candidates.firstOrNull { it.extension.lowercase() in listOf("kml", "kmz") }
            if (kml != null) {
                app.kmlOverlayStore.importKml(kml, kml.name)
                app.kmlOverlayStore.overlays.value.lastOrNull()?.let {
                    soy.engindearing.omnitak.mobile.ui.components.KmlOverlayEvents.requestZoom(it)
                }
            }
        }
    }

    fun dispatch(item: BarItem) {
        when (val kind = item.kind) {
            is BarKind.Destination -> navigateTo(kind.route)
            is BarKind.Command -> when (kind.command) {
                BarCommand.TOOLS -> showToolsLauncher = true
                BarCommand.LASSO -> {
                    navigateTo("map")
                    LassoSelectionService.shared.requestActivate()
                }
                BarCommand.ENGINE_TOGGLE -> {
                    // Cycle 2D Flat → 3D Terrain → 3D Globe → 2D Flat.
                    scope.launch {
                        app.userPrefsStore.update {
                            when {
                                it.cesiumGlobeEnabled -> it.copy(cesiumGlobeEnabled = false, map3dEnabled = false)
                                it.map3dEnabled -> it.copy(map3dEnabled = false, cesiumGlobeEnabled = true)
                                else -> it.copy(map3dEnabled = true, cesiumGlobeEnabled = false)
                            }
                        }
                    }
                }
                BarCommand.ROTATION -> {
                    // #214: Auto, Portrait, Landscape, Auto. The store reads the current mode and
                    // writes the next in one edit, so two quick taps cannot both start from the
                    // same mode. MainActivity turns the screen as soon as the mode is stored.
                    scope.launch {
                        val mode = app.userPrefsStore.cycleScreenRotation()
                        // Read the screen size now, not from an earlier composition: a foldable may
                        // have been folded or unfolded since. On a screen where Android ignores a
                        // held orientation, Portrait and Landscape say so instead of promising it.
                        val ignored = ScreenRotation.requestIgnored(
                            android.os.Build.VERSION.SDK_INT,
                            appNavContext.applicationInfo.targetSdkVersion,
                            appNavContext.resources.configuration.smallestScreenWidthDp,
                        )
                        android.widget.Toast.makeText(
                            appNavContext, mode.messageFor(ignored), android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    // #214: the screen rotation shortcut is drawn with the icon and the description of the mode
    // the screen is in now; every other item is untouched.
    val barItems = ToolbarCatalog.resolve(workingIds).map { ToolbarCatalog.showing(it, prefs.screenRotation) }
    val coachmarkVisible = !prefs.toolbarCoachmarkSeen && currentRoute == "map" && !editing

    // Field feedback (PatoG, 2026-08) — the Mesh tab icon carries an
    // always-visible link-state dot so "is a radio even connected?" never
    // needs a tab visit: green = connected, amber = connecting,
    // red = failed, grey = no device.
    val meshtasticState by app.meshtastic.activeConnectionState.collectAsState()
    val meshcoreState by app.meshcore.activeConnectionState.collectAsState()
    val meshDot = when {
        meshtasticState is ConnectionState.Connected ||
            meshcoreState is ConnectionState.Connected -> Color(0xFF34C759)
        meshtasticState is ConnectionState.Connecting ||
            meshcoreState is ConnectionState.Connecting -> Color(0xFFFFCC00)
        meshtasticState is ConnectionState.Failed ||
            meshcoreState is ConnectionState.Failed -> Color(0xFFFF3B30)
        else -> Color(0xFF5A5F66)
    }

    // Hoisted so it can render in two different places without repeating
    // ten-odd parameters: reserving normal layout space in Scaffold's
    // bottomBar on every non-map screen (so it doesn't cover their
    // content), or floating as a non-space-reserving overlay on the map
    // (below) so hiding/showing it never resizes — and therefore never
    // re-layouts — the map surface underneath.
    val toolbarContent: @Composable () -> Unit = {
        CustomToolbar(
            items = barItems,
            currentRoute = currentRoute,
            editing = editing,
            coachmarkVisible = coachmarkVisible,
            canAdd = workingIds.size < ToolbarCatalog.MAX_ITEMS,
            canRemove = workingIds.size > ToolbarCatalog.MIN_ITEMS,
            statusDots = mapOf("mesh" to meshDot),
            onSelect = { dispatch(it) },
            onEnterEdit = { enterEdit() },
            onDoneEdit = {
                editing = false
                persistToolbar()
            },
            onRemove = { item ->
                val next = workingIds.toMutableList().apply { remove(item.id) }
                if (next.size >= ToolbarCatalog.MIN_ITEMS && ToolbarCatalog.hasDestination(next)) {
                    workingIds.clear()
                    workingIds.addAll(next)
                }
            },
            onReorder = { from, to ->
                if (from in workingIds.indices && to in workingIds.indices && from != to) {
                    workingIds.add(to, workingIds.removeAt(from))
                }
            },
            onAddTapped = { showAddPalette = true },
            onDismissCoachmark = {
                scope.launch { app.userPrefsStore.setToolbarCoachmarkSeen(true) }
            },
        )
    }

    Scaffold(
        bottomBar = {
            // The map route renders its own floating overlay copy below —
            // nothing here, so Scaffold reserves zero bottom inset for it
            // and the map always gets the full screen regardless of
            // toolbar visibility. Every other route keeps the normal
            // space-reserving bar so the toolbar never overlaps their
            // (non-map, potentially scrollable-to-the-bottom) content.
            if (currentRoute != "map") {
                toolbarContent()
            }
        },
    ) { inner: PaddingValues ->
        Box(Modifier.fillMaxSize()) {
        // The Scaffold's content padding: the system bars on every side, the bottom bar's
        // height at the bottom. It belongs to the routes inside the Scaffold, not to the NavHost
        // around them, because the map route is not one of them: it fills the whole window,
        // under both system bars, and lays out its own controls inside the safe area.
        // (Switching the Scaffold's insets off while the map shows would change the padding of
        // the screen that is fading out as well, and it would jump.) Read through a State so
        // the graph below does not capture a value that changes with the bottom bar.
        val screenPadding = rememberUpdatedState(inner)
        NavHost(
            navController = nav,
            startDestination = "map",
        ) {
            composable("map") {
                MapScreen(
                    onOpenTab = { route -> navigateTo(route) },
                    toolbarOccupiedDp = { toolbarOccupiedDp.value },
                )
            }
            paddedComposable("servers", screenPadding) {
                ServersScreen(
                    onAdd = { nav.navigate("servers/add") },
                    onQuickConnect = { nav.navigate("servers/enroll") },
                    onScanQr = { nav.navigate("servers/scan") },
                    onDataPackages = { nav.navigate("servers/datapackages") },
                )
            }
            paddedComposable("servers/datapackages", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.DataPackagesScreen(onBack = { nav.popBackStack() })
            }
            paddedComposable("servers/add", screenPadding) {
                AddServerScreen(onDone = { nav.popBackStack() })
            }
            paddedComposable("servers/enroll", screenPadding) {
                EnrollServerScreen(onDone = { nav.popBackStack() })
            }
            paddedComposable("servers/scan", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.ServerEnrollScanRoute(
                    onDone = { nav.popBackStack() },
                )
            }
            paddedComposable("uas", screenPadding) {
                UASScreen(onDone = { nav.popBackStack() })
            }
            paddedComposable("onvif", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.OnvifCameraScreen(onDone = { nav.popBackStack() })
            }
            paddedComposable("chat", screenPadding) { ChatScreen() }
            paddedComposable(
                route = "chat?convoId={convoId}",
                padding = screenPadding,
                arguments = listOf(
                    androidx.navigation.navArgument("convoId") {
                        type = androidx.navigation.NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { backStackEntry ->
                ChatScreen(initialConversationId = backStackEntry.arguments?.getString("convoId"))
            }
            paddedComposable("mesh", screenPadding) {
                MeshtasticScreen(
                    onOpenTopology = { nav.navigate("mesh_topology") },
                    onOpenDeviceSettings = { nav.navigate("mesh/device-settings") },
                    onOpenChannels = { nav.navigate("mesh/channels") },
                    onOpenChat = { convoId ->
                        nav.navigate("chat?convoId=$convoId") {
                            popUpTo(nav.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            paddedComposable("mesh_topology", screenPadding) {
                MeshTopologyScreen(onBack = { nav.popBackStack() })
            }
            paddedComposable("mesh/device-settings", screenPadding) {
                MeshDeviceSettingsScreen(onDone = { nav.popBackStack() })
            }
            paddedComposable("mesh/channels", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.MeshChannelShareScreen(
                    onBack = { nav.popBackStack() },
                )
            }
            paddedComposable("missionsync", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.MissionSyncScreen(onBack = { nav.popBackStack() })
            }
            paddedComposable("settings", screenPadding) {
                SettingsScreen(
                    onOpenAbout = { nav.navigate("about") },
                    onOpenDiagnostics = { nav.navigate("settings/diagnostics") },
                    onOpenPlugins = { pluginId -> nav.navigate("settings/plugin/$pluginId") },
                    onOpenPluginsList = { nav.navigate("plugins") },
                    onOpenProfiles = { nav.navigate("settings/profiles") },
                )
            }
            paddedComposable("settings/profiles", screenPadding) {
                ProfilesScreen(onBack = { nav.popBackStack() })
            }
            paddedComposable("about", screenPadding) { AboutScreen() }
            paddedComposable("settings/diagnostics", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.DiagnosticsLogScreen(onBack = { nav.popBackStack() })
            }
            // Top-level Plugins list (reads from PluginRegistry).
            paddedComposable("plugins", screenPadding) {
                soy.engindearing.omnitak.mobile.ui.screens.PluginsListScreen(
                    onBack = { nav.popBackStack() },
                    onOpenPlugin = { pluginId -> nav.navigate("settings/plugin/$pluginId") },
                )
            }
            // Per-plugin detail page (enable toggle + settingsContent), reached
            // from the Settings Plugins row or the Plugins list.
            paddedComposable(
                route = "settings/plugin/{pluginId}",
                padding = screenPadding,
                arguments = listOf(
                    androidx.navigation.navArgument("pluginId") {
                        type = androidx.navigation.NavType.StringType
                    },
                ),
            ) { backStackEntry ->
                soy.engindearing.omnitak.mobile.ui.screens.PluginDetailScreen(
                    pluginId = backStackEntry.arguments?.getString("pluginId").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            }
        }

        // Floating overlay copy of the toolbar — map route only. Sits on
        // top of the map instead of sharing layout space with it, so the
        // auto-hide animation never changes the map's measured size (that
        // resize was itself the visible "jump" — a translucent bar
        // overlapping the map at the edge reads as intentional chrome,
        // not a glitch).
        if (currentRoute == "map") {
            AnimatedVisibility(
                visible = toolbarVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it },
            ) {
                Box(Modifier.onSizeChanged { toolbarHeightPx = it.height }) { toolbarContent() }
            }
        }

        // Reveal strip — invisible tap target pinned to the bottom edge,
        // live only while the toolbar is auto-hidden. No visual affordance
        // by design: it IS the bit of extra map the feature exists to
        // reveal, so drawing a hint over it would defeat the point.
        if (autoHideActive && !toolbarVisible) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // Above the navigation bar. With three-button navigation the bar fills
                    // the bottom 48 dp, more than this strip is tall, so at the very edge
                    // it could not be tapped.
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { revealTrigger++ },
            )
        }
        }
    }

    // Tools popup.
    if (showToolsLauncher) {
        ToolsLauncherSheet(
            onDismiss = { showToolsLauncher = false },
            onLasso = {
                showToolsLauncher = false
                navigateTo("map")
                LassoSelectionService.shared.requestActivate()
            },
            onGeofences = {
                showToolsLauncher = false
                navigateTo("map")
                soy.engindearing.omnitak.mobile.ui.components.GeofenceSheetEvents.requestOpen()
            },
            onUAS = {
                showToolsLauncher = false
                nav.navigate("uas") {
                    popUpTo(nav.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                }
            },
            onOnvifCamera = {
                showToolsLauncher = false
                nav.navigate("onvif") {
                    popUpTo(nav.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                }
            },
            onCustomize = {
                showToolsLauncher = false
                navigateTo("map")
                enterEdit()
            },
            onMapOverlays = {
                showToolsLauncher = false
                navigateTo("map")
                showKmlOverlays = true
            },
            onGoToCoordinate = {
                showToolsLauncher = false
                navigateTo("map")
                soy.engindearing.omnitak.mobile.ui.components.CoordinateEntryEvents.requestOpen()
            },
            map3dEnabled = prefs.map3dEnabled,
            cesiumGlobeEnabled = prefs.cesiumGlobeEnabled,
            onToggleTerrain3D = {
                scope.launch {
                    app.userPrefsStore.update {
                        it.copy(map3dEnabled = !it.map3dEnabled, cesiumGlobeEnabled = false)
                    }
                }
            },
            onToggleGlobe = {
                scope.launch {
                    app.userPrefsStore.update { it.copy(cesiumGlobeEnabled = !it.cesiumGlobeEnabled) }
                }
            },
        )
    }

    // Add-a-shortcut palette.
    if (showAddPalette) {
        ToolbarAddPalette(
            available = ToolbarCatalog.all.filter { it.id !in workingIds },
            isFull = workingIds.size >= ToolbarCatalog.MAX_ITEMS,
            onAdd = { item ->
                if (workingIds.size < ToolbarCatalog.MAX_ITEMS && item.id !in workingIds) {
                    workingIds.add(item.id)
                    persistToolbar()
                }
            },
            onReset = {
                workingIds.clear()
                workingIds.addAll(ToolbarCatalog.defaultIds)
                persistToolbar()
                showAddPalette = false
            },
            onDismiss = { showAddPalette = false },
        )
    }

    // Map Overlays (KML/KMZ import + manage).
    if (showKmlOverlays) {
        soy.engindearing.omnitak.mobile.ui.components.KmlOverlaysSheet(
            onDismiss = { showKmlOverlays = false },
        )
    }

    // Deep-link profile import — show the same ImportPreviewDialog the
    // in-app QR scanner uses, so the user can review before applying.
    val pendingImport by app.pendingProfileImport.collectAsState()
    pendingImport?.let { candidate ->
        ImportPreviewDialog(
            profile = candidate,
            onConfirm = {
                app.pendingProfileImport.value = null
                scope.launch {
                    app.configProfileStore.saveProfile(candidate)
                    app.configProfileStore.apply(candidate)
                }
            },
            onDismiss = { app.pendingProfileImport.value = null },
        )
    }

    // Files teammates send through a server, and data packages that finished importing.
    soy.engindearing.omnitak.mobile.ui.components.DataPackageDialogs()
    // Invitations to missions, and notes about the missions this phone follows (Data Sync).
    soy.engindearing.omnitak.mobile.ui.components.MissionDialogs()
}

/**
 * A route inside the Scaffold's content padding: below the status bar, above the bottom bar,
 * clear of a navigation bar on the side. Every route but the map is one, and its layout is what
 * it was when the NavHost carried this padding itself.
 *
 * The padding is also marked as consumed (#287). The routes' own Scaffolds, top bars and
 * `imePadding()` read the window insets again, and without this they added what the padding
 * already covers: the status bar a second time at the top, and with the keyboard up its whole
 * height measured from the bottom of the window, on top of the bottom bar it covers. In
 * landscape that left a form such as Vehicle Connect or Add Server no height at all.
 *
 * Then the keyboard: the route ends where the keyboard begins (the part of it the bottom bar
 * does not already cover). MainActivity uses adjustResize, so the window is no longer panned
 * to show a focused field; this is what keeps a field in view, on every route, including those
 * that never asked for the keyboard inset themselves. A route that does ask gets nothing more.
 */
private fun NavGraphBuilder.paddedComposable(
    route: String,
    padding: State<PaddingValues>,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments) { entry ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding.value)
                .consumeWindowInsets(padding.value)
                .imePadding(),
        ) { content(entry) }
    }
}

/**
 * Issue #97 — resolve the hosting [android.app.Activity] from a Compose
 * [android.content.Context]. Under enableEdgeToEdge + MaterialTheme that
 * context is a ContextThemeWrapper rather than the Activity itself, so walk
 * the ContextWrapper chain. Null if none is an Activity (e.g. preview / test).
 */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
