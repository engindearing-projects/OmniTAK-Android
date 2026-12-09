package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What is left in the import folder after the app has read it. The folder is on external
 * storage, where a USB connection can read it, and a connection package holds the client
 * certificate together with its password. Nothing that came in as a package may stay there.
 */
class ImportFolderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun folderWith(vararg names: String): File {
        val dir = tmp.newFolder("import")
        names.forEach { File(dir, it).writeText("contents of $it") }
        return dir
    }

    private fun namesIn(dir: File): List<String> = dir.list()!!.sorted()

    @Test
    fun `a package is removed once it has been imported`() {
        val dir = folderWith("team.zip")
        val seen = mutableListOf<String>()

        ImportFolder.drain(dir, import = { zip -> seen += zip.readText() })

        assertEquals("the import did not get to read the package", listOf("contents of team.zip"), seen)
        assertEquals("the package, or a renamed copy of it, is still in the folder", emptyList<String>(), namesIn(dir))
    }

    @Test
    fun `a package that cannot be imported is removed as well`() {
        val dir = folderWith("broken.zip")
        val results = mutableListOf<Pair<String, Throwable?>>()

        ImportFolder.drain(dir, import = { error("server.pref missing") }) { zip, failure -> results += zip.name to failure }

        assertEquals(emptyList<String>(), namesIn(dir))
        assertEquals(1, results.size)
        assertEquals("broken.zip", results[0].first)
        assertEquals("server.pref missing", results[0].second?.message)
    }

    @Test
    fun `what an earlier version left behind is removed`() {
        val dir = folderWith("old.zip.imported", "OLDER.ZIP.IMPORTED")
        var imports = 0

        ImportFolder.drain(dir, import = { imports++ })

        assertEquals(emptyList<String>(), namesIn(dir))
        assertEquals("a package that was already imported was imported again", 0, imports)
    }

    @Test
    fun `each package is imported once, in name order, and the result is reported`() {
        val dir = folderWith("b.zip", "a.zip", "C.ZIP")
        val order = mutableListOf<String>()
        val results = mutableListOf<Pair<String, Throwable?>>()

        ImportFolder.drain(dir, import = { order += it.name }) { zip, failure -> results += zip.name to failure }

        assertEquals(listOf("C.ZIP", "a.zip", "b.zip"), order)
        assertEquals(order, results.map { it.first })
        results.forEach { assertNull(it.second) }
        assertEquals(emptyList<String>(), namesIn(dir))
    }

    @Test
    fun `files that are not packages are left alone`() {
        val dir = folderWith("notes.txt", "map.kml")
        File(dir, "folder.zip").mkdir()
        var imports = 0

        ImportFolder.drain(dir, import = { imports++ })

        assertEquals(listOf("folder.zip", "map.kml", "notes.txt"), namesIn(dir))
        assertEquals(0, imports)
    }

    @Test
    fun `a folder that is not there is nothing to do`() {
        val missing = File(tmp.root, "nowhere")
        var imports = 0

        ImportFolder.drain(missing, import = { imports++ })

        assertEquals(0, imports)
        assertFalse(missing.exists())
        assertTrue(ImportFolder.pending(missing).isEmpty())
    }
}
