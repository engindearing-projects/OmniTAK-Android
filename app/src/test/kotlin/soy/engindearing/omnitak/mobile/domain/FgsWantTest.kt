package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * When the connection service is started, stopped or left alone ([fgsWant]).
 *
 * Two cases matter most, and both come from the same two rules of Android: an
 * app in the background cannot start a foreground service, and without one it
 * loses its network within seconds.
 *
 * A server link that drops while the phone is locked. The service used to be
 * stopped the moment the link read Disconnected, so the link was back for a
 * moment and then gone.
 *
 * A server that has not connected yet when the app is left. The service used
 * to wait for the first connection, so no dial got through after that and the
 * server stayed down until the app was opened again.
 */
class FgsWantTest {

    private val up = ConnectionState.Connected("rig", useTLS = true)
    private val dialing = ConnectionState.Connecting("rig")
    private val failed = ConnectionState.Failed("Connection timed out")
    private val down = ConnectionState.Disconnected

    private fun want(
        servers: List<ConnectionState> = emptyList(),
        mesh: ConnectionState = down,
        meshCore: ConnectionState = down,
        meshReconnectPending: Boolean = false,
    ): FgsWant = fgsWant(servers, mesh, meshCore, meshReconnectPending)

    @Test
    fun a_connected_server_starts_the_service() {
        assertEquals(FgsWant.START, want(servers = listOf(up)))
    }

    @Test
    fun a_connected_radio_starts_the_service() {
        assertEquals(FgsWant.START, want(mesh = up))
        assertEquals(FgsWant.START, want(meshCore = up))
    }

    @Test
    fun a_radio_that_is_being_reconnected_starts_the_service() {
        assertEquals(FgsWant.START, want(meshReconnectPending = true))
    }

    @Test
    fun a_server_that_has_not_connected_yet_starts_the_service() {
        // What a server reports from its first dial on while it cannot be reached.
        assertEquals(FgsWant.START, want(servers = listOf(dialing)))
        assertEquals(FgsWant.START, want(servers = listOf(failed)))
        assertEquals("between two dials", FgsWant.START, want(servers = listOf(down)))
    }

    @Test
    fun the_service_stays_started_from_a_drop_to_the_reconnect() {
        // What one server reports from a drop to the reconnect, with a dial that fails in between.
        val states = listOf(up, down, dialing, failed, dialing, up)
        val wants = states.map { want(servers = listOf(it)) }

        assertFalse("wants=$wants", FgsWant.STOP in wants)
        assertEquals("wants=$wants", List(states.size) { FgsWant.START }, wants)
    }

    @Test
    fun a_dropped_server_beside_a_connected_one_keeps_the_service_started() {
        assertEquals(FgsWant.START, want(servers = listOf(down, up)))
    }

    @Test
    fun a_dropped_server_beside_a_connected_radio_keeps_the_service_started() {
        assertEquals(FgsWant.START, want(servers = listOf(down), mesh = up))
    }

    @Test
    fun no_server_being_kept_connected_and_no_radio_stops_the_service() {
        // Switched off, disconnected by hand or deleted: the server is no longer in the list.
        assertEquals(FgsWant.STOP, want(servers = emptyList()))
    }

    @Test
    fun a_radio_that_is_dialing_or_has_failed_leaves_the_service_alone() {
        assertEquals(FgsWant.HOLD, want(mesh = dialing))
        assertEquals(FgsWant.HOLD, want(meshCore = failed))
    }
}
