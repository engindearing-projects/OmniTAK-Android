package soy.engindearing.omnitak.mobile.i18n

import soy.engindearing.omnitak.mobile.i18n.Loc.Language

/**
 * In-memory string catalogues for [Loc]. Keys mirror the iOS catalogue's
 * dotted-namespace convention (`settings.section.*`, `settings.*`) so the
 * two platforms stay legible side by side.
 *
 * v1 scope: the Settings screen — the surface that hosts the language
 * picker, and the Android counterpart to iOS's onboarding+Settings v1.
 * Other screens render English until later passes extend coverage; any
 * unkeyed string simply falls back through [Loc.t].
 *
 * Technical terms (TAK, ATAK, MGRS, UTM, OSM, FAA Remote ID, QR,
 * WMTS/XYZ) are intentionally left in English in every language, the same
 * call the iOS zh-Hant translation made.
 */
internal object LocStrings {

    fun catalogue(language: Language): Map<String, String> = when (language) {
        Language.ENGLISH -> EN
        Language.TRADITIONAL_CHINESE -> ZH_HANT
        Language.POLISH -> PL
        Language.GERMAN -> DE
        Language.FRENCH -> FR
        Language.SPANISH -> ES
        Language.UKRAINIAN -> UK
    }

    private val EN: Map<String, String> = mapOf(
        "settings.title" to "Settings",

        // Section headers (rendered uppercased by SectionHeader)
        "settings.section.identity" to "Identity",
        "settings.section.interface" to "Interface",
        "settings.section.units" to "Units",
        "settings.section.coordinates" to "Coordinates",
        "settings.section.mapTiles" to "Map tiles",
        "settings.section.selfPosition" to "Self position",
        "settings.section.droneDetection" to "Drone detection",
        "settings.section.language" to "Language",

        // Identity
        "settings.callsign" to "Callsign",
        "settings.team" to "Team",

        // Interface
        "settings.customizeToolbar" to "Customize Toolbar",
        "settings.customizeToolbar.desc" to "Build your own bottom-bar shortcuts",

        // Units
        "settings.unit.metric" to "Metric",
        "settings.unit.imperial" to "Imperial",

        // Coordinates
        "settings.coord.latlon" to "Lat/Lon",
        "settings.coord.dms" to "DMS",
        "settings.coord.mgrs" to "MGRS",
        "settings.coord.utm" to "UTM",
        "settings.coord.twd97" to "TWD97",
        "settings.coord.bng" to "BNG",
        // Go to Coordinate
        "coordentry.title" to "Go to Coordinate",
        "coordentry.format" to "Format",
        "coordentry.digitmode" to "Digits",
        "coordentry.input" to "Input",
        "coordentry.preview" to "Preview",
        "coordentry.dropmarker" to "Drop a marker here",
        "coordentry.easting" to "Easting",
        "coordentry.northing" to "Northing",
        "coordentry.lat" to "Latitude",
        "coordentry.lon" to "Longitude",
        "coordentry.go" to "Go",
        "common.cancel" to "Cancel",
        "coordentry.grid5.note" to "5+5 is relative to the current map area (100 km cell).",
        "coordentry.invalid" to "Invalid coordinate",
        "coordentry.enterprompt" to "Enter a coordinate to preview it.",
        "tools.gotoCoordinate" to "Go to Coordinate",
        "tools.gotoCoordinate.desc" to "Type TWD97 / MGRS / Lat-Lon — jump there, drop a marker",

        // Geofences (#155): the tools entry, the list and the new-geofence form, the words of an alert
        // (the same sentences as iOS) and the notification channel.
        "tools.geofence" to "Geofences",
        "tools.geofence.desc" to "Alert zones: know when you or a teammate enters, leaves or stays in an area",
        "geofence.title" to "Geofences",
        "geofence.done" to "Done",
        "geofence.create" to "New",
        "geofence.new" to "New geofence",
        "geofence.cancel" to "Cancel",
        "geofence.delete" to "Delete",
        "geofence.delete.confirm.title" to "Delete this geofence?",
        "geofence.delete.confirm.body" to "%s will stop alerting. This cannot be undone.",
        "geofence.showOnMap" to "Show on map",
        "geofence.empty.title" to "No geofences",
        "geofence.empty.body" to "A geofence tells you when you or a teammate enters or leaves an area.",
        "geofence.recent" to "Recent events",
        "geofence.clearEvents" to "Clear",
        "geofence.noEvents" to "No events yet",
        "geofence.state.off" to "Switched off",
        "geofence.state.nobody" to "Nobody inside",
        "geofence.state.you" to "You are inside",
        "geofence.state.teammate.one" to "1 teammate inside",
        "geofence.state.teammates" to "%d teammates inside",
        "geofence.state.you.teammate.one" to "You and 1 teammate are inside",
        "geofence.state.you.teammates" to "You and %d teammates are inside",
        "geofence.shape.circle" to "Circle",
        "geofence.shape.polygon" to "Polygon, %d corners",
        "geofence.watch.me" to "Me",
        "geofence.watch.teammates" to "Teammates",
        "geofence.alerts.entry" to "Entry",
        "geofence.alerts.exit" to "Exit",
        "geofence.alerts.dwell" to "Stays %d min",
        "geofence.form.name" to "Name",
        "geofence.form.namePlaceholder" to "Geofence name",
        "geofence.form.defaultName" to "Geofence %d",
        "geofence.form.position" to "Position",
        "geofence.form.source.map" to "Circle at map center",
        "geofence.form.source.drawing" to "From a drawing",
        "geofence.form.noDrawings" to "Draw a circle or a polygon first, then make a geofence from it.",
        "geofence.form.center" to "Center",
        "geofence.form.noCenter" to "The map has not reported its center yet. Move the map and try again.",
        "geofence.form.radius" to "Radius",
        "geofence.form.watch" to "Watch",
        "geofence.form.watchSomeone" to "Watch at least one of the two.",
        "geofence.form.alerts" to "Alerts",
        "geofence.form.alertEntry" to "Alert on entry",
        "geofence.form.alertExit" to "Alert on exit",
        "geofence.form.alertDwell" to "Alert when someone stays",
        "geofence.form.dwellAfter" to "After",
        "geofence.form.color" to "Color",
        "geofence.form.save" to "Save",
        "geofence.alert.you.entered" to "You entered %s",
        "geofence.alert.you.left" to "You left %s",
        "geofence.alert.you.dwell" to "You have been in %1\$s for %2\$s",
        "geofence.alert.other.entered" to "%1\$s entered %2\$s",
        "geofence.alert.other.left" to "%1\$s left %2\$s",
        "geofence.alert.other.dwell" to "%1\$s has been in %2\$s for %3\$s",
        "geofence.alert.someone" to "Someone",
        "geofence.duration.seconds" to "%d s",
        "geofence.duration.minutes" to "%d min",
        "geofence.duration.hours" to "%d h",
        "geofence.duration.hoursMinutes" to "%1\$d h %2\$d min",
        "geofence.banner.close" to "Close",
        "geofence.notification.title" to "Geofence",
        "geofence.channel.name" to "Geofence alerts",
        "geofence.channel.description" to "Tells you when you or a teammate enters, leaves or stays in a geofence.",

        // Map tiles
        "settings.map.osm" to "OSM",
        "settings.map.satellite" to "Satellite",
        "settings.map.topo" to "Topo",
        "settings.map.custom" to "Custom",
        "settings.mapTiles.desc" to "OSM (street), Topo (OpenTopoMap), Satellite (Esri imagery), or a custom WMTS / XYZ tile URL. Picks apply immediately. Download regions for offline use from the map's layers menu.",
        "settings.tileUrl" to "Tile URL",
        "settings.customTile.help" to "Must be an XYZ-style URL with {z}, {x}, {y} placeholders (ATAK-style {\$z}/{\$x}/{\$y} also works). WMTS endpoints from agency / private servers usually expose this. Falls back to OSM if invalid.",

        // Self position
        "settings.reportPosition" to "Report my position",
        "settings.reportPosition.desc" to "Send your position to TAK servers and over the mesh. While this is off, nothing is sent to servers or the mesh, so teammates stop receiving updates from you. You still see yourself on the map.",
        "settings.milStdSymbol" to "MIL-STD-2525 symbol",
        "settings.milStdSymbol.desc" to "Render your own pip as a friendly-combat ground frame (a-f-G-U-C) instead of the legacy tactical disc. Affects only the map; PPLI broadcast is unchanged.",
        "settings.triangleSelfMarker" to "Triangle self-marker",
        "settings.triangleSelfMarker.desc" to "Rotates with compass heading",
        "marker.heading" to "Heading (°)",
        "marker.editSelfPosition" to "Edit Self Position",
        "marker.selfLat" to "Latitude",
        "marker.selfLon" to "Longitude",
        "map.manualPositionActive" to "Manual position active",
        "map.tapToResumeGps" to "Tap to resume GPS",
        "map.pplioff" to "PPLI OFF",

        // Drone detection
        "settings.faaRemoteIdScanner" to "FAA Remote ID scanner",
        "settings.faaRemoteId.desc" to "Listen for nearby drones (DJI Mavic, Skydio, Autel) broadcasting FAA Remote ID over Bluetooth. Detected drones appear on the map as unknown-air UAS contacts. Catches the Bluetooth-broadcast subset of Remote ID; WiFi-beacon broadcasts require a gy6 sensor. BLE scanning has a battery cost.",
        "settings.gybDetector" to "External gyb detector",
        "settings.gybDetector.desc" to "Pairs with a gyb_detect sensor over Bluetooth to catch WiFi-beacon Remote ID the phone can't see on its own. Detections merge with on-device Remote ID into one marker per drone.",
        "settings.gybManage" to "gyb device",
        "gyb.sheet.title" to "gyb Detector",
        "gyb.sheet.desc" to "Scan for a gyb_detect sensor and tap it to connect. OmniTAK remembers the device and reconnects automatically while the detector toggle is on.",
        "gyb.state.disconnected" to "Disconnected",
        "gyb.state.connecting" to "Connecting to %s…",
        "gyb.state.connected" to "Connected · %s",
        "gyb.state.failed" to "Failed: %s",
        "gyb.row.state" to "Link",
        "gyb.row.device" to "Device",
        "gyb.row.battery" to "Battery",
        "gyb.row.drones" to "Drones tracked",
        "gyb.disconnect" to "Disconnect",

        // Language
        "settings.appLanguage" to "App Language",

        // Map — marker save/drop toasts
        "marker.verb.saved" to "Saved",
        "marker.verb.updated" to "Updated",
        "marker.toast.sent" to "%s marker “%s” — sent to server",
        "marker.toast.local" to "%s marker “%s” — local only (no server)",
        "marker.toast.droppedSent" to "Dropped marker at %s — sent to server",
        "marker.toast.droppedLocal" to "Dropped marker at %s — local only (no server)",
        "map.toast.panning" to "Panning to %s",
        "map.toast.measure" to "Measure mode — tap map to add points",
        "map.toast.copied" to "Copied %s",
        "map.toast.copyFailed" to "Copy failed — the clipboard rejected the write. Try again.",
        "map.toast.adsbNoCenter" to "ADSB needs a position — pan the map or wait for a GPS fix",
        "map.toast.globeTo2d" to "Switched to 2D map — this tool isn't available on the 3D globe yet",

        // Map Overlays sheet
        "overlays.importReadError" to "Import failed: couldn't read “%s” — %s",

        // UAS
        "uas.noGpsFix" to "UAS has no GPS fix yet, wait for telemetry",

        // Servers screen
        "servers.delete.title" to "Delete “%s”?",
        "servers.delete.body" to "This removes the server and its enrollment (client certificate reference, CA pin). You may need admin credentials to enroll again.",
        "servers.delete.confirm" to "Delete",

        // Add Server screen
        "addserver.apiPort" to "Marti API port (optional)",
        "addserver.apiPort.hint" to "Mission Sync and Data Sync use this port. Leave it empty for 8443 unless your server remaps its REST API.",
        "addserver.apiPort.invalid" to "Enter a port from 1 to 65535, or leave it empty for 8443.",

        // Mission Sync
        "mission.new.title" to "New Mission",
        "mission.new.name" to "Name",
        "mission.new.desc" to "Description (optional)",
        "mission.new.server" to "Server",
        "mission.new.create" to "Create Mission",
        "mission.new.created" to "Mission “%s” created on %s",
        "mission.new.failed" to "Create failed: %s",
        "mission.attach.title" to "Attach “%s” to mission…",
        "mission.attach.none" to "No missions on %s to attach to — create one first",
        "mission.attach.ok" to "Attached to “%s”",
        "mission.attach.failed" to "Attach failed: %s",
        "mission.download" to "Download",
        "mission.download.started" to "Downloading “%s”…",
        "mission.download.failed" to "Download of “%1\$s” failed: %2\$s",

        // Data Sync: one mission, subscribing, following, adding to it
        "mission.open.failed" to "“%1\$s” couldn't be opened: %2\$s",
        "mission.retry" to "Try again",
        "mission.refresh" to "Refresh",
        "mission.password.title" to "Password for “%s”",
        "mission.password.body" to "This mission has a password. It's asked for once: the token it gets is kept with your subscription.",
        "mission.password.field" to "Password",
        "mission.password.wrong" to "That password didn't work.",
        "mission.password.ok" to "Open",
        "mission.createdBy" to "Created by %s",
        "mission.createdBy.you" to "Created by you",
        "mission.onServer" to "On %s",
        "mission.badge.password" to "Password",
        "mission.badge.inviteOnly" to "Invite only",
        "mission.badge.subscribed" to "Subscribed",
        "mission.role.owner" to "Owner",
        "mission.role.subscriber" to "Subscriber",
        "mission.role.readonly" to "Read-only",
        "mission.role.yours" to "You're subscribed as %s.",
        "mission.role.none" to "Not subscribed. Subscribing makes you a %s.",
        "mission.role.readonlyHint" to "You can see this mission but not add to it.",
        "mission.subscribe" to "Subscribe",
        "mission.unsubscribe" to "Unsubscribe",
        "mission.subscribed" to "Subscribed to “%s”",
        "mission.subscribe.failed" to "Couldn't subscribe to “%1\$s”: %2\$s",
        "mission.unsubscribe.title" to "Unsubscribe from “%s”?",
        "mission.unsubscribe.body" to "Its markers and shapes leave your map, and its updates stop. Your own markers and shapes stay.",
        "mission.unsubscribed" to "Unsubscribed from “%s”",
        "mission.unsubscribe.failed" to "Couldn't unsubscribe from “%1\$s”: %2\$s",
        "mission.items" to "MARKERS AND SHAPES",
        "mission.items.none" to "No markers or shapes yet.",
        "mission.items.yours" to "yours",
        "mission.files" to "FILES",
        "mission.files.none" to "No files yet.",
        "mission.file.add" to "Add file",
        "mission.file.adding" to "Adding “%s”…",
        "mission.file.added" to "“%1\$s” added to “%2\$s”",
        "mission.file.addFailed" to "“%1\$s” wasn't added: %2\$s",
        "mission.file.tooBig" to "“%1\$s” is too big to add from here (%2\$s at most)",
        "mission.remove" to "Remove",
        "mission.removed" to "Taken out of “%s”",
        "mission.remove.failed" to "Couldn't take it out: %s",
        "mission.add" to "Add to mission…",
        "mission.add.title" to "Add “%s” to…",
        "mission.add.done" to "Sent to “%s”",
        "mission.add.notSent" to "Not sent: %s isn't connected",
        "mission.removeFrom" to "Remove from mission…",
        "mission.removeFrom.title" to "Take “%s” out of…",
        "mission.in" to "In mission: %s",
        "mission.invite.title" to "Invitation to “%s”",
        "mission.invite.body" to "%1\$s invites you to the mission “%2\$s” on %3\$s, as %4\$s.",
        "mission.invite.someone" to "Someone",
        "mission.invite.accept" to "Accept",
        "mission.invite.decline" to "Decline",
        "mission.invite.failed" to "Couldn't join “%1\$s”: %2\$s",
        "mission.note.deleted" to "The mission “%1\$s” was deleted on %2\$s",
        "mission.note.removed" to "You were taken out of the mission “%s”",
        "mission.note.role" to "Your role in “%1\$s” is now %2\$s",
        "mission.note.leftOffline" to "Left %1\$s on this phone, but the server couldn't be told: %2\$s",
        "mission.note.catchUp" to "“%1\$s” didn't catch up: %2\$s",

        // --- Data packages ---
        "common.ok" to "OK",
        "datapackages.import" to "Import data package",
        "datapackages.title" to "Data packages",
        "datapackages.empty" to "No data packages yet. Import one here or from the Servers tab, open a .zip from Files, or accept one a teammate sends.",
        "datapackages.from" to "From %1\$s · %2\$s",
        "datapackages.kept" to "Kept files",
        "datapackages.open" to "Open",
        "datapackages.share" to "Share",
        "datapackages.remove" to "Remove",
        "datapackages.remove.title" to "Remove “%s”?",
        "datapackages.remove.body" to "Its markers and shapes leave the map, and the files kept with it are deleted. Overlays, icon sets, a basemap or a server it set up stay.",
        "datapackages.noApp" to "No app on this phone opens %s",
        "datapackages.confirm.body" to "Another app sent this package. Importing it can add markers and overlays, delete map items and change the basemap.",
        "datapackages.confirm.server" to "Adds the server %s",
        "datapackages.confirm.certificate" to "Adds the certificate %s",
        "datapackages.confirm.import" to "Import",
        "datapackages.report.title" to "Data package “%s”",
        "datapackages.report.refused" to "It wasn't imported: %s",
        "datapackages.report.nothing" to "Nothing in it could be imported.",
        "datapackages.report.keptHint" to "Its other files are kept under Data packages in the Servers tab.",
        "datapackages.part.markers" to "%d markers",
        "datapackages.part.markers.one" to "1 marker",
        "datapackages.part.shapes" to "%d shapes",
        "datapackages.part.shapes.one" to "1 shape",
        "datapackages.part.deletes" to "%d removals",
        "datapackages.part.deletes.one" to "1 removal",
        "datapackages.part.overlays" to "%d overlays",
        "datapackages.part.overlays.one" to "1 overlay",
        "datapackages.part.iconsets" to "%d icon sets",
        "datapackages.part.iconsets.one" to "1 icon set",
        "datapackages.part.basemap" to "basemap %s",
        "datapackages.part.servers" to "server %s",
        "datapackages.part.kept" to "%d files kept",
        "datapackages.part.kept.one" to "1 file kept",
        "datapackages.problems" to "Not imported:",
        "fileshare.title" to "File from %s",
        "fileshare.body" to "%1\$s sent “%2\$s” (%3\$s) through %4\$s.",
        "fileshare.accept" to "Accept",
        "fileshare.decline" to "Decline",
        "fileshare.downloading" to "Downloading “%s”…",
        "fileshare.imported" to "“%s” is in. What it holds is listed under Data packages in the Servers tab.",
        "fileshare.failed" to "“%1\$s” didn't come in. %2\$s",
        "send.title" to "Send %s as a data package to…",
        "send.sent" to "Offered to %d. They'll be asked to accept it.",
        "send.answer.ok" to "%1\$s received “%2\$s”",
        "send.answer.no" to "%1\$s didn't take “%2\$s”: %3\$s",
        // --- Onboarding navigation ---
        "onboarding.skip" to "Skip",
        "onboarding.continue" to "Continue",
        "onboarding.getStarted" to "Get Started",
        "onboarding.back" to "Back",

        // --- Onboarding page 1: Welcome ---
        "onboarding.page1.title" to "Welcome to OmniTAK",
        "onboarding.page1.desc" to "Your powerful Android client for Team Awareness Kit (TAK) servers. Connect, share, and collaborate in real-time.",
        "onboarding.page1.feature1" to "Real-time position sharing",
        "onboarding.page1.feature2" to "Secure communications",
        "onboarding.page1.feature3" to "Map-based awareness",
        "onboarding.page1.feature4" to "Multi-platform support",

        // --- Onboarding page 2: Secure & Certified ---
        "onboarding.page2.title" to "Secure & Certified",
        "onboarding.page2.desc" to "OmniTAK supports certificate-based authentication for secure connections to TAK servers.",
        "onboarding.page2.feature1" to "Client certificate support",
        "onboarding.page2.feature2" to "TLS/SSL encryption",
        "onboarding.page2.feature3" to "Keystore integration",
        "onboarding.page2.feature4" to "Automatic enrollment",

        // --- Onboarding page 3: Quick & Easy Setup ---
        "onboarding.page3.title" to "Quick & Easy Setup",
        "onboarding.page3.desc" to "Get connected in seconds with smart setup options. Multiple connection methods for every scenario.",
        "onboarding.page3.feature1" to "QR code scanning",
        "onboarding.page3.feature2" to "Auto-discovery",
        "onboarding.page3.feature3" to "Common presets",
        "onboarding.page3.feature4" to "Manual configuration",

        // --- Onboarding page 4: Ready to Connect ---
        "onboarding.page4.title" to "Ready to Connect?",
        "onboarding.page4.desc" to "Let\'s get you connected to a TAK server. Choose the method that works best for you.",
        "onboarding.page4.feature1" to "Connect in < 30 seconds",
        "onboarding.page4.feature2" to "No technical knowledge needed",
        "onboarding.page4.feature3" to "Full ATAK compatibility",
        "onboarding.page4.feature4" to "Works with any TAK server",

        // --- Onboarding page 5: Make It Yours ---
        "onboarding.page5.title" to "Make It Yours",
        "onboarding.page5.desc" to "The bottom toolbar is fully customizable — put the tools you actually use up front.",
        "onboarding.page5.feature1" to "Press & hold the bar to start editing",
        "onboarding.page5.feature2" to "Drag icons to reorder, tap − to remove",
        "onboarding.page5.feature3" to "Tap + to add Drop Pin, Measure, Routes & more",
        "onboarding.page5.feature4" to "Reopen any time via Settings ▸ Customize Toolbar",
    )

    private val ZH_HANT: Map<String, String> = mapOf(
        "settings.title" to "設定",

        "settings.section.identity" to "身份",
        "settings.section.interface" to "介面",
        "settings.section.units" to "單位",
        "settings.section.coordinates" to "座標",
        "settings.section.mapTiles" to "地圖圖磚",
        "settings.section.selfPosition" to "自身位置",
        "settings.section.droneDetection" to "無人機偵測",
        "settings.section.language" to "語言",

        "settings.callsign" to "呼號",
        "settings.team" to "團隊",

        "settings.customizeToolbar" to "自訂工具列",
        "settings.customizeToolbar.desc" to "打造您自己的底部工具列捷徑",

        "settings.unit.metric" to "公制",
        "settings.unit.imperial" to "英制",

        "settings.coord.latlon" to "經緯度",
        "settings.coord.dms" to "度分秒",
        "settings.coord.mgrs" to "MGRS",
        "settings.coord.utm" to "UTM",
        "settings.coord.twd97" to "TWD97 / TM2（台灣）",
        // Go to Coordinate
        "coordentry.title" to "前往座標",
        "coordentry.format" to "格式",
        "coordentry.digitmode" to "位數",
        "coordentry.input" to "輸入",
        "coordentry.preview" to "預覽",
        "coordentry.dropmarker" to "在此放置標記",
        "coordentry.easting" to "橫座標 (E)",
        "coordentry.northing" to "縱座標 (N)",
        "coordentry.lat" to "緯度",
        "coordentry.lon" to "經度",
        "coordentry.go" to "前往",
        "common.cancel" to "取消",
        "coordentry.grid5.note" to "5+5 相對於目前地圖區域（100 公里方格）。",
        "coordentry.invalid" to "座標無效",
        "coordentry.enterprompt" to "輸入座標以預覽。",
        "tools.gotoCoordinate" to "前往座標",
        "tools.gotoCoordinate.desc" to "輸入 TWD97 / MGRS / 經緯度 — 跳至該處並放置標記",

        // 地理圍欄 (#155). Best-effort Traditional Chinese: the words match the iOS catalogue where it has
        // the same string; the rest are new on Android and marked for review by a native reader.
        "tools.geofence" to "地理圍欄",
        "tools.geofence.desc" to "警示區域：你或隊友進入、離開或停留在某區域時通知你",
        "geofence.title" to "地理圍欄",
        "geofence.done" to "完成",
        "geofence.create" to "新增",
        "geofence.new" to "新增地理圍欄",
        "geofence.cancel" to "取消",
        "geofence.delete" to "刪除",
        "geofence.delete.confirm.title" to "要刪除這個地理圍欄嗎？",
        "geofence.delete.confirm.body" to "%s 將不再發出警示。此操作無法復原。",
        "geofence.showOnMap" to "在地圖上顯示",
        "geofence.empty.title" to "沒有地理圍欄",
        "geofence.empty.body" to "地理圍欄會在你或隊友進入或離開某個區域時通知你。",
        "geofence.recent" to "最近事件",
        "geofence.clearEvents" to "清除",
        "geofence.noEvents" to "尚無事件",
        "geofence.state.off" to "已關閉",
        "geofence.state.nobody" to "區域內無人",
        "geofence.state.you" to "你在區域內",
        "geofence.state.teammate.one" to "1 位隊友在區域內",
        "geofence.state.teammates" to "%d 位隊友在區域內",
        "geofence.state.you.teammate.one" to "你和 1 位隊友在區域內",
        "geofence.state.you.teammates" to "你和 %d 位隊友在區域內",
        "geofence.shape.circle" to "圓形",
        "geofence.shape.polygon" to "多邊形，%d 個頂點",
        "geofence.watch.me" to "我",
        "geofence.watch.teammates" to "隊友",
        "geofence.alerts.entry" to "進入",
        "geofence.alerts.exit" to "離開",
        "geofence.alerts.dwell" to "停留 %d 分鐘",
        "geofence.form.name" to "名稱",
        "geofence.form.namePlaceholder" to "地理圍欄名稱",
        "geofence.form.defaultName" to "地理圍欄 %d",
        "geofence.form.position" to "位置",
        "geofence.form.source.map" to "以地圖中心為圓心的圓形",
        "geofence.form.source.drawing" to "從繪圖建立",
        "geofence.form.noDrawings" to "請先繪製圓形或多邊形，再由它建立地理圍欄。",
        "geofence.form.center" to "中心",
        "geofence.form.noCenter" to "地圖尚未回報其中心。請移動地圖後再試一次。",
        "geofence.form.radius" to "半徑",
        "geofence.form.watch" to "監看",
        "geofence.form.watchSomeone" to "至少要監看其中一項。",
        "geofence.form.alerts" to "警示",
        "geofence.form.alertEntry" to "進入時警示",
        "geofence.form.alertExit" to "離開時警示",
        "geofence.form.alertDwell" to "有人停留時警示",
        "geofence.form.dwellAfter" to "停留超過",
        "geofence.form.color" to "顏色",
        "geofence.form.save" to "儲存",
        "geofence.alert.you.entered" to "你進入了 %s",
        "geofence.alert.you.left" to "你離開了 %s",
        "geofence.alert.you.dwell" to "你已在 %1\$s 停留 %2\$s",
        "geofence.alert.other.entered" to "%1\$s 進入了 %2\$s",
        "geofence.alert.other.left" to "%1\$s 離開了 %2\$s",
        "geofence.alert.other.dwell" to "%1\$s 已在 %2\$s 停留 %3\$s",
        "geofence.alert.someone" to "某人",
        "geofence.duration.seconds" to "%d 秒",
        "geofence.duration.minutes" to "%d 分鐘",
        "geofence.duration.hours" to "%d 小時",
        "geofence.duration.hoursMinutes" to "%1\$d 小時 %2\$d 分鐘",
        "geofence.banner.close" to "關閉",
        "geofence.notification.title" to "地理圍欄",
        "geofence.channel.name" to "地理圍欄警示",
        "geofence.channel.description" to "當你或隊友進入、離開或停留在地理圍欄時通知你。",

        "settings.map.osm" to "OSM",
        "settings.map.satellite" to "衛星",
        "settings.map.topo" to "地形",
        "settings.map.custom" to "自訂",
        "settings.mapTiles.desc" to "OSM（街道）、地形（OpenTopoMap）、衛星（Esri 影像），或自訂 WMTS / XYZ 圖磚網址。選擇即時套用。可從地圖圖層選單下載區域以供離線使用。",
        "settings.tileUrl" to "圖磚網址",
        "settings.customTile.help" to "必須是包含 {z}、{x}、{y} 預留位置的 XYZ 樣式網址（ATAK 樣式的 {\$z}/{\$x}/{\$y} 亦可）。機關／私人伺服器的 WMTS 端點通常會提供此格式。若無效則回退至 OSM。",

        "settings.reportPosition" to "回報我的位置",
        "settings.reportPosition.desc" to "將您的位置傳送至 TAK 伺服器與 Mesh。關閉時，不會向伺服器或 Mesh 傳送任何位置，隊友也不再收到您的更新，但您仍可在地圖上看到自己。",
        "settings.milStdSymbol" to "MIL-STD-2525 符號",
        "settings.milStdSymbol.desc" to "將您自身的標記繪製為友軍地面戰鬥框架（a-f-G-U-C），取代舊版戰術圓點。僅影響地圖；PPLI 廣播維持不變。",
        "settings.triangleSelfMarker" to "三角形自我標記",
        "settings.triangleSelfMarker.desc" to "隨羅盤方向旋轉",
        "marker.heading" to "方向 (°)",
        "marker.editSelfPosition" to "編輯自身位置",
        "marker.selfLat" to "緯度",
        "marker.selfLon" to "經度",
        "map.manualPositionActive" to "手動定位啟用中",
        "map.tapToResumeGps" to "點擊以恢復 GPS",
        "map.pplioff" to "PPLI 關閉",

        "settings.faaRemoteIdScanner" to "FAA Remote ID 掃描器",
        "settings.faaRemoteId.desc" to "監聽附近無人機（DJI Mavic、Skydio、Autel）透過藍芽廣播的 FAA Remote ID。偵測到的無人機將以未知空域 UAS 目標顯示在地圖上。可接收藍芽廣播的 Remote ID 子集；WiFi 訊號廣播需搭配 gy6 感測器。藍芽掃描會消耗電池。",
        "settings.gybDetector" to "外接 gyb 偵測器",
        "settings.gybDetector.desc" to "透過藍芽搭配 gyb_detect 感測器，接收手機本身收不到的 WiFi 訊號 Remote ID。偵測結果會與裝置內建 Remote ID 合併為每架無人機單一標記。",
        "settings.gybManage" to "gyb 裝置",
        "gyb.sheet.title" to "gyb 偵測器",
        "gyb.sheet.desc" to "掃描 gyb_detect 感測器並點擊連線。偵測器開關開啟時，OmniTAK 會記住裝置並自動重新連線。",
        "gyb.state.disconnected" to "未連線",
        "gyb.state.connecting" to "正在連線至 %s…",
        "gyb.state.connected" to "已連線 · %s",
        "gyb.state.failed" to "失敗：%s",
        "gyb.row.state" to "連線",
        "gyb.row.device" to "裝置",
        "gyb.row.battery" to "電量",
        "gyb.row.drones" to "追蹤中無人機",
        "gyb.disconnect" to "中斷連線",

        "settings.appLanguage" to "應用程式語言",

        // Map — marker save/drop toasts
        "marker.verb.saved" to "已儲存",
        "marker.verb.updated" to "已更新",
        "marker.toast.sent" to "%s標記「%s」— 已傳送至伺服器",
        "marker.toast.local" to "%s標記「%s」— 僅本機（未連線伺服器）",
        "marker.toast.droppedSent" to "已在 %s 放置標記 — 已傳送至伺服器",
        "marker.toast.droppedLocal" to "已在 %s 放置標記 — 僅本機（未連線伺服器）",
        "map.toast.panning" to "正在移至 %s",
        "map.toast.measure" to "測量模式 — 點擊地圖新增測量點",
        "map.toast.copied" to "已複製 %s",
        "map.toast.copyFailed" to "複製失敗 — 剪貼簿拒絕寫入，請再試一次",
        "map.toast.adsbNoCenter" to "ADSB 需要位置 — 請平移地圖或等待 GPS 定位",
        "map.toast.globeTo2d" to "已切換至 2D 地圖 — 此工具尚不支援 3D 地球",

        // Map Overlays sheet
        "overlays.importReadError" to "匯入失敗：無法讀取「%s」— %s",

        // UAS
        "uas.noGpsFix" to "UAS 尚未取得 GPS 定位，請等待遙測資料",

        // Servers screen
        "servers.delete.title" to "刪除「%s」？",
        "servers.delete.body" to "這會移除伺服器及其註冊資料（用戶端憑證參照、CA 指紋）。重新註冊可能需要管理員憑證。",
        "servers.delete.confirm" to "刪除",

        // Add Server screen
        "addserver.apiPort" to "Marti API 連接埠（選填）",
        "addserver.apiPort.hint" to "任務同步與資料同步使用此連接埠。除非伺服器已改用其他 REST API 連接埠，否則請留空（預設 8443）。",
        "addserver.apiPort.invalid" to "請輸入 1 到 65535 之間的連接埠，或留空使用 8443。",

        // Mission Sync
        "mission.new.title" to "新增任務",
        "mission.new.name" to "名稱",
        "mission.new.desc" to "說明（選填）",
        "mission.new.server" to "伺服器",
        "mission.new.create" to "建立任務",
        "mission.new.created" to "已在 %2\$s 建立任務「%1\$s」",
        "mission.new.failed" to "建立失敗：%s",
        "mission.attach.title" to "將「%s」附加至任務…",
        "mission.attach.none" to "%s 上沒有可附加的任務 — 請先建立一個",
        "mission.attach.ok" to "已附加至「%s」",
        "mission.attach.failed" to "附加失敗：%s",
        // --- Onboarding navigation ---
        "onboarding.skip" to "略過",
        "onboarding.continue" to "繼續",
        "onboarding.getStarted" to "開始使用",
        "onboarding.back" to "返回",

        // --- Onboarding page 1: Welcome ---
        "onboarding.page1.title" to "歡迎使用 OmniTAK",
        "onboarding.page1.desc" to "您強大的 Android 客戶端，用於 Team Awareness Kit (TAK) 伺服器。即時連線、分享與協作。",
        "onboarding.page1.feature1" to "即時位置共享",
        "onboarding.page1.feature2" to "安全通訊",
        "onboarding.page1.feature3" to "地圖態勢感知",
        "onboarding.page1.feature4" to "多平台支援",

        // --- Onboarding page 2: Secure & Certified ---
        "onboarding.page2.title" to "安全且經認證",
        "onboarding.page2.desc" to "OmniTAK 支援憑證式驗證，以安全連線至 TAK 伺服器。",
        "onboarding.page2.feature1" to "支援用戶端憑證",
        "onboarding.page2.feature2" to "TLS/SSL 加密",
        "onboarding.page2.feature3" to "金鑰庫整合",
        "onboarding.page2.feature4" to "自動註冊",

        // --- Onboarding page 3: Quick & Easy Setup ---
        "onboarding.page3.title" to "快速輕鬆設定",
        "onboarding.page3.desc" to "透過智慧設定選項，幾秒鐘內即可連線。多種連線方式適用於各種情境。",
        "onboarding.page3.feature1" to "QR 碼揃描",
        "onboarding.page3.feature2" to "自動探索",
        "onboarding.page3.feature3" to "常用預設",
        "onboarding.page3.feature4" to "手動設定",

        // --- Onboarding page 4: Ready to Connect ---
        "onboarding.page4.title" to "準備好連線了嗎？",
        "onboarding.page4.desc" to "讓我們為您連線至 TAK 伺服器。選擇最適合您的方式。",
        "onboarding.page4.feature1" to "30 秒內完成連線",
        "onboarding.page4.feature2" to "無需技術知識",
        "onboarding.page4.feature3" to "完全相容 ATAK",
        "onboarding.page4.feature4" to "適用任何 TAK 伺服器",

        // --- Onboarding page 5: Make It Yours ---
        "onboarding.page5.title" to "打造專屬工具列",
        "onboarding.page5.desc" to "底部工具列可完全自訂 — 將您常用的工具放在最前面。",
        "onboarding.page5.feature1" to "長按工具列開始編輯",
        "onboarding.page5.feature2" to "拖曳圖示排序，點 − 移除",
        "onboarding.page5.feature3" to "點 + 新增投針、測量、路線等",
        "onboarding.page5.feature4" to "隨時從設定 ▸ 自訂工具列重新開啟",
    )


    // LLM-translated 2026-06-15. Needs native speaker review before public release.
    private val PL: Map<String, String> = mapOf(
        // --- Onboarding navigation ---
        "onboarding.skip" to "Pominą",
        "onboarding.continue" to "Dalej",
        "onboarding.getStarted" to "Rozpocznij",
        "onboarding.back" to "Wstecz",

        // --- Onboarding page 1: Welcome ---
        "onboarding.page1.title" to "Witamy w OmniTAK",
        "onboarding.page1.desc" to "Zaawansowany klient Android dla serwerów Team Awareness Kit (TAK). Łącz się, udostępniaj i współpracuj w czasie rzeczywistym.",
        "onboarding.page1.feature1" to "Udostępnianie pozycji w czasie rzeczywistym",
        "onboarding.page1.feature2" to "Bezpieczna łączność",
        "onboarding.page1.feature3" to "Świadomość sytuacyjna na mapie",
        "onboarding.page1.feature4" to "Obsługa wielu platform",

        // --- Onboarding page 2: Secure & Certified ---
        "onboarding.page2.title" to "Bezpieczny i certyfikowany",
        "onboarding.page2.desc" to "OmniTAK obsługuje uwierzytelnianie oparte na certyfikatach dla bezpiecznych połączeń z serwerami TAK.",
        "onboarding.page2.feature1" to "Obsługa certyfikatów klienta",
        "onboarding.page2.feature2" to "Szyfrowanie TLS/SSL",
        "onboarding.page2.feature3" to "Integracja z magazynem kluczy",
        "onboarding.page2.feature4" to "Automatyczna rejestracja",

        // --- Onboarding page 3: Quick & Easy Setup ---
        "onboarding.page3.title" to "Szybka i łatwa konfiguracja",
        "onboarding.page3.desc" to "Połącz się w kilka sekund dzięki inteligentnym opcjom konfiguracji. Wiele metod połączenia dla każdego scenariusza.",
        "onboarding.page3.feature1" to "Skanowanie kodu QR",
        "onboarding.page3.feature2" to "Automatyczne wykrywanie",
        "onboarding.page3.feature3" to "Popularne ustawienia",
        "onboarding.page3.feature4" to "Konfiguracja ręczna",

        // --- Onboarding page 4: Ready to Connect ---
        "onboarding.page4.title" to "Gotów do połączenia?",
        "onboarding.page4.desc" to "Połączmy Cię z serwerem TAK. Wybierz metodę, która sprawdzi się najlepiej.",
        "onboarding.page4.feature1" to "Połączenie w mniej niż 30 sekund",
        "onboarding.page4.feature2" to "Bez wiedzy technicznej",
        "onboarding.page4.feature3" to "Pełna zgodność z ATAK",
        "onboarding.page4.feature4" to "Działa z dowolnym serwerem TAK",

        // --- Onboarding page 5: Make It Yours ---
        "onboarding.page5.title" to "Dostosuj do siebie",
        "onboarding.page5.desc" to "Pasek narzędzi na dole można w pełni dostosować — wysuń narzędzia, których naprawdę używasz.",
        "onboarding.page5.feature1" to "Przytrzymaj pasek, aby rozpocząć edycję",
        "onboarding.page5.feature2" to "Przeciągnij ikony, aby zmienić kolejność, dotknąj −, aby usunąć",
        "onboarding.page5.feature3" to "Dotknąj +, aby dodać Upuść pinezkę, Pomiar, Trasy i więcej",
        "onboarding.page5.feature4" to "Otwórz ponownie w dowolnym momencie przez Ustawienia ▸ Dostosuj pasek",
    )

    // LLM-translated 2026-06-15. Needs native speaker review before public release.
    private val DE: Map<String, String> = mapOf(
        // --- Onboarding navigation ---
        "onboarding.skip" to "Überspringen",
        "onboarding.continue" to "Weiter",
        "onboarding.getStarted" to "Loslegen",
        "onboarding.back" to "Zurück",

        // --- Onboarding page 1: Welcome ---
        "onboarding.page1.title" to "Willkommen bei OmniTAK",
        "onboarding.page1.desc" to "Dein leistungsstarker Android-Client für Team-Awareness-Kit-(TAK)-Server. Verbinden, teilen und in Echtzeit zusammenarbeiten.",
        "onboarding.page1.feature1" to "Positionsfreigabe in Echtzeit",
        "onboarding.page1.feature2" to "Sichere Kommunikation",
        "onboarding.page1.feature3" to "Kartenbasierte Lageübersicht",
        "onboarding.page1.feature4" to "Plattformübergreifende Unterstützung",

        // --- Onboarding page 2: Secure & Certified ---
        "onboarding.page2.title" to "Sicher & zertifiziert",
        "onboarding.page2.desc" to "OmniTAK unterstützt zertifikatsbasierte Authentifizierung für sichere Verbindungen zu TAK-Servern.",
        "onboarding.page2.feature1" to "Unterstützung für Client-Zertifikate",
        "onboarding.page2.feature2" to "TLS/SSL-Verschlüsselung",
        "onboarding.page2.feature3" to "Schlüsselspeicher-Integration",
        "onboarding.page2.feature4" to "Automatische Registrierung",

        // --- Onboarding page 3: Quick & Easy Setup ---
        "onboarding.page3.title" to "Schnelle & einfache Einrichtung",
        "onboarding.page3.desc" to "In Sekunden verbunden dank smarter Einrichtungsoptionen. Mehrere Verbindungsmethoden für jedes Szenario.",
        "onboarding.page3.feature1" to "QR-Code-Scan",
        "onboarding.page3.feature2" to "Automatische Erkennung",
        "onboarding.page3.feature3" to "Gängige Voreinstellungen",
        "onboarding.page3.feature4" to "Manuelle Konfiguration",

        // --- Onboarding page 4: Ready to Connect ---
        "onboarding.page4.title" to "Bereit zum Verbinden?",
        "onboarding.page4.desc" to "Verbinden wir dich mit einem TAK-Server. Wähle die Methode, die für dich am besten funktioniert.",
        "onboarding.page4.feature1" to "Verbindung in unter 30 Sekunden",
        "onboarding.page4.feature2" to "Keine technischen Kenntnisse nötig",
        "onboarding.page4.feature3" to "Volle ATAK-Kompatibilität",
        "onboarding.page4.feature4" to "Funktioniert mit jedem TAK-Server",

        // --- Onboarding page 5: Make It Yours ---
        "onboarding.page5.title" to "Mach es zu deinem",
        "onboarding.page5.desc" to "Die untere Werkzeugleiste ist vollständig anpassbar — stelle die Werkzeuge, die du wirklich nutzt, nach vorne.",
        "onboarding.page5.feature1" to "Leiste gedrückt halten, um Bearbeitung zu starten",
        "onboarding.page5.feature2" to "Symbole ziehen zum Umordnen, − tippen zum Entfernen",
        "onboarding.page5.feature3" to "Tippe +, um Pin setzen, Messen, Routen & mehr hinzuzufügen",
        "onboarding.page5.feature4" to "Jederzeit über Einstellungen ▸ Werkzeugleiste anpassen öffnen",
    )

    // LLM-translated 2026-06-15. Needs native speaker review before public release.
    private val FR: Map<String, String> = mapOf(
        // --- Onboarding navigation ---
        "onboarding.skip" to "Passer",
        "onboarding.continue" to "Continuer",
        "onboarding.getStarted" to "Commencer",
        "onboarding.back" to "Retour",

        // --- Onboarding page 1: Welcome ---
        "onboarding.page1.title" to "Bienvenue sur OmniTAK",
        "onboarding.page1.desc" to "Votre client Android performant pour les serveurs Team Awareness Kit (TAK). Connectez-vous, partagez et collaborez en temps réel.",
        "onboarding.page1.feature1" to "Partage de position en temps réel",
        "onboarding.page1.feature2" to "Communications sécurisées",
        "onboarding.page1.feature3" to "Connaissance de la situation sur carte",
        "onboarding.page1.feature4" to "Prise en charge multiplateforme",

        // --- Onboarding page 2: Secure & Certified ---
        "onboarding.page2.title" to "Sécurisé et certifié",
        "onboarding.page2.desc" to "OmniTAK prend en charge l\'authentification par certificat pour des connexions sécurisées aux serveurs TAK.",
        "onboarding.page2.feature1" to "Prise en charge des certificats client",
        "onboarding.page2.feature2" to "Chiffrement TLS/SSL",
        "onboarding.page2.feature3" to "Intégration au trousseau de clés",
        "onboarding.page2.feature4" to "Enrôlement automatique",

        // --- Onboarding page 3: Quick & Easy Setup ---
        "onboarding.page3.title" to "Configuration rapide et simple",
        "onboarding.page3.desc" to "Connectez-vous en quelques secondes grâce à des options de configuration intelligentes. Plusieurs méthodes de connexion pour chaque scénario.",
        "onboarding.page3.feature1" to "Lecture de code QR",
        "onboarding.page3.feature2" to "Découverte automatique",
        "onboarding.page3.feature3" to "Préréglages courants",
        "onboarding.page3.feature4" to "Configuration manuelle",

        // --- Onboarding page 4: Ready to Connect ---
        "onboarding.page4.title" to "Prêt à vous connecter ?",
        "onboarding.page4.desc" to "Connectons-vous à un serveur TAK. Choisissez la méthode qui vous convient le mieux.",
        "onboarding.page4.feature1" to "Connexion en moins de 30 secondes",
        "onboarding.page4.feature2" to "Aucune connaissance technique requise",
        "onboarding.page4.feature3" to "Compatibilité ATAK complète",
        "onboarding.page4.feature4" to "Fonctionne avec tout serveur TAK",

        // --- Onboarding page 5: Make It Yours ---
        "onboarding.page5.title" to "Personnalisez-le",
        "onboarding.page5.desc" to "La barre d\'outils en bas est entièrement personnalisable — mettez en avant les outils que vous utilisez vraiment.",
        "onboarding.page5.feature1" to "Appuyez longuement sur la barre pour commencer à modifier",
        "onboarding.page5.feature2" to "Faites glisser les icônes pour réorganiser, appuyez sur − pour supprimer",
        "onboarding.page5.feature3" to "Appuyez sur + pour ajouter Épingler, Mesure, Itinéraires et plus",
        "onboarding.page5.feature4" to "Rouvrir à tout moment via Paramètres ▸ Personnaliser la barre",
    )

    // Spanish — onboarding parity with the other European catalogues (#156).
    private val ES: Map<String, String> = mapOf(
        "onboarding.skip" to "Saltar",
        "onboarding.continue" to "Continuar",
        "onboarding.getStarted" to "Comenzar",
        "onboarding.back" to "Atrás",
        "onboarding.page1.title" to "Te damos la bienvenida a OmniTAK",
        "onboarding.page1.desc" to "Tu potente cliente Android para servidores Team Awareness Kit (TAK). Conecta, comparte y colabora en tiempo real.",
        "onboarding.page1.feature1" to "Posición compartida en tiempo real",
        "onboarding.page1.feature2" to "Comunicaciones seguras",
        "onboarding.page1.feature3" to "Conciencia basada en el mapa",
        "onboarding.page1.feature4" to "Compatibilidad multiplataforma",
        "onboarding.page2.title" to "Seguro y certificado",
        "onboarding.page2.desc" to "OmniTAK admite autenticación basada en certificados para conexiones seguras a servidores TAK.",
        "onboarding.page2.feature1" to "Compatibilidad con certificados de cliente",
        "onboarding.page2.feature2" to "Cifrado TLS/SSL",
        "onboarding.page2.feature3" to "Integración con el almacén de claves",
        "onboarding.page2.feature4" to "Inscripción automática",
        "onboarding.page3.title" to "Configuración rápida y fácil",
        "onboarding.page3.desc" to "Conéctate en segundos con opciones de configuración inteligentes. Múltiples métodos de conexión para cada situación.",
        "onboarding.page3.feature1" to "Escaneo de código QR",
        "onboarding.page3.feature2" to "Detección automática",
        "onboarding.page3.feature3" to "Ajustes preestablecidos comunes",
        "onboarding.page3.feature4" to "Configuración manual",
        "onboarding.page4.title" to "¿Listo para conectar?",
        "onboarding.page4.desc" to "Vamos a conectarte a un servidor TAK. Elige el método que mejor te funcione.",
        "onboarding.page4.feature1" to "Conéctate en < 30 segundos",
        "onboarding.page4.feature2" to "Sin conocimientos técnicos",
        "onboarding.page4.feature3" to "Compatibilidad total con ATAK",
        "onboarding.page4.feature4" to "Funciona con cualquier servidor TAK",
        "onboarding.page5.title" to "Hazlo tuyo",
        "onboarding.page5.desc" to "La barra de herramientas inferior es totalmente personalizable: pon al frente las herramientas que realmente usas.",
        "onboarding.page5.feature1" to "Mantén pulsada la barra para empezar a editar",
        "onboarding.page5.feature2" to "Arrastra los iconos para reordenar, toca − para quitar",
        "onboarding.page5.feature3" to "Toca + para añadir Soltar pin, Medir, Rutas y más",
        "onboarding.page5.feature4" to "Vuelve a abrirla cuando quieras en Ajustes ▸ Personalizar barra",
    )

    // Ukrainian — onboarding parity with the other European catalogues (#156).
    private val UK: Map<String, String> = mapOf(
        "onboarding.skip" to "Пропустити",
        "onboarding.continue" to "Далі",
        "onboarding.getStarted" to "Почати",
        "onboarding.back" to "Назад",
        "onboarding.page1.title" to "Ласкаво просимо до OmniTAK",
        "onboarding.page1.desc" to "Ваш потужний клієнт Android для серверів Team Awareness Kit (TAK). Підключайтеся, діліться та співпрацюйте в реальному часі.",
        "onboarding.page1.feature1" to "Обмін позицією в реальному часі",
        "onboarding.page1.feature2" to "Захищений зв'язок",
        "onboarding.page1.feature3" to "Ситуаційна обізнаність на карті",
        "onboarding.page1.feature4" to "Підтримка багатьох платформ",
        "onboarding.page2.title" to "Безпечно та сертифіковано",
        "onboarding.page2.desc" to "OmniTAK підтримує автентифікацію на основі сертифікатів для безпечних підключень до серверів TAK.",
        "onboarding.page2.feature1" to "Підтримка клієнтських сертифікатів",
        "onboarding.page2.feature2" to "Шифрування TLS/SSL",
        "onboarding.page2.feature3" to "Інтеграція зі сховищем ключів",
        "onboarding.page2.feature4" to "Автоматична реєстрація",
        "onboarding.page3.title" to "Швидке та просте налаштування",
        "onboarding.page3.desc" to "Підключайтеся за лічені секунди завдяки розумним параметрам налаштування. Багато способів підключення для будь-якого сценарію.",
        "onboarding.page3.feature1" to "Сканування QR-коду",
        "onboarding.page3.feature2" to "Автоматичне виявлення",
        "onboarding.page3.feature3" to "Поширені шаблони",
        "onboarding.page3.feature4" to "Ручне налаштування",
        "onboarding.page4.title" to "Готові підключитися?",
        "onboarding.page4.desc" to "Підключимо вас до сервера TAK. Виберіть спосіб, який вам найкраще підходить.",
        "onboarding.page4.feature1" to "Підключення менш ніж за 30 секунд",
        "onboarding.page4.feature2" to "Не потрібні технічні знання",
        "onboarding.page4.feature3" to "Повна сумісність з ATAK",
        "onboarding.page4.feature4" to "Працює з будь-яким сервером TAK",
        "onboarding.page5.title" to "Зробіть на свій смак",
        "onboarding.page5.desc" to "Нижню панель інструментів можна повністю налаштувати — винесіть наперед інструменти, якими ви справді користуєтеся.",
        "onboarding.page5.feature1" to "Утримуйте панель, щоб почати редагування",
        "onboarding.page5.feature2" to "Перетягуйте значки для зміни порядку, торкніться −, щоб видалити",
        "onboarding.page5.feature3" to "Торкніться +, щоб додати Скинути пін, Вимірювання, Маршрути тощо",
        "onboarding.page5.feature4" to "Відкривайте будь-коли через Налаштування ▸ Налаштувати панель",
    )
}
