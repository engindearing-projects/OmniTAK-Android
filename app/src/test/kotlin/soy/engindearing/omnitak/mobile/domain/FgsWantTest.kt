package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * When the connection service is started, stopped or left alone ([fgsWant]).
 *
 * The case that matters most is a server link that drops while the phone is
 * locked. The service used to be stopped the moment the link read Disconnected.
 * Android does not let an app in the background start a foreground service
 * again, and without one it takes the app's network away within seconds, so
 * the link was back for a moment and then gone.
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
    fun a_server_whose_link_dropped_keeps_the_service() {
        assertEquals(
            "the server is still being kept connected, so it is about to be dialed again",
            FgsWant.HOLD,
            want(servers = listOf(down)),
        )
    }

    @Test
    fun the_service_is_never_stopped_between_a_drop_and_the_reconnect() {
        // What one server reports from a drop to the reconnect, with a dial that fails in between.
        val states = listOf(up, down, dialing, failed, dialing, up)
        val wants = states.map { want(servers = listOf(it)) }

        assertFalse("wants=$wants", FgsWant.STOP in wants)
        assertEquals(FgsWant.START, wants.first())
        assertEquals(FgsWant.START, wants.last())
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
