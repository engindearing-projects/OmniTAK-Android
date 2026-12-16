package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.TakRestApiClient

/** Who a package can be sent to, and the address the offer names. */
class PackageSendTest {

    private val hq = TAKServer(id = "hq", name = "HQ", host = "tak.example", port = 8089, useTLS = true)
    private val other = TAKServer(id = "o", name = "Other", host = "other.example", port = 8089, useTLS = true, secureApiPort = 9443)

    private fun person(uid: String, callsign: String?, source: CoTSource?, endpoint: Boolean = true) = CoTEvent(
        uid = uid,
        type = "a-f-G-U-C",
        lat = 0.0,
        lon = 0.0,
        callsign = callsign,
        source = source,
        rawXml = "<event uid=\"$uid\" type=\"a-f-G-U-C\"><point lat=\"0\" lon=\"0\"/><detail>" +
            (if (endpoint) "<contact callsign=\"$callsign\" endpoint=\"*:-1:stcp\"/>" else "<contact callsign=\"$callsign\"/>") +
            "</detail></event>",
    )

    @Test fun people_reachable_through_a_server_that_holds_packages() {
        val contacts = listOf(
            person("ANDROID-b", "BRAVO", CoTSource.takServer("HQ")),
            person("ANDROID-a", "alpha", CoTSource.takServer("Other")),
            person("ANDROID-self", "OMNI", CoTSource.takServer("HQ")),
            person("marker-1", "Hostile 1", CoTSource.takServer("HQ"), endpoint = false),
            person("mesh-1", "MESH", CoTSource.mesh("Meshtastic")),
            person("gone", "GONE", CoTSource.takServer("Disabled")),
            person("nameless", null, CoTSource.takServer("HQ")),
        )
        val r = PackageSend.recipients(contacts, listOf(hq, other), selfUid = "ANDROID-self")
        assertEquals(listOf("alpha" to "o", "BRAVO" to "hq"), r.map { it.callsign to it.serverId })
    }

    @Test fun the_offer_names_the_server_s_address_for_the_package() {
        val hash = "ab".repeat(32)
        assertEquals("https://tak.example:8443/Marti/sync/content?hash=x", PackageSend.packageUrl(hq, hash, "https://tak.example:8443/Marti/sync/content?hash=x"))
        assertEquals("https://tak.example:${TakRestApiClient.SECURE_API_PORT}/Marti/sync/content?hash=$hash", PackageSend.packageUrl(hq, hash, null))
        assertEquals("https://other.example:9443/Marti/sync/content?hash=$hash", PackageSend.packageUrl(other, hash, null))
    }

    @Test fun an_endpoint_is_read_from_the_contact_element() {
        assertTrue(PackageSend.hasEndpoint("<event><detail><contact callsign=\"A\" endpoint=\"10.0.0.2:4242:tcp\"/></detail></event>"))
        assertFalse(PackageSend.hasEndpoint("<event><detail><contact callsign=\"A\"/></detail></event>"))
        assertFalse(PackageSend.hasEndpoint(null))
        assertFalse(PackageSend.hasEndpoint("<event"))
    }
}
