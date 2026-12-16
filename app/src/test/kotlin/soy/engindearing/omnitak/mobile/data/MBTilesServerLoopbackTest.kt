package soy.engindearing.omnitak.mobile.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * The in-app tile server (MBTiles, GeoPackage and downloaded offline
 * regions) serves this app's own map at http://127.0.0.1:<port>/..., so it
 * must listen on the loopback address only, never on the phone's Wi-Fi or
 * mobile address where anyone on the same network could connect.
 */
class MBTilesServerLoopbackTest {

    private val id = "loopback-test"
    private val tileBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)

    private inner class OneTileDb : RasterTileDb {
        override val minZoom = 0
        override val maxZoom = 3
        override val format = "png"
        override val bounds: DoubleArray? = null
        override fun tile(z: Int, x: Int, y: Int): ByteArray? =
            if (z == 2 && x == 1 && y == 3) tileBytes else null
        override fun close() {}
    }

    @After fun tearDown() = MBTilesServer.unregister(id)

    @Test fun listens_on_127_0_0_1_only() {
        MBTilesServer.register(id, OneTileDb())
        val bound = MBTilesServer.boundAddress
        assertNotNull("the server should have started", bound)
        assertTrue("bound to $bound, not a loopback address", bound!!.isLoopbackAddress)
        assertEquals("127.0.0.1", bound.hostAddress)
    }

    @Test fun serves_a_tile_at_the_url_it_hands_out() {
        MBTilesServer.register(id, OneTileDb())
        val template = MBTilesServer.tileUrlTemplate(id)
        assertEquals("http://127.0.0.1:${MBTilesServer.port}/$id/{z}/{x}/{y}", template)

        val (status, body) = get(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), "/$id/2/1/3")
        assertEquals("HTTP/1.1 200 OK", status)
        assertTrue("the tile's bytes should come back", body.takeLast(tileBytes.size) == tileBytes.toList())

        val (missing, _) = get(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), "/$id/2/0/0")
        assertEquals("HTTP/1.1 404 Not Found", missing)
    }

    @Test fun refuses_connections_on_the_machines_other_addresses() {
        MBTilesServer.register(id, OneTileDb())
        // An address of this machine that a server listening everywhere can
        // be reached at. A machine with none (no network, or a sandbox that
        // stops it reaching itself) can't show the refusal;
        // listens_on_127_0_0_1_only still covers it there.
        val other = reachableOtherAddress()
        assumeTrue("no address of this machine but loopback answers connections", other != null)
        try {
            Socket().use { it.connect(InetSocketAddress(other, MBTilesServer.port), 2_000) }
            fail("the tile server answered on ${other!!.hostAddress}, not only on 127.0.0.1")
        } catch (_: IOException) {
            // Refused, as it should be.
        }
    }

    /** A non-loopback IPv4 address at which a socket listening on every interface answers. */
    private fun reachableOtherAddress(): InetAddress? {
        val candidates = NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.inetAddresses.asSequence() }
            .filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            .toList()
        ServerSocket(0).use { everywhere ->
            return candidates.firstOrNull { address ->
                runCatching {
                    Socket().use { it.connect(InetSocketAddress(address, everywhere.localPort), 1_000) }
                }.isSuccess
            }
        }
    }

    private fun get(host: InetAddress, path: String): Pair<String, List<Byte>> =
        Socket(host, MBTilesServer.port).use { s ->
            s.soTimeout = 5_000
            s.getOutputStream().apply {
                write("GET $path HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray())
                flush()
            }
            val bytes = s.getInputStream().readBytes()
            val status = String(bytes).substringBefore("\r\n")
            status to bytes.toList()
        }
}
