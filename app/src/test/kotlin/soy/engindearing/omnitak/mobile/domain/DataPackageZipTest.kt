package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Unpacking a data package someone else made: nothing is written outside the package's folder, and
 * a package bigger than the limits (by what it says, or by what it really inflates to) is refused
 * with nothing left behind.
 */
class DataPackageZipTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return tmp.newFile().apply { writeBytes(out.toByteArray()) }
    }

    private fun refused(block: () -> Unit): String {
        try {
            block()
        } catch (e: DataPackageZip.Refused) {
            return e.message.orEmpty()
        }
        fail("not refused")
        error("unreachable")
    }

    private fun filesIn(dir: File) = dir.walk().filter { it.isFile }.map { it.relativeTo(dir).path }.sorted().toList()

    @Test fun unpacks_files_in_their_folders() {
        val z = zip("MANIFEST/manifest.xml" to "<m/>".toByteArray(), "abc/marker.cot" to "<event/>".toByteArray(), "map.kml" to ByteArray(3000) { 'k'.code.toByte() })
        val dir = tmp.newFolder()
        val entries = DataPackageZip.extract(z, dir)
        assertEquals(listOf("MANIFEST/manifest.xml", "abc/marker.cot", "map.kml"), entries.map { it.name })
        assertEquals(listOf(4L, 8L, 3000L), entries.map { it.size })
        assertEquals(listOf("MANIFEST/manifest.xml", "abc/marker.cot", "map.kml"), filesIn(dir))
        assertEquals("<event/>", File(dir, "abc/marker.cot").readText())
    }

    @Test fun only_the_files_asked_for_are_written() {
        val z = zip("a.cot" to "a".toByteArray(), "b.kml" to "b".toByteArray())
        val dir = tmp.newFolder()
        DataPackageZip.extract(z, dir) { it == "b.kml" }
        assertEquals(listOf("b.kml"), filesIn(dir))
    }

    @Test fun names_that_point_outside_the_folder_are_refused() {
        for (name in listOf("../evil.txt", "a/../../evil.txt", "/tmp/evil.txt", "..\\evil.txt", "a\\..\\..\\evil.txt")) {
            val z = zip("ok.txt" to "ok".toByteArray(), name to "x".toByteArray())
            val parent = tmp.newFolder()
            val dir = File(parent, "pkg")
            val why = refused { DataPackageZip.extract(z, dir) }
            assertTrue(why, why.contains("outside"))
            assertEquals("nothing written for $name", emptyList<String>(), filesIn(parent))
        }
    }

    @Test fun a_file_named_twice_is_refused() {
        val z = zip("x/y.txt" to "1".toByteArray(), "x/./y.txt" to "2".toByteArray())
        val why = refused { DataPackageZip.extract(z, tmp.newFolder()) }
        assertTrue(why, why.contains("twice"))
    }

    @Test fun too_many_entries_are_refused() {
        val z = zip(*(1..4).map { "f$it.txt" to "x".toByteArray() }.toTypedArray())
        val why = refused { DataPackageZip.extract(z, tmp.newFolder(), DataPackageZip.Limits(maxEntries = 3)) }
        assertTrue(why, why.contains("4 entries"))
        DataPackageZip.extract(z, tmp.newFolder(), DataPackageZip.Limits(maxEntries = 4))
    }

    @Test fun what_a_package_says_it_holds_is_held_to_the_limits() {
        val z = zip("a.bin" to ByteArray(60), "b.bin" to ByteArray(60))
        val big = refused { DataPackageZip.extract(z, tmp.newFolder(), DataPackageZip.Limits(maxEntryBytes = 50)) }
        assertTrue(big, big.contains("too big"))
        val total = refused { DataPackageZip.extract(z, tmp.newFolder(), DataPackageZip.Limits(maxTotalBytes = 100)) }
        assertTrue(total, total.contains("120 bytes"))
    }

    @Test fun a_size_the_zip_lies_about_stops_the_unpacking() {
        // A megabyte of zeros deflates to about a kilobyte; the central directory is then made to
        // say the entry is 10 bytes, as a zip bomb's would.
        val first = "first.txt" to "fine".toByteArray()
        val bomb = "bomb.bin" to ByteArray(1024 * 1024)
        val z = zip(first, bomb)
        setUncompressedSize(z, entryIndex = 1, size = 10)
        val dir = tmp.newFolder()
        val why = refused { DataPackageZip.extract(z, dir) }
        assertTrue(why, why.contains("inflates to more"))
        assertEquals("the file written before it is taken away too", emptyList<String>(), filesIn(dir))
    }

    @Test fun something_that_isn_t_a_zip_is_refused() {
        val notZip = tmp.newFile().apply { writeText("<html>not found</html>") }
        val why = refused { DataPackageZip.names(notZip) }
        assertTrue(why, why.contains("can't be read as a zip"))
    }

    @Test fun reads_one_entry_within_a_limit() {
        val z = zip("MANIFEST/manifest.xml" to "<manifest/>".toByteArray(), "big.bin" to ByteArray(5000))
        assertArrayEquals("<manifest/>".toByteArray(), DataPackageZip.read(z, "MANIFEST/manifest.xml", 1024))
        assertNull(DataPackageZip.read(z, "big.bin", 1024))
        assertNull(DataPackageZip.read(z, "missing.xml", 1024))
        assertEquals(listOf("MANIFEST/manifest.xml", "big.bin"), DataPackageZip.names(z))
    }

    /** Overwrite the uncompressed size the central directory gives entry [entryIndex]. */
    private fun setUncompressedSize(zip: File, entryIndex: Int, size: Int) {
        val bytes = zip.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var eocd = bytes.size - 22
        while (buf.getInt(eocd) != 0x06054b50) eocd--
        var cen = buf.getInt(eocd + 16)
        repeat(entryIndex) {
            check(buf.getInt(cen) == 0x02014b50)
            val nameLen = buf.getShort(cen + 28).toInt() and 0xffff
            val extraLen = buf.getShort(cen + 30).toInt() and 0xffff
            val commentLen = buf.getShort(cen + 32).toInt() and 0xffff
            cen += 46 + nameLen + extraLen + commentLen
        }
        check(buf.getInt(cen) == 0x02014b50)
        buf.putInt(cen + 24, size)
        zip.writeBytes(bytes)
    }
}
