package soy.engindearing.omnitak.mobile.data

/**
 * Persistent map drawing. [points] is vertex-ordered; for [DrawingKind.POLYGON]
 * the first and last points are implicitly connected and don't need
 * to be duplicated. For [DrawingKind.CIRCLE] the list is
 * [center, edge] — a single radius point.
 */
data class Drawing(
    val id: String,
    val kind: DrawingKind,
    val name: String = "",
    val points: List<Pair<Double, Double>>,  // (lat, lon) pairs
    val colorHex: String = "#4ADE80",
    val widthPx: Float = 3f,
    /**
     * How opaque the fill of a polygon or circle is, 0 to 1. The operator's own drawings keep
     * [DEFAULT_FILL_ALPHA]; the geofences the app draws for the operator use a lighter one so the
     * map reads through them.
     */
    val fillAlpha: Float = DEFAULT_FILL_ALPHA,
    /** A name to write on the map at a point, for the shapes the app draws itself (geofences). Null for none. */
    val label: DrawingLabel? = null,
    /**
     * The TAK server a shape drawn by a teammate (ATAK, WebTAK, another OmniTAK) came through; null for a
     * drawing made on this phone. Only this phone's own drawings tell the team when they are deleted.
     */
    val receivedFrom: String? = null,
    /**
     * The CoT type the drawing travels as when its [kind] alone doesn't say ([ShapeXml.typeOf]): a rectangle
     * (`u-d-r`), or an ellipse (`u-d-c-e`) or a route (`b-m-r`) drawn here as its outline. Null for the usual
     * line or polygon (`u-d-f`) and circle (`u-d-c-c`).
     */
    val cotType: String? = null,
    /** Whether [name] is written on the map at the shape: the CoT `<labels_on>` of a shape from the team. */
    val labelsOn: Boolean = false,
    /** The id of the server a teammate's shape came through; an edit goes back there only. Null for this phone's own. */
    val serverId: String? = null,
    /** The CoT event a teammate's shape last arrived as, so an edit sends back what isn't edited here. */
    val sourceXml: String? = null,
) {
    /**
     * This drawing with its [name] written on the map ([label]) when [labelsOn] asks for it and it has no label
     * of its own: at the middle of a line, the middle of the box round a polygon, the centre of a circle.
     */
    fun withNameLabel(): Drawing {
        if (!labelsOn || label != null || name.isBlank() || points.isEmpty()) return this
        val at = when (kind) {
            DrawingKind.CIRCLE -> points[0]
            DrawingKind.LINE -> if (points.size < 2) points[0] else {
                val i = (points.size - 1) / 2
                ((points[i].first + points[i + 1].first) / 2) to ((points[i].second + points[i + 1].second) / 2)
            }
            DrawingKind.POLYGON ->
                ((points.minOf { it.first } + points.maxOf { it.first }) / 2) to
                    ((points.minOf { it.second } + points.maxOf { it.second }) / 2)
        }
        return copy(label = DrawingLabel(name, at.first, at.second))
    }

    companion object {
        const val DEFAULT_FILL_ALPHA = 0.3f
    }
}

/** A name written on the map at ([lat], [lon]). */
data class DrawingLabel(val text: String, val lat: Double, val lon: Double)

enum class DrawingKind {
    LINE, POLYGON, CIRCLE;
}
