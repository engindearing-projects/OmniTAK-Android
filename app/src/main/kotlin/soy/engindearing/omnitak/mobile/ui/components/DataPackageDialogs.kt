package soy.engindearing.omnitak.mobile.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.screens.dataPackageSummary
import soy.engindearing.omnitak.mobile.ui.theme.HostileRed
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent

/**
 * What the app says about a data package opened, shared or picked here, wherever the person is:
 * what it brought in. One dialog at a time, oldest first.
 */
@Composable
fun DataPackageDialogs() {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    val reports by app.dataPackages.reports.collectAsState()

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
