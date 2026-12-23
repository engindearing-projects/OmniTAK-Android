package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.MissionChange
import soy.engindearing.omnitak.mobile.data.MissionFile
import soy.engindearing.omnitak.mobile.data.MissionItemInfo
import soy.engindearing.omnitak.mobile.data.MissionRole
import soy.engindearing.omnitak.mobile.data.MissionSubscribed
import soy.engindearing.omnitak.mobile.data.MissionSubscriber
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.TakMissionDetail
import soy.engindearing.omnitak.mobile.data.TakRestApiClient

/**
 * Data Sync's subscriptions ([MissionSubscriptions]) against a pretend TAK Server that answers as
 * a patched GoATAK 0.24.0 does: subscribing, the server's notices, adding and taking out,
 * invitations, a password, catching up after a reconnect, and a restart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MissionSubscriptionsTest {

    private val server = TAKServer(id = "srv-1", name = "HQ", host = "10.0.2.2", port = 8089)
    private val self = "ANDROID-omni"
    private val api = FakeApi()
    private val contacts = ContactStore()
    private val drawings = DrawingStore()
    private val kept = MemoryStorage()
    private val sent = mutableListOf<String>()
    private var connected = true
    private var nowMs = 1_797_457_276_000L

    private val subscriber = MissionRole.of(MissionRole.SUBSCRIBER, null)!!
    private val readOnly = MissionRole.of(MissionRole.READ_ONLY, null)!!
    private val notes = MissionFile(hash = "bd0a29b2", name = "notes.txt", mimeType = "text/plain", size = 45)

    init {
        api.missions["OPS"] = TakMissionDetail(
            name = "OPS",
            description = "Ops",
            creatorUid = "ANDROID-alpha",
            defaultRole = subscriber,
            items = listOf(MissionItemInfo("m1", "a-h-G", "Hostile 1"), MissionItemInfo("s1", "u-d-f", "Area 1")),
            files = listOf(notes),
        )
        api.cots["OPS"] = listOf(marker("m1", "Hostile 1"), shape("s1"))
        api.latest["m1"] = marker("m1", "Hostile 1")
        api.latest["m2"] = marker("m2", "Hostile 2")
        api.latest["s1"] = shape("s1")
    }

    private fun TestScope.subs(storage: MissionSubscriptions.Storage = kept) = MissionSubscriptions(
        scope = this,
        api = api,
        storage = storage,
        contactStore = contacts,
        drawingStore = drawings,
        selfUid = { self },
        send = { xml, id -> if (connected && id == server.id) { sent += xml; true } else false },
        listChanged = { api.calls += "list changed $it" },
        now = { nowMs },
        io = StandardTestDispatcher(testScheduler),
        saveDelayMs = 0,
    )

    private suspend fun TestScope.subscribed(s: MissionSubscriptions, name: String = "OPS", token: String? = null) =
        s.subscribe(server.id, server.name, name, token).getOrThrow().also { advanceUntilIdle() }

    private fun label(name: String = "OPS") = MissionSubscriptions.label(name)

    // ------------------------------------------------------------------

    @Test fun `subscribing puts the mission's markers and shapes on the map as the mission's and lists its files`() = runTest {
        val s = subs()
        val sub = subscribed(s)
        assertEquals(MissionRole.SUBSCRIBER, sub.role?.type)
        assertTrue(sub.canWrite)
        assertEquals(setOf("m1", "s1"), sub.items.keys)
        assertEquals(listOf(notes), sub.files)
        assertEquals("tok-OPS", sub.token)
        assertTrue(api.calls.any { it == "subscribe OPS $self null" })

        val m1 = contacts.contacts.value["m1"]!!
        assertEquals(CoTSource(CoTSource.Transport.OTHER, label()), m1.source)
        assertEquals("Hostile 1", m1.callsign)
        assertEquals(label(), drawings.drawings.value.single { it.id == "s1" }.receivedFrom)
        assertEquals("kept for a restart", listOf("OPS"), kept.saved.last().map { it.name })
    }

    @Test fun `a password mission asks once and its token goes with every call`() = runTest {
        api.missions["PW"] = TakMissionDetail(name = "PW", passwordProtected = true, defaultRole = subscriber)
        api.passwords["PW"] = "secret" to "pw-token"
        val s = subs()
        expect<MissionSubscriptions.Problem.NeedsPassword> { s.open(server.id, server.name, "PW") }
        expect<MissionSubscriptions.Problem.WrongPassword> { s.open(server.id, server.name, "PW", password = "nope") }
        val view = s.open(server.id, server.name, "PW", password = "secret")
        assertEquals("pw-token", view.token)
        assertFalse(view.subscribed)
        subscribed(s, "PW", view.token)
        val sub = s.find(server.id, "PW")!!
        assertEquals("pw-token", sub.token)
        assertTrue(api.calls.any { it == "subscribe PW $self pw-token" })
        // Taking a file out carries the token too.
        s.removeFile(server.id, "PW", "abc").getOrThrow()
        assertTrue(api.calls.any { it == "remove PW uid=null hash=abc by=$self token=pw-token" })
        // Left, the mission opens again with the token the screen still holds, without the password.
        s.unsubscribe(server.id, "PW").getOrThrow()
        expect<MissionSubscriptions.Problem.NeedsPassword> { s.open(server.id, server.name, "PW") }
        assertEquals("pw-token", s.open(server.id, server.name, "PW", token = "pw-token").token)
        // Without the hint the mission list gives, a refusal is said as one.
        expect<MissionSubscriptions.Problem.Refused> {
            subs().open(server.id, server.name, "PW-other".also { api.missions[it] = api.missions["PW"]!!.copy(name = it); api.passwords[it] = "x" to "y" }, passwordHint = false)
        }
    }

    @Test fun `the server's notices follow the mission`() = runTest {
        val s = subs()
        subscribed(s)

        // A marker added by a teammate: fetched from the server and put on the map as the mission's.
        s.notice(change("OPS", "ADD_CONTENT", uid = "m2"), server)
        advanceUntilIdle()
        assertTrue("item m2" in api.calls)
        assertEquals(label(), contacts.contacts.value["m2"]?.source?.detail)
        assertTrue("m2" in s.find(server.id, "OPS")!!.items)

        // Taken out: it leaves the map.
        s.notice(change("OPS", "REMOVE_CONTENT", uid = "m2"), server)
        advanceUntilIdle()
        assertNull(contacts.contacts.value["m2"])
        assertFalse("m2" in s.find(server.id, "OPS")!!.items)

        // A file added, by its hash, then taken out.
        val photo = MissionFile(hash = "ffee00", name = "photo.jpg", size = 1234)
        s.notice(change("OPS", "ADD_CONTENT", file = photo), server)
        advanceUntilIdle()
        assertEquals(listOf("bd0a29b2", "ffee00"), s.find(server.id, "OPS")!!.files.map { it.hash })
        s.notice(change("OPS", "REMOVE_CONTENT", file = photo), server)
        advanceUntilIdle()
        assertEquals(listOf("bd0a29b2"), s.find(server.id, "OPS")!!.files.map { it.hash })

        // A shape taken out leaves the map too.
        s.notice(change("OPS", "REMOVE_CONTENT", uid = "s1"), server)
        advanceUntilIdle()
        assertTrue(drawings.drawings.value.none { it.id == "s1" })

        // A notice for a mission this phone doesn't follow changes nothing.
        s.notice(change("OTHER", "ADD_CONTENT", uid = "m9"), server)
        advanceUntilIdle()
        assertFalse("item m9" in api.calls)
        // A new mission on the server: its list is read again.
        s.notice(notice("t-x-m-n", "NEW", "CREATE"), server)
        advanceUntilIdle()
        assertTrue("list changed ${server.id}" in api.calls)
    }

    @Test fun `the stream's copy of a mission item keeps its CoT and gets the mission's label`() = runTest {
        val s = subs()
        subscribed(s)
        val moved = marker("m1", "Hostile 1", lat = 36.0)
        assertEquals(label(), s.item("m1", moved, server))
        assertEquals(moved, s.find(server.id, "OPS")!!.items["m1"]?.xml)
        assertNull("not a mission item", s.item("x9", marker("x9", "X"), server))
        assertNull("another server's", s.item("m1", moved, server.copy(id = "srv-2")))
    }

    @Test fun `this phone's own marker goes into a mission and stays its own`() = runTest {
        val s = subs()
        subscribed(s)
        contacts.ingest(CoTEvent(uid = "local-1", type = "a-u-G", lat = 1.0, lon = 2.0, callsign = "Mine", source = CoTSource(CoTSource.Transport.LOCAL)))
        val xml = marker("local-1", "Mine")
        assertTrue(s.addItem(server.id, "OPS", "local-1", xml, MissionItemInfo("local-1", "a-u-G", "Mine")))
        val out = sent.single()
        assertTrue("addressed to the mission", out.contains("<marti><dest mission=\"OPS\"/></marti>"))
        assertTrue(s.find(server.id, "OPS")!!.items["local-1"]!!.own)

        // The server's notice of it fetches nothing: the map has it as this phone's.
        s.notice(change("OPS", "ADD_CONTENT", uid = "local-1"), server)
        advanceUntilIdle()
        assertFalse("item local-1" in api.calls)
        assertEquals(CoTSource.Transport.LOCAL, contacts.contacts.value["local-1"]?.source?.transport)

        // Taken out of the mission, it stays on this map.
        s.removeItem(server.id, "OPS", "local-1").getOrThrow()
        assertTrue(api.calls.any { it == "remove OPS uid=local-1 hash=null by=$self token=tok-OPS" })
        assertNotNull(contacts.contacts.value["local-1"])
        assertFalse("local-1" in s.find(server.id, "OPS")!!.items)

        // Not connected: nothing claimed.
        connected = false
        assertFalse(s.addItem(server.id, "OPS", "local-1", xml, MissionItemInfo("local-1")))
        assertFalse("local-1" in s.find(server.id, "OPS")!!.items)
    }

    @Test fun `a read-only role can't add, and the role follows the server`() = runTest {
        val s = subs()
        subscribed(s)
        val got = mutableListOf<MissionSubscriptions.Note>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { s.notes.collect { got += it } }
        s.notice(roleNotice("OPS", readOnly), server)
        advanceUntilIdle()
        val sub = s.find(server.id, "OPS")!!
        assertEquals(MissionRole.READ_ONLY, sub.role?.type)
        assertFalse(sub.canWrite)
        assertTrue(s.writable().isEmpty())
        assertFalse(s.addItem(server.id, "OPS", "local-2", marker("local-2", "M"), MissionItemInfo("local-2")))
        assertTrue(sent.isEmpty())
        assertEquals(MissionSubscriptions.Note.RoleChanged("OPS", readOnly), got.single())

        // No role: taken out of the mission, its items leave the map.
        s.notice(roleNotice("OPS", null), server)
        advanceUntilIdle()
        assertNull(s.find(server.id, "OPS"))
        assertNull(contacts.contacts.value["m1"])
        assertTrue(drawings.drawings.value.none { it.id == "s1" })
        assertEquals(MissionSubscriptions.Note.Removed("OPS"), got.last())
    }

    @Test fun `a deleted mission leaves the list and the map`() = runTest {
        val s = subs()
        subscribed(s)
        contacts.ingest(CoTEvent(uid = "local-1", type = "a-u-G", lat = 1.0, lon = 2.0, source = CoTSource(CoTSource.Transport.LOCAL)))
        s.addItem(server.id, "OPS", "local-1", marker("local-1", "Mine"), MissionItemInfo("local-1"))
        val got = mutableListOf<MissionSubscriptions.Note>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { s.notes.collect { got += it } }
        s.notice(notice("t-x-m-d", "OPS", "DELETE"), server)
        advanceUntilIdle()
        assertTrue(s.subscriptions.value.isEmpty())
        assertNull(contacts.contacts.value["m1"])
        assertNotNull("this phone's own stays", contacts.contacts.value["local-1"])
        assertEquals(MissionSubscriptions.Note.Deleted("OPS", "HQ"), got.single())
        assertTrue("list changed ${server.id}" in api.calls)
        assertTrue(kept.saved.last().isEmpty())
    }

    @Test fun `an invitation waits for an answer`() = runTest {
        api.missions["INV"] = TakMissionDetail(name = "INV", inviteOnly = true, defaultRole = subscriber)
        api.passwords["INV"] = "-" to "inv-token"
        val s = subs()
        s.notice(inviteNotice("INV", "inv-token", subscriber), server)
        s.notice(inviteNotice("INV2", "inv2-token", readOnly), server)
        advanceUntilIdle()
        val first = s.invitations.value.first()
        assertEquals("INV", first.missionName)
        assertEquals("inv-token", first.token)
        assertEquals("ANDROID-alpha", first.authorUid)
        assertEquals(2, s.invitations.value.size)

        // Accept: subscribed with the invitation's token.
        s.accept(first).getOrThrow()
        advanceUntilIdle()
        assertTrue(api.calls.any { it == "subscribe INV $self inv-token" })
        assertEquals("inv-token", s.find(server.id, "INV")!!.token)
        assertEquals(listOf("INV2"), s.invitations.value.map { it.missionName })

        // Decline: the server is told, and it leaves the list.
        s.decline(s.invitations.value.single())
        advanceUntilIdle()
        assertTrue(api.calls.any { it == "decline INV2 $self" })
        assertTrue(s.invitations.value.isEmpty())

        // An invitation to a mission this phone already follows isn't listed.
        s.notice(inviteNotice("INV", "inv-token", subscriber), server)
        advanceUntilIdle()
        assertTrue(s.invitations.value.isEmpty())
    }

    @Test fun `catching up after a reconnect applies what changed meanwhile`() = runTest {
        val s = subs()
        subscribed(s)
        nowMs += 60_000
        api.changes = listOf(
            MissionChange(MissionChange.REMOVE_CONTENT, "OPS", nowMs - 20_000, contentUid = "m1"),
            MissionChange(MissionChange.ADD_CONTENT, "OPS", nowMs - 30_000, contentUid = "m2", item = MissionItemInfo("m2", "a-h-G", "Hostile 2")),
        )
        api.roles["OPS"] = mutableListOf(MissionSubscriber(self, "omni", readOnly))
        s.catchUp(server.id)
        advanceUntilIdle()
        assertTrue("since its last catch-up, and a little before", "changes OPS 180" in api.calls)
        val sub = s.find(server.id, "OPS")!!
        assertEquals(setOf("s1", "m2"), sub.items.keys)
        assertNull(contacts.contacts.value["m1"])
        assertEquals(label(), contacts.contacts.value["m2"]?.source?.detail)
        assertEquals("the role read again", MissionRole.READ_ONLY, sub.role?.type)
        assertEquals(nowMs, sub.syncedAtMs)
    }

    @Test fun `taken out or deleted while away, catching up drops the mission`() = runTest {
        val s = subs()
        subscribed(s)
        api.roles["OPS"] = mutableListOf(MissionSubscriber("ANDROID-alpha", "alpha", subscriber))
        s.catchUp(server.id)
        advanceUntilIdle()
        assertNull(s.find(server.id, "OPS"))
        assertNull(contacts.contacts.value["m1"])

        subscribed(s)
        api.missions.remove("OPS")
        s.catchUp(server.id)
        advanceUntilIdle()
        assertNull(s.find(server.id, "OPS"))
    }

    @Test fun `a restart puts the missions back on the map`() = runTest {
        val first = subs()
        subscribed(first)
        first.saveNow()
        contacts.clear()
        drawings.remove("s1")

        val again = subs()
        again.restore()
        advanceUntilIdle()
        val sub = again.find(server.id, "OPS")!!
        assertEquals("tok-OPS", sub.token)
        assertEquals(label(), contacts.contacts.value["m1"]?.source?.detail)
        assertEquals(label(), drawings.drawings.value.single { it.id == "s1" }.receivedFrom)
        // Its stream copies are known as the mission's again.
        assertEquals(label(), again.item("m1", marker("m1", "Hostile 1"), server))
    }

    @Test fun `unsubscribing takes the mission's items off the map, not this phone's own`() = runTest {
        val s = subs()
        subscribed(s)
        contacts.ingest(CoTEvent(uid = "local-1", type = "a-u-G", lat = 1.0, lon = 2.0, source = CoTSource(CoTSource.Transport.LOCAL)))
        s.addItem(server.id, "OPS", "local-1", marker("local-1", "Mine"), MissionItemInfo("local-1"))
        s.unsubscribe(server.id, "OPS").getOrThrow()
        advanceUntilIdle()
        assertTrue(api.calls.any { it == "unsubscribe OPS $self tok-OPS" })
        assertNull(s.find(server.id, "OPS"))
        assertNull(contacts.contacts.value["m1"])
        assertTrue(drawings.drawings.value.none { it.id == "s1" })
        assertNotNull(contacts.contacts.value["local-1"])
    }

    @Test fun `a mission whose server can't be reached can still be left`() = runTest {
        val s = subs()
        subscribed(s)
        api.failUnsubscribe = true
        s.unsubscribe(server.id, "OPS").getOrThrow()
        advanceUntilIdle()
        assertNull(s.find(server.id, "OPS"))
        assertNull(contacts.contacts.value["m1"])
    }

    @Test fun `an item that didn't arrive is asked for again at the next catch-up`() = runTest {
        val s = subs()
        subscribed(s)
        nowMs += 60_000
        api.changes = listOf(
            MissionChange(MissionChange.ADD_CONTENT, "OPS", nowMs - 1_000, contentUid = "m2", item = MissionItemInfo("m2", "a-h-G", "Hostile 2")),
        )
        val m2 = api.latest.remove("m2")!!
        s.catchUp(server.id)
        advanceUntilIdle()
        assertNull(contacts.contacts.value["m2"])
        api.changes = emptyList()
        api.latest["m2"] = m2
        s.catchUp(server.id)
        advanceUntilIdle()
        assertEquals(label(), contacts.contacts.value["m2"]?.source?.detail)
    }

    @Test fun `what was on the map before subscribing stays after leaving`() = runTest {
        contacts.ingest(CoTEvent(uid = "m1", type = "a-h-G", lat = 1.0, lon = 2.0, source = CoTSource.takServer("HQ")))
        val s = subs()
        subscribed(s)
        s.unsubscribe(server.id, "OPS").getOrThrow()
        advanceUntilIdle()
        assertNotNull(contacts.contacts.value["m1"])
        assertTrue(drawings.drawings.value.none { it.id == "s1" })
    }

    @Test fun `this phone's own shape in a mission is back after a restart, unless it was deleted here`() = runTest {
        val first = subs()
        subscribed(first)
        drawings.add(soy.engindearing.omnitak.mobile.data.Drawing("mine", soy.engindearing.omnitak.mobile.data.DrawingKind.LINE, points = listOf(1.0 to 1.0, 2.0 to 2.0)))
        first.addItem(server.id, "OPS", "mine", shape("mine"), MissionItemInfo("mine"))
        advanceUntilIdle()
        first.saveNow()
        drawings.clear()
        val again = subs()
        again.restore()
        advanceUntilIdle()
        assertNull(drawings.drawings.value.single { it.id == "mine" }.receivedFrom)
        drawings.remove("mine")
        advanceUntilIdle()
        again.saveNow()
        val third = subs()
        third.restore()
        advanceUntilIdle()
        assertTrue(drawings.drawings.value.none { it.id == "mine" })
    }

    @Test fun `a mission's shape goes back to its server, and what was there first keeps its source`() = runTest {
        contacts.ingest(CoTEvent(uid = "m1", type = "a-h-G", lat = 1.0, lon = 2.0, source = CoTSource.takServer("HQ")))
        val s = subs()
        subscribed(s)
        assertEquals(server.id, drawings.drawings.value.single { it.id == "s1" }.serverId)
        assertEquals(CoTSource.takServer("HQ"), contacts.contacts.value["m1"]?.source)
        assertNull(s.item("m1", marker("m1", "Hostile 1"), server))
    }

    @Test fun `an item two missions hold stays on the map until neither does`() = runTest {
        api.missions["OPS2"] = api.missions["OPS"]!!.copy(name = "OPS2", files = emptyList())
        api.cots["OPS2"] = api.cots["OPS"]!!
        val s = subs()
        subscribed(s, "OPS")
        subscribed(s, "OPS2")
        // m1 is labelled as the mission that put it there last.
        assertEquals(label("OPS2"), contacts.contacts.value["m1"]?.source?.detail)
        s.notice(change("OPS2", "REMOVE_CONTENT", uid = "m1"), server)
        advanceUntilIdle()
        assertNotNull("OPS still holds it", contacts.contacts.value["m1"])
        s.notice(change("OPS", "REMOVE_CONTENT", uid = "m1"), server)
        advanceUntilIdle()
        assertNull(contacts.contacts.value["m1"])
    }

    @Test fun `adding a file uploads it with the mission's token`() = runTest {
        val s = subs()
        subscribed(s)
        assertEquals("abc", s.addFile(server.id, "OPS", byteArrayOf(1, 2, 3), "photo.jpg", "image/jpeg").getOrThrow())
        assertTrue(api.calls.any { it == "addFile OPS photo.jpg image/jpeg 3 by=$self token=tok-OPS" })
        assertTrue("not subscribed", s.addFile(server.id, "NOPE", byteArrayOf(1), "a", "b").isFailure)
    }

    // ------------------------------------------------------------------

    private inline fun <reified T : Throwable> expect(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (t is T) return
            fail("expected ${T::class.simpleName}, got ${t.javaClass.simpleName}: ${t.message}")
        }
        fail("expected ${T::class.simpleName}")
    }

    private fun marker(uid: String, callsign: String, lat: Double = 35.3) =
        """<event version="2.0" type="a-h-G" uid="$uid" time="2026-12-16T21:41:15.887Z" start="2026-12-16T21:41:15.887Z" stale="2027-12-16T21:41:15.887Z" how="h-g-i-g-o"><point lat="$lat" lon="-79.2" hae="0" ce="9999999" le="9999999"/><detail><contact callsign="$callsign"/></detail></event>"""

    private fun shape(uid: String) =
        """<event version="2.0" type="u-d-f" uid="$uid" time="2026-12-16T21:41:15.991Z" start="2026-12-16T21:41:15.991Z" stale="2027-12-16T21:41:15.991Z" how="h-g-i-g-o"><point lat="35.3" lon="-79.2" hae="0" ce="9999999" le="9999999"/><detail><link point="35.3,-79.2"/><link point="35.4,-79.2"/><link point="35.4,-79.3"/><link point="35.3,-79.2"/><strokeColor value="-1"/><strokeWeight value="3"/><contact callsign="Area 1"/></detail></event>"""

    private fun wrap(cotType: String, mission: String) =
        """<event version="2.0" type="$cotType" uid="notice-1" time="2026-12-16T21:41:16.000Z" start="2026-12-16T21:41:16.000Z" stale="2026-12-16T21:41:36.000Z" how="h-g-i-g-o"><detail>$mission</detail><point lat="0" lon="0" hae="0" ce="9.999999e+06" le="9.999999e+06"/></event>"""

    private fun notice(cotType: String, name: String, type: String) =
        wrap(cotType, """<mission name="$name" type="$type" authorUid="ANDROID-alpha" tool="public"/>""")

    private fun change(name: String, type: String, uid: String? = null, file: MissionFile? = null) = wrap(
        "t-x-m-c",
        """<mission name="$name" type="CHANGE" authorUid="ANDROID-alpha" tool="public"><MissionChanges><MissionChange>""" +
            (uid?.let { "<contentUid>$it</contentUid>" } ?: "") +
            """<creatorUid>ANDROID-alpha</creatorUid><isFederatedChange>false</isFederatedChange><missionName>$name</missionName>""" +
            """<timestamp>2026-12-16T21:41:16.000Z</timestamp><type>$type</type>""" +
            (uid?.let { """<details type="a-h-G" callsign="$it"><location lat="35.3" lon="-79.2"/></details>""" } ?: "") +
            (file?.let { "<contentResource><filename>${it.name}</filename><name>${it.name}</name><hash>${it.hash}</hash><size>${it.size}</size></contentResource>" } ?: "") +
            "</MissionChange></MissionChanges></mission>",
    )

    private fun roleXml(role: MissionRole?) = role?.let { r ->
        """<role type="${r.type}"><permissions>""" + r.permissions.joinToString("") { """<permission type="$it"/>""" } + "</permissions></role>"
    } ?: ""

    private fun roleNotice(name: String, role: MissionRole?) =
        wrap("t-x-m-r", """<mission type="INVITE" tool="public" name="$name">${roleXml(role)}</mission>""")

    private fun inviteNotice(name: String, token: String, role: MissionRole) = wrap(
        "t-x-m-i",
        """<mission name="$name" type="INVITE" authorUid="ANDROID-alpha" tool="public" token="$token">${roleXml(role)}</mission>""",
    )

    private class MemoryStorage : MissionSubscriptions.Storage {
        var items: List<MissionSubscriptions.Subscription> = emptyList()
        val saved = mutableListOf<List<MissionSubscriptions.Subscription>>()
        override fun load() = items
        override fun save(subscriptions: List<MissionSubscriptions.Subscription>) {
            items = subscriptions
            saved += subscriptions
        }
    }

    /** A TAK Server's mission API, as a patched GoATAK 0.24.0 answers it (refusals by HTTP status). */
    private class FakeApi : MissionApi {
        val missions = mutableMapOf<String, TakMissionDetail>()
        val cots = mutableMapOf<String, List<String>>()
        val latest = mutableMapOf<String, String>()
        val roles = mutableMapOf<String, MutableList<MissionSubscriber>>()
        /** name -> (password, token) for missions with a password or an invitation's token. */
        val passwords = mutableMapOf<String, Pair<String, String>>()
        var changes: List<MissionChange> = emptyList()
        var failUnsubscribe = false
        val calls = mutableListOf<String>()

        private fun known(name: String) = missions[name] ?: throw TakRestApiClient.ApiException("not found", httpCode = 404)
        private fun check(name: String, token: String?) {
            val pw = passwords[name] ?: return
            if (token != pw.second) throw TakRestApiClient.ApiException("refused", httpCode = 403)
        }

        override suspend fun mission(serverId: String, name: String, token: String?): TakMissionDetail {
            calls += "mission $name $token"
            return known(name).also { check(name, token) }
        }

        override suspend fun cot(serverId: String, name: String, token: String?): List<String> {
            calls += "cot $name"
            known(name)
            check(name, token)
            return cots[name].orEmpty()
        }

        override suspend fun item(serverId: String, uid: String): String? {
            calls += "item $uid"
            return latest[uid]
        }

        override suspend fun subscribers(serverId: String, name: String, token: String?): List<MissionSubscriber> {
            calls += "subscribers $name"
            known(name)
            check(name, token)
            return roles[name].orEmpty()
        }

        override suspend fun token(serverId: String, name: String, password: String): String {
            calls += "token $name"
            val pw = passwords[name] ?: throw TakRestApiClient.ApiException("no password", httpCode = 400)
            if (password != pw.first) throw TakRestApiClient.ApiException("Password did not match", httpCode = 403)
            return pw.second
        }

        override suspend fun subscribe(serverId: String, name: String, clientUid: String, token: String?): MissionSubscribed {
            calls += "subscribe $name $clientUid $token"
            val m = known(name)
            check(name, token)
            val list = roles.getOrPut(name) { mutableListOf() }
            list.removeAll { it.clientUid == clientUid }
            list += MissionSubscriber(clientUid, "omni", m.defaultRole)
            return MissionSubscribed(token = passwords[name]?.second ?: "tok-$name", role = m.defaultRole)
        }

        override suspend fun unsubscribe(serverId: String, name: String, clientUid: String, token: String?) {
            calls += "unsubscribe $name $clientUid $token"
            if (failUnsubscribe) throw java.io.IOException("unreachable")
            roles[name]?.removeAll { it.clientUid == clientUid }
        }

        override suspend fun changes(serverId: String, name: String, secondsAgo: Long, token: String?): List<MissionChange> {
            calls += "changes $name $secondsAgo"
            return changes
        }

        override suspend fun decline(serverId: String, name: String, clientUid: String) {
            calls += "decline $name $clientUid"
        }

        override suspend fun removeContent(serverId: String, name: String, uid: String?, hash: String?, creatorUid: String, token: String?) {
            calls += "remove $name uid=$uid hash=$hash by=$creatorUid token=$token"
        }

        override suspend fun addFile(
            serverId: String,
            name: String,
            bytes: ByteArray,
            filename: String,
            contentType: String,
            creatorUid: String,
            token: String?, restricted: Boolean,
        ): String {
            calls += "addFile $name $filename $contentType ${bytes.size} by=$creatorUid token=$token"
            return "abc"
        }
    }
}
