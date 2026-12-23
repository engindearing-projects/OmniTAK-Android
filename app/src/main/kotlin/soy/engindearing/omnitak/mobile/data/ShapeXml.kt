package soy.engindearing.omnitak.mobile.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shapes on the wire: the CoT events ATAK and WebTAK draw as shapes, read into a [Drawing] and written
 * out of one in ATAK's own form, so a shape drawn on any of them shows on the others.
 *
 *  - `u-d-f`, a line or a polygon: one `<link point="lat,lon[,hae]"/>` per vertex; a closed one (a polygon)
 *    repeats its first point at the end (ATAK `EditablePolyline.toCot`, and the test it reads one back with).
 *  - `u-d-r`, a rectangle: its four corners as `<link point>`, not repeated.
 *  - `u-d-c-c`, a circle round the event's point: `<shape><ellipse major="r" minor="r" angle="360"/>` with a
 *    `<link type="b-x-KmlStyle">` holding a KML `<Style>` (line and fill colours as `AARRGGBB` hex, line width).
 *    One `<ellipse>` per ring; the radius is the smallest, as ATAK reads it.
 *  - `u-d-c-e`, an ellipse round the event's point: `major` and `minor` are its whole axes, the major axis on
 *    the bearing `angle`. Drawn here as its outline.
 *  - `b-m-r`, a route: its points as `<link point>`. Drawn here as a line.
 *
 * Colours and width ride in `<strokeColor value>`, `<fillColor value>` (ARGB as a signed decimal int) and
 * `<strokeWeight value>`, which ATAK writes on every shape and which win over the KML style when both are
 * there; the name in `<contact callsign>`, and whether it's written on the map in `<labels_on value>`.
 * WebTAK writes the same, with its circle's style link typed `b-xKmlStyle`: the style is read whatever the
 * link's type.
 *
 * Built on [XmlPullParserFactory] like [CoTParser], so the JVM tests run this same path.
 */
object ShapeXml {

    const val TYPE_POLYLINE = "u-d-f"
    const val TYPE_RECTANGLE = "u-d-r"
    const val TYPE_CIRCLE = "u-d-c-c"
    const val TYPE_ELLIPSE = "u-d-c-e"
    const val TYPE_ROUTE = "b-m-r"

    /** A shape goes stale a day after it's sent, as ATAK stamps its own (`EditablePolyline.toCot`). */
    const val STALE_SECONDS = 86_400L

    /** ATAK's colour for a shape that names none (-1, white); its circle's default line width, 4. */
    private const val DEFAULT_STROKE = -1
    private const val DEFAULT_WIDTH = 4f

    /** How many points stand for an ellipse's outline. */
    private const val ELLIPSE_POINTS = 64

    private const val EARTH_RADIUS_M = 6_371_008.8

    private val SHAPE_TYPES = setOf(TYPE_POLYLINE, TYPE_RECTANGLE, TYPE_CIRCLE, TYPE_ELLIPSE, TYPE_ROUTE)

    /**
     * Shapes OmniTAK draws only as an outline: an edit here would send them back as something else (an
     * ellipse as a polygon, a route without its waypoints), so they are shown as they came and never sent.
     */
    private val OUTLINE_ONLY = setOf(TYPE_ELLIPSE, TYPE_ROUTE)

    /** Whether a CoT [type] is a shape this object reads. */
    fun isShape(type: String?): Boolean = type in SHAPE_TYPES

    /** The CoT type [drawing] travels as. */
    fun typeOf(drawing: Drawing): String = drawing.cotType ?: when (drawing.kind) {
        DrawingKind.LINE, DrawingKind.POLYGON -> TYPE_POLYLINE
        DrawingKind.CIRCLE -> TYPE_CIRCLE
    }

    /** Whether [drawing] can be edited here and sent: not an ellipse or a route, which are drawn as outlines. */
    fun canSend(drawing: Drawing): Boolean = typeOf(drawing) !in OUTLINE_ONLY

    /**
     * The shape in a CoT event, or null when [xml] isn't one of the shapes above or can't be drawn (too few
     * points, no centre or radius). [receivedFrom] names the server it came through ([Drawing.receivedFrom]).
     * Never throws: a bad event is null.
     */
    fun parse(xml: String, receivedFrom: String): Drawing? = runCatching { read(xml, receivedFrom) }.getOrNull()

    private class Ellipse(val major: Double, val minor: Double, val angle: Double)

    private fun read(xml: String, receivedFrom: String): Drawing? {
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(xml))

        var uid: String? = null
        var type: String? = null
        var lat: Double? = null
        var lon: Double? = null
        val points = ArrayList<Pair<Double, Double>>()
        val ellipses = ArrayList<Ellipse>()
        var callsign: String? = null
        var labelsOn = false
        var strokeColor: Int? = null
        var strokeWeight: Float? = null
        var fillColor: Int? = null
        var styleLine: Int? = null
        var styleWidth: Float? = null
        var stylePoly: Int? = null
        var routeColor: Int? = null
        var routeStroke: Float? = null
        // The elements open round the parser, innermost last: a KML <color> means a line or a fill colour by
        // the style it is in, and only the event's own <point> is its point.
        val open = ArrayList<String>()

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val name = parser.name
                val parent = open.lastOrNull()
                var readText = false
                when (name) {
                    "event" -> {
                        uid = parser.getAttributeValue(null, "uid")
                        type = parser.getAttributeValue(null, "type")
                        if (!isShape(type)) return null
                    }
                    "point" -> if (parent == "event") {
                        lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                    }
                    "link" -> parser.getAttributeValue(null, "point")?.let { vertex(it) }?.let(points::add)
                    "contact" -> callsign = parser.getAttributeValue(null, "callsign") ?: callsign
                    // ATAK: a <labels_on> with no value counts as on (LabelDetailHandler).
                    "labels_on" -> labelsOn = parser.getAttributeValue(null, "value")?.trim()?.equals("true", ignoreCase = true) ?: true
                    "strokeColor" -> strokeColor = decimalArgb(parser.getAttributeValue(null, "value")) ?: strokeColor
                    "strokeWeight" -> strokeWeight = parser.getAttributeValue(null, "value")?.trim()?.toFloatOrNull() ?: strokeWeight
                    "fillColor" -> fillColor = decimalArgb(parser.getAttributeValue(null, "value")) ?: fillColor
                    "ellipse" -> {
                        val major = parser.getAttributeValue(null, "major")?.toDoubleOrNull()
                        val minor = parser.getAttributeValue(null, "minor")?.toDoubleOrNull()
                        val angle = parser.getAttributeValue(null, "angle")?.toDoubleOrNull() ?: 0.0
                        // A NaN or infinite bearing would make every point of the outline NaN, which the
                        // map refuses with a crash.
                        if (major != null && minor != null && major > 0 && minor > 0 && major.isFinite() &&
                            minor.isFinite() && angle.isFinite()
                        ) {
                            ellipses.add(Ellipse(major, minor, angle))
                        }
                    }
                    // A route's own colour and width (ATAK's <link_attr>), for one without <strokeColor>.
                    "link_attr" -> {
                        routeColor = decimalArgb(parser.getAttributeValue(null, "color")) ?: routeColor
                        routeStroke = parser.getAttributeValue(null, "stroke")?.trim()?.toFloatOrNull() ?: routeStroke
                    }
                    "color" -> when (parent) {
                        "LineStyle" -> { styleLine = hexArgb(parser.nextText()) ?: styleLine; readText = true }
                        "PolyStyle" -> { stylePoly = hexArgb(parser.nextText()) ?: stylePoly; readText = true }
                    }
                    "width" -> if (parent == "LineStyle") {
                        styleWidth = parser.nextText()?.trim()?.toFloatOrNull() ?: styleWidth
                        readText = true
                    }
                }
                // nextText() has already read up to this element's end tag.
                if (!readText) open.add(name)
            } else if (ev == XmlPullParser.END_TAG) {
                if (open.isNotEmpty()) open.removeAt(open.size - 1)
            }
            ev = parser.next()
        }

        val id = uid?.takeIf { it.isNotBlank() } ?: return null
        val shapeType = type ?: return null
        val stroke = strokeColor ?: styleLine ?: routeColor ?: DEFAULT_STROKE
        val fill = fillColor ?: stylePoly
        val drawing = Drawing(
            id = id,
            kind = DrawingKind.LINE,
            name = callsign.orEmpty(),
            points = emptyList(),
            colorHex = hexOf(stroke),
            widthPx = (strokeWeight ?: styleWidth ?: routeStroke)?.takeIf { it.isFinite() && it > 0f } ?: DEFAULT_WIDTH,
            // No fill colour: an outline only, as ATAK draws a shape it isn't told to fill.
            fillAlpha = fill?.let { ((it ushr 24) and 0xFF) / 255f } ?: 0f,
            receivedFrom = receivedFrom,
            labelsOn = labelsOn,
        )
        val centre = if (lat != null && lon != null && valid(lat, lon)) lat to lon else null
        val shape = when (shapeType) {
            TYPE_POLYLINE -> when {
                points.size < 2 -> null
                // Closed: the first point again at the end, as ATAK writes a polygon (and as it reads one).
                points.size >= 4 && points.first() == points.last() ->
                    drawing.copy(kind = DrawingKind.POLYGON, points = points.dropLast(1))
                else -> drawing.copy(kind = DrawingKind.LINE, points = points)
            }
            TYPE_RECTANGLE -> {
                val corners = if (points.size > 1 && points.first() == points.last()) points.dropLast(1) else points
                if (corners.size < 3) null
                else drawing.copy(kind = DrawingKind.POLYGON, points = corners, cotType = TYPE_RECTANGLE)
            }
            TYPE_CIRCLE -> {
                val c = centre ?: return null
                // A ring that isn't round is an ellipse, as ATAK takes it.
                val odd = ellipses.firstOrNull { it.major != it.minor }
                if (odd != null) {
                    drawing.copy(kind = DrawingKind.POLYGON, points = ellipseOutline(c, odd), cotType = TYPE_ELLIPSE)
                } else {
                    val radius = ellipses.minOfOrNull { it.minor } ?: return null
                    drawing.copy(kind = DrawingKind.CIRCLE, points = listOf(c, destination(c, 0.0, radius)))
                }
            }
            TYPE_ELLIPSE -> {
                val c = centre ?: return null
                val e = ellipses.firstOrNull() ?: return null
                drawing.copy(kind = DrawingKind.POLYGON, points = ellipseOutline(c, e), cotType = TYPE_ELLIPSE)
            }
            TYPE_ROUTE ->
                if (points.size < 2) null
                else drawing.copy(kind = DrawingKind.LINE, points = points, cotType = TYPE_ROUTE)
            else -> null
        } ?: return null
        // Whatever was worked out above, only real places reach the map.
        if (!shape.points.all { valid(it.first, it.second) }) return null
        return shape.copy(sourceXml = xml)
    }

    /** What [build] writes itself, or must not pass on, of a received shape's `<detail>`. */
    private val REWRITTEN = setOf(
        "shape", "strokeColor", "strokeWeight", "fillColor", "contact", "labels_on", "archive",
        "marti", "_flow-tags_", "__forcedelete",
    )

    /** What a received shape said that a [Drawing] has no field for, to be sent back with an edit. */
    private class Kept(
        val detail: String,
        val vertices: Map<String, String>,
        val point: Map<String, String>,
    )

    private fun kept(xml: String): Kept {
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(xml))
        val detail = StringBuilder()
        val vertices = HashMap<String, String>()
        var point = emptyMap<String, String>()
        val open = ArrayList<String>()
        // How deep the parser was when it entered the element being copied; -1 when not copying.
        var copyingAt = -1
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    val attrs = (0 until parser.attributeCount)
                        .associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }
                    if (name == "point" && open.lastOrNull() == "event") point = attrs
                    if (copyingAt < 0 && open.lastOrNull() == "detail" && name !in REWRITTEN) {
                        // A link with a point is a vertex, rewritten from the drawing; other links are kept.
                        val at = attrs["point"]
                        if (name == "link" && at != null) {
                            vertex(at)?.let { vertices[pointText(it)] = at }
                        } else {
                            copyingAt = open.size
                        }
                    }
                    if (copyingAt >= 0) {
                        detail.append('<').append(name)
                        attrs.forEach { (k, v) -> detail.append(' ').append(k).append("=\"").append(CotXml.escape(v)).append('"') }
                        detail.append('>')
                    }
                    open.add(name)
                }
                XmlPullParser.TEXT -> if (copyingAt >= 0) detail.append(CotXml.escape(parser.text))
                XmlPullParser.END_TAG -> {
                    if (open.isNotEmpty()) open.removeAt(open.size - 1)
                    if (copyingAt >= 0) {
                        detail.append("</").append(parser.name).append('>')
                        if (open.size == copyingAt) copyingAt = -1
                    }
                }
            }
            ev = parser.next()
        }
        return Kept(detail.toString(), vertices, point)
    }

    private fun pointText(p: Pair<Double, Double>): String = String.format(Locale.ROOT, "%.7f,%.7f", p.first, p.second)

    /**
     * [drawing] as the CoT event ATAK writes for it, or null when it can't go out: an outline-only shape
     * ([canSend]), or one with too few points. Sent whole every time it changes, under its own id.
     */
    fun build(drawing: Drawing, nowMs: Long = System.currentTimeMillis()): String? {
        if (!canSend(drawing)) return null
        val type = typeOf(drawing)
        val pts = drawing.points
        val stroke = argbOf(drawing.colorHex)
        val alpha = (drawing.fillAlpha * 255f).roundToInt().coerceIn(0, 255)
        val fill = (alpha shl 24) or (stroke and 0xFFFFFF)
        val filled = drawing.kind != DrawingKind.LINE && alpha > 0
        val weight = String.format(Locale.ROOT, "%.1f", drawing.widthPx)
        val detail = StringBuilder("<detail>")
        val anchor: Pair<Double, Double>
        // A teammate's shape keeps what it said that isn't edited here: remarks, heights, other detail.
        val source = drawing.sourceXml?.let { runCatching { kept(it) }.getOrNull() }
        val vertices = source?.vertices.orEmpty()
        when (drawing.kind) {
            DrawingKind.LINE -> {
                if (pts.size < 2) return null
                anchor = boxCentre(pts)
                pts.forEach { detail.appendLink(it, vertices) }
            }
            DrawingKind.POLYGON -> {
                if (pts.size < 3) return null
                anchor = boxCentre(pts)
                pts.forEach { detail.appendLink(it, vertices) }
                // A closed u-d-f repeats its first point; a rectangle lists its four corners once.
                if (type == TYPE_POLYLINE) detail.appendLink(pts.first(), vertices)
            }
            DrawingKind.CIRCLE -> {
                if (pts.size < 2) return null
                anchor = pts[0]
                val radius = GeoMath.haversineMeters(pts[0].first, pts[0].second, pts[1].first, pts[1].second)
                if (!(radius > 0.0)) return null
                val r = String.format(Locale.ROOT, "%.2f", radius)
                detail.append("<shape>")
                detail.append("<ellipse major=\"").append(r).append("\" minor=\"").append(r).append("\" angle=\"360\"/>")
                detail.append("<link type=\"b-x-KmlStyle\" uid=\"").append(CotXml.escape(drawing.id))
                    .append(".Style\" relation=\"p-c\"><Style>")
                detail.append("<LineStyle><color>").append(hex8(stroke)).append("</color><width>").append(weight)
                    .append("</width></LineStyle>")
                detail.append("<PolyStyle><color>").append(hex8(if (filled) fill else 0)).append("</color></PolyStyle>")
                detail.append("</Style></link></shape>")
            }
        }
        detail.append("<strokeColor value=\"").append(stroke).append("\"/>")
        detail.append("<strokeWeight value=\"").append(weight).append("\"/>")
        if (filled) detail.append("<fillColor value=\"").append(fill).append("\"/>")
        detail.append("<contact callsign=\"").append(CotXml.escape(drawing.name.ifBlank { defaultName(drawing, type) })).append("\"/>")
        detail.append("<labels_on value=\"").append(drawing.labelsOn).append("\"/>")
        // Kept by ATAK across a restart, as it keeps the shapes it draws itself.
        detail.append("<archive/>")
        source?.let { detail.append(it.detail) }
        detail.append("</detail>")
        // Not moved or reshaped: the event's own point, height and accuracy stand.
        val was = drawing.sourceXml?.let { parse(it, receivedFrom = "") }
        val at = source?.point?.takeIf { was != null && was.points == drawing.points }.orEmpty()
        return CotXml.buildEvent(
            uid = drawing.id,
            type = type,
            how = "h-e",
            lat = at["lat"]?.toDoubleOrNull() ?: anchor.first,
            lon = at["lon"]?.toDoubleOrNull() ?: anchor.second,
            hae = at["hae"]?.toDoubleOrNull() ?: CotXml.UNKNOWN_METERS,
            ce = at["ce"]?.toDoubleOrNull() ?: CotXml.UNKNOWN_METERS,
            le = at["le"]?.toDoubleOrNull() ?: CotXml.UNKNOWN_METERS,
            timeIso = CotXml.isoSeconds(nowMs),
            staleIso = CotXml.isoSeconds(nowMs + STALE_SECONDS * 1000L),
            detailXml = detail.toString(),
        )
    }

    private fun defaultName(drawing: Drawing, type: String): String = when {
        type == TYPE_RECTANGLE -> "Rectangle"
        drawing.kind == DrawingKind.LINE -> "Line"
        drawing.kind == DrawingKind.POLYGON -> "Polygon"
        else -> "Circle"
    }

    /** A vertex; [received] holds the text it arrived as (with its height) for one that hasn't moved. */
    private fun StringBuilder.appendLink(p: Pair<Double, Double>, received: Map<String, String>) {
        val at = pointText(p)
        append("<link point=\"").append(CotXml.escape(received[at] ?: at)).append("\"/>")
    }

    /** `lat,lon[,hae…]` as ATAK writes a point (GeoPoint.toString, CotPoint.decimate); null when it isn't one. */
    internal fun vertex(text: String): Pair<Double, Double>? {
        val parts = text.split(',')
        if (parts.size < 2) return null
        val lat = parts[0].trim().toDoubleOrNull() ?: return null
        val lon = parts[1].trim().toDoubleOrNull() ?: return null
        return if (valid(lat, lon)) lat to lon else null
    }

    private fun valid(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    /** An ARGB colour written as a decimal int, signed as ATAK writes it (or unsigned). */
    internal fun decimalArgb(value: String?): Int? = value?.trim()?.toLongOrNull()
        ?.takeIf { it in Int.MIN_VALUE.toLong()..0xFFFFFFFFL }?.toInt()

    /** A KML colour as ATAK and WebTAK write it: `AARRGGBB` hex (not KML's own ABGR). */
    internal fun hexArgb(text: String?): Int? {
        val t = text?.trim()?.removePrefix("#") ?: return null
        val v = t.toLongOrNull(16) ?: return null
        return when (t.length) {
            8 -> v.toInt()
            6 -> (0xFF000000L or v).toInt()
            else -> null
        }
    }

    /** `#RRGGBB` for an ARGB colour: a drawing's line colour (its alpha rides [Drawing.fillAlpha] for the fill). */
    internal fun hexOf(argb: Int): String = String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)

    /** ARGB of a drawing's `#RRGGBB` (or `#AARRGGBB`) colour; OmniTAK's green when it can't be read. */
    internal fun argbOf(colorHex: String): Int = hexArgb(colorHex) ?: 0xFF4ADE80.toInt()

    private fun hex8(argb: Int): String = String.format(Locale.ROOT, "%08x", argb)

    private fun boxCentre(pts: List<Pair<Double, Double>>): Pair<Double, Double> =
        ((pts.minOf { it.first } + pts.maxOf { it.first }) / 2) to ((pts.minOf { it.second } + pts.maxOf { it.second }) / 2)

    /** The outline of [e] round [centre]: its whole axes halved, the major one on the bearing [Ellipse.angle]. */
    private fun ellipseOutline(centre: Pair<Double, Double>, e: Ellipse): List<Pair<Double, Double>> {
        val a = e.major / 2
        val b = e.minor / 2
        return List(ELLIPSE_POINTS) { i ->
            val t = 2 * Math.PI * i / ELLIPSE_POINTS
            val along = a * cos(t)
            val across = b * sin(t)
            destination(centre, e.angle + Math.toDegrees(atan2(across, along)), hypot(along, across))
        }
    }

    /** The point [meters] from [from] on [bearingDeg] (clockwise from north), on a sphere. */
    private fun destination(from: Pair<Double, Double>, bearingDeg: Double, meters: Double): Pair<Double, Double> {
        val d = meters / EARTH_RADIUS_M
        val brng = Math.toRadians(bearingDeg)
        val lat1 = Math.toRadians(from.first)
        val lon1 = Math.toRadians(from.second)
        val lat2 = asin((sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(brng)).coerceIn(-1.0, 1.0))
        val lon2 = lon1 + atan2(sin(brng) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        val lon = ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        return Math.toDegrees(lat2) to lon
    }
}
