package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Data Sync's answers, as a patched GoATAK 0.24.0 sent them in its TAK Server form (captured from
 * the server during the end-to-end run; the mission's own ids shortened): one mission with a marker,
 * a shape and a file; its subscribers; a subscription; a password mission's token; its changes.
 */
class TakRestApiClientMissionTest {

    private val client = TakRestApiClient(TAKServer(name = "t", host = "h", port = 8089), certVault = null)

    private val owner = """{"type":"MISSION_OWNER","permissions":["MISSION_MANAGE_FEEDS","MISSION_SET_PASSWORD","MISSION_WRITE","MISSION_MANAGE_LAYERS","MISSION_UPDATE_GROUPS","MISSION_READ","MISSION_DELETE","MISSION_SET_ROLE"]}"""
    private val subscriber = """{"type":"MISSION_SUBSCRIBER","permissions":["MISSION_WRITE","MISSION_READ"]}"""

    private val mission = """
        {"data":[{"name":"CAP-082471","creatorUid":"ANDROID-cap-alpha","createTime":"2026-12-16T21:41:15.876Z",
        "lastEdited":"2026-12-16T21:41:16.108Z","baseLayer":"","bbox":"","chatRoom":"","classification":"",
        "defaultRole":$subscriber,"ownerRole":$owner,"description":"Capture mission","expiration":-1,"externalData":[],
        "feeds":[],"inviteOnly":false,"keywords":[],"mapLayers":[],"passwordProtected":false,"path":"","tool":"public",
        "uids":[{"creatorUid":"","timestamp":"2026-12-16T21:41:15.887Z","data":"cap-marker-1","details":{"type":"a-h-G",
        "callsign":"Hostile 1","iconsetPath":"","color":"","location":{"lat":35.3,"lon":-79.2}}},{"creatorUid":"",
        "timestamp":"2026-12-16T21:41:15.991Z","data":"cap-shape-1","details":{"type":"u-d-f","callsign":"Area 1",
        "iconsetPath":"","color":"","location":{"lat":35.3,"lon":-79.2}}}],"contents":[{"creatorUid":"ANDROID-cap-alpha",
        "timestamp":"2026-12-16T21:41:16.1Z","data":{"uid":"dbe811fe-5f16-452b-92f7-3a85d0098c3d","keywords":["missionpackage"],
        "mimeType":"text/plain","name":"notes.txt","submissionTime":"2026-12-16T21:41:16.1Z","submitter":"alpha",
        "creatorUid":"ANDROID-cap-alpha","hash":"BD0A29B20AD1E876D71DA14527986D257C7E4700653ACECAAB49BAD72F5D484A","size":45}}],
        "token":""}],"nodeId":"main","type":"Mission","version":"3"}
    """.trimIndent()

    @Test fun `a mission with its markers, shapes and files`() {
        val m = client.parseMissionDetail(mission)!!
        assertEquals("CAP-082471", m.name)
        assertEquals("Capture mission", m.description)
        assertEquals("ANDROID-cap-alpha", m.creatorUid)
        assertFalse(m.passwordProtected)
        assertFalse(m.inviteOnly)
        assertEquals(MissionRole.SUBSCRIBER, m.defaultRole?.type)
        assertEquals(listOf("cap-marker-1", "cap-shape-1"), m.items.map { it.uid })
        val marker = m.items[0]
        assertEquals("a-h-G", marker.type)
        assertEquals("Hostile 1", marker.label)
        assertEquals(35.3, marker.lat!!, 1e-9)
        assertEquals(-79.2, marker.lon!!, 1e-9)
        val file = m.files.single()
        assertEquals("a file's hash is kept in lower case", "bd0a29b20ad1e876d71da14527986d257c7e4700653acecaab49bad72f5d484a", file.hash)
        assertEquals("notes.txt", file.name)
        assertEquals("text/plain", file.mimeType)
        assertEquals(45L, file.size)
        assertEquals("alpha", file.submitter)
    }

    @Test fun `the mission list says which need a password, which are invite only, and the creation's token`() {
        val body = """
            {"data":[{"name":"PW-f1fcf4","creatorUid":"ANDROID-cap-alpha","passwordProtected":true,"inviteOnly":false,"uids":[],"contents":[],"token":""},
            {"name":"INV-1","passwordProtected":false,"inviteOnly":true,"token":"2277aef6-ebab-4816-bdb8-2f7f03a45782"}],
            "nodeId":"main","type":"Mission","version":"3"}
        """.trimIndent()
        val list = client.parseMissions(body)
        assertTrue(list[0].passwordProtected)
        assertFalse(list[0].inviteOnly)
        assertNull("an empty token is no token", list[0].token)
        assertTrue(list[1].inviteOnly)
        assertEquals("2277aef6-ebab-4816-bdb8-2f7f03a45782", list[1].token)
        // A mission's count is its files and its markers and shapes.
        assertEquals(3, client.parseMissions(mission).single().contentCount)
    }

    @Test fun `subscribers and their roles`() {
        val body = """
            {"data":[{"clientUid":"ANDROID-cap-alpha","username":"alpha","createTime":"2026-12-16T21:41:15.876Z","role":$owner},
            {"clientUid":"ANDROID-cap-bravo","username":"bravo","createTime":"2026-12-16T21:41:15.886Z","role":{"type":"MISSION_READONLY_SUBSCRIBER","permissions":["MISSION_READ"]}}],
            "nodeId":"main","type":"com.bbn.marti.sync.model.MissionSubscription","version":"3"}
        """.trimIndent()
        val subs = client.parseSubscribers(body)
        assertEquals(2, subs.size)
        val alpha = subs[0]
        assertEquals("ANDROID-cap-alpha", alpha.clientUid)
        assertEquals("alpha", alpha.username)
        assertTrue(alpha.role!!.canWrite)
        assertTrue(alpha.role!!.canDelete)
        val bravo = subs[1].role!!
        assertEquals(MissionRole.READ_ONLY, bravo.type)
        assertTrue(bravo.canRead)
        assertFalse("read-only may not write", bravo.canWrite)
    }

    @Test fun `a subscription answers its token and role`() {
        val body = """{"data":{"clientUid":"ANDROID-cap-bravo","username":"bravo","createTime":"2026-12-16T21:41:15.886Z","role":$subscriber,"token":"ec996193-9349-4fbf-b117-f7575c3721a6"},"nodeId":"main","type":"com.bbn.marti.sync.model.MissionSubscription","version":"3"}"""
        val s = client.parseSubscribed(body)
        assertEquals("ec996193-9349-4fbf-b117-f7575c3721a6", s.token)
        assertEquals(MissionRole.SUBSCRIBER, s.role?.type)
        assertTrue(s.role!!.canWrite)
        // TAK Server without the token in its answer, or nothing at all: no token, no role.
        assertNull(client.parseSubscribed("""{"data":{"clientUid":"x"}}""").token)
        assertNull(client.parseSubscribed("").role)
    }

    @Test fun `a password's token`() {
        assertEquals(
            "cd7b7f62-bdfc-4250-b261-8169d07df7da",
            client.parseToken("""{"data":"cd7b7f62-bdfc-4250-b261-8169d07df7da","nodeId":"main","type":"java.lang.String","version":"3"}"""),
        )
        assertEquals("plain-token", client.parseToken("plain-token\n"))
        assertNull(client.parseToken("""{"data":""}"""))
        assertNull(client.parseToken("Illegal attempt to access mission! Password did not match."))
    }

    @Test fun `changes come oldest first, markers and files apart`() {
        val body = """
            {"data":[{"type":"REMOVE_CONTENT","missionName":"CAP-082471","timestamp":"2026-12-16T21:41:16.148Z","creatorUid":"ANDROID-cap-alpha",
            "serverTime":"2026-12-16T21:41:16.148Z","contentUid":"cap-shape-1","details":{"type":"u-d-f","callsign":"Area 1","location":{"lat":35.3,"lon":-79.2}}},
            {"type":"REMOVE_CONTENT","missionName":"CAP-082471","timestamp":"2026-12-16T21:41:16.146Z","creatorUid":"ANDROID-cap-alpha",
            "serverTime":"2026-12-16T21:41:16.146Z","contentResource":{"filename":"notes.txt","keywords":["missionpackage"],"mimeType":"text/plain",
            "name":"notes.txt","submissionTime":"2026-12-16T21:41:16.100Z","submitter":"alpha","uid":"dbe811fe","hash":"bd0a29b2","size":45,
            "creatorUid":"ANDROID-cap-alpha","tool":"public","expiration":-1}},
            {"type":"ADD_CONTENT","missionName":"CAP-082471","timestamp":"2026-12-16T21:41:15.891Z","creatorUid":"ANDROID-cap-alpha",
            "serverTime":"2026-12-16T21:41:15.891Z","contentUid":"cap-marker-1","details":{"type":"a-h-G","callsign":"Hostile 1","location":{"lat":35.3,"lon":-79.2}}},
            {"type":"CREATE_MISSION","missionName":"CAP-082471","timestamp":"2026-12-16T21:41:15.876Z","creatorUid":"ANDROID-cap-alpha","serverTime":"2026-12-16T21:41:15.876Z"}],
            "nodeId":"main","type":"MissionChange","version":"3"}
        """.trimIndent()
        val changes = client.parseChanges(body)
        assertEquals(listOf("CREATE_MISSION", "ADD_CONTENT", "REMOVE_CONTENT", "REMOVE_CONTENT"), changes.map { it.type })
        val add = changes[1]
        assertTrue(add.isAdd)
        assertEquals("cap-marker-1", add.contentUid)
        assertEquals("Hostile 1", add.item?.callsign)
        assertEquals(1797457275891L, add.timestampMs)
        val fileGone = changes[2]
        assertTrue(fileGone.isRemove)
        assertNull(fileGone.contentUid)
        assertEquals("bd0a29b2", fileGone.file?.hash)
        assertEquals("notes.txt", fileGone.file?.name)
        assertEquals("cap-shape-1", changes[3].contentUid)
        assertNull(changes[0].item)
        assertNull(changes[0].file)
    }

    @Test fun `a role named without its permissions gets TAK Server's own`() {
        assertEquals(setOf(MissionRole.READ, MissionRole.WRITE), MissionRole.of("MISSION_SUBSCRIBER", null)?.permissions)
        assertEquals(setOf(MissionRole.READ), MissionRole.of("MISSION_READONLY_SUBSCRIBER", emptyList())?.permissions)
        assertEquals(8, MissionRole.of("MISSION_OWNER", null)?.permissions?.size)
        assertNull(MissionRole.of("  ", listOf("MISSION_READ")))
        // A role the server spells out keeps exactly what it says.
        assertEquals(setOf(MissionRole.READ), MissionRole.of("MISSION_SUBSCRIBER", listOf("MISSION_READ"))?.permissions)
    }

    @Test fun `times with any number of fraction digits`() {
        assertEquals(1797457276100L, MissionChange.parseTime("2026-12-16T21:41:16.1Z"))
        assertEquals(1797457276148L, MissionChange.parseTime("2026-12-16T21:41:16.148Z"))
        assertEquals(1797457276000L, MissionChange.parseTime("2026-12-16T21:41:16Z"))
        assertNull(MissionChange.parseTime("yesterday"))
        assertNull(MissionChange.parseTime(null))
    }

    @Test fun `a file's part names its own type, and a name can't break the form`() {
        val body = String(
            TakRestApiClient.buildMultipartPackage("b", "a\"b\r\nX-Evil: 1.png", byteArrayOf(1, 2), "image/png"),
            Charsets.ISO_8859_1,
        )
        assertTrue(body.contains("filename=\"abX-Evil: 1.png\""))
        assertTrue(body.contains("Content-Type: image/png\r\n"))
        assertFalse(body.contains("\r\nX-Evil"))
        // Packages keep the zip type.
        val pkg = String(TakRestApiClient.buildMultipartPackage("b", "p.zip", byteArrayOf(1)), Charsets.ISO_8859_1)
        assertTrue(pkg.contains("Content-Type: application/x-zip-compressed\r\n"))
    }

    @org.junit.Test fun an_unreadable_list_of_subscribers_is_an_error_not_an_empty_list() {
        for (body in listOf("<html>sign in</html>", "", """{"data":[{"unexpected":1}]}""")) {
            val read = runCatching { client.parseSubscribers(body) }
            org.junit.Assert.assertTrue(body, read.exceptionOrNull() is TakRestApiClient.ApiException)
        }
        org.junit.Assert.assertTrue(client.parseSubscribers("""{"data":[]}""").isEmpty())
    }
}
