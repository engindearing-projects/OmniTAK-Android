package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Which names stay inside the folder they are resolved under. */
class ContainedPathTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `ordinary names stay inside`() {
        val folder = tmp.newFolder("unpack")
        for (name in listOf("a.txt", "dir/a.txt", "./a.txt", "a..b.txt", "dir/sub/a.txt", "..a", "a..", "C:\\dir\\a.txt")) {
            assertTrue("$name was refused", ContainedPath.isSafe(name))
            val resolved = ContainedPath.resolve(folder, name)
            assertNotNull("$name was refused", resolved)
            assertTrue("$name resolved to $resolved", resolved!!.path.startsWith(folder.canonicalPath + File.separator))
        }
        assertEquals(File(folder.canonicalFile, "dir/a.txt"), ContainedPath.resolve(folder, "dir/a.txt"))
    }

    @Test
    fun `names that point outside are refused`() {
        val folder = tmp.newFolder("unpack")
        for (name in listOf(
            "", "..", "../a", "dir/../../a", "dir/../a", "a/..", "/etc/hosts", "/", "//a",
            "..\\a", "dir\\..\\..\\a", "\\a", "a\u0000b", "./", "////", ".",
        )) {
            assertFalse("'$name' was accepted", ContainedPath.isSafe(name))
            assertNull("'$name' was resolved", ContainedPath.resolve(folder, name))
        }
    }

    @Test
    fun `a name for one file or folder`() {
        for (name in listOf("pack", "a.b", "00000000-0000-0000-0000-000000000000", "..a")) {
            assertTrue("$name was refused", ContainedPath.isSingleName(name))
        }
        for (name in listOf("", ".", "..", "a/b", "../a", "/a", "a\\b", "a/")) {
            assertFalse("'$name' was accepted", ContainedPath.isSingleName(name))
        }
    }
}
