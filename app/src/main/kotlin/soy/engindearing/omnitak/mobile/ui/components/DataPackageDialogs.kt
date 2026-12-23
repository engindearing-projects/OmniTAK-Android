package soy.engindearing.omnitak.mobile.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.domain.FileShareInbox
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.screens.dataPackageSummary
import soy.engindearing.omnitak.mobile.ui.screens.formatBytes
import soy.engindearing.omnitak.mobile.ui.theme.HostileRed
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent

/**
 * What the app says about data packages wherever the person is: a file a teammate offers (who sent
 * what, with Accept and Decline), then how it went; and what a data package opened, shared or
 * picked here brought in. One dialog at a time, oldest first. What the people this phone sent a
 * package to answered comes as a short note.
 */
@Composable
fun DataPackageDialogs() {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    val offers by app.fileShares.offers.collectAsState()
    val reports by app.dataPackages.reports.collectAsState()
    val packages by app.dataPackages.packages.collectAsState()

    val context = LocalContext.current
    // What the people this phone sent a package to answered.
    LaunchedEffect(Unit) {
        app.fileShares.answers.collect { a ->
            val text = if (a.success) Loc.t("send.answer.ok", a.callsign, a.name)
            else Loc.t("send.answer.no", a.callsign, a.name, a.reason)
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    val pending by app.dataPackages.pending.collectAsState()
    pending.firstOrNull()?.let { item ->
        AlertDialog(
            onDismissRequest = { app.dataPackages.cancel(item.id) },
            title = { Text(Loc.t("datapackages.report.title", item.name)) },
            text = {
                Column {
                    Text(Loc.t("datapackages.confirm.body"))
                    item.preview.servers.forEach {
                        Spacer(Modifier.height(8.dp))
                        Text(Loc.t("datapackages.confirm.server", it), color = HostileRed)
                    }
                    item.preview.certificates.forEach {
                        Text(Loc.t("datapackages.confirm.certificate", it), color = HostileRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { app.dataPackages.confirm(item.id) }) {
                    Text(Loc.t("datapackages.confirm.import"), color = TacticalAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { app.dataPackages.cancel(item.id) }) { Text(Loc.t("common.cancel")) }
            },
        )
        return
    }

    val offer = offers.firstOrNull()
    if (offer != null) {
        OfferDialog(offer, app.fileShares, packages)
        return
    }
    val report = reports.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = { app.dataPackages.reportSeen() },
        title = { Text(Loc.t("datapackages.report.title", report.packageName)) },
        text = {
            val received = report.received
            Column {
                when {
                    received == null -> Text(Loc.t("datapackages.report.refused", report.refusal ?: ""))
                    else -> {
                        val summary = dataPackageSummary(received)
                        val imported = received.markers + received.shapes + received.deletes + received.overlays.size +
                            received.iconsets.size + received.servers.size > 0 || received.basemap != null
                        Text(if (imported) summary else Loc.t("datapackages.report.nothing"))
                        if (received.problems.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(Loc.t("datapackages.problems"), color = HostileRed)
                            received.problems.forEach { Text("• $it") }
                        }
                        if (received.kept.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(Loc.t("datapackages.report.keptHint"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { app.dataPackages.reportSeen() }) { Text(Loc.t("common.ok"), color = TacticalAccent) }
        },
    )
}

@Composable
private fun OfferDialog(
    offer: FileShareInbox.Offer,
    inbox: FileShareInbox,
    packages: List<soy.engindearing.omnitak.mobile.domain.DataPackages.Received>,
) {
    val request = offer.request
    val fileName = request.filename.ifBlank { request.name }
    when (val state = offer.state) {
        FileShareInbox.State.Offered -> AlertDialog(
            // Back or a tap outside puts the offer away without answering it.
            onDismissRequest = { inbox.dismiss(offer.id) },
            title = { Text(Loc.t("fileshare.title", request.senderCallsign)) },
            text = {
                Text(Loc.t("fileshare.body", request.senderCallsign, fileName, formatBytes(request.sizeInBytes), offer.serverName))
            },
            confirmButton = {
                TextButton(onClick = { inbox.accept(offer.id) }) { Text(Loc.t("fileshare.accept"), color = TacticalAccent) }
            },
            dismissButton = {
                TextButton(onClick = { inbox.decline(offer.id) }) { Text(Loc.t("fileshare.decline")) }
            },
        )
        FileShareInbox.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(Loc.t("fileshare.title", request.senderCallsign)) },
            text = {
                Column {
                    Text(Loc.t("fileshare.downloading", fileName))
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(color = TacticalAccent)
                }
            },
            confirmButton = {},
        )
        is FileShareInbox.State.Imported -> AlertDialog(
            onDismissRequest = { inbox.dismiss(offer.id) },
            title = { Text(Loc.t("fileshare.title", request.senderCallsign)) },
            text = {
                val received = packages.firstOrNull { it.id == state.packageId }
                Column {
                    Text(Loc.t("fileshare.imported", received?.name ?: fileName))
                    received?.let { r ->
                        dataPackageSummary(r).takeIf { it.isNotEmpty() }?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it)
                        }
                        if (r.problems.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(Loc.t("datapackages.problems"), color = HostileRed)
                            r.problems.forEach { Text("• $it") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inbox.dismiss(offer.id) }) { Text(Loc.t("common.ok"), color = TacticalAccent) }
            },
        )
        is FileShareInbox.State.Failed -> AlertDialog(
            onDismissRequest = { inbox.dismiss(offer.id) },
            title = { Text(Loc.t("fileshare.title", request.senderCallsign)) },
            text = { Text(Loc.t("fileshare.failed", fileName, state.reason)) },
            confirmButton = {
                TextButton(onClick = { inbox.dismiss(offer.id) }) { Text(Loc.t("common.ok"), color = TacticalAccent) }
            },
        )
    }
}
