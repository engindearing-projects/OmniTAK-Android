package soy.engindearing.omnitak.mobile.domain

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import soy.engindearing.omnitak.mobile.data.symbology.IconPackRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * An icon pack's manifest names the pack and its images. Those names come from whoever made
 * the file. The pack's id becomes a folder name and each image is written under that folder,
 * so a name such as "../x" must never be used as a place to write.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class IconPackImporterPathTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun manifest(uid: String, vararg icons: Pair<String, String>): ByteArray =
        buildString {
            append("""<iconset uid="$uid" name="Test" version="1">""")
            icons.forEach { (name, filename) -> append("""<icon name="$name" filename="$filename"/>""") }
            append("</iconset>")
        }.toByteArray()

    @Test
    fun `an image whose name points outside the pack is left out`() {
        val uid = "pack-${UUID.randomUUID()}"
        val marker = "escaped-${UUID.randomUUID()}.png"
        val registry = IconPackRegistry.get(context)
        val packDir = registry.packDir(uid)
        // Images go to iconpacks/<uid>/, so "../<marker>" is here.
        val landed = File(packDir.parentFile, marker)

        val result = IconPackImporter(context).importStream(
            zip(
                "iconset.xml" to manifest(uid, "Good" to "Ground/good.png", "Bad" to "../$marker"),
                "Ground/good.png" to png,
                marker to png,
            ).inputStream(),
        )

        assertTrue("the pack was not imported: $result", result is IconPackImporter.ImportResult.Success)
        val pack = (result as IconPackImporter.ImportResult.Success).pack
        assertEquals("an image whose name climbs out of the pack was kept", listOf("Good"), pack.icons.map { it.name })
        assertFalse("an icon was written outside the pack's folder", landed.exists())
        assertTrue("the ordinary icon was not stored", File(packDir, "Ground/good.png").exists())
    }

    @Test
    fun `a pack whose id is a path is refused`() {
        val marker = "escaped-${UUID.randomUUID()}"
        val uid = "../$marker"
        val registry = IconPackRegistry.get(context)
        // A pack's folder is iconpacks/<uid>/, so this id points beside the iconpacks folder.
        val landed = File(registry.packDir("x").parentFile!!.parentFile, marker)

        val result = IconPackImporter(context).importStream(
            zip("iconset.xml" to manifest(uid, "Good" to "good.png"), "good.png" to png).inputStream(),
        )

        assertTrue("a pack whose id is a path was imported", result is IconPackImporter.ImportResult.Failure)
        assertFalse("a folder was made outside the icon pack store", landed.exists())
    }

    @Test
    fun `an ordinary pack is imported as before`() {
        val uid = "pack-${UUID.randomUUID()}"

        val result = IconPackImporter(context).importStream(
            zip(
                "MyPack/iconset.xml" to manifest(uid, "One" to "Ground/one.png", "Two" to "two.png"),
                "MyPack/Ground/one.png" to png,
                "MyPack/two.png" to png,
            ).inputStream(),
        )

        assertTrue("the pack was not imported: $result", result is IconPackImporter.ImportResult.Success)
        assertEquals(listOf("One", "Two"), (result as IconPackImporter.ImportResult.Success).pack.icons.map { it.name })
        val packDir = IconPackRegistry.get(context).packDir(uid)
        assertTrue(File(packDir, "Ground/one.png").exists())
        assertTrue(File(packDir, "two.png").exists())
    }
}
