package soy.engindearing.omnitak.mobile.data

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * A file fetched by its SHA-256 is only the file asked for if its bytes hash to that SHA-256. This
 * writes what a server sends to a file and keeps it only when the hash, and the size when one was
 * given, match; anything else is deleted. ATAK checks a received package the same way, size and
 * hash, before it imports it (its MissionPackageReceiver).
 */
object HashedDownload {

    sealed interface Outcome {
        data class Ok(val size: Long) : Outcome

        /** Nothing kept, and why, in words for the person. */
        data class Refused(val reason: String) : Outcome
    }

    /**
     * Copy [input] to [dest]. Stops reading past [maxBytes], and past [expectedSize] when given,
     * so a server can't fill the phone. [expectedSha256] is 64 hex digits.
     */
    fun copy(input: InputStream, dest: File, expectedSha256: String, expectedSize: Long?, maxBytes: Long): Outcome {
        val digest = MessageDigest.getInstance("SHA-256")
        val cap = minOf(maxBytes, expectedSize ?: Long.MAX_VALUE)
        var total = 0L
        val buf = ByteArray(64 * 1024)
        var tooLong = false
        dest.outputStream().use { out ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (total + n > cap) {
                    tooLong = true
                    break
                }
                digest.update(buf, 0, n)
                out.write(buf, 0, n)
                total += n
            }
        }
        val refusal = when {
            tooLong && expectedSize != null && expectedSize <= maxBytes ->
                "the server sent more than the $expectedSize bytes the file was offered as"
            tooLong -> "the file is bigger than the $maxBytes bytes this phone takes"
            expectedSize != null && total != expectedSize ->
                "the server sent $total bytes, not the $expectedSize bytes the file was offered as"
            !hex(digest.digest()).equals(expectedSha256, ignoreCase = true) ->
                "what the server sent doesn't match the file's SHA-256"
            else -> null
        }
        if (refusal != null) {
            dest.delete()
            return Outcome.Refused(refusal)
        }
        return Outcome.Ok(total)
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
