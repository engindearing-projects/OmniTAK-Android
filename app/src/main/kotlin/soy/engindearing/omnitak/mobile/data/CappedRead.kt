package soy.engindearing.omnitak.mobile.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * All that is left of this stream, or null when that is more than [max] bytes. For files and zip
 * entries from someone else, whose size decides how much memory reading them takes.
 */
fun InputStream.readAtMost(max: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var n = 0L
    while (true) {
        val r = read(buf)
        if (r < 0) return out.toByteArray()
        n += r
        if (n > max) return null
        out.write(buf, 0, r)
    }
}
