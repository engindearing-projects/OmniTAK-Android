package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer

/**
 * Data Sync on the stream ([ServerManager.ingestFrame]): a mission notice goes to Data Sync and
 * is never a marker at 0,0, and an item of a followed mission keeps the mission's label on the
 * map while the plugins still see the server it came by.
 */
class ServerManagerMissionTest {

    private class NoServers : ServerStoreApi {
        override val servers: Flow<List<TAKServer>> = MutableStateFlow(emptyList())
        override val activeServerId: Flow<String?> = MutableStateFlow(null)
        override suspend fun saveServers(list: List<TAKServer>) = Unit
        override suspend fun saveActiveServerId(id: String?) = Unit
    }

    private class Hook : ServerManager.MissionHook {
        val notices = mutableListOf<Pair<String, TAKServer>>()
        val items = mutableListOf<String>()
        override fun notice(xml: String, server: TAKServer) { notices += xml to server }
        override fun item(uid: String, xml: String, server: TAKServer): String? {
            items += uid
            return if (uid == "m1" || uid == "s1") "Mission: OPS" else null
        }
    }

    private val scope = CoroutineScope(StandardTestDispatcher() + SupervisorJob())
    private val server = TAKServer(name = "HQ", host = "10.0.2.2", port = 8089)
    private val contacts = ContactStore()
    private val drawings = DrawingStore()
    private val hook = Hook()
    private val plugins = mutableListOf<CoTEvent>()
    private val manager = ServerManager(
        store = NoServers(),
        contactStore = contacts,
        drawingStore = drawings,
        pluginCoTDispatch = { plugins += it; false },
        missionHook = { hook },
        externalScope = scope,
    )

    @After fun tearDown() = scope.cancel()

    @Test fun a_notice_goes_to_data_sync_and_is_not_a_marker() {
        val xml = """<event version="2.0" type="t-x-m-c" uid="n1" time="2026-12-16T21:41:15.893Z" start="2026-12-16T21:41:15.893Z" stale="2026-12-16T21:41:35.893Z" how="h-g-i-g-o"><detail><mission name="OPS" type="CHANGE" authorUid="ANDROID-alpha" tool="public"><MissionChanges><MissionChange><contentUid>m1</contentUid><type>ADD_CONTENT</type></MissionChange></MissionChanges></mission></detail><point lat="0" lon="0" hae="0" ce="9.999999e+06" le="9.999999e+06"></point></event>"""
        manager.ingestFrame(xml, server)
        assertEquals(server, hook.notices.single().second)
        assertTrue("a notice is not a marker", contacts.contacts.value.isEmpty())
        assertTrue(plugins.isEmpty())
        listOf("t-x-m-n", "t-x-m-d", "t-x-m-i", "t-x-m-r").forEach { type ->
            manager.ingestFrame(xml.replace("t-x-m-c", type), server)
        }
        assertEquals(5, hook.notices.size)
        assertTrue(contacts.contacts.value.isEmpty())
    }

    @Test fun a_mission_item_keeps_the_mission_label() {
        val marker = """<event version="2.0" type="a-h-G" uid="m1" time="2026-12-16T21:41:15.887Z" start="2026-12-16T21:41:15.887Z" stale="2027-12-16T21:41:15.887Z" how="h-g-i-g-o"><point lat="35.3" lon="-79.2" hae="0" ce="9999999" le="9999999"/><detail><contact callsign="Hostile 1"/></detail></event>"""
        manager.ingestFrame(marker, server)
        assertEquals(CoTSource(CoTSource.Transport.OTHER, "Mission: OPS"), contacts.contacts.value["m1"]?.source)
        assertEquals("the plugins see the server it came by", CoTSource.takServer("HQ"), plugins.single().source)

        val shape = """<event version="2.0" type="u-d-f" uid="s1" time="2026-12-16T21:41:15.991Z" start="2026-12-16T21:41:15.991Z" stale="2027-12-16T21:41:15.991Z" how="h-g-i-g-o"><point lat="35.3" lon="-79.2" hae="0" ce="9999999" le="9999999"/><detail><link point="35.3,-79.2"/><link point="35.4,-79.2"/><link point="35.4,-79.3"/><link point="35.3,-79.2"/><contact callsign="Area 1"/></detail></event>"""
        manager.ingestFrame(shape, server)
        assertEquals("Mission: OPS", drawings.drawings.value.single { it.id == "s1" }.receivedFrom)

        // Anything else is the server's, as before.
        manager.ingestFrame(marker.replace("uid=\"m1\"", "uid=\"x9\""), server)
        assertEquals(CoTSource.takServer("HQ"), contacts.contacts.value["x9"]?.source)

        // A delete isn't asked about: it takes the item off the map.
        val delete = """<event version="2.0" type="t-x-d-d" uid="d1" time="2026-12-16T21:41:16.1Z" start="2026-12-16T21:41:16.1Z" stale="2026-12-16T21:42:16.1Z" how="h-g-i-g-o"><point lat="0" lon="0" hae="0" ce="9999999" le="9999999"/><detail><link uid="m1" relation="none" type="none"/><__forcedelete/></detail></event>"""
        hook.items.clear()
        manager.ingestFrame(delete, server)
        assertNull(contacts.contacts.value["m1"])
        assertTrue(hook.items.isEmpty())
    }
}
