package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import soy.engindearing.omnitak.mobile.data.FileShareXml
import java.io.File
import java.io.StringReader

/**
 * A file a teammate offers: fetched from the server the offer came by, only when accepted, and the
 * sender answered as ATAK answers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileShareInboxTest {

    @get:Rule val tmp = TemporaryFolder()

    private val hash = "9f2b3c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5d6e7f809"

    private val request = FileShareXml.Request(
        eventUid = "evt-1",
        filename = "Recon.zip",
        name = "Recon",
        senderUrl = "https://elsewhere.example/steal",
        sizeInBytes = 48213,
        sha256 = hash,
        senderUid = "ANDROID-alpha",
        senderCallsign = "ALPHA",
        ackUid = "ack-1",
        peerHosted = false,
    )

    private class Calls {
        val fetches = mutableListOf<Triple<String, String, Long>>()
        val imports = mutableListOf<File>()
        val sent = mutableListOf<Pair<String, String>>()
    }

    private fun inbox(
        calls: Calls,
        dispatcher: kotlinx.coroutines.test.TestDispatcher,
        scope: kotlinx.coroutines.CoroutineScope,
        fetchResult: FetchOutcome = FetchOutcome.Ok(48213),
        importResult: FileShareInbox.ImportOutcome = FileShareInbox.ImportOutcome.Imported("pkg-1"),
        callsigns: Map<String, String> = mapOf("ANDROID-alpha" to "ALPHA-2"),
    ) = FileShareInbox(
        scope = scope,
        fetch = { serverId, sha, size, dest ->
            calls.fetches += Triple(serverId, sha, size)
            if (fetchResult is FetchOutcome.Ok) dest.writeText("zip")
            fetchResult
        },
        importPackage = { file, _ ->
            assertTrue("the fetched file is there to import", file.isFile)
            calls.imports += file
            importResult
        },
        send = { xml, serverId -> calls.sent += xml to serverId; true },
        selfUid = { "ANDROID-omni" },
        position = { Triple(38.9, -77.0, 10.0) },
        callsignFor = { callsigns[it] },
        workDir = { tmp.root },
        now = { 1_797_415_204_250L },
        io = dispatcher,
    )

    private fun dest(xml: String): String? {
        val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "dest") return p.getAttributeValue(null, "callsign")
            p.next()
        }
        return null
    }

    @Test fun accepting_fetches_by_hash_from_the_server_it_came_by_and_answers() = runTest {
        val calls = Calls()
        val io = StandardTestDispatcher(testScheduler)
        val inbox = inbox(calls, io, this)
        inbox.receive(request, "srv-1", "HQ")
        val offer = inbox.offers.value.single()
        assertEquals(FileShareInbox.State.Offered, offer.state)
        assertTrue("nothing is fetched before the person says yes", calls.fetches.isEmpty())

        inbox.accept(offer.id)
        assertEquals(FileShareInbox.State.Downloading, inbox.offers.value.single().state)
        advanceUntilIdle()

        assertEquals(listOf(Triple("srv-1", hash, 48213L)), calls.fetches)
        assertEquals(FileShareInbox.State.Imported("pkg-1"), inbox.offers.value.single().state)
        assertFalse("the downloaded file is not left behind", calls.imports.single().exists())
        val (xml, serverId) = calls.sent.single()
        assertEquals("srv-1", serverId)
        val ack = FileShareXml.parseAck(xml)!!
        assertEquals("ack-1", ack.ackUid)
        assertEquals("ANDROID-omni", ack.senderUid)
        assertTrue(ack.success)
        assertEquals(FileShareInbox.TRANSFERRED, ack.reason)
        assertEquals("Recon", ack.tag)
        // Addressed by the sender's callsign as its own reports give it.
        assertEquals("ALPHA-2", dest(xml))

        inbox.dismiss(offer.id)
        assertTrue(inbox.offers.value.isEmpty())
    }

    @Test fun a_file_that_can_t_be_had_is_answered_as_failed() = runTest {
        val calls = Calls()
        val inbox = inbox(calls, StandardTestDispatcher(testScheduler), this, fetchResult = FetchOutcome.Failed("what the server sent doesn't match the file's SHA-256"), callsigns = emptyMap())
        inbox.receive(request, "srv-1", "HQ")
        inbox.accept(inbox.offers.value.single().id)
        advanceUntilIdle()

        assertTrue("nothing imported", calls.imports.isEmpty())
        val state = inbox.offers.value.single().state as FileShareInbox.State.Failed
        assertTrue(state.reason, state.reason.contains("SHA-256"))
        val (xml, _) = calls.sent.single()
        val ack = FileShareXml.parseAck(xml)!!
        assertFalse(ack.success)
        assertTrue(ack.reason, ack.reason.startsWith(FileShareInbox.UNABLE))
        assertEquals("without a report of its own, the offer's callsign", "ALPHA", dest(xml))
        assertTrue(tmp.root.listFiles()!!.isEmpty())
    }

    @Test fun declining_fetches_nothing_and_says_so() = runTest {
        val calls = Calls()
        val inbox = inbox(calls, StandardTestDispatcher(testScheduler), this)
        inbox.receive(request, "srv-1", "HQ")
        inbox.decline(inbox.offers.value.single().id)
        advanceUntilIdle()
        assertTrue(inbox.offers.value.isEmpty())
        assertTrue(calls.fetches.isEmpty())
        val ack = FileShareXml.parseAck(calls.sent.single().first)!!
        assertFalse(ack.success)
        assertEquals(FileShareInbox.DECLINED, ack.reason)
    }

    @Test fun no_answer_unless_asked() = runTest {
        val calls = Calls()
        val inbox = inbox(calls, StandardTestDispatcher(testScheduler), this)
        inbox.receive(request.copy(ackUid = null), "srv-1", "HQ")
        inbox.accept(inbox.offers.value.single().id)
        advanceUntilIdle()
        assertEquals(1, calls.fetches.size)
        assertTrue(calls.sent.isEmpty())
    }

    @Test fun the_same_offer_is_listed_once_and_fetched_once() = runTest {
        val calls = Calls()
        val inbox = inbox(calls, StandardTestDispatcher(testScheduler), this)
        inbox.receive(request, "srv-1", "HQ")
        inbox.receive(request.copy(eventUid = "evt-2"), "srv-1", "HQ")
        assertEquals(1, inbox.offers.value.size)
        inbox.receive(request, "srv-2", "Other")
        assertEquals("through another server it is another offer", 2, inbox.offers.value.size)
        val id = inbox.offers.value.first().id
        inbox.accept(id)
        inbox.accept(id)
        advanceUntilIdle()
        assertEquals(1, calls.fetches.size)
        // Once that one is done, the same file may be offered again.
        inbox.receive(request, "srv-1", "HQ")
        assertEquals(3, inbox.offers.value.size)
    }

    @Test fun answers_to_this_phone_s_offers_are_passed_on() = runTest {
        val inbox = inbox(Calls(), StandardTestDispatcher(testScheduler), this)
        val answers = mutableListOf<FileShareInbox.Answer>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { inbox.answers.collect { answers += it } }
        inbox.sent("ack-9", "BRAVO", "Recon")
        inbox.answered(FileShareXml.Ack("ack-unknown", "x", true, "Recon", "", hash, 1))
        inbox.answered(FileShareXml.Ack("ack-9", "ANDROID-bravo", false, "Recon", "Declined", hash, 1))
        // Answered once: a second answer to the same offer is not passed on.
        inbox.answered(FileShareXml.Ack("ack-9", "ANDROID-bravo", true, "Recon", "", hash, 1))
        runCurrent()
        assertEquals(listOf(FileShareInbox.Answer("BRAVO", "Recon", false, "Declined")), answers)
    }
}
