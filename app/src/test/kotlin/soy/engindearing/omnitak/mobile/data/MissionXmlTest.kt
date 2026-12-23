package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mission notices as a patched GoATAK 0.24.0 sent them on the CoT stream in TAK Server's form
 * (captured from the server during the end-to-end run), a mission's CoT as `/cot` answers it, and
 * an event addressed to a mission.
 */
class MissionXmlTest {

    private val point = """<point lat="0" lon="0" hae="0" ce="9.999999e+06" le="9.999999e+06"></point>"""

    private val addMarker = """<event version="2.0" type="t-x-m-c" uid="edb8970b-6d0d-402e-9c8d-332d3426ec18" time="2026-12-16T21:41:15.893Z" start="2026-12-16T21:41:15.893Z" stale="2026-12-16T21:41:35.893Z" how="h-g-i-g-o"><detail><mission name="CAP-082471" type="CHANGE" authorUid="ANDROID-cap-alpha" tool="public"><MissionChanges><MissionChange><contentUid>cap-marker-1</contentUid><creatorUid>ANDROID-cap-alpha</creatorUid><isFederatedChange>false</isFederatedChange><missionName>CAP-082471</missionName><timestamp>2026-12-16T21:41:15.891Z</timestamp><type>ADD_CONTENT</type><details type="a-h-G" callsign="Hostile 1"><location lat="35.3" lon="-79.2"></location></details></MissionChange></MissionChanges></mission></detail>$point</event>"""

    private val addFile = """<event version="2.0" type="t-x-m-c" uid="b57e937d-5aef-4829-b368-1cc2b431fea5" time="2026-12-16T21:41:16.109Z" start="2026-12-16T21:41:16.109Z" stale="2026-12-16T21:41:36.109Z" how="h-g-i-g-o"><detail><mission authorUid="ANDROID-cap-alpha" tool="public" name="CAP-082471" type="CHANGE"><MissionChanges><MissionChange><creatorUid>ANDROID-cap-alpha</creatorUid><isFederatedChange>false</isFederatedChange><missionName>CAP-082471</missionName><timestamp>2026-12-16T21:41:16.108Z</timestamp><type>ADD_CONTENT</type><contentResource><filename>notes.txt</filename><keywords>missionpackage</keywords><mimeType>text/plain</mimeType><name>notes.txt</name><submissionTime>2026-12-16T21:41:16.100Z</submissionTime><submitter>alpha</submitter><uid>dbe811fe-5f16-452b-92f7-3a85d0098c3d</uid><hash>bd0a29b20ad1e876d71da14527986d257c7e4700653acecaab49bad72f5d484a</hash><size>45</size><creatorUid>ANDROID-cap-alpha</creatorUid><tool>public</tool></contentResource></MissionChange></MissionChanges></mission></detail>$point</event>"""

    private val removeMarker = """<event version="2.0" type="t-x-m-c" uid="f369ffc3-3fa1-4c95-9f02-ae8a7c34f27e" time="2026-12-16T21:41:16.136Z" start="2026-12-16T21:41:16.136Z" stale="2026-12-16T21:41:36.136Z" how="h-g-i-g-o"><detail><mission authorUid="ANDROID-cap-alpha" tool="public" name="CAP-082471" type="CHANGE"><MissionChanges><MissionChange><contentUid>cap-marker-1</contentUid><creatorUid>ANDROID-cap-alpha</creatorUid><isFederatedChange>false</isFederatedChange><missionName>CAP-082471</missionName><timestamp>2026-12-16T21:41:16.136Z</timestamp><type>REMOVE_CONTENT</type><details type="a-h-G" callsign="Hostile 1"><location lat="35.3" lon="-79.2"></location></details></MissionChange></MissionChanges></mission></detail>$point</event>"""

    private val created = """<event version="2.0" type="t-x-m-n" uid="cca7ac6d-9c4b-4a31-aed1-379d5dfd4f24" time="2026-12-16T21:41:15.877Z" start="2026-12-16T21:41:15.877Z" stale="2026-12-16T21:41:35.877Z" how="h-g-i-g-o"><detail><mission authorUid="ANDROID-cap-alpha" tool="public" name="CAP-082471" type="CREATE"></mission></detail>$point</event>"""

    private val deleted = """<event version="2.0" type="t-x-m-d" uid="16d0eb17-1974-411a-b120-1573447f6beb" time="2026-12-16T21:41:16.466Z" start="2026-12-16T21:41:16.466Z" stale="2026-12-16T21:41:36.466Z" how="h-g-i-g-o"><detail><mission tool="public" name="CAP-082471" type="DELETE" authorUid="ANDROID-cap-alpha"></mission></detail>$point</event>"""

    private val invited = """<event version="2.0" type="t-x-m-i" uid="90715b20-8039-4941-93a8-9d8c9a972e09" time="2026-12-16T21:41:16.449Z" start="2026-12-16T21:41:16.449Z" stale="2026-12-16T21:41:36.449Z" how="h-g-i-g-o"><detail><mission name="INV-1b3ec7" type="INVITE" authorUid="ANDROID-cap-alpha" tool="public" token="2277aef6-ebab-4816-bdb8-2f7f03a45782"><role type="MISSION_SUBSCRIBER"><permissions><permission type="MISSION_WRITE"></permission><permission type="MISSION_READ"></permission></permissions></role></mission></detail>$point</event>"""

    private val readOnly = """<event version="2.0" type="t-x-m-r" uid="288b180e-171f-487c-9318-1183a35c9655" time="2026-12-16T21:41:16.311Z" start="2026-12-16T21:41:16.311Z" stale="2026-12-16T21:41:36.311Z" how="h-g-i-g-o"><detail><mission type="INVITE" tool="public" name="PW-f1fcf4"><role type="MISSION_READONLY_SUBSCRIBER"><permissions><permission type="MISSION_READ"></permission></permissions></role></mission></detail>$point</event>"""

    private val takenOut = """<event version="2.0" type="t-x-m-r" uid="bfacca37-334b-4f16-b675-62d6853b610d" time="2026-12-16T21:41:16.426Z" start="2026-12-16T21:41:16.426Z" stale="2026-12-16T21:41:36.426Z" how="h-g-i-g-o"><detail><mission type="INVITE" tool="public" name="PW-f1fcf4"></mission></detail>$point</event>"""

    @Test fun `a marker added`() {
        val n = MissionXml.parseNotice(addMarker) as MissionXml.Changed
        assertEquals("CAP-082471", n.missionName)
        assertEquals("ANDROID-cap-alpha", n.authorUid)
        assertEquals("public", n.tool)
        val c = n.changes.single()
        assertTrue(c.isAdd)
        assertEquals("cap-marker-1", c.contentUid)
        assertEquals("a-h-G", c.item?.type)
        assertEquals("Hostile 1", c.item?.callsign)
        assertEquals(35.3, c.item?.lat!!, 1e-9)
        assertEquals(1797457275891L, c.timestampMs)
        assertNull(c.file)
    }

    @Test fun `a file added, by its hash`() {
        val c = (MissionXml.parseNotice(addFile) as MissionXml.Changed).changes.single()
        assertTrue(c.isAdd)
        assertNull("a file isn't a map item", c.contentUid)
        val f = c.file!!
        assertEquals("bd0a29b20ad1e876d71da14527986d257c7e4700653acecaab49bad72f5d484a", f.hash)
        assertEquals("notes.txt", f.name)
        assertEquals(45L, f.size)
        assertEquals("alpha", f.submitter)
        assertEquals("text/plain", f.mimeType)
    }

    @Test fun `a marker taken out`() {
        val c = (MissionXml.parseNotice(removeMarker) as MissionXml.Changed).changes.single()
        assertTrue(c.isRemove)
        assertEquals("cap-marker-1", c.contentUid)
    }

    @Test fun `a mission made, and deleted`() {
        val n = MissionXml.parseNotice(created) as MissionXml.Created
        assertEquals("CAP-082471", n.missionName)
        assertEquals("ANDROID-cap-alpha", n.authorUid)
        val d = MissionXml.parseNotice(deleted) as MissionXml.Deleted
        assertEquals("CAP-082471", d.missionName)
    }

    @Test fun `an invitation carries its token and role`() {
        val n = MissionXml.parseNotice(invited) as MissionXml.Invited
        assertEquals("INV-1b3ec7", n.missionName)
        assertEquals("ANDROID-cap-alpha", n.authorUid)
        assertEquals("2277aef6-ebab-4816-bdb8-2f7f03a45782", n.token)
        assertEquals(MissionRole.SUBSCRIBER, n.role?.type)
        assertEquals(setOf(MissionRole.READ, MissionRole.WRITE), n.role?.permissions)
    }

    @Test fun `a role changed, and no role means taken out`() {
        val r = MissionXml.parseNotice(readOnly) as MissionXml.RoleChanged
        assertEquals("PW-f1fcf4", r.missionName)
        assertEquals(MissionRole.READ_ONLY, r.role?.type)
        assertFalse(r.role!!.canWrite)
        val out = MissionXml.parseNotice(takenOut) as MissionXml.RoleChanged
        assertNull(out.role)
    }

    @Test fun `notices are told apart from map items`() {
        listOf(addMarker, addFile, removeMarker, created, deleted, invited, readOnly, takenOut).forEach {
            assertTrue(MissionXml.isNotice(it))
        }
        val marker = """<event version="2.0" type="a-h-G" uid="m1" how="h-g-i-g-o"><detail><remarks>t-x-m-c</remarks></detail><point lat="1" lon="2"/></event>"""
        assertFalse("its type decides, not its text", MissionXml.isNotice(marker))
        assertNull(MissionXml.parseNotice(marker))
        assertFalse(MissionXml.isNotice("not xml at all t-x-m-c"))
        // A notice without a mission's name isn't one to act on.
        assertNull(MissionXml.parseNotice("""<event type="t-x-m-c" uid="x"><detail><mission type="CHANGE"/></detail></event>"""))
        // TAK Server's other change notices (a log entry, keywords) change nothing on the map.
        val log = MissionXml.parseNotice("""<event type="t-x-m-c-l" uid="x"><detail><mission name="M" type="CHANGE"/></detail></event>""")
        assertTrue(log is MissionXml.Other)
    }

    @Test fun `a mission's CoT, one event each`() {
        val cot = """<?xml version='1.0' encoding='UTF-8' standalone='yes'?>
<events>
<event version="2.0" type="a-h-G" uid="cap-marker-1" time="2026-12-16T21:41:15.887Z" start="2026-12-16T21:41:15.887Z" stale="2026-12-16T21:51:15.887Z" how="h-g-i-g-o"><detail><remarks>seen</remarks><marti><dest mission="CAP-082471"></dest></marti><contact callsign="Hostile 1"></contact></detail><point lat="35.3" lon="-79.2" hae="0" ce="9.999999e+06" le="9.999999e+06"></point></event><event version="2.0" type="u-d-f" uid="cap-shape-1" time="2026-12-16T21:41:15.991Z" start="2026-12-16T21:41:15.991Z" stale="2026-12-16T21:51:15.991Z" how="h-g-i-g-o"><detail><link point="35.3,-79.2"></link><link point="35.4,-79.2"></link><link point="35.4,-79.3"></link><link point="35.3,-79.2"></link><strokeColor value="-1"></strokeColor><strokeWeight value="3"></strokeWeight><marti><dest mission="CAP-082471"></dest></marti><contact callsign="Area 1"></contact></detail><point lat="35.3" lon="-79.2" hae="0" ce="9.999999e+06" le="9.999999e+06"></point></event>
</events>"""
        val events = MissionXml.splitEvents(cot)
        assertEquals(2, events.size)
        val marker = CoTParser.parse(events[0])!!
        assertEquals("cap-marker-1", marker.uid)
        assertEquals("Hostile 1", marker.callsign)
        val shape = ShapeXml.parse(events[1], receivedFrom = "Mission: CAP-082471")!!
        assertEquals("cap-shape-1", shape.id)
        assertEquals("a closed outline: its last point is its first", DrawingKind.POLYGON, shape.kind)
        assertEquals(3, shape.points.size)
        assertTrue(MissionXml.splitEvents("<events></events>").isEmpty())
        assertTrue("half an event is left out", MissionXml.splitEvents("<events><event uid=\"x\"><detail>").isEmpty())
    }

    @Test fun `an event addressed to a mission`() {
        val built = CotXml.buildEvent(
            uid = "m1", type = "a-f-G", how = "h-g-i-g-o", lat = 1.0, lon = 2.0,
            timeIso = "2026-12-16T21:41:15.000Z", staleIso = "2026-12-16T22:41:15.000Z",
            detailXml = "<detail><contact callsign=\"M1\"/></detail>",
        )
        val sent = MissionXml.withMissionDest(built, "Ops & Recon")!!
        assertTrue(sent.contains("<marti><dest mission=\"Ops &amp; Recon\"/></marti></detail>"))
        assertEquals("m1", CoTParser.parse(sent)?.uid)
        // An event already addressed to people keeps them, and gains the mission.
        val directed = built.replace("</detail>", "<marti><dest callsign=\"BRAVO\"/></marti></detail>")
        val both = MissionXml.withMissionDest(directed, "M")!!
        assertTrue(both.contains("<marti><dest mission=\"M\"/><dest callsign=\"BRAVO\"/></marti>"))
        // A shape the way ShapeXml writes it.
        val shape = ShapeXml.build(Drawing(id = "s1", kind = DrawingKind.POLYGON, points = listOf(1.0 to 2.0, 1.1 to 2.0, 1.1 to 2.1)))!!
        val shapeSent = MissionXml.withMissionDest(shape, "M")!!
        assertNotNull(ShapeXml.parse(shapeSent, receivedFrom = "x"))
        assertEquals(1, Regex("<dest mission=\"M\"/>").findAll(shapeSent).count())
        // No detail, an empty one, a self-closing marti.
        assertTrue(MissionXml.withMissionDest("<event uid=\"a\"><point lat=\"1\" lon=\"2\"/></event>", "M")!!
            .contains("<detail><marti><dest mission=\"M\"/></marti></detail></event>"))
        assertTrue(MissionXml.withMissionDest("<event uid=\"a\"><detail/></event>", "M")!!
            .contains("<detail><marti><dest mission=\"M\"/></marti></detail>"))
        assertTrue(MissionXml.withMissionDest("<event uid=\"a\"><detail><marti/></detail></event>", "M")!!
            .contains("<marti><dest mission=\"M\"/></marti>"))
        assertTrue(MissionXml.withMissionDest("<event uid=\"a\"><detail><marti x=\"1\" /></detail></event>", "M")!!
            .contains("<marti x=\"1\"><dest mission=\"M\"/></marti>"))
        assertNull(MissionXml.withMissionDest("<events></events>", "M"))
    }
}
