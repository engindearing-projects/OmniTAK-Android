package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The words of the connection notification. With the app in the background
 * it is the only sign of the link an operator has, so it must not say
 * "Sharing position" while no link is up.
 */
class LinkNoticeTest {

    private val names = mapOf("a" to "Alpha", "b" to "Bravo", "c" to "Charlie")

    @Test
    fun a_link_that_is_up_says_sharing_position() {
        assertEquals(
            LinkNotice("OmniTAK active", "Sharing position over Alpha"),
            LinkNotice.sharing("Alpha"),
        )
    }

    @Test
    fun a_server_that_is_being_dialed_again_is_named_and_not_called_sharing() {
        val notice = LinkNotice.reconnecting(listOf("Alpha"))!!
        assertEquals("OmniTAK reconnecting", notice.title)
        assertEquals("Not connected to Alpha. Trying again.", notice.text)
        assertFalse(notice.title.contains("active"))
        assertFalse(notice.text.contains("Sharing"))
    }

    @Test
    fun further_servers_are_counted() {
        assertEquals(
            "Not connected to Alpha and 2 more. Trying again.",
            LinkNotice.reconnecting(listOf("Alpha", "Bravo", "Charlie"))!!.text,
        )
    }

    @Test
    fun there_is_nothing_to_say_when_no_server_is_waiting() {
        assertNull(LinkNotice.reconnecting(emptyList()))
    }

    @Test
    fun a_server_waits_while_its_link_is_down_dialing_or_failed() {
        val states = mapOf(
            "a" to ConnectionState.Disconnected,
            "b" to ConnectionState.Connecting("Bravo"),
            "c" to ConnectionState.Failed("timeout"),
        )
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), waitingServers(states, names))
    }

    @Test
    fun a_connected_server_is_not_waiting() {
        val states = mapOf(
            "a" to ConnectionState.Connected("Alpha", useTLS = true),
            "b" to ConnectionState.Disconnected,
        )
        assertEquals(listOf("Bravo"), waitingServers(states, names))
    }

    @Test
    fun a_server_that_is_no_longer_saved_is_left_out() {
        assertEquals(emptyList<String>(), waitingServers(mapOf("gone" to ConnectionState.Disconnected), names))
    }
}
