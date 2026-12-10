package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * What the app asks of the connection service from one moment to the next
 * ([fgsOrder]). The service runs from a server's first dial on, so the app
 * has to hear about more than start and stop: it acts on every change of the
 * order, and that is what changes the words of the notification.
 */
class FgsOrderTest {

    private val up = ConnectionState.Connected("Alpha", useTLS = true)
    private val dialing = ConnectionState.Connecting("Alpha")
    private val failed = ConnectionState.Failed("Connection timed out")
    private val down = ConnectionState.Disconnected

    private val names = mapOf("a" to "Alpha", "b" to "Bravo")

    private fun order(
        servers: Map<String, ConnectionState> = emptyMap(),
        mesh: ConnectionState = down,
        meshCore: ConnectionState = down,
        meshReconnectPending: Boolean = false,
    ): FgsOrder = fgsOrder(servers, names, mesh, meshCore, meshReconnectPending)

    @Test
    fun a_server_that_has_not_connected_yet_is_run_for_and_named() {
        assertEquals(FgsOrder(FgsWant.START, listOf("Alpha")), order(servers = mapOf("a" to dialing)))
        assertEquals(FgsOrder(FgsWant.START, listOf("Alpha")), order(servers = mapOf("a" to failed)))
    }

    @Test
    fun a_link_that_is_up_is_what_the_notification_names() {
        assertEquals(FgsOrder(FgsWant.START, emptyList()), order(servers = mapOf("a" to up)))
        assertEquals(
            "a server that is down beside one that is up is not named",
            FgsOrder(FgsWant.START, emptyList()),
            order(servers = mapOf("a" to up, "b" to failed)),
        )
        assertEquals(
            "nor beside a radio that is up",
            FgsOrder(FgsWant.START, emptyList()),
            order(servers = mapOf("a" to failed), mesh = up),
        )
    }

    @Test
    fun the_order_changes_when_the_last_link_goes_down_and_when_one_comes_back() {
        val connected = order(servers = mapOf("a" to up))
        val dropped = order(servers = mapOf("a" to down))

        assertNotEquals("the app would not hear about the drop", connected, dropped)
        assertEquals(FgsOrder(FgsWant.START, listOf("Alpha")), dropped)
    }

    @Test
    fun the_order_stays_the_same_through_the_dials_of_an_outage() {
        // Each of these is a state the same server reports while it cannot be reached.
        val orders = listOf(down, dialing, failed, dialing).map { order(servers = mapOf("a" to it)) }

        assertEquals("orders=$orders", 1, orders.distinct().size)
    }

    @Test
    fun the_order_changes_with_the_servers_that_are_waiting() {
        val one = order(servers = mapOf("a" to failed))
        val two = order(servers = mapOf("a" to failed, "b" to dialing))

        assertEquals(FgsOrder(FgsWant.START, listOf("Alpha", "Bravo")), two)
        assertNotEquals(one, two)
    }

    @Test
    fun a_radio_that_is_being_reconnected_is_named_before_a_server_that_is_waiting() {
        // The notification names the radio then, as it did before servers were named.
        assertEquals(
            FgsOrder(FgsWant.START, emptyList()),
            order(servers = mapOf("a" to failed), meshReconnectPending = true),
        )
    }

    @Test
    fun with_no_server_and_no_radio_the_service_is_stopped() {
        assertEquals(FgsOrder(FgsWant.STOP, emptyList()), order())
    }

    @Test
    fun a_radio_that_is_dialing_leaves_the_service_alone() {
        assertEquals(FgsOrder(FgsWant.HOLD, emptyList()), order(mesh = dialing))
    }
}
