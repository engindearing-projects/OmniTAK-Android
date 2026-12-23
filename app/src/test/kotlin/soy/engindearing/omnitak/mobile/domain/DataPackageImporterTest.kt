package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import soy.engindearing.omnitak.mobile.data.CustomMapSource
import soy.engindearing.omnitak.mobile.data.DataPackageManifest
import soy.engindearing.omnitak.mobile.data.OverlayFileImport
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Where each file of a data package goes, and what a package from someone else may not do. */
class DataPackageImporterTest {

    @get:Rule val tmp = TemporaryFolder()

    private class FakeSinks : DataPackageImporter.Sinks {
        val cots = mutableListOf<Pair<String, String>>()
        val overlays = mutableListOf<String>()
        val iconsets = mutableListOf<String>()
        val basemaps = mutableListOf<Pair<String, String>>()
        val connections = mutableListOf<ConnectionPackage.Plan>()

        override fun cot(xml: String, packageName: String): DataPackageImporter.CotKind? {
            cots += xml to packageName
            return when {
                "type=\"t-x-d-d\"" in xml -> DataPackageImporter.CotKind.DELETE
                "type=\"u-d-" in xml -> DataPackageImporter.CotKind.SHAPE
                "type=\"a-" in xml -> DataPackageImporter.CotKind.MARKER
                else -> null
            }
        }

        override suspend fun overlay(file: File, name: String): OverlayFileImport.Result {
            assertTrue("the overlay file is there to read", file.isFile)
            overlays += name
            return if (name.startsWith("broken")) OverlayFileImport.Result.Failed("no placemarks")
            else OverlayFileImport.Result.Ok(OverlayFileImport.Added.Somewhere)
        }

        override fun iconset(file: File): DataPackageImporter.IconsetResult {
            iconsets += file.name
            return DataPackageImporter.IconsetResult.Imported("Team icons")
        }

        override suspend fun basemap(source: CustomMapSource, url: String) {
            basemaps += source.name to url
        }

        override suspend fun connection(plan: ConnectionPackage.Plan): String {
            connections += plan
            return plan.server.name
        }

        override fun publicAnchors(): List<X509Certificate> = emptyList()
    }

    private val marker = event("m-1", "a-h-G", "<contact callsign=\"Hostile 1\"/>")
    private val shape = event("s-1", "u-d-f", "<link point=\"38.9,-77.0\"/><link point=\"38.91,-77.0\"/><link point=\"38.9,-77.01\"/>")
    private val delete = event("old-1", "t-x-d-d", "<link relation=\"p-p\" type=\"a-h-G\" uid=\"old-1\"/>")
    private val chat = event("GeoChat.x", "b-t-f", "<remarks>hello</remarks>")

    private val iconset = zipBytes("iconset.xml" to "<iconset name=\"Team icons\" uid=\"u\"/>".toByteArray(), "icons/a.png" to ByteArray(4))
    private val mapSource = """
        <customMapSource>
            <name>Team topo</name>
            <minZoom>0</minZoom>
            <maxZoom>16</maxZoom>
            <tileType>png</tileType>
            <url>https://maps.example/topo/{${'$'}z}/{${'$'}x}/{${'$'}y}.png</url>
        </customMapSource>
    """.trimIndent()

    private fun event(uid: String, type: String, detail: String) =
        """<?xml version="1.0" encoding="UTF-8"?><event version="2.0" uid="$uid" type="$type" how="h-g-i-g-o" """ +
            """time="2026-12-16T10:00:00.000Z" start="2026-12-16T10:00:00.000Z" stale="2026-12-17T10:00:00.000Z">""" +
            """<point lat="38.9" lon="-77.0" hae="0" ce="9999999" le="9999999"/><detail>$detail</detail></event>"""

    private fun manifest(name: String, contents: List<Pair<String, Boolean>>, configuration: String = "") = buildString {
        append("<MissionPackageManifest version=\"2\"><Configuration>")
        append("<Parameter name=\"uid\" value=\"pkg-uid\"/><Parameter name=\"name\" value=\"$name\"/>")
        append(configuration)
        append("</Configuration><Contents>")
        contents.forEach { (entry, ignore) -> append("<Content ignore=\"$ignore\" zipEntry=\"$entry\"/>") }
        append("</Contents></MissionPackageManifest>")
    }

    private fun zipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): File = tmp.newFile("pkg-${System.nanoTime()}.zip").apply { writeBytes(zipBytes(*entries)) }

    private val pref = """
        <?xml version='1.0' standalone='yes'?>
        <preferences>
          <preference version="1" name="cot_streams">
            <entry key="count" class="class java.lang.Integer">1</entry>
            <entry key="description0" class="class java.lang.String">HQ</entry>
            <entry key="enabled0" class="class java.lang.Boolean">true</entry>
            <entry key="connectString0" class="class java.lang.String">tak.example:8089:ssl</entry>
          </preference>
        </preferences>
    """.trimIndent()

    private fun everything(): File {
        val contents = listOf(
            "m/marker.cot" to false,
            "s/shape.cot" to false,
            "d/delete.cot" to false,
            "c/chat.cot" to false,
            "o/area.kml" to false,
            "o/broken.kml" to false,
            "o/map.mbtiles" to false,
            "i/icons.zip" to false,
            "x/mapsource.xml" to false,
            "doc/readme.txt" to false,
            "o/draft.kml" to true,
            "listed-but-missing.kml" to false,
            "cfg/server.pref" to false,
        )
        return zip(
            "MANIFEST/manifest.xml" to manifest("Recon", contents).toByteArray(),
            "m/marker.cot" to marker.toByteArray(),
            "s/shape.cot" to shape.toByteArray(),
            "d/delete.cot" to delete.toByteArray(),
            "c/chat.cot" to chat.toByteArray(),
            "o/area.kml" to "<kml/>".toByteArray(),
            "o/broken.kml" to "<kml/>".toByteArray(),
            "o/map.mbtiles" to ByteArray(100),
            "i/icons.zip" to iconset,
            "x/mapsource.xml" to mapSource.toByteArray(),
            "doc/readme.txt" to "read me".toByteArray(),
            "o/draft.kml" to "<kml/>".toByteArray(),
            "unlisted.kml" to "<kml/>".toByteArray(),
            "cfg/server.pref" to pref.toByteArray(),
        )
    }

    @Test fun each_file_goes_where_it_belongs() = runBlocking {
        val sinks = FakeSinks()
        val dir = tmp.newFolder()
        val r = DataPackageImporter(sinks).import(everything(), "Recon.zip", dir, DataPackageOrigin.Picked)

        assertEquals("Recon", r.manifestName)
        assertEquals(1, r.markers)
        assertEquals(1, r.shapes)
        assertEquals(1, r.deletes)
        assertTrue(sinks.cots.all { it.second == "Recon" })
        assertEquals(listOf("area.kml", "broken.kml", "map.mbtiles"), sinks.overlays)
        assertEquals(listOf("area.kml", "map.mbtiles"), r.overlays)
        assertEquals(listOf("Team icons"), r.iconsets)
        assertEquals("Team topo", r.basemap)
        assertEquals(listOf("Team topo" to "https://maps.example/topo/{z}/{x}/{y}.png"), sinks.basemaps)
        assertEquals(listOf("HQ"), r.servers)
        assertEquals("tak.example", sinks.connections.single().server.host)
        assertEquals(listOf("broken.kml: no placemarks"), r.problems)
        // Kept: the chat event (not a marker or shape), the overlay that failed, and the text file.
        assertEquals(listOf("c/chat.cot", "doc/readme.txt", "o/broken.kml"), r.kept.map { it.path })
        assertEquals(r.kept.map { it.path }, dir.walk().filter { it.isFile }.map { it.relativeTo(dir).path }.sorted().toList())
        assertTrue(r.importedSomething)
        // What a restart puts back on the map: the marker and the shape, not the delete or the chat.
        assertEquals(listOf(marker, shape), r.mapItems)
    }

    @Test fun only_what_the_manifest_lists_and_doesn_t_ignore_is_read() = runBlocking {
        val sinks = FakeSinks()
        DataPackageImporter(sinks).import(everything(), "Recon.zip", tmp.newFolder(), DataPackageOrigin.Picked)
        assertFalse("draft.kml" in sinks.overlays)
        assertFalse("unlisted.kml" in sinks.overlays)
    }

    @Test fun a_package_from_someone_else_sets_up_no_server() = runBlocking {
        for (origin in listOf(DataPackageOrigin.FileShare("ALPHA", "HQ"), DataPackageOrigin.Server("HQ"))) {
            val sinks = FakeSinks()
            val r = DataPackageImporter(sinks).import(everything(), "Recon.zip", tmp.newFolder(), origin)
            assertTrue(sinks.connections.isEmpty())
            assertTrue(r.servers.isEmpty())
            assertTrue("the settings are kept as a file", r.kept.any { it.path == "cfg/server.pref" })
            assertEquals("the rest still comes in", 1, r.markers)
        }
    }

    @Test fun on_receive_import_false_keeps_a_received_package_s_files() = runBlocking {
        val noImport = "<Parameter name=\"onReceiveImport\" value=\"false\"/>"
        fun pkg() = zip(
            "MANIFEST/manifest.xml" to manifest("Hold", listOf("m.cot" to false, "a.kml" to false), noImport).toByteArray(),
            "m.cot" to marker.toByteArray(),
            "a.kml" to "<kml/>".toByteArray(),
        )
        val received = FakeSinks()
        val r = DataPackageImporter(received).import(pkg(), "Hold.zip", tmp.newFolder(), DataPackageOrigin.FileShare("ALPHA", "HQ"))
        assertTrue(received.cots.isEmpty() && received.overlays.isEmpty())
        assertEquals(listOf("a.kml", "m.cot"), r.kept.map { it.path }.sorted())
        assertFalse(r.importedSomething)

        // As in ATAK, a package the person opened here is imported whatever it says.
        val picked = FakeSinks()
        val p = DataPackageImporter(picked).import(pkg(), "Hold.zip", tmp.newFolder(), DataPackageOrigin.Picked)
        assertEquals(1, p.markers)
        assertEquals(listOf("a.kml"), p.overlays)
    }

    @Test fun a_zip_without_a_manifest_has_every_file_read() = runBlocking {
        val sinks = FakeSinks()
        val r = DataPackageImporter(sinks).import(
            zip("one.cot" to marker.toByteArray(), "two/area.kmz" to ByteArray(10), "notes.txt" to "n".toByteArray()),
            "loose.zip",
            tmp.newFolder(),
            DataPackageOrigin.Picked,
        )
        assertNull(r.manifestName)
        assertEquals(1, r.markers)
        assertEquals(listOf("area.kmz"), r.overlays)
        assertEquals(listOf("notes.txt"), r.kept.map { it.path })
    }

    @Test fun one_basemap_from_https_tiles_only() = runBlocking {
        val http = mapSource.replace("https://", "http://").replace("Team topo", "Plain")
        val second = mapSource.replace("Team topo", "Second")
        val sinks = FakeSinks()
        val r = DataPackageImporter(sinks).import(
            zip("a/plain.xml" to http.toByteArray(), "b/topo.xml" to mapSource.toByteArray(), "c/second.xml" to second.toByteArray()),
            "maps.zip",
            tmp.newFolder(),
            DataPackageOrigin.Picked,
        )
        assertEquals("Team topo", r.basemap)
        assertEquals(1, sinks.basemaps.size)
        assertEquals(listOf("a/plain.xml", "c/second.xml"), r.kept.map { it.path })
        assertTrue(r.problems.single(), r.problems.single().startsWith("Plain: only an https tile server"))
    }

    @Test fun an_unsafe_zip_imports_nothing() = runBlocking {
        val sinks = FakeSinks()
        try {
            DataPackageImporter(sinks).import(
                zip("ok.cot" to marker.toByteArray(), "../escape.cot" to marker.toByteArray()),
                "bad.zip",
                tmp.newFolder(),
                DataPackageOrigin.Picked,
            )
            error("not refused")
        } catch (e: DataPackageZip.Refused) {
            assertTrue(sinks.cots.isEmpty())
        }
    }

    @Test fun plan_follows_the_manifest() {
        val m = DataPackageManifest.parse(manifest("P", listOf("a.xml" to false, "b.cot" to true, "gone.kml" to false, "a.xml" to false)))
        val items = DataPackageImporter.plan(listOf("a.xml", "b.cot", "c.kml"), m)
        assertEquals(listOf(DataPackageImporter.Item("a.xml", false)), items)
        val loose = DataPackageImporter.plan(listOf("MANIFEST/manifest.xml", "x.COT", "y.kml"), null)
        assertEquals(listOf(DataPackageImporter.Item("x.COT", true), DataPackageImporter.Item("y.kml", false)), loose)
    }

    @Test fun an_icon_set_is_a_zip_with_iconset_xml_near_its_top() {
        assertTrue(DataPackageImporter.isIconset(zip("iconset.xml" to ByteArray(1))))
        assertTrue(DataPackageImporter.isIconset(zip("set/iconset.xml" to ByteArray(1))))
        assertFalse(DataPackageImporter.isIconset(zip("a/b/iconset.xml" to ByteArray(1))))
        assertFalse(DataPackageImporter.isIconset(zip("icons/a.png" to ByteArray(1))))
        assertFalse(DataPackageImporter.isIconset(tmp.newFile().apply { writeText("not a zip") }))
    }

    @Test fun a_received_package_changes_no_basemap_and_deletes_nothing() = runBlocking {
        for (origin in listOf(DataPackageOrigin.FileShare("ALPHA", "HQ"), DataPackageOrigin.Server("HQ"))) {
            val sinks = FakeSinks()
            val r = DataPackageImporter(sinks).import(everything(), "Recon.zip", tmp.newFolder(), origin)
            assertTrue(sinks.basemaps.isEmpty())
            assertTrue(sinks.cots.none { "t-x-d-d" in it.first })
            assertEquals(0, r.deletes)
            assertTrue(r.kept.any { it.path == "d/delete.cot" })
            assertTrue(r.kept.any { it.path == "x/mapsource.xml" })
        }
    }

    @Test fun a_preview_names_the_server_and_certificates_and_changes_nothing() {
        val sinks = FakeSinks()
        val p = DataPackageImporter(sinks).preview(zip("server.pref" to pref.toByteArray(), "certs/user.p12" to ByteArray(4)))
        assertEquals(listOf("tak.example:8089"), p.servers)
        assertEquals(listOf("user.p12"), p.certificates)
        assertTrue(sinks.connections.isEmpty())
    }
}
