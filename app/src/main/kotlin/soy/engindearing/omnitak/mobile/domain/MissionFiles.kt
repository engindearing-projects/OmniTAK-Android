package soy.engindearing.omnitak.mobile.domain

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A mission's file, downloaded, goes in through [DataPackages] like any data package: a package
 * as it is, and any other file (a picture, a PDF, a KML) as a package holding just that file, so
 * the importer puts a KML or a map on the map and keeps anything else under Data packages.
 */
object MissionFiles {

    /** The most a file added to a mission from this phone may be: it is read into memory to upload. */
    const val MAX_ADD_BYTES: Long = 50L * 1024 * 1024

    /** Whether [file] starts as a zip does (a local file header). */
    fun isZip(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(4)
            input.read(head) == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
                head[2] == 0x03.toByte() && head[3] == 0x04.toByte()
        }
    }.getOrDefault(false)

    /** [file] into a zip of its own at [dest], under [name] made safe ([safeName]). */
    fun wrap(file: File, name: String, dest: File) {
        ZipOutputStream(dest.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(safeName(name)))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }

    /** A file's name as an entry of its own: its last path segment, plain characters only, never empty or hidden. */
    fun safeName(name: String): String {
        val last = name.substringAfterLast('/').substringAfterLast('\\')
        val kept = last.filter { it.isLetterOrDigit() || it in "._- ()" }.trim().trimStart('.')
        return kept.take(MAX_NAME).ifEmpty { "file" }
    }

    private const val MAX_NAME = 120
}
