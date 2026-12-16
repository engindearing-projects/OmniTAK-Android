package soy.engindearing.omnitak.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.domain.ServerHealth
import soy.engindearing.omnitak.mobile.domain.ServerHealthProjection
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.components.dotColor
import soy.engindearing.omnitak.mobile.ui.theme.HostileRed
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent
import soy.engindearing.omnitak.mobile.ui.theme.TacticalBackground
import soy.engindearing.omnitak.mobile.ui.theme.TacticalSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServersScreen(
    onAdd: () -> Unit,
    onQuickConnect: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onDataPackages: () -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    // A TAK data package: a connection package sets up its server; anything else in it
    // (markers, overlays, icon sets) is imported too, and the rest kept under Data packages.
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) app.dataPackages.importUri(uri)
    }
    val importPackage = {
        importPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }
    val manager = app.serverManager
    val servers by manager.servers.collectAsState()
    val active by manager.activeServer.collectAsState()
    // Per-server live state — every card reflects its own connection, not
    // just whichever server happens to be "active" (multi-server).
    val serverStates by manager.serverStates.collectAsState()
    // Delete is destructive (a row carries enrollment artifacts — cert,
    // CA pin — that may need admin credentials to redo), so a fat-finger
    // on the trash icon must confirm first. Same pattern as the
    // overlays sheet's "Delete all overlays?" dialog.
    var pendingDelete by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<TAKServer?>(null)
    }

    Scaffold(
        containerColor = TacticalBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text("TAK Servers", color = MaterialTheme.colorScheme.onBackground)
                },
                actions = {
                    // #100 — scan a standard TAK / ATAK enrollment QR
                    // (tak://…/enroll) to CSR-enroll a cert and connect. The
                    // reliable in-app on-ramp that doesn't depend on the OS
                    // camera app routing the tak:// scheme back to us.
                    IconButton(onClick = onScanQr) {
                        Icon(
                            Icons.Filled.QrCodeScanner,
                            contentDescription = "Scan enrollment QR",
                            tint = TacticalAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    // Quick Connect — request a client cert from the server's
                    // enrollment endpoint instead of importing a pre-issued .p12.
                    // BUG-C (closed-test, May 2026) — the icon-only bolt was
                    // not discoverable; testers couldn't tell it was for cert
                    // enrollment vs. the + (manual add). Show a visible label.
                    TextButton(onClick = onQuickConnect) {
                        Icon(
                            Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = TacticalAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Quick Connect", color = TacticalAccent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TacticalBackground,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                containerColor = TacticalAccent,
                contentColor = TacticalBackground,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add server")
            }
        },
    ) { inner: PaddingValues ->
        if (servers.isEmpty()) {
            EmptyServers(Modifier.padding(inner), onImport = importPackage, onDataPackages = onDataPackages)
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { DataPackageRow(onImport = importPackage, onList = onDataPackages) }
                items(items = servers, key = { it.id }) { server ->
                    // #209: the same projection the map's top bar uses.
                    val health = ServerHealthProjection.project(
                        enabled = server.enabled,
                        state = serverStates[server.id],
                    )
                    ServerCard(
                        server = server,
                        isActive = active?.id == server.id,
                        health = health,
                        onTap = { manager.setActive(server.id) },
                        onToggle = { manager.toggleEnabled(server.id) },
                        onDelete = { pendingDelete = server },
                        onConnectToggle = {
                            // Connect/disconnect just this server — others stay up.
                            if (health.isLive) manager.disconnect(server.id)
                            else manager.connect(server)
                        },
                    )
                }
            }
        }
    }

    pendingDelete?.let { server ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(Loc.t("servers.delete.title", server.name)) },
            text = { Text(Loc.t("servers.delete.body")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        manager.deleteServer(server.id)
                        pendingDelete = null
                    },
                ) { Text(Loc.t("servers.delete.confirm"), color = HostileRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(Loc.t("common.cancel"))
                }
            },
        )
    }
}

/** Import data package (a .zip from the phone) and the list of the packages taken in. */
@Composable
private fun DataPackageRow(onImport: () -> Unit, onList: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onImport) {
            Text(Loc.t("datapackages.import"), color = TacticalAccent)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onList) {
            Text(Loc.t("datapackages.title"), color = TacticalAccent)
        }
    }
}

@Composable
private fun EmptyServers(
    modifier: Modifier = Modifier,
    onImport: () -> Unit = {},
    onDataPackages: () -> Unit = {},
) {
    // #207 — the hint text is taller than a landscape phone viewport.
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Storage,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = TacticalAccent.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "No TAK servers configured",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Scan (▣) a TAK/ATAK enrollment QR to enroll and connect in one " +
                "tap, tap + to enter a server manually, Quick Connect (⚡) " +
                "to auto-enroll a certificate from a TAK Server's enrollment " +
                "endpoint, or import the data package your administrator sent.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(16.dp))
        DataPackageRow(onImport = onImport, onList = onDataPackages)
    }
}

@Composable
private fun ServerCard(
    server: TAKServer,
    isActive: Boolean,
    health: ServerHealth,
    onTap: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onConnectToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TacticalSurface)
            .clickable(onClick = onTap)
            .padding(start = 0.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left accent stripe — bright when active, dim otherwise
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(56.dp)
                .background(if (isActive) TacticalAccent else Color.Transparent),
        )
        Spacer(Modifier.width(12.dp))

        // Connection dot: the shared health projection (#209), same colours as
        // the map's top bar. The active server is marked by the stripe on the left.
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(health.dotColor()),
        )
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    server.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold,
                )
                if (server.useTLS) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "TLS",
                        modifier = Modifier.size(12.dp),
                        tint = TacticalAccent,
                    )
                }
            }
            Text(
                "${server.host}:${server.port}  ·  ${server.protocol.uppercase()}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            )
        }

        val isLive = health.isLive
        IconButton(
            onClick = onConnectToggle,
            enabled = server.enabled,
        ) {
            Icon(
                if (isLive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = if (isLive) "Disconnect" else "Connect",
                // #209: Stop is an action, not a status. A red Stop on a healthy
                // green row read as "this server is down", so it stays neutral and
                // the dot alone carries the state.
                tint = if (isLive) {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                } else {
                    TacticalAccent
                },
            )
        }

        Switch(
            checked = server.enabled,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = TacticalBackground,
                checkedTrackColor = TacticalAccent,
            ),
        )

        IconButton(onClick = onDelete) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "Delete ${server.name}",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            )
        }
    }
}
