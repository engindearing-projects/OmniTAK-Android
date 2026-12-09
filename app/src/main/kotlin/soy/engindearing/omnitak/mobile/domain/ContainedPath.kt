package soy.engindearing.omnitak.mobile.domain

import java.io.File

/**
 * A name that comes from a file someone else made (a zip entry, a name in a manifest) is not
 * a safe place to write. "../x" and "/x" point outside the folder the file is being unpacked
 * into. This resolves such a name under a folder, or refuses it.
 */
internal object ContainedPath {

    /**
     * Whether a relative path names something inside the folder it is resolved under: not
     * absolute, with no ".." step, and with at least one step that is a name (so not empty,
     * and not "." alone, which is the folder itself). A backslash counts as a separator, so
     * a name written on Windows cannot hide a step.
     */
    fun isSafe(relativePath: String): Boolean {
        if (relativePath.startsWith("/") || relativePath.startsWith("\\") || relativePath.contains('\u0000')) {
            return false
        }
        val steps = relativePath.split('/', '\\').filter { it.isNotEmpty() }
        return ".." !in steps && steps.any { it != "." }
    }

    /** Whether a name can be used as the name of one file or folder: a single step. */
    fun isSingleName(name: String): Boolean =
        isSafe(name) && '/' !in name && '\\' !in name

    /** [relativePath] under [folder], or null when it would land outside it. */
    fun resolve(folder: File, relativePath: String): File? {
        if (!isSafe(relativePath)) return null
        val root = folder.canonicalFile
        val resolved = File(root, relativePath).canonicalFile
        // isSafe has already refused every way out. This asks the same of the result, so a
        // path that is not under the folder is never returned.
        return if (resolved.path.startsWith(root.path + File.separator)) resolved else null
    }
}
