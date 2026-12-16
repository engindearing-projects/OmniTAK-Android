package soy.engindearing.omnitak.mobile.domain

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Unpacks a data package someone else made, which may have been made to hurt: an entry named
 * "../x" or "/x" to write outside the folder, more entries than anyone needs, or a few KB that
 * inflate to gigabytes (a zip bomb). Every entry is checked before anything is written, and the
 * bytes are counted as they are written, so a size the zip lies about stops the unpacking too.
 */
object DataPackageZip {

    /**
     * How much one package may hold. The defaults leave room for an offline map (an MBTiles file
     * of a few hundred MB) and refuse anything bigger than a phone should unpack unasked.
     */
    data class Limits(
        val maxEntries: Int = 5_000,
        val maxEntryBytes: Long = 2L * 1024 * 1024 * 1024,
        val maxTotalBytes: Long = 2L * 1024 * 1024 * 1024,
        /** Free space left on the disk after unpacking. */
        val keepFreeBytes: Long = 64L * 1024 * 1024,
    )

    /** Why a package was not unpacked, in words for the person. */
    class Refused(message: String) : IOException(message)

    /** One unpacked file: its name in the zip and where it now is. */
    data class Entry(val name: String, val file: File, val size: Long)

    /** The names of [zip]'s files (folders left out), in the order the zip lists them. */
    fun names(zip: File): List<String> = open(zip).use { zf ->
        zf.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toList()
    }

    /** The bytes of one entry, or null when it isn't there or is bigger than [maxBytes]. */
    fun read(zip: File, name: String, maxBytes: Int): ByteArray? = open(zip).use { zf ->
        val entry = zf.getEntry(name)?.takeUnless { it.isDirectory } ?: return null
        if (entry.size > maxBytes) return null
        zf.getInputStream(entry).use { readCapped(it, maxBytes.toLong()) }
    }

    /**
     * Unpack the files of [zip] whose names [wanted] says yes to into [dir], under their own names.
     * Throws [Refused], with nothing left in [dir] that this call wrote, when an entry's name
     * points outside [dir], the zip names a file twice, or the package is bigger than [limits].
     */
    fun extract(
        zip: File,
        dir: File,
        limits: Limits = Limits(),
        wanted: (String) -> Boolean = { true },
    ): List<Entry> = open(zip).use { zf ->
        val all = zf.entries().asSequence().toList()
        if (all.size > limits.maxEntries) {
            throw Refused("it holds ${all.size} entries; at most ${limits.maxEntries} are taken")
        }
        val files = all.filterNot { it.isDirectory }.filter { wanted(it.name) }
        val seen = HashSet<String>()
        var declared = 0L
        val targets = files.map { entry ->
            val name = entry.name
            val target = ContainedPath.resolve(dir, name)
                ?: throw Refused("an entry's name points outside the package: $name")
            if (!seen.add(target.path)) throw Refused("it names a file twice: $name")
            if (entry.size > limits.maxEntryBytes) throw Refused("$name is too big (${entry.size} bytes)")
            if (entry.size > 0) declared += entry.size
            entry to target
        }
        if (declared > limits.maxTotalBytes) throw Refused("it unpacks to $declared bytes, more than the ${limits.maxTotalBytes} allowed")
        dir.mkdirs()
        if (declared > 0 && dir.usableSpace in 0 until declared + limits.keepFreeBytes) {
            throw Refused("there isn't room for it on this phone")
        }

        val written = mutableListOf<Entry>()
        var current: File? = null
        var total = 0L
        try {
            for ((entry, target) in targets) {
                current = target
                target.parentFile?.mkdirs()
                // An entry's size in the zip is the most it may inflate to; one that says nothing
                // is held to what is left of the package's limit.
                val cap = minOf(
                    limits.maxEntryBytes,
                    limits.maxTotalBytes - total,
                    if (entry.size >= 0) entry.size else Long.MAX_VALUE,
                )
                val size = zf.getInputStream(entry).use { input ->
                    target.outputStream().use { out -> copyCapped(input, out, cap, entry) }
                }
                total += size
                written += Entry(entry.name, target, size)
            }
        } catch (t: Throwable) {
            written.forEach { it.file.delete() }
            current?.delete()
            throw t
        }
        written
    }

    private fun copyCapped(input: InputStream, out: java.io.OutputStream, cap: Long, entry: ZipEntry): Long {
        val buf = ByteArray(64 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            n += r
            if (n > cap) throw Refused("${entry.name} inflates to more than it says or the package allows")
            out.write(buf, 0, r)
        }
        return n
    }

    private fun readCapped(input: InputStream, cap: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) return out.toByteArray()
            n += r
            if (n > cap) return null
            out.write(buf, 0, r)
        }
    }

    /**
     * The zip, or [Refused] when it can't be read as one. Android 14 and later refuse an entry
     * named with ".." or a leading "/" as the zip is opened (a ZipException); that is a refusal
     * too.
     */
    private fun open(zip: File): ZipFile = try {
        ZipFile(zip)
    } catch (e: IOException) {
        throw Refused("it can't be read as a zip file (${e.message ?: e.javaClass.simpleName})")
    } catch (e: IllegalArgumentException) {
        throw Refused("it can't be read as a zip file (${e.message ?: e.javaClass.simpleName})")
    }
}
