package soy.engindearing.omnitak.mobile.domain

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import soy.engindearing.omnitak.mobile.data.CaTrust
import soy.engindearing.omnitak.mobile.data.CertVault
import soy.engindearing.omnitak.mobile.data.ChatXml
import soy.engindearing.omnitak.mobile.data.CoTParser
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.CustomMapSource
import soy.engindearing.omnitak.mobile.data.FileShareXml
import soy.engindearing.omnitak.mobile.data.KmlVectorOverlayStore
import soy.engindearing.omnitak.mobile.data.MBTilesOverlayStore
import soy.engindearing.omnitak.mobile.data.MapProvider
import soy.engindearing.omnitak.mobile.data.OverlayFileImport
import soy.engindearing.omnitak.mobile.data.RasterOverlayStore
import soy.engindearing.omnitak.mobile.data.ShapeXml
import soy.engindearing.omnitak.mobile.data.UserPrefsStore
import java.io.File
import java.security.cert.X509Certificate
import java.util.UUID

/**
 * The data packages this phone has taken in, wherever from: picked in the Servers tab, opened or
 * shared from another app, accepted from a teammate, or downloaded from a TAK server. Each goes
 * through [DataPackageImporter]; what it couldn't import is kept here, one folder per package,
 * for the Data packages list to open or share.
 */
class DataPackages(
    private val context: Context,
    private val contactStore: ContactStore,
    private val drawingStore: DrawingStore,
    private val kmlStore: KmlVectorOverlayStore,
    private val tileStore: MBTilesOverlayStore,
    private val rasterStore: RasterOverlayStore,
    private val userPrefsStore: UserPrefsStore,
    private val certVault: CertVault,
    private val serverManager: ServerManager,
    private val scope: CoroutineScope,
) {
    /** One package taken in, as the Data packages list shows it. */
    @Serializable
    data class Received(
        val id: String,
        val name: String,
        /** Where it came from, in words: "Files", "BRAVO through TAK Bronx", "TAK Bronx". */
        val from: String,
        val receivedAtMs: Long,
        val markers: Int = 0,
        val shapes: Int = 0,
        /** Markers or shapes the package's delete events took off the map. */
        val deletes: Int = 0,
        val overlays: List<String> = emptyList(),
        val iconsets: List<String> = emptyList(),
        val basemap: String? = null,
        val servers: List<String> = emptyList(),
        val kept: List<KeptFile> = emptyList(),
        val problems: List<String> = emptyList(),
        /** The uids this package put on the map that weren't there before: what removing it takes off. */
        val created: List<String> = emptyList(),
    )

    @Serializable
    data class KeptFile(val name: String, val path: String, val size: Long)

    /** A finished import (or a refusal), for the app to say once. */
    data class Report(val received: Received?, val refusal: String?, val packageName: String)

    sealed interface Outcome {
        data class Imported(val received: Received) : Outcome

        /** Nothing imported, and why, in words for the person. */
        data class Refused(val reason: String) : Outcome
    }

    private val root = File(context.filesDir, DIR).apply { mkdirs() }
    private val listFile = File(root, "packages.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    private val _packages = MutableStateFlow(load())
    val packages: StateFlow<List<Received>> = _packages.asStateFlow()

    private val _reports = MutableStateFlow<List<Report>>(emptyList())
    /** Imports finished and not yet seen, oldest first. */
    val reports: StateFlow<List<Report>> = _reports.asStateFlow()

    private val _importing = MutableStateFlow(0)
    /** How many imports are running now. */
    val importing: StateFlow<Int> = _importing.asStateFlow()

    private val importer = DataPackageImporter(Sinks())

    init {
        contactStore.addRemoveListener(::forget)
        drawingStore.addRemoveListener(::forget)
    }

    /** The package at [uri] (picked here, or opened or shared from another app), imported in the background. */
    fun importUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val name = displayName(uri) ?: "package.zip"
            val copy = File(context.cacheDir, "datapackage-${UUID.randomUUID()}.zip")
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
                    ?: error("no readable stream for this document")
            }
            if (copied.isFailure) {
                copy.delete()
                report(Report(null, "it couldn't be read (${copied.exceptionOrNull()?.message})", name))
                return@launch
            }
            try {
                import(copy, name, DataPackageOrigin.Picked)
            } finally {
                copy.delete()
            }
        }
    }

    /**
     * Import [zip], named [displayName], from [origin]: the record kept for it, or why it was
     * refused. [zip] itself is left where it is. With [report], the result is also queued in
     * [reports] for the app to say; a caller that says it itself passes false.
     */
    suspend fun import(
        zip: File,
        displayName: String,
        origin: DataPackageOrigin,
        report: Boolean = true,
    ): Outcome = withContext(Dispatchers.IO) {
        _importing.update { it + 1 }
        val id = UUID.randomUUID().toString()
        val dir = File(root, id)
        try {
            val (result, created) = lock.withLock {
                val before = onMap()
                val result = importer.import(zip, displayName, dir, origin)
                result to result.mapItems.mapNotNull(::mapItemUid).filterNot { it in before }.distinct()
            }
            val received = Received(
                id = id,
                name = result.manifestName?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.'),
                from = describe(origin),
                receivedAtMs = System.currentTimeMillis(),
                markers = result.markers,
                shapes = result.shapes,
                deletes = result.deletes,
                overlays = result.overlays,
                iconsets = result.iconsets,
                basemap = result.basemap,
                servers = result.servers,
                kept = result.kept.map { KeptFile(it.name, it.path, it.size) },
                problems = result.problems,
                created = created,
            )
            if (received.kept.isEmpty()) dir.deleteRecursively()
            if (result.mapItems.isNotEmpty()) {
                runCatching { mapItemsFile(id).writeText(json.encodeToString(result.mapItems)) }
                    .onFailure { Log.w(TAG, "Couldn't keep ${received.name}'s map items: ${it.javaClass.simpleName}") }
            }
            _packages.update { listOf(received) + it }
            persist()
            Log.i(TAG, "Imported data package ${received.name} from ${received.from}: ${received.markers} markers, " +
                "${received.shapes} shapes, ${received.overlays.size} overlays, ${received.iconsets.size} icon sets, " +
                "basemap ${received.basemap != null}, ${received.servers.size} servers, ${received.kept.size} kept, " +
                "${received.problems.size} problems")
            if (report) report(Report(received, null, received.name))
            Outcome.Imported(received)
        } catch (e: DataPackageZip.Refused) {
            dir.deleteRecursively()
            Log.w(TAG, "Data package $displayName refused: ${e.message}")
            val reason = e.message ?: "it couldn't be read"
            if (report) report(Report(null, reason, displayName))
            Outcome.Refused(reason)
        } catch (t: Throwable) {
            dir.deleteRecursively()
            Log.w(TAG, "Data package $displayName failed: ${t.javaClass.simpleName}: ${t.message}")
            val reason = t.message ?: t.javaClass.simpleName
            if (report) report(Report(null, reason, displayName))
            Outcome.Refused(reason)
        } finally {
            _importing.update { it - 1 }
        }
    }

    /** A kept file, on disk. */
    fun fileFor(received: Received, kept: KeptFile): File? =
        ContainedPath.resolve(File(root, received.id), kept.path)?.takeIf { it.isFile }

    /**
     * Take a package off the list: its markers and shapes leave the map, and the files kept with it
     * are deleted. The overlays, icon sets, basemap and servers it set up stay; each has its own
     * place to be removed from.
     */
    fun delete(id: String) {
        scope.launch(Dispatchers.IO) {
            if (!ContainedPath.isSingleName(id)) return@launch
            val received = _packages.value.firstOrNull { it.id == id } ?: return@launch
            // Only what this package brought, and only while it is still this package's: an item that
            // was on the map already, or that a teammate or server has since sent, stays.
            val from = "Data package: ${received.name}"
            received.created.forEach { uid ->
                val contact = contactStore.contacts.value[uid]
                if (contact?.source?.transport == CoTSource.Transport.OTHER && contact.source.detail == from) {
                    contactStore.remove(uid)
                }
                if (drawingStore.drawings.value.any { it.id == uid && it.receivedFrom == from }) drawingStore.remove(uid)
            }
            mapItemsFile(id).delete()
            File(root, id).deleteRecursively()
            _packages.update { list -> list.filterNot { it.id == id } }
            persist()
        }
    }

    /**
     * Put the markers and shapes of every package back on the map. Call once, as the app starts:
     * received items live in memory only, and nothing else sends these again. Newest package first,
     * and only what isn't on the map yet: a newer copy, from a package or a server, stays.
     */
    suspend fun restoreMapItems() = withContext(Dispatchers.IO) {
        val sinks = Sinks()
        lock.withLock {
            _packages.value.forEach { received ->
                mapItems(received.id).forEach { xml ->
                    if (mapItemUid(xml)?.let { it !in onMap() } == true) sinks.cot(xml, received.name)
                }
            }
        }
    }

    private fun onMap(): Set<String> =
        contactStore.contacts.value.keys + drawingStore.drawings.value.map { it.id }

    /** [uid] was deleted from the map: a restart mustn't bring it back. */
    private fun forget(uid: String) {
        if (_packages.value.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                _packages.value.forEach { received ->
                    val items = mapItems(received.id)
                    val left = items.filterNot { mapItemUid(it) == uid }
                    if (left.size != items.size) {
                        runCatching { mapItemsFile(received.id).writeText(json.encodeToString(left)) }
                    }
                }
            }
        }
    }

    /** A package another app handed over, waiting for the person to say yes. */
    data class Pending(
        val id: String,
        val name: String,
        val preview: DataPackageImporter.Preview,
        val copy: File,
    )

    private val _pending = MutableStateFlow<List<Pending>>(emptyList())
    val pending: StateFlow<List<Pending>> = _pending.asStateFlow()

    /**
     * The package at [uri], opened or shared from another app. Any app can send one, so nothing in it
     * is applied until the person has seen what it would set up and said yes ([confirm]).
     */
    fun offerUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val name = displayName(uri) ?: "package.zip"
            val copy = File(context.cacheDir, "datapackage-${UUID.randomUUID()}.zip")
            val preview = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
                    ?: error("no readable stream for this document")
                importer.preview(copy)
            }.getOrElse {
                copy.delete()
                report(Report(null, "it couldn't be read (${it.message})", name))
                return@launch
            }
            var taken = false
            _pending.update { list ->
                taken = list.size < MAX_PENDING
                if (taken) list + Pending(UUID.randomUUID().toString(), name, preview, copy) else list
            }
            if (!taken) {
                copy.delete()
                report(Report(null, "other packages are still waiting for an answer; answer those first", name))
            }
        }
    }

    fun confirm(id: String) {
        val item = takePending(id) ?: return
        scope.launch(Dispatchers.IO) {
            try {
                import(item.copy, item.name, DataPackageOrigin.Picked)
            } finally {
                item.copy.delete()
            }
        }
    }

    fun cancel(id: String) {
        takePending(id)?.copy?.delete()
    }

    private fun takePending(id: String): Pending? {
        var item: Pending? = null
        _pending.update { list ->
            item = list.firstOrNull { it.id == id }
            list.filterNot { it.id == id }
        }
        return item
    }

    private fun mapItemsFile(id: String) = File(root, "$id.map.json")

    private fun mapItems(id: String): List<String> {
        val file = mapItemsFile(id)
        if (!file.isFile) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(file.readText()) }.getOrDefault(emptyList())
    }

    private fun mapItemUid(xml: String): String? =
        ShapeXml.parse(xml, receivedFrom = "")?.id ?: CoTParser.parse(xml)?.uid

    /** The oldest report has been shown. */
    fun reportSeen() {
        _reports.update { it.drop(1) }
    }

    private fun report(report: Report) {
        _reports.update { it + report }
    }

    private fun describe(origin: DataPackageOrigin): String = when (origin) {
        DataPackageOrigin.Picked -> "Files"
        is DataPackageOrigin.FileShare -> "${origin.senderCallsign} through ${origin.serverName}"
        is DataPackageOrigin.Server -> origin.serverName
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun persist() {
        runCatching { listFile.writeText(json.encodeToString(_packages.value)) }
            .onFailure { Log.w(TAG, "Couldn't save the data package list: ${it.javaClass.simpleName}") }
    }

    private fun load(): List<Received> {
        if (!listFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<Received>>(listFile.readText()) }.getOrDefault(emptyList())
    }

    private inner class Sinks : DataPackageImporter.Sinks {
        override fun cot(xml: String, packageName: String): DataPackageImporter.CotKind? {
            val from = "Data package: $packageName"
            // Not a map item: a chat line, a file share, or a control message.
            if (ChatXml.parse(xml) != null || FileShareXml.isFileShareEvent(xml)) return null
            CoTParser.deleteTarget(xml)?.let { uid ->
                contactStore.remove(uid)
                drawingStore.remove(uid)
                return DataPackageImporter.CotKind.DELETE
            }
            ShapeXml.parse(xml, receivedFrom = from)?.let {
                drawingStore.receive(it)
                return DataPackageImporter.CotKind.SHAPE
            }
            val event = CoTParser.parse(xml) ?: return null
            if (event.type.startsWith("t-")) return null
            contactStore.ingest(event.copy(source = CoTSource(CoTSource.Transport.OTHER, from)))
            return DataPackageImporter.CotKind.MARKER
        }

        override suspend fun overlay(file: File, name: String): OverlayFileImport.Result =
            OverlayFileImport.import(file, name, kmlStore, tileStore, rasterStore)

        override fun iconset(file: File): DataPackageImporter.IconsetResult =
            when (val r = IconPackImporter(context).importZip(file)) {
                is IconPackImporter.ImportResult.Success -> DataPackageImporter.IconsetResult.Imported(r.pack.name)
                is IconPackImporter.ImportResult.Failure -> DataPackageImporter.IconsetResult.Failed(r.reason)
            }

        override suspend fun basemap(source: CustomMapSource, url: String) {
            userPrefsStore.update { it.copy(mapProvider = MapProvider.WMTS_CUSTOM, customTileUrl = url) }
        }

        override suspend fun connection(plan: ConnectionPackage.Plan): String {
            val installed = ConnectionPackage.install(plan, serverManager::serverAt, certVault::importBytes, serverManager::addServer)
            return if (installed.added) installed.server.name else "${installed.server.name} (already set up, not changed)"
        }

        override fun publicAnchors(): List<X509Certificate>? = CaTrust.builtInCas()
    }

    companion object {
        private const val TAG = "DataPackages"

        /** Under the app's own files; the FileProvider shares from here (res/xml/file_paths.xml). */
        const val DIR = "datapackages"

        /** How many packages from other apps wait for an answer at once. */
        private const val MAX_PENDING = 3
    }
}
