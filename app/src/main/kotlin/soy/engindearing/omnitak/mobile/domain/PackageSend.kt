package soy.engindearing.omnitak.mobile.domain

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CoTSource
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.TakRestApiClient
import java.io.StringReader

/**
 * Sending a data package to people, as ATAK sends one through a TAK server: the package is
 * uploaded to the server, then each person is offered it (a `b-f-t-r` naming its address and
 * hash), addressed by callsign through the server they are reachable on.
 */
object PackageSend {

    /** Someone a package can be sent to: reachable through [serverId]. */
    data class Recipient(val uid: String, val callsign: String, val serverId: String)

    /**
     * The people among [contacts] a package can be sent to through one of [servers]: a contact
     * with a callsign whose last report came through that server, that reported an endpoint (ATAK
     * counts a contact only when it has one, so markers and shapes are left out), and isn't this
     * phone ([selfUid]).
     */
    fun recipients(contacts: Collection<CoTEvent>, servers: List<TAKServer>, selfUid: String?): List<Recipient> {
        val byName = servers.associateBy { it.name }
        return contacts.mapNotNull { c ->
            val source = c.source ?: return@mapNotNull null
            if (source.transport != CoTSource.Transport.TAK_SERVER) return@mapNotNull null
            val server = byName[source.detail] ?: return@mapNotNull null
            val callsign = c.callsign?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (c.uid == selfUid || !hasEndpoint(c.rawXml)) return@mapNotNull null
            Recipient(c.uid, callsign, server.id)
        }.sortedBy { it.callsign.lowercase() }
    }

    /**
     * The address offers name for a package the server holds: the one the server answered the
     * upload with, else its content address on the server's Marti API port.
     */
    fun packageUrl(server: TAKServer, hash: String, answered: String?): String =
        answered ?: "https://${server.host}:${server.secureApiPort ?: TakRestApiClient.SECURE_API_PORT}" +
            "/Marti/sync/content?hash=$hash"

    /** Whether a CoT event's `<contact>` names an endpoint, as a TAK client's own position report does. */
    internal fun hasEndpoint(rawXml: String?): Boolean = runCatching {
        rawXml ?: return false
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(rawXml))
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "contact") {
                if (!parser.getAttributeValue(null, "endpoint").isNullOrBlank()) return true
            }
            parser.next()
        }
        false
    }.getOrDefault(false)
}
