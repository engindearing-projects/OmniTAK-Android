package soy.engindearing.omnitak.mobile.domain

import soy.engindearing.omnitak.mobile.data.CoTParser
import soy.engindearing.omnitak.mobile.data.CustomMapSource
import soy.engindearing.omnitak.mobile.data.DataPackageManifest
import soy.engindearing.omnitak.mobile.data.DeepLinkImport
import soy.engindearing.omnitak.mobile.data.OverlayFileImport
import java.io.File
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

/** Where a data package came from, which decides what it may do. */
sealed interface DataPackageOrigin {
    /** Picked here by the person: from the Servers tab, Files, or another app's share sheet. */
    data object Picked : DataPackageOrigin

    /** Offered by [senderCallsign] through the TAK server [serverName], and accepted. */
    data class FileShare(val senderCallsign: String, val serverName: String) : DataPackageOrigin

    /** Downloaded from the package list of the TAK server [serverName]. */
    data class Server(val serverName: String) : DataPackageOrigin
}

/**
 * A TAK data package (a .zip, usually with ATAK's `MANIFEST/manifest.xml`) into what OmniTAK has:
 *
 * - `.cot` events go on the map as received ones: markers and shapes, kept as imported and never
 *   sent on to the team;
 * - KML, KMZ, MBTiles, GeoPackage, GeoTIFF and GeoPDF files go to the map's overlays;
 * - a nested .zip holding `iconset.xml` is an ATAK icon set;
 * - a `<customMapSource>` XML becomes the Custom basemap when its tiles are https;
 * - a connection package's `.pref` and `.p12` files set up the server they name, only when the
 *   person picked the package themselves; so do a basemap, and delete events: a received package
 *   doesn't change the map's tiles or take anything off the map;
 * - anything else is kept with the package, to be opened or shared from the Data packages list.
 *
 * As in ATAK, a manifest that lists contents has only those entries read (an entry marked
 * `ignore` is skipped), and `onReceiveImport="false"` keeps a received package's files without
 * importing them; ATAK too applies it only to packages that came over the network.
 */
class DataPackageImporter(
    private val sinks: Sinks,
    private val limits: DataPackageZip.Limits = DataPackageZip.Limits(),
) {
    /** What the importer hands each kind of file to. The app wires the real stores in. */
    interface Sinks {
        /** One CoT event on the map, as received from the package [packageName]; what it was, or null. */
        fun cot(xml: String, packageName: String): CotKind?

        /** One file into the overlays (see [OverlayFileImport]). */
        suspend fun overlay(file: File, name: String): OverlayFileImport.Result

        /** An ATAK icon set; its name, or null when it couldn't be imported (with why). */
        fun iconset(file: File): IconsetResult

        /** [source] (its url already checked) as the Custom basemap. */
        suspend fun basemap(source: CustomMapSource, url: String)

        /** Store the connection package's certificates and add its server; the server's name. */
        suspend fun connection(plan: ConnectionPackage.Plan): String

        /** The CAs the phone trusts publicly, so a package's CA among them is never pinned. */
        fun publicAnchors(): List<X509Certificate>?
    }

    enum class CotKind { MARKER, SHAPE, DELETE }

    sealed interface IconsetResult {
        data class Imported(val name: String) : IconsetResult
        data class Failed(val reason: String) : IconsetResult
    }

    /** A file kept with the package: its name in the zip, and its path under the package's folder. */
    data class Kept(val name: String, val path: String, val size: Long)

    data class Result(
        val markers: Int = 0,
        val shapes: Int = 0,
        val deletes: Int = 0,
        val overlays: List<String> = emptyList(),
        val iconsets: List<String> = emptyList(),
        val basemap: String? = null,
        val servers: List<String> = emptyList(),
        val kept: List<Kept> = emptyList(),
        /** What went wrong with single files, in words for the person; the rest still came in. */
        val problems: List<String> = emptyList(),
        /** The package's own name, from its manifest. */
        val manifestName: String? = null,
        /**
         * The CoT of each marker and shape that went on the map, in the package's order: what a
         * restart of the app puts back, as nothing else holds them (no server sends them again).
         */
        val mapItems: List<String> = emptyList(),
    ) {
        val importedSomething: Boolean
            get() = markers + shapes + deletes + overlays.size + iconsets.size + servers.size > 0 || basemap != null
    }

    /**
     * Read [zip] (a data package named [displayName]) into the app. Files kept are left under [dir],
     * which should be a new, empty folder for this package; files imported are removed from it.
     * Throws [DataPackageZip.Refused] when the zip can't be read or is unsafe to unpack; nothing
     * is imported then.
     */
    suspend fun import(zip: File, displayName: String, dir: File, origin: DataPackageOrigin): Result {
        val names = DataPackageZip.names(zip)
        val manifest = names.firstOrNull { DataPackageManifest.isManifestEntry(it) }
            ?.let { DataPackageZip.read(zip, it, DataPackageManifest.MAX_BYTES) }
            ?.let { DataPackageManifest.parse(it.toString(Charsets.UTF_8)) }
        val items = plan(names, manifest)
        val picked = origin == DataPackageOrigin.Picked
        val wanted = items.mapTo(HashSet()) { it.zipEntry }
        val entries = DataPackageZip.extract(zip, dir, limits) { it in wanted }
        val byName = items.associateBy { it.zipEntry }
        val packageName = manifest?.name?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.')

        if (origin != DataPackageOrigin.Picked && manifest?.onReceiveImport == false) {
            return Result(kept = entries.map { kept(it, dir) }, manifestName = manifest.name)
        }

        var markers = 0
        var shapes = 0
        var deletes = 0
        val overlays = mutableListOf<String>()
        val iconsets = mutableListOf<String>()
        var basemap: String? = null
        val kept = mutableListOf<Kept>()
        val problems = mutableListOf<String>()
        val connectionFiles = mutableListOf<DataPackageZip.Entry>()
        val mapItems = mutableListOf<String>()

        for (entry in entries) {
            val item = byName[entry.name] ?: continue
            val fileName = entry.name.substringAfterLast('/')
            val lower = fileName.lowercase()
            val mapSource = if (lower.endsWith(".xml") && entry.size <= CustomMapSource.MAX_BYTES) {
                CustomMapSource.parse(entry.file.readText(Charsets.UTF_8))
            } else {
                null
            }
            when {
                item.isCoT -> {
                    val xml = if (entry.size <= MAX_COT_BYTES) entry.file.readText(Charsets.UTF_8) else null
                    if (!picked && xml != null && CoTParser.deleteTarget(xml) != null) {
                        problems += "$fileName: a received package doesn't take things off the map"
                        kept += kept(entry, dir)
                    } else when (xml?.let { sinks.cot(it, packageName) }) {
                        CotKind.MARKER -> { markers++; mapItems += xml; entry.file.delete() }
                        CotKind.SHAPE -> { shapes++; mapItems += xml; entry.file.delete() }
                        CotKind.DELETE -> { deletes++; entry.file.delete() }
                        null -> kept += kept(entry, dir)
                    }
                }
                OverlayFileImport.handles(fileName) -> when (val r = sinks.overlay(entry.file, fileName)) {
                    is OverlayFileImport.Result.Ok -> { overlays += fileName; entry.file.delete() }
                    is OverlayFileImport.Result.Failed -> {
                        problems += "$fileName: ${r.reason}"
                        kept += kept(entry, dir)
                    }
                }
                lower.endsWith(".zip") && isIconset(entry.file) -> when (val r = sinks.iconset(entry.file)) {
                    is IconsetResult.Imported -> { iconsets += r.name; entry.file.delete() }
                    is IconsetResult.Failed -> {
                        problems += "$fileName: ${r.reason}"
                        kept += kept(entry, dir)
                    }
                }
                mapSource != null -> {
                    val url = DeepLinkImport.sanitizeTileUrl(mapSource.url)
                    when {
                        // One Custom basemap: the first map source that can be it is. The rest stay
                        // with the package.
                        basemap != null -> kept += kept(entry, dir)
                        !picked -> {
                            problems += "${mapSource.name}: a received package doesn't change the basemap"
                            kept += kept(entry, dir)
                        }
                        url == null -> {
                            problems += "${mapSource.name}: only an https tile server with {z}, {x} and {y} can be the basemap"
                            kept += kept(entry, dir)
                        }
                        else -> {
                            sinks.basemap(mapSource, url)
                            basemap = mapSource.name
                            entry.file.delete()
                        }
                    }
                }
                ConnectionPackage.isPref(fileName) || ConnectionPackage.isCertificate(fileName) ->
                    if (picked) connectionFiles += entry else kept += kept(entry, dir)
                else -> kept += kept(entry, dir)
            }
        }

        val servers = mutableListOf<String>()
        if (connectionFiles.isNotEmpty()) {
            val plan = runCatching {
                ConnectionPackage.plan(
                    connectionFiles.associate { it.name to it.file.readBytes() },
                    packageName,
                    sinks.publicAnchors(),
                )
            }
            val connection = plan.getOrNull()
            when {
                plan.isFailure -> problems += "The server settings couldn't be read: ${plan.exceptionOrNull()?.message}"
                connection != null -> {
                    servers += sinks.connection(connection)
                    connection.caNote?.let { problems += "The server's CA was not pinned: $it" }
                }
            }
            if (servers.isNotEmpty()) {
                connectionFiles.forEach { it.file.delete() }
            } else {
                connectionFiles.forEach { kept += kept(it, dir) }
            }
        }

        pruneEmptyFolders(dir)
        return Result(
            markers = markers,
            shapes = shapes,
            deletes = deletes,
            overlays = overlays,
            iconsets = iconsets,
            basemap = basemap,
            servers = servers,
            kept = kept.sortedBy { it.path },
            problems = problems,
            manifestName = manifest?.name,
            mapItems = mapItems,
        )
    }

    /** The servers and certificates a package would set up, to name them before it is imported. */
    data class Preview(val servers: List<String>, val certificates: List<String>)

    /** What [zip] would set up if picked here, read without unpacking or changing anything. */
    fun preview(zip: File): Preview {
        val names = DataPackageZip.names(zip)
        val manifest = names.firstOrNull { DataPackageManifest.isManifestEntry(it) }
            ?.let { DataPackageZip.read(zip, it, DataPackageManifest.MAX_BYTES) }
            ?.let { DataPackageManifest.parse(it.toString(Charsets.UTF_8)) }
        val files = plan(names, manifest)
            .map { it.zipEntry }
            .filter { ConnectionPackage.isPref(it) || ConnectionPackage.isCertificate(it) }
        val certificates = files.filter { ConnectionPackage.isCertificate(it) }.map { it.substringAfterLast('/') }
        val contents = files.mapNotNull { name ->
            DataPackageZip.read(zip, name, MAX_SETTINGS_BYTES)?.let { name to it }
        }.toMap()
        val server = runCatching { ConnectionPackage.plan(contents, "", null)?.server }.getOrNull()
        val servers = when {
            server != null -> listOf("${server.host}:${server.port}")
            files.any { ConnectionPackage.isPref(it) } -> listOf("server settings that can't be read")
            else -> emptyList()
        }
        return Preview(servers, certificates)
    }

    private fun kept(entry: DataPackageZip.Entry, dir: File): Kept =
        Kept(entry.name, entry.file.relativeTo(dir.canonicalFile).path, entry.size)

    private fun pruneEmptyFolders(dir: File) {
        dir.walkBottomUp().filter { it.isDirectory && it != dir }.forEach { if (it.list().isNullOrEmpty()) it.delete() }
    }

    /** One entry to read from the package, and whether the manifest says it is CoT. */
    data class Item(val zipEntry: String, val isCoT: Boolean)

    companion object {
        /** A CoT event is a few KB; a big drawing tens of KB. */
        const val MAX_COT_BYTES = 2L * 1024 * 1024

        /** A preference file or certificate is a few KB. */
        private const val MAX_SETTINGS_BYTES = 1024 * 1024

        /**
         * The entries of a package (by their [names] in the zip) to read, as ATAK picks them: those
         * its manifest lists and doesn't mark `ignore`, when it lists any; otherwise every entry but
         * the manifest. A name ending in .cot is CoT either way.
         */
        fun plan(names: List<String>, manifest: DataPackageManifest?): List<Item> {
            val present = names.toSet()
            val listed = manifest?.contents.orEmpty()
            if (listed.isNotEmpty()) {
                return listed.asSequence()
                    .filter { !it.ignore && it.zipEntry in present }
                    .distinctBy { it.zipEntry }
                    .map { Item(it.zipEntry, it.isCoT) }
                    .toList()
            }
            return names.asSequence()
                .filterNot { DataPackageManifest.isManifestEntry(it) }
                .distinct()
                .map { Item(it, it.lowercase().endsWith(".cot")) }
                .toList()
        }

        /** Whether a zip is an ATAK icon set: `iconset.xml` at its root or one folder down. */
        fun isIconset(file: File): Boolean = runCatching {
            ZipFile(file).use { zf ->
                zf.entries().asSequence().any { e ->
                    !e.isDirectory && e.name.substringAfterLast('/').equals("iconset.xml", ignoreCase = true) &&
                        e.name.count { it == '/' } <= 1
                }
            }
        }.getOrDefault(false)
    }
}
