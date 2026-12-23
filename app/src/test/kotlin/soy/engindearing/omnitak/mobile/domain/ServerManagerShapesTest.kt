package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.DrawingKind
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer

/**
 * What a TAK server's frames do to the map ([ServerManager.ingestFrame], the receive loop's body): a shape
 * from ATAK or WebTAK is drawn whole and redrawn when it comes again, not pinned at its anchor point as a
 * contact, and a delete takes what it names off the map — a shape, a contact or a marker.
 */
class ServerManagerShapesTest {

    private class NoServers : ServerStoreApi {
        override val servers: Flow<List<TAKServer>> = MutableStateFlow(emptyList())
        override val activeServerId: Flow<String?> = MutableStateFlow(null)
        override suspend fun saveServers(list: List<TAKServer>) = Unit
        override suspend fun saveActiveServerId(id: String?) = Unit
    }

    private val scope = CoroutineScope(StandardTestDispatcher() + SupervisorJob())
    private val server = TAKServer(name = "HQ", host = "10.0.2.2", port = 8087)
    private val contacts = ContactStore()
    private val drawings = DrawingStore()
    private val dispatched = mutableListOf<CoTEvent>()
    private val manager = ServerManager(
        store = NoServers(),
        contactStore = contacts,
        pluginCoTDispatch = { dispatched += it; false },
        drawingStore = drawings,
        externalScope = scope,
    )

    @After fun tearDown() = scope.cancel()

    private fun event(uid: String, type: String, how: String, lat: Double, lon: Double, detail: String) =
        """<?xml version="1.0" encoding="UTF-8"?><event version="2.0" uid="$uid" type="$type" """ +
            """time="2026-12-16T10:00:00Z" start="2026-12-16T10:00:00Z" stale="2026-12-17T10:00:00Z" how="$how">""" +
            """<point lat="$lat" lon="$lon" hae="9999999.0" ce="9999999.0" le="9999999.0"/><detail>$detail</detail></event>"""

    private fun polygon(uid: String, south: Double) = event(
        uid, "u-d-f", "h-e", south + 0.0005, -77.0352,
        """<link point="${south + 0.001},-77.036"/><link point="${south + 0.001},-77.0344"/>""" +
            """<link point="$south,-77.0344"/><link point="${south + 0.001},-77.036"/>""" +
            """<strokeColor value="-65536"/><strokeWeight value="4.0"/><contact callsign="Shape 1"/>""",
    )

    private fun delete(uid: String, type: String) = event(
        uid, "t-x-d-d", "h-g-i-g-o", 0.0, 0.0,
        """<link relation="p-p" type="$type" uid="$uid"/><__forcedelete/>""",
    )

    private val pli = event(
        "ANDROID-bravo", "a-f-G-U-C", "m-g", 38.9, -77.0,
        """<contact callsign="BRAVO" endpoint="*:-1:stcp"/><__group name="Cyan" role="Team Member"/>""",
    )

    @Test fun a_shape_is_drawn_and_is_not_a_contact() {
        manager.ingestFrame(polygon("shape-1", 38.889), server)
        val d = drawings.drawings.value.single()
        assertEquals("shape-1", d.id)
        assertEquals(DrawingKind.POLYGON, d.kind)
        assertEquals("HQ", d.receivedFrom)
        assertTrue(contacts.contacts.value.isEmpty())
        // Plugins still see every frame, as before.
        assertEquals(listOf("shape-1"), dispatched.map { it.uid })
    }

    @Test fun a_shape_that_comes_again_is_redrawn_where_it_now_is() {
        manager.ingestFrame(polygon("shape-1", 38.889), server)
        manager.ingestFrame(polygon("shape-1", 38.5), server)
        val d = drawings.drawings.value.single()
        assertEquals(38.5, d.points.minOf { it.first }, 1e-9)
    }

    @Test fun a_delete_takes_a_shape_off_the_map_and_is_not_a_contact() {
        manager.ingestFrame(polygon("shape-1", 38.889), server)
        manager.ingestFrame(polygon("shape-2", 38.5), server)
        manager.ingestFrame(delete("shape-1", "u-d-f"), server)
        assertEquals(listOf("shape-2"), drawings.drawings.value.map { it.id })
        assertTrue(contacts.contacts.value.isEmpty())
    }

    @Test fun a_delete_takes_a_contact_or_marker_off_the_map() {
        manager.ingestFrame(pli, server)
        manager.ingestFrame(event("marker-1", "a-h-G", "h-g-i-g-o", 38.8, -77.1, """<contact callsign="Hostile 1"/>"""), server)
        assertEquals(setOf("ANDROID-bravo", "marker-1"), contacts.contacts.value.keys)
        manager.ingestFrame(delete("marker-1", "a-h-G"), server)
        assertEquals(setOf("ANDROID-bravo"), contacts.contacts.value.keys)
        // GoATAK's notice that a client went away: a fresh uid, a link with no type, no force.
        manager.ingestFrame(
            event("5d1f0c3a-1111-4222-8333-944455556666", "t-x-d-d", "h-g-i-g-o", 0.0, 0.0, """<link uid="ANDROID-bravo" relation="p-p"/>"""),
            server,
        )
        assertTrue(contacts.contacts.value.isEmpty())
    }

    @Test fun a_delete_of_this_phone_s_own_drawing_removes_it_too() {
        drawings.add(soy.engindearing.omnitak.mobile.data.Drawing("mine", DrawingKind.LINE, points = listOf(0.0 to 0.0, 1.0 to 1.0)))
        manager.ingestFrame(delete("mine", "u-d-f"), server)
        assertTrue(drawings.drawings.value.isEmpty())
    }

    @Test fun contacts_and_chat_still_go_where_they_went() {
        manager.ingestFrame(pli, server)
        assertEquals("BRAVO", contacts.contacts.value["ANDROID-bravo"]?.callsign)
        assertTrue(drawings.drawings.value.isEmpty())
    }

    @Test fun a_shape_that_can_t_be_drawn_stays_a_contact_as_before() {
        manager.ingestFrame(event("odd", "u-d-f", "h-e", 38.0, -77.0, """<link point="38.0,-77.0"/>"""), server)
        assertTrue(drawings.drawings.value.isEmpty())
        assertFalse(contacts.contacts.value["odd"] == null)
    }

    @Test fun without_a_drawing_store_a_shape_is_a_contact_as_before() {
        val contactStore = ContactStore()
        val plain = ServerManager(store = NoServers(), contactStore = contactStore, externalScope = scope)
        plain.ingestFrame(polygon("shape-1", 38.889), server)
        assertEquals(setOf("shape-1"), contactStore.contacts.value.keys)
    }

    @Test fun a_teammate_s_shape_remembers_its_server() {
        manager.ingestFrame(polygon("shape-1", 38.889), server)
        assertEquals(server.id, drawings.drawings.value.single().serverId)
    }
}
