package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.FileShareXml
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer

/**
 * A file share from a TAK server ([ServerManager.ingestFrame]): the offer goes to the file share
 * inbox with the server it came by, and neither it nor an answer becomes a marker at its sender's
 * point.
 */
class ServerManagerFileShareTest {

    private class NoServers : ServerStoreApi {
        override val servers: Flow<List<TAKServer>> = MutableStateFlow(emptyList())
        override val activeServerId: Flow<String?> = MutableStateFlow(null)
        override suspend fun saveServers(list: List<TAKServer>) = Unit
        override suspend fun saveActiveServerId(id: String?) = Unit
    }

    private val scope = CoroutineScope(StandardTestDispatcher() + SupervisorJob())
    private val server = TAKServer(name = "HQ", host = "10.0.2.2", port = 8089)
    private val contacts = ContactStore()
    private val offers = mutableListOf<Pair<FileShareXml.Request, TAKServer>>()
    private val answers = mutableListOf<Pair<FileShareXml.Ack, TAKServer>>()
    private val manager = ServerManager(
        store = NoServers(),
        contactStore = contacts,
        drawingStore = DrawingStore(),
        fileShareSink = { r, s -> offers += r to s },
        fileShareAckSink = { a, s -> answers += a to s },
        externalScope = scope,
    )

    @After fun tearDown() = scope.cancel()

    private val hash = "9f2b3c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5d6e7f809"

    @Test fun an_offer_goes_to_the_inbox_with_its_server() {
        val xml = FileShareXml.buildRequest(
            filename = "Recon.zip", name = "Recon",
            senderUrl = "https://10.0.2.2:8443/Marti/sync/content?hash=$hash",
            sizeInBytes = 10, sha256 = hash, selfUid = "ANDROID-alpha", selfCallsign = "ALPHA",
            recipientCallsign = "OMNI", ackUid = "ack-1", lat = 38.9, lon = -77.0,
        )
        manager.ingestFrame(xml, server)
        assertEquals("Recon.zip", offers.single().first.filename)
        assertEquals(server, offers.single().second)
        assertTrue("an offer is not a marker", contacts.contacts.value.isEmpty())
    }

    @Test fun an_answer_goes_to_the_inbox_and_is_not_a_marker() {
        val request = FileShareXml.Request("e", "Recon.zip", "Recon", "u", 10, hash, "ANDROID-omni", "OMNI", "ack-1", false)
        val xml = FileShareXml.buildAck(request, "ANDROID-alpha", "OMNI", true, "File transferred successfully", 38.9, -77.0)
        manager.ingestFrame(xml, server)
        assertEquals("ack-1", answers.single().first.ackUid)
        assertTrue(offers.isEmpty())
        assertTrue(contacts.contacts.value.isEmpty())
    }
}
