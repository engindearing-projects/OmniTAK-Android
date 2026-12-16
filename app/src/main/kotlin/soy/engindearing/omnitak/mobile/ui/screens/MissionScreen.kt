package soy.engindearing.omnitak.mobile.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import soy.engindearing.omnitak.mobile.OmniTAKApp
import soy.engindearing.omnitak.mobile.data.MissionFile
import soy.engindearing.omnitak.mobile.data.MissionItemInfo
import soy.engindearing.omnitak.mobile.data.MissionRole
import soy.engindearing.omnitak.mobile.domain.DataPackageOrigin
import soy.engindearing.omnitak.mobile.domain.FetchOutcome
import soy.engindearing.omnitak.mobile.domain.MissionFiles
import soy.engindearing.omnitak.mobile.domain.MissionSubscriptions
import soy.engindearing.omnitak.mobile.i18n.Loc
import soy.engindearing.omnitak.mobile.ui.theme.HostileRed
import soy.engindearing.omnitak.mobile.ui.theme.TacticalAccent
import soy.engindearing.omnitak.mobile.ui.theme.TacticalBackground
import soy.engindearing.omnitak.mobile.ui.theme.TacticalSurface
import java.io.File
import java.util.UUID

/**
 * One mission (Data Sync), opened from Mission Sync: what it is, this phone's role in it, its
 * markers and shapes and its files, and Subscribe / Unsubscribe. While subscribed it follows the
 * server's notices live; a role that may write adds files and takes items and files out of the
 * mission. A mission with a password asks for it once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionScreen(
    serverId: String,
    serverName: String,
    name: String,
    /** What the mission list said: opening it takes its password. */
    passwordProtected: Boolean = false,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as OmniTAKApp
    val context = LocalContext.current
    val subs = app.missionSubscriptions
    val all by subs.subscriptions.collectAsState()
    val live = all.firstOrNull { it.serverId == serverId && it.name == name }
    val contacts by app.contactStore.contacts.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg, withDismissAction = true) }
    }

    var view by remember { mutableStateOf<MissionSubscriptions.MissionView?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var askPassword by remember { mutableStateOf(false) }
    var wrongPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirmUnsubscribe by remember { mutableStateOf(false) }
    var selfUid by remember { mutableStateOf<String?>(null) }
    // The mission's token once known (its password's, or the subscription's): kept while the screen
    // is open, so leaving a password mission and joining it again doesn't ask for the password again.
    var knownToken by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { selfUid = app.userPrefsStore.ensureSelfUid() }

    BackHandler(onBack = onBack)

    fun load(password: String? = null) {
        scope.launch {
            loading = true
            try {
                view = subs.open(
                    serverId, serverName, name, password,
                    passwordHint = passwordProtected || live?.passwordProtected == true,
                    token = knownToken,
                ).also { opened -> opened.token?.let { knownToken = it } }
                failure = null
                askPassword = false
                wrongPassword = false
            } catch (e: MissionSubscriptions.Problem.NeedsPassword) {
                askPassword = true
            } catch (e: MissionSubscriptions.Problem.WrongPassword) {
                askPassword = true
                wrongPassword = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(serverId, name) { load() }

    val v = view
    val subscribed = live != null
    val role = if (subscribed) live?.role ?: v?.role else null
    val items: List<MissionItemInfo> = live?.items?.values?.map { it.info } ?: v?.items.orEmpty()
    val own: Set<String> = live?.items?.filterValues { it.own }?.keys ?: v?.own.orEmpty()
    val files: List<MissionFile> = live?.files ?: v?.files.orEmpty()
    val canWrite = live?.canWrite == true
    val description = v?.description ?: live?.description
    val creatorUid = v?.creatorUid ?: live?.creatorUid
    val isPassword = v?.passwordProtected ?: live?.passwordProtected ?: passwordProtected
    val inviteOnly = v?.inviteOnly ?: live?.inviteOnly ?: false

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val fileName = displayName(context, uri) ?: "file"
            val size = sizeOf(context, uri)
            if (size != null && size > MissionFiles.MAX_ADD_BYTES) {
                toast(Loc.t("mission.file.tooBig", fileName, formatBytes(MissionFiles.MAX_ADD_BYTES)))
                return@launch
            }
            toast(Loc.t("mission.file.adding", fileName))
            val bytes = withContext(Dispatchers.IO) { runCatching { readBounded(context, uri, MissionFiles.MAX_ADD_BYTES) }.getOrNull() }
            if (bytes == null) {
                toast(Loc.t("mission.file.tooBig", fileName, formatBytes(MissionFiles.MAX_ADD_BYTES)))
                return@launch
            }
            val type = context.contentResolver.getType(uri)
                ?: java.net.URLConnection.guessContentTypeFromName(fileName)
                ?: "application/octet-stream"
            subs.addFile(serverId, name, bytes, fileName, type).fold(
                onSuccess = { toast(Loc.t("mission.file.added", fileName, name)) },
                onFailure = { toast(Loc.t("mission.file.addFailed", fileName, it.message ?: it.javaClass.simpleName)) },
            )
        }
    }

    fun download(file: MissionFile) {
        toast(Loc.t("mission.download.started", file.name))
        scope.launch {
            val dest = File(app.cacheDir, "mission-file-${UUID.randomUUID()}")
            val wrapped = File(app.cacheDir, "mission-file-${UUID.randomUUID()}.zip")
            try {
                when (val r = app.missionSyncManager.fetchByHash(serverId, file.hash, file.size?.takeIf { it > 0 }, dest)) {
                    is FetchOutcome.Ok -> {
                        // A data package goes in as it is; any other file as a package holding just it.
                        val zip = if (MissionFiles.isZip(dest)) dest else withContext(Dispatchers.IO) {
                            MissionFiles.wrap(dest, file.name, wrapped)
                            wrapped
                        }
                        app.dataPackages.import(zip, file.name, DataPackageOrigin.Server(serverName))
                    }
                    is FetchOutcome.Failed -> toast(Loc.t("mission.download.failed", file.name, r.reason))
                }
            } finally {
                dest.delete()
                wrapped.delete()
            }
        }
    }

    Scaffold(
        containerColor = TacticalBackground,
        topBar = {
            TopAppBar(
                title = { Text(name, color = MaterialTheme.colorScheme.onBackground, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (subscribed) {
                                scope.launch {
                                    busy = true
                                    subs.reload(serverId, name).onFailure { toast(Loc.t("mission.open.failed", name, it.message ?: "")) }
                                    busy = false
                                }
                            } else {
                                load()
                            }
                        },
                        enabled = !loading && !busy,
                    ) {
                        if (loading || busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TacticalAccent)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = Loc.t("mission.refresh"), tint = TacticalAccent)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TacticalBackground,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner: PaddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TacticalSurface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            Loc.t("mission.onServer", serverName),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (subscribed) Badge(Loc.t("mission.badge.subscribed"), TacticalAccent)
                        if (isPassword) Badge(Loc.t("mission.badge.password"), Color(0xFFFFC107))
                        if (inviteOnly) Badge(Loc.t("mission.badge.inviteOnly"), Color(0xFF90CAF9))
                    }
                    if (!description.isNullOrBlank()) {
                        Text(description, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyMedium)
                    }
                    creatorUid?.let { uid ->
                        Text(
                            if (uid == selfUid) Loc.t("mission.createdBy.you")
                            else Loc.t("mission.createdBy", contacts[uid]?.callsign ?: uid),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (subscribed) Loc.t("mission.role.yours", roleLabel(role))
                        else Loc.t("mission.role.none", roleLabel(v?.defaultRole)),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (subscribed && !canWrite) {
                        Text(
                            Loc.t("mission.role.readonlyHint"),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (subscribed) {
                            OutlinedButton(onClick = { confirmUnsubscribe = true }, enabled = !busy) {
                                Text(Loc.t("mission.unsubscribe"), color = HostileRed)
                            }
                            if (canWrite) {
                                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) {
                                    Text(Loc.t("mission.file.add"), color = TacticalAccent)
                                }
                            }
                        } else {
                            Button(
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        subs.subscribe(serverId, serverName, name, token = v?.token ?: knownToken).fold(
                                            onSuccess = { toast(Loc.t("mission.subscribed", name)) },
                                            onFailure = { e ->
                                                if (e is MissionSubscriptions.Problem.NeedsPassword) askPassword = true
                                                else toast(Loc.t("mission.subscribe.failed", name, e.message ?: e.javaClass.simpleName))
                                            },
                                        )
                                        busy = false
                                    }
                                },
                                enabled = !busy && !loading && failure == null && (v != null || !isPassword),
                                colors = ButtonDefaults.buttonColors(containerColor = TacticalAccent, contentColor = TacticalBackground),
                            ) { Text(Loc.t("mission.subscribe")) }
                        }
                    }
                }
            }

            failure?.let { why ->
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(Loc.t("mission.open.failed", name, why), color = HostileRed, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { load() }) { Text(Loc.t("mission.retry"), color = TacticalAccent) }
                    }
                }
            }

            // Its contents once read (behind a password, nothing is known yet).
            if (v == null && !subscribed) return@LazyColumn

            item { MissionSection(Loc.t("mission.items"), "${items.size}") }
            if (items.isEmpty() && failure == null && !loading) {
                item { Hint(Loc.t("mission.items.none")) }
            }
            items(items, key = { "item:" + it.uid }) { item ->
                ItemRow(
                    item = item,
                    yours = item.uid in own,
                    onRemove = if (canWrite) {
                        {
                            scope.launch {
                                subs.removeItem(serverId, name, item.uid).fold(
                                    onSuccess = { toast(Loc.t("mission.removed", name)) },
                                    onFailure = { toast(Loc.t("mission.remove.failed", it.message ?: it.javaClass.simpleName)) },
                                )
                            }
                        }
                    } else null,
                )
            }

            item { MissionSection(Loc.t("mission.files"), "${files.size}") }
            if (files.isEmpty() && failure == null && !loading) {
                item { Hint(Loc.t("mission.files.none")) }
            }
            items(files, key = { "file:" + it.hash }) { file ->
                FileRow(
                    file = file,
                    onDownload = { download(file) },
                    onRemove = if (canWrite) {
                        {
                            scope.launch {
                                subs.removeFile(serverId, name, file.hash).fold(
                                    onSuccess = { toast(Loc.t("mission.removed", name)) },
                                    onFailure = { toast(Loc.t("mission.remove.failed", it.message ?: it.javaClass.simpleName)) },
                                )
                            }
                        }
                    } else null,
                )
            }
        }
    }

    if (askPassword) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {},
            containerColor = TacticalSurface,
            title = { Text(Loc.t("mission.password.title", name)) },
            text = {
                Column {
                    Text(Loc.t("mission.password.body"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(Loc.t("mission.password.field")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (wrongPassword) {
                        Spacer(Modifier.height(4.dp))
                        Text(Loc.t("mission.password.wrong"), color = HostileRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { load(password) }, enabled = password.isNotEmpty() && !loading) {
                    Text(Loc.t("mission.password.ok"), color = TacticalAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    askPassword = false
                    if (view == null) failure = MissionSubscriptions.Problem.NeedsPassword().message
                }) { Text(Loc.t("common.cancel")) }
            },
        )
    }

    if (confirmUnsubscribe) {
        AlertDialog(
            onDismissRequest = { confirmUnsubscribe = false },
            containerColor = TacticalSurface,
            title = { Text(Loc.t("mission.unsubscribe.title", name)) },
            text = { Text(Loc.t("mission.unsubscribe.body")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnsubscribe = false
                    live?.token?.let { knownToken = it }
                    scope.launch {
                        busy = true
                        subs.unsubscribe(serverId, name).fold(
                            onSuccess = {
                                toast(Loc.t("mission.unsubscribed", name))
                                load()
                            },
                            onFailure = { toast(Loc.t("mission.unsubscribe.failed", name, it.message ?: it.javaClass.simpleName)) },
                        )
                        busy = false
                    }
                }) { Text(Loc.t("mission.unsubscribe"), color = HostileRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnsubscribe = false }) { Text(Loc.t("common.cancel")) }
            },
        )
    }
}

/** A role as the person reads it: Owner, Subscriber, Read-only (a role TAK Server didn't name, in words). */
internal fun roleLabel(role: MissionRole?): String = when (role?.type) {
    null, MissionRole.SUBSCRIBER -> Loc.t("mission.role.subscriber")
    MissionRole.OWNER -> Loc.t("mission.role.owner")
    MissionRole.READ_ONLY -> Loc.t("mission.role.readonly")
    else -> role.type.removePrefix("MISSION_").lowercase().replace('_', ' ')
}

@Composable
private fun MissionSection(title: String, trailing: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        Text(
            trailing,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun Badge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.85f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, color = Color.Black, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ItemRow(item: MissionItemInfo, yours: Boolean, onRemove: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TacticalSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.label, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                if (yours) {
                    Spacer(Modifier.width(6.dp))
                    Text(Loc.t("mission.items.yours"), color = TacticalAccent, style = MaterialTheme.typography.labelSmall)
                }
            }
            item.type?.let {
                Text(it, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
        if (onRemove != null) {
            TextButton(onClick = onRemove) { Text(Loc.t("mission.remove"), color = HostileRed) }
        }
    }
}

@Composable
private fun FileRow(file: MissionFile, onDownload: () -> Unit, onRemove: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TacticalSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(file.name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            val details = listOfNotNull(file.size?.takeIf { it > 0 }?.let { formatBytes(it) }, file.submitter).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
            }
        }
        TextButton(onClick = onDownload) { Text(Loc.t("mission.download"), color = TacticalAccent) }
        if (onRemove != null) {
            TextButton(onClick = onRemove) { Text(Loc.t("mission.remove"), color = HostileRed) }
        }
    }
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

private fun sizeOf(context: Context, uri: Uri): Long? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
    }
}.getOrNull()

/** The document's bytes, or null when it holds more than [max]. */
private fun readBounded(context: Context, uri: Uri, max: Long): ByteArray? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
