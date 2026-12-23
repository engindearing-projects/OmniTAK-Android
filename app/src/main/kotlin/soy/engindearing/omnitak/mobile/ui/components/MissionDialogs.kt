package soy.engindearing.omnitak.mobile.ui.components

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.domain.MissionSubscriptions
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.screens.roleLabel
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent

/**
 * Data Sync wherever the person is: an invitation to a mission (who invites, to what, as what,
 * with Accept and Decline), one at a time, oldest first; and a short note when a mission this
 * phone follows is deleted, it's taken out of one, or its role in one changes.
 */
@Composable
fun MissionDialogs() {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    val subs = app.missionSubscriptions
    val invitations by subs.invitations.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        subs.notes.collect { note ->
            val text = when (note) {
                is MissionSubscriptions.Note.Deleted -> Loc.t("mission.note.deleted", note.missionName, note.serverName)
                is MissionSubscriptions.Note.Removed -> Loc.t("mission.note.removed", note.missionName)
                is MissionSubscriptions.Note.RoleChanged -> Loc.t("mission.note.role", note.missionName, roleLabel(note.role))
                is MissionSubscriptions.Note.CatchUpFailed -> Loc.t("mission.note.catchUp", note.missionName, note.reason)
                is MissionSubscriptions.Note.LeftOffline -> Loc.t("mission.note.leftOffline", note.missionName, note.reason)
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    val invitation = invitations.firstOrNull() ?: return
    var busy by remember(invitation.key) { mutableStateOf(false) }
    val author = invitation.authorUid?.let { uid -> app.contactStore.contacts.value[uid]?.callsign ?: uid }
        ?: Loc.t("mission.invite.someone")
    AlertDialog(
        onDismissRequest = {},
        title = { Text(Loc.t("mission.invite.title", invitation.missionName)) },
        text = {
            Text(Loc.t("mission.invite.body", author, invitation.missionName, invitation.serverName, roleLabel(invitation.role)))
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        subs.accept(invitation).fold(
                            onSuccess = { Toast.makeText(context, Loc.t("mission.subscribed", invitation.missionName), Toast.LENGTH_SHORT).show() },
                            onFailure = {
                                Toast.makeText(
                                    context,
                                    Loc.t("mission.invite.failed", invitation.missionName, it.message ?: it.javaClass.simpleName),
                                    Toast.LENGTH_LONG,
                                ).show()
                                subs.dismiss(invitation)
                            },
                        )
                        busy = false
                    }
                },
            ) { Text(Loc.t("mission.invite.accept"), color = TacticalAccent) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { scope.launch { subs.decline(invitation) } }) {
                Text(Loc.t("mission.invite.decline"))
            }
        },
    )
}
