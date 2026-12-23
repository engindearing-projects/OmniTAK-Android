package soy.engindearing.omnitak.mobile.domain

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import soy.engindearing.omnitak.mobile.data.CoTParser
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.MissionChange
import soy.engindearing.omnitak.mobile.data.MissionFile
import soy.engindearing.omnitak.mobile.data.MissionItemInfo
import soy.engindearing.omnitak.mobile.data.MissionRole
import soy.engindearing.omnitak.mobile.data.MissionSubscribed
import soy.engindearing.omnitak.mobile.data.MissionSubscriber
import soy.engindearing.omnitak.mobile.data.MissionXml
import soy.engindearing.omnitak.mobile.data.ShapeXml
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.TakMissionDetail
import soy.engindearing.omnitak.mobile.data.TakRestApiClient
import java.io.File
import java.util.concurrent.TimeUnit

/** The Marti calls Data Sync makes, one server at a time ([MissionSyncManager] makes them over [TakRestApiClient]). */
interface MissionApi {
    suspend fun mission(serverId: String, name: String, token: String?): TakMissionDetail
    suspend fun cot(serverId: String, name: String, token: String?): List<String>
    /** The latest event the server holds under [uid], or null when it holds none. */
    suspend fun item(serverId: String, uid: String): String?
    suspend fun subscribers(serverId: String, name: String, token: String?): List<MissionSubscriber>
    suspend fun token(serverId: String, name: String, password: String): String
    suspend fun subscribe(serverId: String, name: String, clientUid: String, token: String?): MissionSubscribed
    suspend fun unsubscribe(serverId: String, name: String, clientUid: String, token: String?)
    suspend fun changes(serverId: String, name: String, secondsAgo: Long, token: String?): List<MissionChange>
    suspend fun decline(serverId: String, name: String, clientUid: String)
    suspend fun removeContent(serverId: String, name: String, uid: String?, hash: String?, creatorUid: String, token: String?)
    /** Upload [bytes] and add it to the mission; the file's SHA-256. */
    suspend fun addFile(
        serverId: String,
        name: String,
        bytes: ByteArray,
        filename: String,
        contentType: String,
        creatorUid: String,
        token: String?,
        /** The mission has a password or takes invitations only: the file must not be listed to everyone. */
        restricted: Boolean,
    ): String
}

/**
 * Data Sync: the TAK Server missions this phone is subscribed to, kept up to date the way ATAK's
 * Data Sync keeps them.
 *
 * - Subscribing (`PUT {name}/subscription?uid=<this phone>`) puts the mission's markers and shapes
 *   on the map, marked as the mission's (their source reads "Mission: NAME"), and lists its files.
 *   A mission with a password asks for it once: it gets the mission's token
 *   (`GET {name}/token?password=`), which goes in `MissionAuthorization` from then on and is kept
 *   with the subscription.
 * - The server's notices keep it current ([notice]): `t-x-m-c` adds a marker or shape (fetched
 *   from the server) or a file, or takes one out; `t-x-m-d` drops a deleted mission and what it
 *   put on the map; `t-x-m-r` changes this phone's role (none: it was taken out); `t-x-m-i` is an
 *   invitation, listed in [invitations] to accept or decline; `t-x-m-n` refreshes the mission list.
 *   Notices are never map items.
 * - When a server connects again, each of its missions catches up with what changed meanwhile
 *   (`GET {name}/changes?secago=`), and this phone's role is read again.
 * - Subscriptions, their tokens, their files and the mission's markers and shapes are kept on the
 *   phone, so a restart puts them back on the map and catches up.
 *
 * This phone's own markers and shapes in a mission stay its own on the map: Remove from mission
 * only takes them out of the mission.
 */
class MissionSubscriptions(
    private val scope: CoroutineScope,
    private val api: MissionApi,
    private val storage: Storage,
    private val contactStore: ContactStore,
    private val drawingStore: DrawingStore,
    private val selfUid: suspend () -> String,
    /** Send [xml] through the stream of the server [serverId]; false when it isn't connected. */
    private val send: suspend (xml: String, serverId: String) -> Boolean,
    /** A mission was made or deleted on [serverId]: its mission list is worth reading again. */
    private val listChanged: suspend (serverId: String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val saveDelayMs: Long = SAVE_DELAY_MS,
) : ServerManager.MissionHook {

    /** One marker or shape of a mission: what the server says it is, and its CoT when it's a teammate's. */
    @Serializable
    data class Item(
        val info: MissionItemInfo,
        /** The CoT as last received; null for this phone's own items, which the map holds as its own. */
        val xml: String? = null,
        /** This phone's own marker or shape, in the mission. */
        val own: Boolean = false,
        /** It was on the map before this phone subscribed: leaving the mission doesn't take it off. */
        val keep: Boolean = false,
        /** An own item deleted on this phone: a restart or catch-up doesn't bring it back. */
        val deletedHere: Boolean = false,
    )

    @Serializable
    data class Subscription(
        val serverId: String,
        val serverName: String,
        val name: String,
        val description: String? = null,
        val creatorUid: String? = null,
        val passwordProtected: Boolean = false,
        val inviteOnly: Boolean = false,
        val role: MissionRole? = null,
        /**
         * The mission's token, from its password, an invitation or the subscription: it goes in
         * `MissionAuthorization`. Kept beside the client certificate the server also requires, so
         * it is no more exposed than that certificate's own file.
         */
        val token: String? = null,
        /** When this phone last caught up with the mission, by this phone's clock. */
        val syncedAtMs: Long = 0L,
        val items: Map<String, Item> = emptyMap(),
        val files: List<MissionFile> = emptyList(),
    ) {
        val key: String get() = key(serverId, name)

        /** How the map labels the mission's markers and shapes. */
        val label: String get() = label(name)

        val canWrite: Boolean get() = role?.canWrite == true
    }

    /** An invitation to a mission, waiting to be accepted or declined. */
    data class Invitation(
        val serverId: String,
        val serverName: String,
        val missionName: String,
        val authorUid: String?,
        val token: String?,
        val role: MissionRole?,
        val receivedAtMs: Long,
    ) {
        val key: String get() = key(serverId, missionName)
    }

    /** Something to tell the person once. */
    sealed interface Note {
        val missionName: String

        data class Deleted(override val missionName: String, val serverName: String) : Note
        data class Removed(override val missionName: String) : Note
        data class RoleChanged(override val missionName: String, val role: MissionRole) : Note
        data class CatchUpFailed(override val missionName: String, val reason: String) : Note
        /** Left on this phone, though the server couldn't be told. */
        data class LeftOffline(override val missionName: String, val reason: String) : Note
    }

    /** What the mission screen shows. */
    data class MissionView(
        val serverId: String,
        val serverName: String,
        val name: String,
        val description: String?,
        val creatorUid: String?,
        val passwordProtected: Boolean,
        val inviteOnly: Boolean,
        /** This phone's role, when it's subscribed. */
        val role: MissionRole?,
        /** The role subscribing gives. */
        val defaultRole: MissionRole?,
        val subscribed: Boolean,
        val items: List<MissionItemInfo>,
        /** Which of [items] are this phone's own. */
        val own: Set<String>,
        val files: List<MissionFile>,
        /** The token the password got, for subscribing without asking again. */
        val token: String? = null,
    )

    /** Why a mission couldn't be opened or joined, for the screen to say. */
    sealed class Problem(message: String) : Exception(message) {
        class NeedsPassword : Problem("needs its password")
        class WrongPassword : Problem("wrong password")
        class Refused(reason: String) : Problem(reason)
        class Failed(reason: String) : Problem(reason)
    }

    /** Where the subscriptions are kept. */
    interface Storage {
        fun load(): List<Subscription>
        fun save(subscriptions: List<Subscription>)
    }

    /** [Storage] in a JSON file in the app's own files. */
    class FileStorage(private val file: File) : Storage {
        private val json = Json { ignoreUnknownKeys = true }

        override fun load(): List<Subscription> {
            if (!file.isFile) return emptyList()
            return runCatching { json.decodeFromString<List<Subscription>>(file.readText()) }
                .onFailure { Log.w(TAG, "Couldn't read the mission subscriptions: ${it.javaClass.simpleName}") }
                .getOrDefault(emptyList())
        }

        override fun save(subscriptions: List<Subscription>) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(subscriptions))
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                    tmp.delete()
                }
            }.onFailure { Log.w(TAG, "Couldn't save the mission subscriptions: ${it.javaClass.simpleName}") }
        }
    }

    private val _subscriptions = MutableStateFlow<List<Subscription>>(emptyList())
    /** The missions this phone is subscribed to, by server and name. */
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _invitations = MutableStateFlow<List<Invitation>>(emptyList())
    /** Invitations waiting for an answer, oldest first. */
    val invitations: StateFlow<List<Invitation>> = _invitations.asStateFlow()

    private val _notes = MutableSharedFlow<Note>(extraBufferCapacity = 32)
    val notes: SharedFlow<Note> = _notes.asSharedFlow()

    /** One mission operation at a time, so notices, catching up and the person's actions apply in order. */
    private val work = Mutex()

    /** uid -> the keys of the subscriptions that hold it as a teammate's item. Read on every frame, so a plain snapshot. */
    @Volatile
    private var index: Map<String, Set<String>> = emptyMap()

    private var saveJob: Job? = null
    private val saveLock = Any()

    /** The last notice being applied: each waits for the one before it, so they apply as they came. */
    private var lastNotice: Job? = null

    init {
        contactStore.addRemoveListener(::deletedOnMap)
        drawingStore.addRemoveListener(::deletedOnMap)
    }

    private fun deletedOnMap(uid: String) {
        if (_subscriptions.value.none { it.items[uid]?.own == true }) return
        _subscriptions.update { list ->
            list.map { s ->
                val item = s.items[uid]?.takeIf { it.own } ?: return@map s
                s.copy(items = s.items + (uid to item.copy(xml = null, deletedHere = true)))
            }
        }
        saveSoon()
    }

    /** Read what was kept and put each mission's markers and shapes back on the map. Call once, as the app starts. */
    suspend fun restore() = withContext(io) {
        work.withLock {
            val kept = storage.load()
            _subscriptions.value = kept
            reindex()
            kept.forEach { s ->
                s.items.values.forEach { item ->
                    val xml = item.xml ?: return@forEach
                    if (item.own) putOwnBack(xml) else putOnMap(xml, s)
                }
            }
            if (kept.isNotEmpty()) Log.i(TAG, "Restored ${kept.size} mission subscription(s)")
        }
    }

    /**
     * Catch each mission up as its server connects. [connected] is the set of servers with a live
     * stream; run until cancelled, on the application scope.
     */
    suspend fun followConnections(connected: Flow<Set<String>>) {
        var before = emptySet<String>()
        connected.collect { ids ->
            val fresh = ids - before
            before = ids
            fresh.forEach { serverId -> scope.launch(io) { catchUp(serverId) } }
        }
    }

    fun find(serverId: String, name: String): Subscription? =
        _subscriptions.value.firstOrNull { it.serverId == serverId && it.name == name }

    /** Subscribed missions on [serverId] this phone may add to. */
    fun writable(serverId: String? = null): List<Subscription> =
        _subscriptions.value.filter { it.canWrite && (serverId == null || it.serverId == serverId) }

    /** The subscribed missions [uid] is in (this phone's own items included). */
    fun holding(uid: String): List<Subscription> = _subscriptions.value.filter { uid in it.items }

    // ------------------------------------------------------------------
    // The server's notices and the stream (ServerManager.MissionHook)
    // ------------------------------------------------------------------

    override fun notice(xml: String, server: TAKServer) {
        val notice = MissionXml.parseNotice(xml) ?: return
        synchronized(saveLock) {
            val before = lastNotice
            lastNotice = scope.launch(io) {
                before?.join()
                runCatching { handle(notice, server) }
                    .onFailure { Log.w(TAG, "Mission notice for ${notice.missionName} not applied: ${it.javaClass.simpleName}: ${it.message}") }
            }
        }
    }

    override fun item(uid: String, xml: String, server: TAKServer): String? {
        val keys = index[uid] ?: return null
        var label: String? = null
        _subscriptions.update { list ->
            list.map { s ->
                if (s.serverId != server.id || s.key !in keys) return@map s
                val item = s.items[uid] ?: return@map s
                if (item.own) return@map s
                if (!item.keep) label = s.label
                s.copy(items = s.items + (uid to item.copy(xml = xml)))
            }
        }
        saveSoon()
        return label
    }

    private suspend fun handle(notice: MissionXml.Notice, server: TAKServer) = work.withLock {
        when (notice) {
            is MissionXml.Changed -> {
                val s = find(server.id, notice.missionName) ?: return@withLock
                val updated = apply(s, notice.changes)
                replace(updated)
            }
            is MissionXml.Created -> listChanged(server.id)
            is MissionXml.Deleted -> {
                find(server.id, notice.missionName)?.let { s ->
                    drop(s)
                    _notes.tryEmit(Note.Deleted(s.name, server.name))
                }
                listChanged(server.id)
            }
            is MissionXml.RoleChanged -> {
                val s = find(server.id, notice.missionName) ?: return@withLock
                val role = notice.role
                if (role == null) {
                    drop(s)
                    _notes.tryEmit(Note.Removed(s.name))
                } else if (role != s.role) {
                    replace(s.copy(role = role))
                    _notes.tryEmit(Note.RoleChanged(s.name, role))
                }
            }
            is MissionXml.Invited -> {
                if (find(server.id, notice.missionName) != null) return@withLock
                val invitation = Invitation(
                    serverId = server.id,
                    serverName = server.name,
                    missionName = notice.missionName,
                    authorUid = notice.authorUid,
                    token = notice.token,
                    role = notice.role,
                    receivedAtMs = now(),
                )
                _invitations.update { list -> list.filterNot { it.key == invitation.key } + invitation }
            }
            is MissionXml.Other -> Unit
        }
    }

    // ------------------------------------------------------------------
    // Opening, joining and leaving
    // ------------------------------------------------------------------

    /**
     * Read the mission [name] on [serverId] for its screen. With [password], its token is got
     * first and used; else the subscription's, or [token] (one the screen already holds). A
     * refusal asks for the password when [passwordHint] says the mission has one (the mission
     * list says so). Throws [Problem].
     */
    suspend fun open(
        serverId: String,
        serverName: String,
        name: String,
        password: String? = null,
        passwordHint: Boolean = true,
        token: String? = null,
    ): MissionView = withContext(io) {
        val existing = find(serverId, name)
        val token = if (password != null) passwordToken(serverId, name, password) else existing?.token ?: token
        val detail = try {
            api.mission(serverId, name, token)
        } catch (e: TakRestApiClient.ApiException) {
            throw when {
                e.httpCode == 403 && password == null && passwordHint -> Problem.NeedsPassword()
                e.httpCode == 403 -> Problem.Refused(e.message ?: "refused")
                e.httpCode == 404 -> Problem.Failed("it's no longer on $serverName")
                else -> Problem.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        val self = selfUid()
        val mine = runCatching { api.subscribers(serverId, name, token) }.getOrNull()?.firstOrNull { it.clientUid == self }
        if (existing != null && mine?.role != null && mine.role != existing.role) {
            work.withLock { find(serverId, name)?.let { replace(it.copy(role = mine.role)) } }
        }
        val current = find(serverId, name)
        MissionView(
            serverId = serverId,
            serverName = serverName,
            name = detail.name,
            description = detail.description,
            creatorUid = detail.creatorUid,
            passwordProtected = detail.passwordProtected,
            inviteOnly = detail.inviteOnly,
            role = current?.role ?: mine?.role,
            defaultRole = detail.defaultRole,
            subscribed = current != null,
            items = current?.items?.values?.map { it.info } ?: detail.items,
            own = current?.items?.filterValues { it.own }?.keys.orEmpty(),
            files = current?.files ?: detail.files,
            token = token,
        )
    }

    /**
     * Subscribe this phone to [name] on [serverId], with [token] (the mission's, from its password,
     * or an invitation's), then put its markers and shapes on the map and list its files.
     */
    suspend fun subscribe(serverId: String, serverName: String, name: String, token: String? = null): Result<Subscription> =
        withContext(io) {
            runCatching {
                work.withLock {
                    val self = selfUid()
                    val existing = find(serverId, name)
                    val useToken = token ?: existing?.token
                    val answer = try {
                        api.subscribe(serverId, name, self, useToken)
                    } catch (e: TakRestApiClient.ApiException) {
                        throw when (e.httpCode) {
                            403 -> if (useToken == null) Problem.NeedsPassword() else Problem.Refused(e.message ?: "refused")
                            404 -> Problem.Failed("it's no longer on $serverName")
                            else -> Problem.Failed(e.message ?: e.javaClass.simpleName)
                        }
                    }
                    val keptToken = answer.token ?: useToken
                    val detail = api.mission(serverId, name, keptToken)
                    val role = answer.role
                        ?: runCatching { api.subscribers(serverId, name, keptToken) }.getOrNull()
                            ?.firstOrNull { it.clientUid == self }?.role
                        ?: detail.defaultRole
                    val read = runCatching { api.cot(serverId, name, keptToken) }
                    val events = read.getOrDefault(emptyList())
                    val started = now()
                    val base = existing ?: Subscription(serverId = serverId, serverName = serverName, name = name)
                    val subscription = reconcile(
                        base.copy(
                            serverName = serverName,
                            description = detail.description,
                            creatorUid = detail.creatorUid,
                            passwordProtected = detail.passwordProtected,
                            inviteOnly = detail.inviteOnly,
                            role = role,
                            token = keptToken,
                        ),
                        detail,
                        events,
                        already = if (existing != null) emptySet() else
                            (detail.items.map { it.uid } + events.mapNotNull { uidOf(it) })
                                .filterTo(HashSet()) { !ownHere(it) && onMapAlready(it) },
                    ).copy(syncedAtMs = if (read.isSuccess) started else 0L)
                    replace(subscription)
                    _invitations.update { list -> list.filterNot { it.key == subscription.key } }
                    Log.i(TAG, "Subscribed to mission $name on $serverName as ${role?.type}: ${subscription.items.size} items, ${subscription.files.size} files")
                    subscription
                }
            }
        }

    /** Unsubscribe from [name] on [serverId]; its markers and shapes leave the map. */
    suspend fun unsubscribe(serverId: String, name: String): Result<Unit> = withContext(io) {
        runCatching {
            work.withLock {
                val s = find(serverId, name) ?: return@withLock
                try {
                    api.unsubscribe(serverId, name, selfUid(), s.token)
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 404: not subscribed there any more (taken out, or the mission is gone). Anything
                    // else: the server can't be told, which mustn't keep the mission on this phone.
                    if ((e as? TakRestApiClient.ApiException)?.httpCode != 404) {
                        _notes.tryEmit(Note.LeftOffline(name, e.message ?: e.javaClass.simpleName))
                    }
                }
                drop(s)
            }
        }
    }

    /** Accept [invitation]: subscribe with its token. */
    suspend fun accept(invitation: Invitation): Result<Subscription> {
        val result = subscribe(invitation.serverId, invitation.serverName, invitation.missionName, invitation.token)
        if (result.isSuccess) _invitations.update { list -> list.filterNot { it.key == invitation.key } }
        return result
    }

    /** Take [invitation] off the list without answering the server (accepting it didn't work). */
    fun dismiss(invitation: Invitation) {
        _invitations.update { list -> list.filterNot { it.key == invitation.key } }
    }

    /** Decline [invitation]: the server forgets it (best effort), and so does this phone. */
    suspend fun decline(invitation: Invitation) {
        _invitations.update { list -> list.filterNot { it.key == invitation.key } }
        withContext(io) {
            runCatching { api.decline(invitation.serverId, invitation.missionName, selfUid()) }
                .onFailure { Log.w(TAG, "Declining ${invitation.missionName} didn't reach the server: ${it.message}") }
        }
    }

    // ------------------------------------------------------------------
    // Adding to and taking out of a mission
    // ------------------------------------------------------------------

    /**
     * Send this phone's marker or shape [xml] (its uid [uid]) to the mission: TAK Server keeps it
     * there and passes it to the mission's subscribers. False when the server isn't connected.
     */
    suspend fun addItem(serverId: String, name: String, uid: String, xml: String, info: MissionItemInfo): Boolean {
        val s = find(serverId, name) ?: return false
        if (!s.canWrite) return false
        val addressed = MissionXml.withMissionDest(xml, name) ?: return false
        val sent = runCatching { send(addressed, serverId) }.getOrDefault(false)
        if (sent) work.withLock {
            find(serverId, name)?.let { current ->
                replace(current.copy(items = current.items + (uid to Item(info.copy(uid = uid), xml = xml, own = true))))
            }
        }
        return sent
    }

    /** Take the marker or shape [uid] out of the mission (`DELETE {name}/contents?uid=`). */
    suspend fun removeItem(serverId: String, name: String, uid: String): Result<Unit> = withContext(io) {
        runCatching {
            val s = find(serverId, name) ?: throw Problem.Failed("not subscribed")
            api.removeContent(serverId, name, uid = uid, hash = null, creatorUid = selfUid(), token = s.token)
            // The server's notice does the rest; apply it now too, in case the notice is late.
            work.withLock {
                find(serverId, name)?.let { replace(apply(it, listOf(removal(name, uid = uid)))) }
            }
            Unit
        }
    }

    /** Upload a file and add it to the mission; the server's notice lists it. */
    suspend fun addFile(serverId: String, name: String, bytes: ByteArray, filename: String, contentType: String): Result<String> =
        withContext(io) {
            runCatching {
                val s = find(serverId, name) ?: throw Problem.Failed("not subscribed")
                api.addFile(serverId, name, bytes, filename, contentType, selfUid(), s.token, s.passwordProtected || s.inviteOnly)
            }
        }

    /** Take the file [hash] out of the mission. */
    suspend fun removeFile(serverId: String, name: String, hash: String): Result<Unit> = withContext(io) {
        runCatching {
            val s = find(serverId, name) ?: throw Problem.Failed("not subscribed")
            api.removeContent(serverId, name, uid = null, hash = hash, creatorUid = selfUid(), token = s.token)
            work.withLock {
                find(serverId, name)?.let { replace(apply(it, listOf(removal(name, hash = hash)))) }
            }
            Unit
        }
    }

    /** Read the whole mission again from [serverId] (the screen's Refresh), for a subscribed one. */
    suspend fun reload(serverId: String, name: String): Result<Subscription> = withContext(io) {
        runCatching {
            work.withLock {
                val s = find(serverId, name) ?: throw Problem.Failed("not subscribed")
                val started = now()
                val detail = api.mission(serverId, name, s.token)
                val events = api.cot(serverId, name, s.token)
                val updated = reconcile(s, detail, events).copy(syncedAtMs = started)
                replace(updated)
                updated
            }
        }
    }

    // ------------------------------------------------------------------
    // Catching up
    // ------------------------------------------------------------------

    /** Each mission on [serverId]: what changed since it was last caught up, and this phone's role. */
    internal suspend fun catchUp(serverId: String) {
        val names = _subscriptions.value.filter { it.serverId == serverId }.map { it.name }
        for (name in names) {
            runCatching { catchUpOne(serverId, name) }
                .onFailure { t ->
                    Log.w(TAG, "Mission $name didn't catch up: ${t.javaClass.simpleName}: ${t.message}")
                    _notes.tryEmit(Note.CatchUpFailed(name, t.message ?: t.javaClass.simpleName))
                }
        }
    }

    private suspend fun catchUpOne(serverId: String, name: String) = work.withLock {
        val s = find(serverId, name) ?: return@withLock
        val started = now()
        val self = selfUid()
        val subscribers = try {
            api.subscribers(serverId, name, s.token)
        } catch (e: TakRestApiClient.ApiException) {
            if (e.httpCode == 404) {
                drop(s)
                _notes.tryEmit(Note.Deleted(s.name, s.serverName))
                return@withLock
            }
            throw e
        }
        val mine = subscribers.firstOrNull { it.clientUid == self }
        if (mine == null) {
            // Taken out of the mission while away.
            drop(s)
            _notes.tryEmit(Note.Removed(s.name))
            return@withLock
        }
        val secondsAgo = if (s.syncedAtMs <= 0L) MAX_CATCH_UP_SECONDS
        else (TimeUnit.MILLISECONDS.toSeconds((started - s.syncedAtMs).coerceAtLeast(0L)) + CATCH_UP_MARGIN_SECONDS)
            .coerceAtMost(MAX_CATCH_UP_SECONDS)
        val updated = if (s.syncedAtMs <= 0L || secondsAgo >= MAX_CATCH_UP_SECONDS) {
            val detail = api.mission(serverId, name, s.token)
            reconcile(s, detail, api.cot(serverId, name, s.token))
        } else {
            fetchMissing(apply(s, api.changes(serverId, name, secondsAgo, s.token)))
        }
        val roled = mine.role?.let { role ->
            if (role != s.role) _notes.tryEmit(Note.RoleChanged(name, role))
            updated.copy(role = role)
        } ?: updated
        replace(roled.copy(syncedAtMs = started))
        Log.i(TAG, "Mission $name caught up (${secondsAgo}s): ${roled.items.size} items, ${roled.files.size} files")
    }

    // ------------------------------------------------------------------
    // Applying what the server says
    // ------------------------------------------------------------------

    /** [changes] applied to [s], oldest first: the map follows, and new teammates' items are fetched. */
    internal suspend fun apply(s: Subscription, changes: List<MissionChange>): Subscription {
        val items = s.items.toMutableMap()
        val files = s.files.toMutableList()
        val fetch = LinkedHashSet<String>()
        for (c in changes.sortedBy { it.timestampMs ?: Long.MIN_VALUE }) {
            val uid = c.contentUid
            val file = c.file
            when {
                c.isAdd && uid != null -> {
                    val info = c.item ?: MissionItemInfo(uid)
                    val was = items[uid]
                    if (ownHere(uid) || was?.own == true) {
                        items[uid] = Item(info, xml = was?.xml, own = true, deletedHere = was?.deletedHere == true)
                        fetch -= uid
                    } else {
                        items[uid] = Item(info, xml = was?.xml, keep = was?.keep == true)
                        fetch += uid
                    }
                }
                c.isRemove && uid != null -> {
                    val gone = items.remove(uid)
                    fetch -= uid
                    if (gone != null && !gone.own && !gone.keep) takeOffMap(uid, except = s.key)
                }
                c.isAdd && file != null -> {
                    files.removeAll { it.hash.equals(file.hash, ignoreCase = true) }
                    files += file
                }
                c.isRemove && file != null -> files.removeAll { it.hash.equals(file.hash, ignoreCase = true) }
            }
        }
        if (fetch.isNotEmpty()) {
            val fetched = fetchItems(s, fetch)
            for (uid in fetch) {
                val xml = freshest(s.key, uid, fetched[uid] ?: continue) ?: continue
                val item = items[uid] ?: continue
                items[uid] = item.copy(xml = xml)
                putOnMap(xml, s)
            }
        }
        return s.copy(items = items, files = files)
    }

    /** Teammates' items whose event never arrived (a fetch that failed) are asked for again. */
    private suspend fun fetchMissing(s: Subscription): Subscription {
        val missing = s.items.filterValues { !it.own && it.xml == null }.keys
        if (missing.isEmpty()) return s
        val fetched = fetchItems(s, missing)
        val items = s.items.toMutableMap()
        for ((uid, xml) in fetched) {
            val item = items[uid] ?: continue
            items[uid] = item.copy(xml = xml)
            putOnMap(xml, s)
        }
        return s.copy(items = items)
    }

    /**
     * [s] made to match the whole mission as the server answers it ([detail] and its [events]):
     * items no longer in it leave the map, the rest go on it.
     */
    private fun reconcile(
        s: Subscription,
        detail: TakMissionDetail,
        events: List<String>,
        already: Set<String> = emptySet(),
    ): Subscription {
        val byUid = events.mapNotNull { xml -> uidOf(xml)?.let { it to xml } }.toMap()
        val listed = detail.items.associateBy { it.uid } + byUid.keys.filter { it !in detail.items.map { i -> i.uid } }
            .associateWith { MissionItemInfo(it) }
        val items = LinkedHashMap<String, Item>()
        for ((uid, info) in listed) {
            val was = s.items[uid]
            if (ownHere(uid) || was?.own == true) {
                val gone = was?.deletedHere == true
                items[uid] = Item(info, xml = if (gone) null else byUid[uid] ?: was?.xml, own = true, deletedHere = gone)
            } else {
                val xml = freshest(s.key, uid, byUid[uid] ?: was?.xml)
                items[uid] = Item(info, xml = xml, keep = was?.keep == true || uid in already)
                xml?.let { putOnMap(it, s) }
            }
        }
        s.items.forEach { (uid, item) -> if (uid !in items && !item.own && !item.keep) takeOffMap(uid, except = s.key) }
        return s.copy(items = items, files = detail.files)
    }

    private suspend fun fetchItems(s: Subscription, uids: Set<String>): Map<String, String> {
        val out = HashMap<String, String>()
        if (uids.size <= SINGLE_FETCH_MAX) {
            for (uid in uids) runCatching { api.item(s.serverId, uid) }.getOrNull()?.let { out[uid] = it }
        }
        val missing = uids - out.keys
        if (missing.isNotEmpty()) {
            runCatching { api.cot(s.serverId, s.name, s.token) }.getOrDefault(emptyList()).forEach { xml ->
                val uid = uidOf(xml) ?: return@forEach
                if (uid in missing) out[uid] = xml
            }
        }
        return out
    }

    /** Whether the map holds [uid] as this phone's own: a marker dropped or saved here, or a shape drawn here. */
    private fun ownHere(uid: String): Boolean {
        val contact = contactStore.contacts.value[uid]
        if (contact != null && ContactStore.sentFromHere(contact)) return true
        return drawingStore.drawings.value.any { it.id == uid && it.receivedFrom == null }
    }

    /** This phone's own item from a mission, back on the map as its own when nothing else holds it. */
    private fun putOwnBack(xml: String) {
        val shape = ShapeXml.parse(xml, receivedFrom = "")
        if (shape != null) {
            if (drawingStore.drawings.value.none { it.id == shape.id }) {
                drawingStore.receive(shape.copy(receivedFrom = null))
            }
            return
        }
        val event = CoTParser.parse(xml) ?: return
        if (event.uid !in contactStore.contacts.value) {
            contactStore.ingest(event.copy(source = CoTSource.LOCAL, ownedHere = true))
        }
    }

    /** Whether the map already shows [uid] from somewhere other than a mission or this phone. */
    private fun onMapAlready(uid: String): Boolean {
        val contact = contactStore.contacts.value[uid]
        if (contact != null && !isLabel(contact.source?.detail)) return true
        return drawingStore.drawings.value.any { it.id == uid && !isLabel(it.receivedFrom) }
    }

    /** The later of the event the subscription [key] holds for [uid] and one just [fetched]. */
    private fun freshest(key: String, uid: String, fetched: String?): String? {
        val held = _subscriptions.value.firstOrNull { it.key == key }?.items?.get(uid)?.xml
        return later(held, fetched)
    }

    private fun later(held: String?, fetched: String?): String? {
        if (held == null) return fetched
        if (fetched == null) return held
        val a = eventTime(held)
        val b = eventTime(fetched)
        return if (a != null && b != null && a > b) held else fetched
    }

    private fun eventTime(xml: String): java.time.Instant? = CoTParser.parse(xml)?.timeIso
        ?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }

    private fun putOnMap(xml: String, s: Subscription) {
        val label = s.label
        ShapeXml.parse(xml, receivedFrom = label)?.let { shape ->
            // What a data package or a server put there first keeps saying so.
            val from = drawingStore.drawings.value.firstOrNull { it.id == shape.id }?.receivedFrom
            drawingStore.receive(
                shape.copy(serverId = s.serverId, receivedFrom = from?.takeUnless { isLabel(it) } ?: label),
            )
            return
        }
        val event = CoTParser.parse(xml) ?: return
        if (event.type.startsWith("t-")) return
        val from = contactStore.contacts.value[event.uid]?.source?.takeUnless { isLabel(it.detail) }
        contactStore.ingest(event.copy(source = from ?: CoTSource(CoTSource.Transport.OTHER, label)))
    }

    /**
     * [uid] off the map, when no subscribed mission but [except] holds it and the map has it as a
     * mission's (labelled by Data Sync: whichever mission put it there last).
     */
    private fun takeOffMap(uid: String, except: String) {
        val held = _subscriptions.value.any { other -> other.key != except && other.items[uid]?.own == false }
        if (held) return
        val contact = contactStore.contacts.value[uid]
        if (contact?.source?.transport == CoTSource.Transport.OTHER && isLabel(contact.source.detail)) {
            contactStore.remove(uid)
        }
        if (drawingStore.drawings.value.any { it.id == uid && isLabel(it.receivedFrom) }) drawingStore.remove(uid)
    }

    private fun drop(s: Subscription) {
        _subscriptions.update { list -> list.filterNot { it.key == s.key } }
        s.items.forEach { (uid, item) -> if (!item.own && !item.keep) takeOffMap(uid, except = s.key) }
        reindex()
        saveSoon()
    }

    private fun replace(s: Subscription) {
        _subscriptions.update { list ->
            if (list.any { it.key == s.key }) list.map { old ->
                if (old.key != s.key) return@map old
                s.copy(items = s.items.mapValues { (uid, item) ->
                    if (item.own) item else item.copy(xml = later(old.items[uid]?.xml, item.xml))
                })
            }
            else (list + s).sortedWith(compareBy({ it.serverName.lowercase() }, { it.name.lowercase() }))
        }
        reindex()
        saveSoon()
    }

    private fun reindex() {
        val next = HashMap<String, MutableSet<String>>()
        _subscriptions.value.forEach { s ->
            s.items.forEach { (uid, item) -> if (!item.own) next.getOrPut(uid) { HashSet() } += s.key }
        }
        index = next
    }

    private fun saveSoon() {
        synchronized(saveLock) {
            if (saveJob?.isActive == true) return
            saveJob = scope.launch(io) {
                if (saveDelayMs > 0) delay(saveDelayMs)
                synchronized(saveLock) { saveJob = null }
                storage.save(_subscriptions.value)
            }
        }
    }

    /** Write what's kept now (tests, and the app going away). */
    fun saveNow() {
        storage.save(_subscriptions.value)
    }

    private suspend fun passwordToken(serverId: String, name: String, password: String): String = try {
        api.token(serverId, name, password)
    } catch (e: TakRestApiClient.ApiException) {
        throw if (e.httpCode == 403) Problem.WrongPassword() else Problem.Failed(e.message ?: e.javaClass.simpleName)
    }

    private fun removal(name: String, uid: String? = null, hash: String? = null) = MissionChange(
        type = MissionChange.REMOVE_CONTENT,
        missionName = name,
        timestampMs = now(),
        contentUid = uid,
        file = hash?.let { MissionFile(hash = it, name = it) },
    )

    companion object {
        private const val TAG = "MissionSubscriptions"

        /** Kept under the app's own files. */
        const val FILE = "datasync/missions.json"

        private const val SAVE_DELAY_MS = 1_500L

        /** Up to this many new items are fetched one by one; more, and the mission's whole CoT is read once. */
        private const val SINGLE_FETCH_MAX = 4

        /** A change made just before the last catch-up can be listed with a later time; read a little further back. */
        private const val CATCH_UP_MARGIN_SECONDS = 120L

        /** Further back than this, the whole mission is read again instead. */
        internal const val MAX_CATCH_UP_SECONDS = 30L * 24 * 3600

        fun key(serverId: String, name: String) = "$serverId\u0000$name"

        private const val LABEL_PREFIX = "Mission: "

        /** How the map labels a mission's markers and shapes (their source). */
        fun label(name: String) = LABEL_PREFIX + name

        /** Whether [detail] is a mission's label, as [label] makes it. */
        fun isLabel(detail: String?): Boolean = detail?.startsWith(LABEL_PREFIX) == true

        private fun uidOf(xml: String): String? = ShapeXml.parse(xml, receivedFrom = "")?.id ?: CoTParser.parse(xml)?.uid
    }
}
