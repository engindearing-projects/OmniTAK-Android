package soy.engindearing.omnitak.mobile.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

/**
 * The CoT side of TAK Server missions (Data Sync):
 *
 * - the notices a server sends a mission's subscribers and its team, as TAK Server builds them
 *   (DistributedSubscriptionManager.createMissionMessage): `t-x-m-c` a change, `t-x-m-n` a new
 *   mission, `t-x-m-d` a deleted one, `t-x-m-i` an invitation, `t-x-m-r` a role changed. Each
 *   carries `<mission name type authorUid tool>`; a change holds
 *   `<MissionChanges><MissionChange>` as JAXB writes TAK Server's MissionChange, an invitation the
 *   mission's `token`, and an invitation or a role change `<role type><permissions>…`. A role
 *   change with no role means the person was taken out of the mission;
 * - the events `GET /Marti/api/missions/{name}/cot` answers, one `<events>` document;
 * - an event sent to a mission: `<marti><dest mission="NAME"/></marti>` in its detail, which TAK
 *   Server keeps in the mission and sends to its subscribers (SubmissionService's mission
 *   destinations; ATAK's CoTMessage::setTAKServerMissionRecipient).
 */
object MissionXml {

    /** The CoT types of mission notices start with this. */
    const val NOTICE_PREFIX = "t-x-m-"
    const val TYPE_CHANGE = "t-x-m-c"
    const val TYPE_CREATED = "t-x-m-n"
    const val TYPE_DELETED = "t-x-m-d"
    const val TYPE_INVITED = "t-x-m-i"
    const val TYPE_ROLE = "t-x-m-r"

    /** The most of a notice that is read. TAK Server's are a few kilobytes. */
    private const val MAX_NOTICE_CHARS = 256 * 1024

    sealed interface Notice {
        val missionName: String
        val authorUid: String?
    }

    /** Markers, shapes or files added to the mission or taken out of it (`t-x-m-c`). */
    data class Changed(
        override val missionName: String,
        override val authorUid: String?,
        val tool: String?,
        val changes: List<MissionChange>,
    ) : Notice

    /** A mission was made (`t-x-m-n`). */
    data class Created(override val missionName: String, override val authorUid: String?, val tool: String?) : Notice

    /** A mission was deleted (`t-x-m-d`). */
    data class Deleted(override val missionName: String, override val authorUid: String?) : Notice

    /** This phone is invited to a mission (`t-x-m-i`), with the token that lets it subscribe and the role it would have. */
    data class Invited(
        override val missionName: String,
        override val authorUid: String?,
        val tool: String?,
        val token: String?,
        val role: MissionRole?,
    ) : Notice

    /** This phone's role in a mission changed (`t-x-m-r`); [role] null means it was taken out of the mission. */
    data class RoleChanged(override val missionName: String, override val authorUid: String?, val role: MissionRole?) : Notice

    /** Another mission notice: a log entry, keywords, layers (`t-x-m-c-l`, `t-x-m-c-k`, …). Nothing on the map changes. */
    data class Other(val cotType: String, override val missionName: String, override val authorUid: String?) : Notice

    /** Whether [xml] is a mission notice: its event's type starts `t-x-m-`. */
    fun isNotice(xml: String): Boolean {
        if (!xml.contains(NOTICE_PREFIX)) return false
        return eventType(xml)?.startsWith(NOTICE_PREFIX) == true
    }

    /** The notice in [xml], or null when it isn't a mission notice naming a mission. */
    fun parseNotice(xml: String): Notice? {
        if (xml.length > MAX_NOTICE_CHARS) return null
        val root = runCatching { tree(xml) }.getOrNull() ?: return null
        if (root.name != "event") return null
        val type = root.attrs["type"]?.trim() ?: return null
        if (!type.startsWith(NOTICE_PREFIX)) return null
        val mission = root.child("detail")?.child("mission") ?: return null
        val name = mission.attrs["name"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val author = mission.attrs["authorUid"]?.trim()?.takeIf { it.isNotEmpty() }
        val tool = mission.attrs["tool"]?.trim()?.takeIf { it.isNotEmpty() }
        return when (type) {
            TYPE_CHANGE -> Changed(
                missionName = name,
                authorUid = author,
                tool = tool,
                changes = mission.children("MissionChanges").flatMap { it.children("MissionChange") }
                    .mapNotNull { change(it, name) },
            )
            TYPE_CREATED -> Created(name, author, tool)
            TYPE_DELETED -> Deleted(name, author)
            TYPE_INVITED -> Invited(name, author, tool, mission.attrs["token"]?.trim()?.takeIf { it.isNotEmpty() }, role(mission))
            TYPE_ROLE -> RoleChanged(name, author, role(mission))
            else -> Other(type, name, author)
        }
    }

    /**
     * The events of a `GET /Marti/api/missions/{name}/cot` answer, each as its own document, in
     * the order given. Anything that isn't a whole `<event>…</event>` is left out.
     */
    fun splitEvents(xml: String): List<String> {
        val out = mutableListOf<String>()
        var from = 0
        while (true) {
            val start = eventStart(xml, from) ?: break
            val end = xml.indexOf(EVENT_CLOSE, start)
            if (end < 0) break
            out += xml.substring(start, end + EVENT_CLOSE.length)
            from = end + EVENT_CLOSE.length
        }
        return out
    }

    /**
     * [xml] addressed to the mission [missionName] as well: `<dest mission="…"/>` in its
     * `<marti>`, which is added to the detail when there is none. Null when [xml] isn't an event.
     */
    fun withMissionDest(xml: String, missionName: String): String? {
        if (eventStart(xml, 0) == null || !xml.contains(EVENT_CLOSE)) return null
        val dest = "<dest mission=\"${CotXml.escape(missionName)}\"/>"
        Regex("<marti(\\s[^>]*?)?\\s*/>").find(xml)?.let { m ->
            return xml.replaceRange(m.range, "<marti${m.groupValues[1]}>$dest</marti>")
        }
        Regex("<marti(\\s[^>]*)?>").find(xml)?.let { m ->
            return xml.substring(0, m.range.last + 1) + dest + xml.substring(m.range.last + 1)
        }
        val marti = "<marti>$dest</marti>"
        xml.lastIndexOf("</detail>").takeIf { it >= 0 }?.let { i ->
            return xml.substring(0, i) + marti + xml.substring(i)
        }
        Regex("<detail\\s*/>").find(xml)?.let { m ->
            return xml.replaceRange(m.range, "<detail>$marti</detail>")
        }
        val close = xml.lastIndexOf(EVENT_CLOSE)
        return xml.substring(0, close) + "<detail>$marti</detail>" + xml.substring(close)
    }

    // ------------------------------------------------------------------

    private const val EVENT_CLOSE = "</event>"

    /** Where the next `<event` element starts at or after [from] (not `<events>`), or null. */
    private fun eventStart(xml: String, from: Int): Int? {
        var i = from
        while (true) {
            val at = xml.indexOf("<event", i)
            if (at < 0) return null
            val next = xml.getOrNull(at + "<event".length)
            if (next == null || next == '>' || next.isWhitespace()) return at
            i = at + 1
        }
    }

    private fun change(node: Node, missionName: String): MissionChange? {
        val type = node.text("type") ?: return null
        val details = node.child("details")
        val location = details?.child("location")
        val uid = node.text("contentUid")
        val item = if (uid != null) MissionItemInfo(
            uid = uid,
            type = details?.attrs?.get("type")?.takeIf { it.isNotBlank() },
            callsign = details?.attrs?.get("callsign")?.takeIf { it.isNotBlank() },
            title = details?.attrs?.get("title")?.takeIf { it.isNotBlank() },
            lat = location?.attrs?.get("lat")?.toDoubleOrNull(),
            lon = location?.attrs?.get("lon")?.toDoubleOrNull(),
            creatorUid = node.text("creatorUid"),
        ) else null
        val resource = node.child("contentResource")
        val file = resource?.let { r ->
            val hash = r.text("hash") ?: return@let null
            MissionFile(
                hash = hash.lowercase(),
                name = r.text("name") ?: r.text("filename") ?: hash,
                mimeType = r.text("mimeType"),
                size = r.text("size")?.toLongOrNull(),
                submitter = r.text("submitter"),
                creatorUid = r.text("creatorUid"),
                uid = r.text("uid"),
            )
        }
        return MissionChange(
            type = type,
            missionName = node.text("missionName") ?: missionName,
            timestampMs = MissionChange.parseTime(node.text("timestamp")),
            creatorUid = node.text("creatorUid"),
            contentUid = uid,
            item = item,
            file = file,
        )
    }

    private fun role(mission: Node): MissionRole? {
        val role = mission.child("role") ?: return null
        val permissions = role.children("permissions").flatMap { it.children("permission") }
            .mapNotNull { it.attrs["type"] }
        return MissionRole.of(role.attrs["type"], permissions)
    }

    private fun eventType(xml: String): String? = runCatching {
        val parser = newParser(xml)
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                return if (parser.name == "event") parser.getAttributeValue(null, "type") else null
            }
            parser.next()
        }
        null
    }.getOrNull()

    /** A small element tree: enough of a notice to read it, nothing more. */
    private class Node(val name: String, val attrs: Map<String, String>) {
        val children = mutableListOf<Node>()
        val text = StringBuilder()

        fun child(name: String): Node? = children.firstOrNull { it.name == name }
        fun children(name: String): List<Node> = children.filter { it.name == name }
        fun text(name: String): String? = child(name)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun tree(xml: String): Node? {
        val parser = newParser(xml)
        val stack = ArrayDeque<Node>()
        var root: Node? = null
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (stack.size >= MAX_DEPTH) return null
                    val node = Node(
                        parser.name,
                        (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) },
                    )
                    if (stack.isEmpty()) {
                        if (root != null) return root
                        root = node
                    } else {
                        stack.last().children += node
                    }
                    stack.addLast(node)
                }
                XmlPullParser.TEXT -> stack.lastOrNull()?.text?.append(parser.text)
                XmlPullParser.END_TAG -> stack.removeLastOrNull()
            }
            parser.next()
        }
        return root
    }

    private const val MAX_DEPTH = 16

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }
}
