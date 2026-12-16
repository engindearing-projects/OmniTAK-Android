package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

/** A mission's file, downloaded, made ready for the data package importer ([MissionFiles]). */
class MissionFilesTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun `a file that isn't a package goes in a package of its own, under a safe name`() {
        val photo = tmp.newFile("dl").apply { writeBytes(byteArrayOf(-1, -40, -1, 1, 2, 3)) }
        assertFalse(MissionFiles.isZip(photo))
        val zip = tmp.newFile("dl.zip")
        MissionFiles.wrap(photo, "../../evil/photo 1.jpg", zip)
        assertTrue(MissionFiles.isZip(zip))
        ZipFile(zip).use { z ->
            val entry = z.entries().toList().single()
            assertEquals("photo 1.jpg", entry.name)
            assertArrayEquals(photo.readBytes(), z.getInputStream(entry).readBytes())
        }
    }

    @Test fun `names`() {
        assertEquals("notes.txt", MissionFiles.safeName("notes.txt"))
        assertEquals("map.kml", MissionFiles.safeName("C:\\Users\\a\\map.kml"))
        assertEquals("passwd", MissionFiles.safeName("/etc/passwd"))
        assertEquals("hidden", MissionFiles.safeName(".hidden"))
        assertEquals("file", MissionFiles.safeName(".."))
        assertEquals("file", MissionFiles.safeName(""))
        assertEquals("ab.txt", MissionFiles.safeName("a\u0000b.txt"))
        assertEquals(120, MissionFiles.safeName("x".repeat(500)).length)
    }

    @Test fun `a short or missing file isn't a zip`() {
        assertFalse(MissionFiles.isZip(tmp.newFile("empty")))
        assertFalse(MissionFiles.isZip(tmp.newFile("pk").apply { writeBytes(byteArrayOf(0x50, 0x4B)) }))
        assertFalse(MissionFiles.isZip(java.io.File(tmp.root, "nothing")))
    }
}
