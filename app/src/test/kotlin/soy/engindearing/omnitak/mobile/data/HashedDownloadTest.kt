package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.MessageDigest

/** A file fetched by its hash is kept only when it is that file. */
class HashedDownloadTest {

    @get:Rule val tmp = TemporaryFolder()

    private val bytes = ByteArray(200_000) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A server that never stops sending; counts what was read from it. */
    private class Endless : InputStream() {
        var read = 0L
        override fun read(): Int = 0.also { read++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { read += it }
    }

    @Test fun the_file_asked_for_is_kept() {
        val dest = tmp.newFile()
        assertEquals(HashedDownload.Outcome.Ok(200_000L), HashedDownload.copy(ByteArrayInputStream(bytes), dest, sha, 200_000L, Long.MAX_VALUE))
        assertArrayEquals(bytes, dest.readBytes())
        assertEquals(HashedDownload.Outcome.Ok(200_000L), HashedDownload.copy(ByteArrayInputStream(bytes), tmp.newFile(), sha.uppercase(), null, Long.MAX_VALUE))
    }

    @Test fun another_file_is_thrown_away() {
        val dest = tmp.newFile()
        val changed = bytes.copyOf().also { it[1000] = (it[1000] + 1).toByte() }
        val r = HashedDownload.copy(ByteArrayInputStream(changed), dest, sha, 200_000L, Long.MAX_VALUE)
        assertTrue(r is HashedDownload.Outcome.Refused && r.reason.contains("SHA-256"))
        assertFalse(dest.exists())
    }

    @Test fun a_size_other_than_offered_is_refused() {
        val short = tmp.newFile()
        val r = HashedDownload.copy(ByteArrayInputStream(bytes, 0, 1000), short, sha, 200_000L, Long.MAX_VALUE)
        assertTrue(r.toString(), r is HashedDownload.Outcome.Refused && r.reason.contains("1000 bytes"))
        assertFalse(short.exists())
    }

    @Test fun no_more_is_read_than_offered_or_allowed() {
        val endless = Endless()
        val dest = tmp.newFile()
        val r = HashedDownload.copy(endless, dest, sha, 200_000L, Long.MAX_VALUE)
        assertTrue(r.toString(), r is HashedDownload.Outcome.Refused && r.reason.contains("more than the 200000 bytes"))
        assertTrue("stopped soon after the size offered", endless.read <= 200_000L + 64 * 1024)
        assertFalse(dest.exists())

        val unsized = Endless()
        val r2 = HashedDownload.copy(unsized, tmp.newFile(), sha, null, 1_000_000L)
        assertTrue(r2.toString(), r2 is HashedDownload.Outcome.Refused && r2.reason.contains("bigger than"))
        assertTrue(unsized.read <= 1_000_000L + 64 * 1024)
    }
}
