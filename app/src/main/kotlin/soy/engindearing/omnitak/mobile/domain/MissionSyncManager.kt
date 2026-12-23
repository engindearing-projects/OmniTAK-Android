package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import soy.engindearing.omnitak.mobile.data.CertVault
import soy.engindearing.omnitak.mobile.data.MissionChange
import soy.engindearing.omnitak.mobile.data.MissionSubscribed
import soy.engindearing.omnitak.mobile.data.MissionSubscriber
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.TakDataPackageInfo
import soy.engindearing.omnitak.mobile.data.TakMissionDetail
import soy.engindearing.omnitak.mobile.data.TakMissionInfo
import soy.engindearing.omnitak.mobile.data.TakRestApiClient

/**
 * Multi-server mission / data-package sync, driven entirely by the real TAK
 * Marti REST API ([TakRestApiClient]) — no stubs. The Android counterpart to
 * iOS's MissionSyncManager.
 *
 * Servers come from [ServerManager] (single source of truth): every ENABLED,
 * TLS, cert-bearing server participates at once. Each is probed + fetched in
 * parallel; the screen aggregates across all of them. Connection status is
 * derived from a live reachability probe on every refresh, not a sticky flag,
 * so it always reflects reality.
 */
class MissionSyncManager(
    private val serverManager: ServerManager,
    private val certVault: CertVault?,
) : MissionApi {
    private companion object {
        /** The most a download may be: as much as a data package may unpack to. */
        val MAX_DOWNLOAD_BYTES = DataPackageZip.Limits().maxTotalBytes

        /** How long Data Sync keeps a server's connected client for its next calls. */
        const val CLIENT_KEPT_MS = 5 * 60_000L
        const val FREE_SPACE_MARGIN = 64L * 1024 * 1024
    }

    private val _sessions = MutableStateFlow<List<ServerSyncSession>>(emptyList())
    val sessions: StateFlow<List<ServerSyncSession>> = _sessions.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastRefresh = MutableStateFlow<Long?>(null)
    val lastRefresh: StateFlow<Long?> = _lastRefresh.asStateFlow()

    /**
     * Enabled TLS servers that can authenticate to the Marti API: with a
     * client certificate, or with a stored username and password, which
     * reach the API through the enrollment port (iOS #169 parity).
     */
    internal fun enabledServers(): List<TAKServer> =
        serverManager.servers.value.filter {
            it.enabled && it.useTLS && (it.certificateName != null || it.hasStoredCredentials)
        }

    /**
     * Refresh every enabled server in parallel. Existing data is preserved and
     * rows flip to [MissionServerStatus.Checking] while in flight, so the UI
     * never blanks mid-refresh.
     */
    suspend fun refreshAll() {
        val servers = enabledServers()
        if (servers.isEmpty()) {
            _sessions.value = emptyList()
            return
        }
        _isRefreshing.value = true
        val prior = _sessions.value.associateBy { it.serverId }
        _sessions.value = servers.map { sv ->
            prior[sv.id]?.copy(status = MissionServerStatus.Checking)
                ?: ServerSyncSession(sv.id, sv.name, sv.host, MissionServerStatus.Checking)
        }

        val results = coroutineScope {
            servers.map { sv -> async(Dispatchers.IO) { sync(sv) } }.awaitAll()
        }
        _sessions.value = results.sortedBy { it.serverName.lowercase() }
        _isRefreshing.value = false
        _lastRefresh.value = System.currentTimeMillis()
    }

    /**
     * Upload a TAK Mission Package (.zip) to the first online,
     * cert-enrolled, TLS server. Returns [UploadOutcome.Hash] with the
     * Marti-assigned SHA on success, [UploadOutcome.NoServer] when no
     * enrolled+enabled+TLS server is configured, or
     * [UploadOutcome.Failed] with the server's reason on HTTP errors.
     *
     * Slice 3 of #30 — paired with [LassoExporters.writeMissionPackage]
     * so the existing "Add to Data Package" button can also hand off to
     * the TAK server instead of (or in addition to) the local share
     * sheet. Returns just the hash; attaching it to a specific named
     * mission is the slice-2 authoring flow.
     */
    suspend fun uploadDataPackage(
        zipBytes: ByteArray,
        filename: String,
        creatorUid: String,
    ): UploadOutcome {
        val candidates = enabledServers()
        if (candidates.isEmpty()) return UploadOutcome.NoServer
        return withContext(Dispatchers.IO) {
            for (server in candidates) {
                val client = TakRestApiClient(server, certVault)
                val attempt = runCatching {
                    client.connect()
                    client.uploadDataPackage(zipBytes, filename, creatorUid)
                }
                val uploaded = attempt.getOrNull()
                if (uploaded != null) {
                    return@withContext UploadOutcome.Hash(
                        hash = uploaded.hash,
                        serverId = server.id,
                        serverName = server.name,
                        url = uploaded.url,
                    )
                }
            }
            // Last attempt's failure is the most informative one; the
            // earlier ones were probably the same network condition.
            val lastFailure = candidates.last().let { sv ->
                runCatching {
                    TakRestApiClient(sv, certVault).also { it.connect() }.uploadDataPackage(zipBytes, filename, creatorUid)
                }.exceptionOrNull()
            }
            UploadOutcome.Failed(
                reason = lastFailure?.message ?: "All ${candidates.size} server(s) refused the upload"
            )
        }
    }

    /**
     * [uploadDataPackage] to one server, [serverId], for sending to chosen people: as ATAK does,
     * the package is then marked `private`, so the server lists it to the one who sent it only
     * (best effort: a server that refuses the mark still holds the package).
     */
    suspend fun uploadPackageForPeople(
        serverId: String,
        zipBytes: ByteArray,
        filename: String,
        creatorUid: String,
    ): UploadOutcome {
        val sv = enabledServers().firstOrNull { it.id == serverId } ?: return UploadOutcome.NoServer
        return withContext(Dispatchers.IO) {
            runCatching {
                val client = TakRestApiClient(sv, certVault)
                client.connect()
                val uploaded = client.uploadDataPackage(zipBytes, filename, creatorUid)
                runCatching { client.setTool(uploaded.hash, "private") }
                UploadOutcome.Hash(uploaded.hash, sv.id, sv.name, uploaded.url)
            }.getOrElse { UploadOutcome.Failed(it.message ?: it.javaClass.simpleName) }
        }
    }

    /**
     * Create a mission on a specific enabled server, then refresh that
     * server so the new mission appears in the list. Slice 2 of #30 —
     * the UI consumer the staged [TakRestApiClient.createMission] API
     * was waiting for (Android counterpart to iOS MissionCreationSheet).
     */
    suspend fun createMission(
        serverId: String,
        name: String,
        description: String?,
        creatorUid: String,
    ): Result<TakMissionInfo> {
        val sv = enabledServers().firstOrNull { it.id == serverId }
            ?: return Result.failure(IllegalStateException("Server is not available for mission sync"))
        val result = withContext(Dispatchers.IO) {
            runCatching {
                TakRestApiClient(sv, certVault).also { it.connect() }.createMission(
                    name = name,
                    creatorUid = creatorUid,
                    description = description?.takeIf { it.isNotBlank() },
                )
            }
        }
        if (result.isSuccess) refresh(serverId)
        return result
    }

    /**
     * Attach an already-uploaded data-package hash to a mission on the
     * same server (`PUT /Marti/api/missions/{name}/contents`), then
     * refresh so the mission's content count updates.
     */
    suspend fun attachPackageToMission(
        serverId: String,
        missionName: String,
        hash: String,
    ): Result<Unit> {
        val sv = enabledServers().firstOrNull { it.id == serverId }
            ?: return Result.failure(IllegalStateException("Server is not available for mission sync"))
        val result = withContext(Dispatchers.IO) {
            runCatching {
                TakRestApiClient(sv, certVault).also { it.connect() }.attachHashToMission(missionName, hash)
            }
        }
        if (result.isSuccess) refresh(serverId)
        return result
    }

    /**
     * Fetch the file with SHA-256 [hash] from the server [serverId] (`/Marti/sync/content?hash=`)
     * into [dest], kept only when it hashes to [hash] and, when [expectedSize] is given, has that
     * many bytes. The server must be one Mission Sync can reach: enabled, TLS, and with a client
     * certificate or a stored login.
     */
    suspend fun fetchByHash(serverId: String, hash: String, expectedSize: Long?, dest: java.io.File): FetchOutcome {
        val sv = serverManager.servers.value.firstOrNull { it.id == serverId }
            ?: return FetchOutcome.Failed("that server is no longer in the list")
        if (sv !in enabledServers()) {
            return FetchOutcome.Failed("${sv.name} lends files only over TLS, with a client certificate or a login, and it isn't set up that way here")
        }
        if (expectedSize != null && dest.parentFile?.usableSpace?.let { it in 0 until expectedSize + FREE_SPACE_MARGIN } == true) {
            return FetchOutcome.Failed("there isn't room for it on this phone")
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val client = TakRestApiClient(sv, certVault)
                client.connect()
                when (val r = client.downloadContent(hash, expectedSize, MAX_DOWNLOAD_BYTES, dest)) {
                    is soy.engindearing.omnitak.mobile.data.HashedDownload.Outcome.Ok -> FetchOutcome.Ok(r.size)
                    is soy.engindearing.omnitak.mobile.data.HashedDownload.Outcome.Refused -> FetchOutcome.Failed(r.reason)
                }
            }.getOrElse { FetchOutcome.Failed(it.message ?: it.javaClass.simpleName) }
        }
    }

    // ------------------------------------------------------------------
    // Data Sync's calls ([MissionApi]), on a client of the server connected
    // the way the rest of Mission Sync connects (certificate first, then the
    // stored login). They throw TakRestApiClient.ApiException, with the HTTP
    // status when the server answered.
    // ------------------------------------------------------------------

    /** A client connected to a server, kept for Data Sync's next calls while the server's entry is the same. */
    private class Connected(val server: TAKServer, val client: TakRestApiClient, val atMs: Long)

    private val connected = java.util.concurrent.ConcurrentHashMap<String, Connected>()

    private suspend fun <T> onServer(serverId: String, call: (TakRestApiClient) -> T): T = withContext(Dispatchers.IO) {
        val sv = enabledServers().firstOrNull { it.id == serverId }
            ?: throw TakRestApiClient.ApiException(
                "that server isn't set up for Data Sync here (it needs TLS, with a client certificate or a login)",
            )
        // Connecting is a round trip of its own (the server's version), so a client stays
        // connected a few minutes: subscribing makes several calls in a row.
        val now = System.currentTimeMillis()
        val client = connected[serverId]?.takeIf { it.server == sv && now - it.atMs < CLIENT_KEPT_MS }?.client
            ?: TakRestApiClient(sv, certVault).also { fresh ->
                fresh.connect()
                connected[serverId] = Connected(sv, fresh, now)
            }
        try {
            call(client)
        } catch (e: TakRestApiClient.ApiException) {
            // No answer, or the sign-in refused: connect afresh next time.
            if (e.httpCode == null || e.httpCode == 401) connected.remove(serverId)
            throw e
        } catch (e: Exception) {
            connected.remove(serverId)
            throw e
        }
    }

    override suspend fun mission(serverId: String, name: String, token: String?): TakMissionDetail =
        onServer(serverId) { it.getMission(name, token) }

    override suspend fun cot(serverId: String, name: String, token: String?): List<String> =
        onServer(serverId) { it.getMissionCot(name, token) }

    override suspend fun item(serverId: String, uid: String): String? =
        onServer(serverId) { it.getCotEvent(uid) }

    override suspend fun subscribers(serverId: String, name: String, token: String?): List<MissionSubscriber> =
        onServer(serverId) { it.getMissionSubscribers(name, token) }

    override suspend fun token(serverId: String, name: String, password: String): String =
        onServer(serverId) { it.getMissionToken(name, password) }

    override suspend fun subscribe(serverId: String, name: String, clientUid: String, token: String?): MissionSubscribed =
        onServer(serverId) { it.subscribe(name, clientUid, token) }

    override suspend fun unsubscribe(serverId: String, name: String, clientUid: String, token: String?) =
        onServer(serverId) { it.unsubscribe(name, clientUid, token) }

    override suspend fun changes(serverId: String, name: String, secondsAgo: Long, token: String?): List<MissionChange> =
        onServer(serverId) { it.getMissionChanges(name, secondsAgo, token) }

    override suspend fun decline(serverId: String, name: String, clientUid: String) =
        onServer(serverId) { it.declineInvitation(name, clientUid) }

    override suspend fun removeContent(
        serverId: String,
        name: String,
        uid: String?,
        hash: String?,
        creatorUid: String,
        token: String?,
    ) = onServer(serverId) { it.removeMissionContent(name, uid, hash, creatorUid, token) }

    /** Upload the file the way Mission Sync uploads a package (missionupload), then add its hash to the mission. */
    override suspend fun addFile(
        serverId: String,
        name: String,
        bytes: ByteArray,
        filename: String,
        contentType: String,
        creatorUid: String,
        token: String?,
        restricted: Boolean,
    ): String = onServer(serverId) { client ->
        val uploaded = client.uploadDataPackage(bytes, filename, creatorUid, contentType)
        // missionupload is the data package upload, so take the file off the server's public list.
        // For a mission with a password or invitations that has to work before the file is added.
        runCatching { client.setTool(uploaded.hash, "private") }.onFailure { if (restricted) throw it }
        client.attachHashToMission(name, uploaded.hash, creatorUid, token)
        uploaded.hash
    }

    /** Refresh a single server (tap-to-retry on its row). */
    suspend fun refresh(serverId: String) {
        val sv = enabledServers().firstOrNull { it.id == serverId } ?: return
        _sessions.value = _sessions.value.map {
            if (it.serverId == serverId) it.copy(status = MissionServerStatus.Checking) else it
        }
        val updated = withContext(Dispatchers.IO) { sync(sv) }
        _sessions.value = if (_sessions.value.any { it.serverId == serverId }) {
            _sessions.value.map { if (it.serverId == serverId) updated else it }
        } else {
            (_sessions.value + updated).sortedBy { it.serverName.lowercase() }
        }
    }

    /**
     * Probe + fetch one server (blocking; call on Dispatchers.IO). Missions and
     * data packages are fetched independently and tolerated per-endpoint — taky
     * has no `/Marti/api/missions`, so missions come back empty while its data
     * packages still load.
     */
    private fun sync(server: TAKServer): ServerSyncSession {
        val client = TakRestApiClient(server, certVault)
        val now = System.currentTimeMillis()
        val base = ServerSyncSession(server.id, server.name, server.host, MissionServerStatus.Checking, lastChecked = now)
        return try {
            // Certificate port first; username/password on the enrollment
            // port when that is refused and credentials are stored (#169).
            val route = client.connect()
            val missions = runCatching { client.getMissions() }.getOrDefault(emptyList())
            val packages = runCatching { client.getDataPackages() }.getOrDefault(emptyList())
            base.copy(
                status = MissionServerStatus.Online,
                missions = missions,
                dataPackages = packages,
                lastChecked = System.currentTimeMillis(),
                authLabel = route.label.takeIf { route.usesCredentials },
            )
        } catch (t: Throwable) {
            base.copy(
                status = MissionServerStatus.Offline(
                    t.message ?: t.javaClass.simpleName,
                    (t as? TakRestApiClient.ApiException)?.detail,
                ),
            )
        }
    }
}

// MARK: - Per-server status + session + aggregated rows

sealed interface MissionServerStatus {
    data object Checking : MissionServerStatus
    data object Online : MissionServerStatus
    /** [reason] is the row text; [detail] the full diagnosis for the details dialog. */
    data class Offline(val reason: String, val detail: String? = null) : MissionServerStatus

    val isOnline: Boolean get() = this is Online
}

data class ServerSyncSession(
    val serverId: String,
    val serverName: String,
    val host: String,
    val status: MissionServerStatus,
    val missions: List<TakMissionInfo> = emptyList(),
    val dataPackages: List<TakDataPackageInfo> = emptyList(),
    val lastChecked: Long? = null,
    /** How the Marti API was reached when not by client certificate, e.g. "username and password (8446)". */
    val authLabel: String? = null,
) {
    val itemCount: Int get() = missions.size + dataPackages.size
}

data class AggregatedMission(
    val serverId: String,
    val serverName: String,
    val mission: TakMissionInfo,
) {
    val id: String get() = "$serverId:${mission.name}"
}

data class AggregatedPackage(
    val serverId: String,
    val serverName: String,
    val pkg: TakDataPackageInfo,
) {
    val id: String get() = "$serverId:${pkg.hash}"
}

/**
 * Result of [MissionSyncManager.uploadDataPackage]. Wire-shape design
 * goal: caller can pattern-match for a snappy toast — no exception
 * juggling at the UI layer.
 */
sealed interface UploadOutcome {
    /** [url] is the package's address as the server answered the upload, when it gave one. */
    data class Hash(val hash: String, val serverId: String, val serverName: String, val url: String? = null) : UploadOutcome
    data object NoServer : UploadOutcome
    data class Failed(val reason: String) : UploadOutcome
}

/** Result of [MissionSyncManager.fetchByHash]. */
sealed interface FetchOutcome {
    data class Ok(val size: Long) : FetchOutcome
    data class Failed(val reason: String) : FetchOutcome
}
