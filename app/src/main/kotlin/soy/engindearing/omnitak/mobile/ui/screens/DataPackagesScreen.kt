package soy.engindearing.omnitak.mobile.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.domain.DataPackages
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.theme.HostileRed
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent
import soy.engindearing.omnitak.mobile.ui.theme.TacticalBackground
import soy.engindearing.omnitak.mobile.ui.theme.TacticalSurface
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * The data packages this phone has taken in: what each put on the map, and the files it kept,
 * which can be opened or shared from here. Import data package picks a .zip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPackagesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OmniTAKApp
    val packages by app.dataPackages.packages.collectAsState()
    val importing by app.dataPackages.importing.collectAsState()
    var pendingRemove by remember { mutableStateOf<DataPackages.Received?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) app.dataPackages.importUri(uri)
    }

    Scaffold(
        containerColor = TacticalBackground,
        topBar = {
            TopAppBar(
                title = { Text(Loc.t("datapackages.title"), color = MaterialTheme.colorScheme.onBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TacticalAccent)
                    }
                },
                actions = {
                    TextButton(onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                        Text(Loc.t("datapackages.import"), color = TacticalAccent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = TacticalBackground),
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (importing > 0) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = TacticalAccent) }
            }
            if (packages.isEmpty()) {
                item {
                    Text(
                        Loc.t("datapackages.empty"),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(items = packages, key = { it.id }) { received ->
                PackageCard(
                    received = received,
                    onOpen = { kept -> openKept(context, app.dataPackages.fileFor(received, kept), share = false) },
                    onShare = { kept -> openKept(context, app.dataPackages.fileFor(received, kept), share = true) },
                    onRemove = { pendingRemove = received },
                )
            }
        }
    }

    pendingRemove?.let { received ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(Loc.t("datapackages.remove.title", received.name)) },
            text = { Text(Loc.t("datapackages.remove.body")) },
            confirmButton = {
                TextButton(onClick = {
                    app.dataPackages.delete(received.id)
                    pendingRemove = null
                }) { Text(Loc.t("datapackages.remove"), color = HostileRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text(Loc.t("common.cancel")) }
            },
        )
    }
}

@Composable
private fun PackageCard(
    received: DataPackages.Received,
    onOpen: (DataPackages.KeptFile) -> Unit,
    onShare: (DataPackages.KeptFile) -> Unit,
    onRemove: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TacticalSurface)
            .padding(12.dp),
    ) {
        Text(
            received.name,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(received.receivedAtMs))
        Text(Loc.t("datapackages.from", received.from, time), color = muted, style = MaterialTheme.typography.labelSmall)
        val summary = dataPackageSummary(received)
        if (summary.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(summary, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodySmall)
        }
        if (received.problems.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(Loc.t("datapackages.problems"), color = HostileRed, style = MaterialTheme.typography.labelSmall)
            received.problems.forEach { Text("• $it", color = muted, style = MaterialTheme.typography.labelSmall) }
        }
        if (received.kept.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(Loc.t("datapackages.kept"), color = TacticalAccent, style = MaterialTheme.typography.labelMedium)
            received.kept.forEach { kept ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        // ATAK puts each file in a folder named by a uid; the file's own name says more.
                        Text(kept.name.substringAfterLast('/'), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodySmall)
                        Text(formatBytes(kept.size), color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { onOpen(kept) }) { Text(Loc.t("datapackages.open"), color = TacticalAccent) }
                    TextButton(onClick = { onShare(kept) }) { Text(Loc.t("datapackages.share"), color = TacticalAccent) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onRemove) { Text(Loc.t("datapackages.remove"), color = HostileRed) }
        }
    }
}

/**
 * One line saying what a package brought in: markers, shapes, overlays, icon sets, the basemap,
 * a server, and how many files it kept. Empty when it brought nothing.
 */
internal fun dataPackageSummary(received: DataPackages.Received): String = buildList {
    fun count(n: Int, key: String) {
        if (n == 1) add(Loc.t("$key.one")) else if (n > 1) add(Loc.t(key, n))
    }
    count(received.markers, "datapackages.part.markers")
    count(received.shapes, "datapackages.part.shapes")
    count(received.deletes, "datapackages.part.deletes")
    count(received.overlays.size, "datapackages.part.overlays")
    count(received.iconsets.size, "datapackages.part.iconsets")
    received.basemap?.let { add(Loc.t("datapackages.part.basemap", it)) }
    received.servers.forEach { add(Loc.t("datapackages.part.servers", it)) }
    count(received.kept.size, "datapackages.part.kept")
}.joinToString(" · ")

/** Hand a kept file to another app to open ([share] false) or to the share sheet. */
private fun openKept(context: Context, file: File?, share: Boolean) {
    if (file == null) return
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
    val intent = if (share) {
        Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
        }
    } else {
        Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime) }
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, Loc.t("datapackages.noApp", file.name), Toast.LENGTH_LONG).show()
    }
}
