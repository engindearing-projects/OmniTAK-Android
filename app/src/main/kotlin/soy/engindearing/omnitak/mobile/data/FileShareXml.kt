package soy.engindearing.omnitak.mobile.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.UUID

/**
 * A file share: one TAK client telling another that a file (usually a data package) is waiting for
 * it, and the answer. The forms are ATAK's, as ATAK-CIV's commoncommo builds and reads them
 * (`commoncommo/core/impl/cotmessage.cpp`):
 *
 * - The offer, `b-f-t-r` (how `h-e`, stale 10 seconds), carries
 *   `<fileshare filename senderUrl sizeInBytes sha256 senderUid senderCallsign name/>`, plus
 *   `peerHosted="true"` and `httpsPort` when the sender serves the file itself, and
 *   `<ackrequest uid ackrequested="true" tag/>` when it wants an answer. commoncommo reads only
 *   offers that have all seven fileshare attributes, and an ackrequest only when `ackrequested`
 *   is "true".
 * - The answer, `b-f-t-a` (how `m-g`, stale 10 seconds), carries
 *   `<ackresponse uid senderUid success tag reason sha256 sizeInBytes/>`: `uid` is the offer's
 *   ackrequest uid, `senderUid` the uid of the one answering, `tag` the offer's name.
 *
 * Over a TAK server both are addressed the way commoncommo's ContactManager addresses anything to
 * a contact it reaches through a server: `<marti><dest callsign="…"/></marti>` with the contact's
 * callsign.
 */
object FileShareXml {

    const val TYPE_REQUEST = "b-f-t-r"
    const val TYPE_ACK = "b-f-t-a"
    private const val HOW_REQUEST = "h-e"
    private const val HOW_ACK = "m-g"
    private const val STALE_MS = 10_000L

    private val SHA256 = Regex("^[0-9a-fA-F]{64}$")

    /** A `b-f-t-r` offer, as read. [sha256] is lower case. */
    data class Request(
        val eventUid: String,
        val filename: String,
        val name: String,
        val senderUrl: String,
        val sizeInBytes: Long,
        val sha256: String,
        val senderUid: String,
        val senderCallsign: String,
        /** The ackrequest's uid when the sender asked for an answer, else null. */
        val ackUid: String?,
        val peerHosted: Boolean,
    )

    /** A `b-f-t-a` answer, as read. */
    data class Ack(
        val ackUid: String,
        val senderUid: String,
        val success: Boolean,
        val tag: String,
        val reason: String,
        val sha256: String,
        val sizeInBytes: Long?,
    )

    /**
     * The offer in [xml], or null when it isn't a `b-f-t-r` commoncommo would take: every one of
     * filename, senderUrl, sizeInBytes, sha256, senderUid, senderCallsign and name must be there.
     * A hash that isn't 64 hex digits or a size that isn't a whole number of bytes is refused too,
     * since both go into the download.
     */
    fun parseRequest(xml: String): Request? = runCatching {
        val parser = newParser(xml)
        var eventUid: String? = null
        var type: String? = null
        var share: Map<String, String>? = null
        var ack: Map<String, String>? = null
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "event" -> {
                        eventUid = parser.getAttributeValue(null, "uid")
                        type = parser.getAttributeValue(null, "type")
                        if (type != TYPE_REQUEST) return null
                    }
                    "fileshare" -> if (share == null) share = attributes(parser)
                    "ackrequest" -> if (ack == null) ack = attributes(parser)
                }
            }
            parser.next()
        }
        if (type != TYPE_REQUEST) return null
        val s = share ?: return null
        val sha = s["sha256"]?.trim()?.takeIf { SHA256.matches(it) } ?: return null
        val size = s["sizeInBytes"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
        Request(
            eventUid = eventUid ?: return null,
            filename = s["filename"] ?: return null,
            name = s["name"] ?: return null,
            senderUrl = s["senderUrl"] ?: return null,
            sizeInBytes = size,
            sha256 = sha.lowercase(),
            senderUid = s["senderUid"]?.takeIf { it.isNotBlank() } ?: return null,
            senderCallsign = s["senderCallsign"] ?: return null,
            ackUid = ack?.takeIf { it["ackrequested"] == "true" }?.get("uid")?.takeIf { it.isNotBlank() },
            peerHosted = s["peerHosted"] == "true",
        )
    }.getOrNull()

    /** The answer in [xml], or null when it isn't a `b-f-t-a` with an ackresponse naming its offer. */
    fun parseAck(xml: String): Ack? = runCatching {
        val parser = newParser(xml)
        var type: String? = null
        var response: Map<String, String>? = null
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "event" -> {
                        type = parser.getAttributeValue(null, "type")
                        if (type != TYPE_ACK) return null
                    }
                    "ackresponse" -> if (response == null) response = attributes(parser)
                }
            }
            parser.next()
        }
        if (type != TYPE_ACK) return null
        val r = response ?: return null
        Ack(
            ackUid = r["uid"]?.takeIf { it.isNotBlank() } ?: return null,
            senderUid = r["senderUid"].orEmpty(),
            success = r["success"] == "true",
            tag = r["tag"].orEmpty(),
            reason = r["reason"].orEmpty(),
            sha256 = r["sha256"].orEmpty().lowercase(),
            sizeInBytes = r["sizeInBytes"]?.toLongOrNull(),
        )
    }.getOrNull()

    /** Whether [xml] is a `b-f-t-r` or `b-f-t-a` event, whether or not it parses as one. */
    fun isFileShareEvent(xml: String): Boolean = runCatching {
        val parser = newParser(xml)
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "event") {
                val type = parser.getAttributeValue(null, "type")
                return type == TYPE_REQUEST || type == TYPE_ACK
            }
            parser.next()
        }
        false
    }.getOrDefault(false)

    /**
     * The answer to [request], as commoncommo's MissionPackageManager::receiveSendAck sends it: the
     * event's uid is the answering device's own uid ([selfUid]), its point is where this device
     * is, and it goes to the one who offered the file, by [recipientCallsign].
     */
    fun buildAck(
        request: Request,
        selfUid: String,
        recipientCallsign: String,
        success: Boolean,
        reason: String,
        lat: Double,
        lon: Double,
        hae: Double = CotXml.UNKNOWN_METERS,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val detail = buildString {
            append("<detail>")
            append("<ackresponse")
            attr("uid", request.ackUid.orEmpty())
            attr("senderUid", selfUid)
            attr("success", if (success) "true" else "false")
            attr("tag", request.name)
            attr("reason", reason)
            attr("sha256", request.sha256)
            attr("sizeInBytes", request.sizeInBytes.toString())
            append("/>")
            append(marti(recipientCallsign))
            append("</detail>")
        }
        return CotXml.buildEvent(
            uid = selfUid,
            type = TYPE_ACK,
            how = HOW_ACK,
            lat = lat,
            lon = lon,
            hae = hae,
            timeIso = CotXml.isoMillis(nowMs),
            staleIso = CotXml.isoMillis(nowMs + STALE_MS),
            detailXml = detail,
        )
    }

    /**
     * An offer of a file the server already holds, as commoncommo's
     * MissionPackageManager::sendCoTRequest sends it after an upload: a new uid for the event,
     * [senderUrl] the address the server answered the upload with, an ackrequest with [ackUid],
     * addressed to one contact by [recipientCallsign].
     */
    fun buildRequest(
        filename: String,
        name: String,
        senderUrl: String,
        sizeInBytes: Long,
        sha256: String,
        selfUid: String,
        selfCallsign: String,
        recipientCallsign: String,
        ackUid: String = UUID.randomUUID().toString(),
        lat: Double,
        lon: Double,
        hae: Double = CotXml.UNKNOWN_METERS,
        eventUid: String = UUID.randomUUID().toString(),
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val detail = buildString {
            append("<detail>")
            append("<fileshare")
            attr("filename", filename)
            attr("senderUrl", senderUrl)
            attr("sizeInBytes", sizeInBytes.toString())
            attr("sha256", sha256.lowercase())
            attr("senderUid", selfUid)
            attr("senderCallsign", selfCallsign)
            attr("name", name)
            append("/>")
            append("<ackrequest")
            attr("uid", ackUid)
            attr("ackrequested", "true")
            attr("tag", name)
            append("/>")
            append(marti(recipientCallsign))
            append("</detail>")
        }
        return CotXml.buildEvent(
            uid = eventUid,
            type = TYPE_REQUEST,
            how = HOW_REQUEST,
            lat = lat,
            lon = lon,
            hae = hae,
            timeIso = CotXml.isoMillis(nowMs),
            staleIso = CotXml.isoMillis(nowMs + STALE_MS),
            detailXml = detail,
        )
    }

    private fun marti(callsign: String) = "<marti><dest callsign=\"${CotXml.escape(callsign)}\"/></marti>"

    private fun StringBuilder.attr(name: String, value: String) {
        append(' ').append(name).append("=\"").append(CotXml.escape(value)).append('"')
    }

    private fun attributes(parser: XmlPullParser): Map<String, String> =
        (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }
}
