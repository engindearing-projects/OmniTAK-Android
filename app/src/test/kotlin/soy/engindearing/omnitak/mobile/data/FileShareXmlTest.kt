package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

/**
 * The file share's two CoT forms against ATAK's own. The offer and the answer below are built
 * exactly as ATAK-CIV's commoncommo serializes them: libxml2's `xmlDocDumpFormatMemory` without
 * pretty printing, its trailing newline dropped (`CoTMessage::serialize`); the event's attributes,
 * point and detail children in the order `cotmessage.cpp` adds them (`createInit`, the
 * file transfer constructors, `setTAKServerRecipients`); times as `getTimeString` writes them
 * (`platform.cpp`: `%Y-%m-%dT%H:%M:%S.%03dZ`); points with 8 decimals, 9999999 for no value.
 */
class FileShareXmlTest {

    private val hash = "9f2b3c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5d6e7f809"

    private val atakOffer = "<?xml version=\"1.0\"?>\n" +
        "<event version=\"2.0\" uid=\"0f4cd2a2-4b3e-4b5c-9f5e-2f8a1c7d9e10\" type=\"b-f-t-r\" " +
        "time=\"2026-12-16T10:00:00.000Z\" start=\"2026-12-16T10:00:00.000Z\" " +
        "stale=\"2026-12-16T10:00:10.000Z\" how=\"h-e\">" +
        "<point lat=\"38.88950000\" lon=\"-77.03520000\" hae=\"9999999\" ce=\"9999999\" le=\"9999999\"/>" +
        "<detail>" +
        "<fileshare filename=\"Recon.zip\" senderUrl=\"https://tak.example:8443/Marti/sync/content?hash=$hash\" " +
        "sizeInBytes=\"48213\" sha256=\"$hash\" senderUid=\"ANDROID-5a1b2c3d4e5f6071\" " +
        "senderCallsign=\"ALPHA\" name=\"Recon\"/>" +
        "<ackrequest uid=\"6a8c0e2f-1d3b-4f5a-8c7e-9b0a1d2c3e4f\" ackrequested=\"true\" tag=\"Recon\"/>" +
        "<marti><dest callsign=\"OMNI\"/></marti>" +
        "</detail></event>"

    /** ATAK's answer: the event's uid is the answering device's own, `uid` the offer's ackrequest. */
    private val atakAck = "<?xml version=\"1.0\"?>\n" +
        "<event version=\"2.0\" uid=\"ANDROID-77aa88bb99cc00dd\" type=\"b-f-t-a\" " +
        "time=\"2026-12-16T10:00:04.250Z\" start=\"2026-12-16T10:00:04.250Z\" " +
        "stale=\"2026-12-16T10:00:14.250Z\" how=\"m-g\">" +
        "<point lat=\"38.88960000\" lon=\"-77.03500000\" hae=\"12.50000000\" ce=\"9999999\" le=\"9999999\"/>" +
        "<detail>" +
        "<ackresponse uid=\"6a8c0e2f-1d3b-4f5a-8c7e-9b0a1d2c3e4f\" senderUid=\"ANDROID-77aa88bb99cc00dd\" " +
        "success=\"true\" tag=\"Recon\" reason=\"File transferred successfully\" sha256=\"$hash\" " +
        "sizeInBytes=\"48213\"/>" +
        "<marti><dest callsign=\"ALPHA\"/></marti>" +
        "</detail></event>"

    private val fileshareAttributes =
        listOf("filename", "senderUrl", "sizeInBytes", "sha256", "senderUid", "senderCallsign", "name")

    @Test fun reads_atak_s_offer() {
        val r = FileShareXml.parseRequest(atakOffer)
        assertNotNull(r)
        r!!
        assertEquals("0f4cd2a2-4b3e-4b5c-9f5e-2f8a1c7d9e10", r.eventUid)
        assertEquals("Recon.zip", r.filename)
        assertEquals("Recon", r.name)
        assertEquals("https://tak.example:8443/Marti/sync/content?hash=$hash", r.senderUrl)
        assertEquals(48213L, r.sizeInBytes)
        assertEquals(hash, r.sha256)
        assertEquals("ANDROID-5a1b2c3d4e5f6071", r.senderUid)
        assertEquals("ALPHA", r.senderCallsign)
        assertEquals("6a8c0e2f-1d3b-4f5a-8c7e-9b0a1d2c3e4f", r.ackUid)
        assertFalse(r.peerHosted)
        assertTrue(FileShareXml.isFileShareEvent(atakOffer))
        assertNull("an offer is not an answer", FileShareXml.parseAck(atakOffer))
    }

    @Test fun reads_a_peer_hosted_offer() {
        val xml = atakOffer.replace("name=\"Recon\"/>", "name=\"Recon\" peerHosted=\"true\" httpsPort=\"8443\"/>")
        assertTrue(FileShareXml.parseRequest(xml)!!.peerHosted)
    }

    @Test fun an_offer_without_any_one_of_commoncommo_s_seven_attributes_is_not_read() {
        for (attribute in fileshareAttributes) {
            val xml = atakOffer.replace(Regex(" $attribute=\"[^\"]*\""), "")
            assertNull("without $attribute", FileShareXml.parseRequest(xml))
        }
    }

    @Test fun a_hash_or_size_that_can_t_be_downloaded_by_is_refused() {
        assertNull(FileShareXml.parseRequest(atakOffer.replace("sha256=\"$hash\"", "sha256=\"abc\"")))
        assertNull(FileShareXml.parseRequest(atakOffer.replace("sha256=\"$hash\"", "sha256=\"${hash.dropLast(1)}g\"")))
        assertNull(FileShareXml.parseRequest(atakOffer.replace("sizeInBytes=\"48213\"", "sizeInBytes=\"-1\"")))
        assertNull(FileShareXml.parseRequest(atakOffer.replace("sizeInBytes=\"48213\"", "sizeInBytes=\"4.5\"")))
        assertNull(FileShareXml.parseRequest(atakOffer.replace("senderUid=\"ANDROID-5a1b2c3d4e5f6071\"", "senderUid=\"\"")))
    }

    @Test fun a_hash_in_capitals_is_read_lower_case() {
        val r = FileShareXml.parseRequest(atakOffer.replace("sha256=\"$hash\"", "sha256=\"${hash.uppercase()}\""))
        assertEquals(hash, r!!.sha256)
    }

    @Test fun no_answer_is_asked_without_ackrequested_true() {
        assertNull(FileShareXml.parseRequest(atakOffer.replace("ackrequested=\"true\"", "ackrequested=\"false\""))!!.ackUid)
        assertNull(FileShareXml.parseRequest(atakOffer.replace(Regex("<ackrequest[^>]*/>"), ""))!!.ackUid)
    }

    @Test fun other_events_are_not_file_shares() {
        val pli = atakOffer.replace("type=\"b-f-t-r\"", "type=\"a-f-G-U-C\"")
        assertNull(FileShareXml.parseRequest(pli))
        assertFalse(FileShareXml.isFileShareEvent(pli))
        assertFalse(FileShareXml.isFileShareEvent("not xml"))
        assertNull(FileShareXml.parseRequest("<event"))
    }

    @Test fun reads_atak_s_answer() {
        val a = FileShareXml.parseAck(atakAck)
        assertNotNull(a)
        a!!
        assertEquals("6a8c0e2f-1d3b-4f5a-8c7e-9b0a1d2c3e4f", a.ackUid)
        assertEquals("ANDROID-77aa88bb99cc00dd", a.senderUid)
        assertTrue(a.success)
        assertEquals("Recon", a.tag)
        assertEquals("File transferred successfully", a.reason)
        assertEquals(hash, a.sha256)
        assertEquals(48213L, a.sizeInBytes)
        assertTrue(FileShareXml.isFileShareEvent(atakAck))
        assertNull("an answer is not an offer", FileShareXml.parseRequest(atakAck))

        val failed = FileShareXml.parseAck(atakAck.replace("success=\"true\"", "success=\"false\""))
        assertFalse(failed!!.success)
        assertNull(FileShareXml.parseAck(atakAck.replace(Regex("<ackresponse[^>]*/>"), "")))
    }

    @Test fun the_answer_is_atak_s() {
        val request = FileShareXml.parseRequest(atakOffer)!!
        val now = 1_797_415_204_250L // 2026-12-16T10:00:04.250Z
        val xml = FileShareXml.buildAck(
            request = request,
            selfUid = "ANDROID-77aa88bb99cc00dd",
            recipientCallsign = "ALPHA",
            success = true,
            reason = "File transferred successfully",
            lat = 38.8896,
            lon = -77.035,
            hae = 12.5,
            nowMs = now,
        )
        val event = element(xml, "event")
        assertEquals("ANDROID-77aa88bb99cc00dd", event["uid"])
        assertEquals("b-f-t-a", event["type"])
        assertEquals("m-g", event["how"])
        assertEquals("2026-12-16T10:00:04.250Z", event["time"])
        assertEquals("2026-12-16T10:00:14.250Z", event["stale"])
        val response = orderedAttributes(xml, "ackresponse")
        assertEquals(listOf("uid", "senderUid", "success", "tag", "reason", "sha256", "sizeInBytes"), response.map { it.first })
        // Every value as ATAK's own answer to the same offer has it.
        assertEquals(orderedAttributes(atakAck, "ackresponse"), response)
        assertEquals("ALPHA", element(xml, "dest")["callsign"])
        assertEquals(FileShareXml.parseAck(atakAck), FileShareXml.parseAck(xml))
    }

    @Test fun the_offer_is_atak_s() {
        val xml = FileShareXml.buildRequest(
            filename = "Recon.zip",
            name = "Recon",
            senderUrl = "https://tak.example:8443/Marti/sync/content?hash=$hash",
            sizeInBytes = 48213,
            sha256 = hash,
            selfUid = "ANDROID-5a1b2c3d4e5f6071",
            selfCallsign = "ALPHA",
            recipientCallsign = "OMNI",
            ackUid = "6a8c0e2f-1d3b-4f5a-8c7e-9b0a1d2c3e4f",
            lat = 38.8895,
            lon = -77.0352,
            eventUid = "0f4cd2a2-4b3e-4b5c-9f5e-2f8a1c7d9e10",
            nowMs = 1_797_415_200_000L, // 2026-12-16T10:00:00.000Z
        )
        val event = element(xml, "event")
        assertEquals("b-f-t-r", event["type"])
        assertEquals("h-e", event["how"])
        assertEquals("2026-12-16T10:00:00.000Z", event["time"])
        assertEquals("2026-12-16T10:00:10.000Z", event["stale"])
        assertEquals(orderedAttributes(atakOffer, "fileshare"), orderedAttributes(xml, "fileshare"))
        assertEquals(orderedAttributes(atakOffer, "ackrequest"), orderedAttributes(xml, "ackrequest"))
        assertEquals("OMNI", element(xml, "dest")["callsign"])
        assertEquals(FileShareXml.parseRequest(atakOffer), FileShareXml.parseRequest(xml))
    }

    @Test fun names_are_escaped() {
        val xml = FileShareXml.buildRequest(
            filename = "a&b <c>.zip",
            name = "\"Q\" & 'A'",
            senderUrl = "https://tak.example:8443/Marti/sync/content?hash=$hash",
            sizeInBytes = 1,
            sha256 = hash,
            selfUid = "ANDROID-x",
            selfCallsign = "A&B",
            recipientCallsign = "<OMNI>",
            lat = 0.0,
            lon = 0.0,
        )
        val r = FileShareXml.parseRequest(xml)!!
        assertEquals("a&b <c>.zip", r.filename)
        assertEquals("\"Q\" & 'A'", r.name)
        assertEquals("A&B", r.senderCallsign)
        assertEquals("<OMNI>", element(xml, "dest")["callsign"])
    }

    private fun element(xml: String, name: String): Map<String, String> = orderedAttributes(xml, name).toMap()

    private fun orderedAttributes(xml: String, name: String): List<Pair<String, String>> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == name) {
                return (0 until parser.attributeCount).map { parser.getAttributeName(it) to parser.getAttributeValue(it) }
            }
            parser.next()
        }
        error("no <$name> in $xml")
    }
}
