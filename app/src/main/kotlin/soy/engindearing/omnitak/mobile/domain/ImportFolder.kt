package soy.engindearing.omnitak.mobile.domain

import java.io.File

/**
 * The files of the import folder, apart from what an import does with their contents.
 *
 * The folder is on external storage (`Android/data/<app-id>/files/import/`), so a USB
 * connection can read it. A connection package holds the client certificate and, in
 * `server.pref`, the certificate's password in plain text. A package is therefore removed as
 * soon as it has been read, whether or not the import worked. Versions up to 0.49.0 renamed it
 * to `<name>.zip.imported` and left it there; those are removed as well.
 */
internal object ImportFolder {

    /** Packages waiting to be imported, in name order. */
    fun pending(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".zip", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()

    /** What versions up to 0.49.0 left behind after an import. */
    fun leftovers(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".zip.imported", ignoreCase = true) }
            ?.toList()
            .orEmpty()

    /**
     * Imports each waiting package and removes it, then removes the leftovers of earlier
     * versions. A package whose import throws is removed too: it would fail the same way at
     * every launch, and it must not stay where it can be read. [onResult] is told how each one
     * went: the package (already removed) and what the import threw, or null when it worked.
     */
    fun drain(dir: File, import: (File) -> Unit, onResult: (File, Throwable?) -> Unit = { _, _ -> }) {
        for (zip in pending(dir)) {
            val failure = runCatching { import(zip) }.exceptionOrNull()
            zip.delete()
            onResult(zip, failure)
        }
        leftovers(dir).forEach { it.delete() }
    }
}
