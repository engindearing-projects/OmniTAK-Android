package soy.engindearing.omnitak.mobile.domain

import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CotXml
import java.util.UUID

/**
 * Plain-XML builders for the CoT subset OmniTAK ships. Kept separate
 * from CoTEvent (parse-side) so the send-side message shapes are one
 * obvious place to look. Envelope assembly + escaping live in
 * [CotXml]; this object owns the per-message-type detail blocks.
 */
object CotBuilders {

    /** ISO-8601 UTC timestamp for "now". */
    private fun nowIso(): String = CotXml.isoSeconds()

    /** ISO-8601 UTC timestamp for a given offset from now. */
    private fun isoOffset(seconds: Long): String =
        CotXml.isoSeconds(System.currentTimeMillis() + seconds * 1000L)

    /**
     * [rebuildEvent]'s stale time for an event that has none: two minutes, which suits a
     * position report, such as one the mesh relay forwards to the server.
     */
    const val DEFAULT_STALE_SECONDS = 120L

    /**
     * The stale time of a marker the operator drops and sends: one hour, as the iOS app sends its
     * markers. A marker sent with [DEFAULT_STALE_SECONDS] went stale two minutes after the drop,
     * and teammates' clients took it off their maps.
     */
    const val MARKER_STALE_SECONDS = 3_600L

    /**
     * `t-x-d-d` "Tasking Delete Data" — the canonical TAK delete
     * primitive. Sent to the server, it propagates to other EUDs which
     * remove the target marker or shape from their map. In the form ATAK
     * sends when it deletes a marker it broadcasts: the target's UID and CoT
     * type on the `<link relation="p-p">`, and `<__forcedelete/>`. ATAK skips
     * a delete whose link has no type (its CotDeleteImporter). The event goes
     * under the target's own UID, as ATAK sends it, never the deleter's: a
     * client or server that keeps the latest event per UID would otherwise
     * put the delete in place of the deleter's own position.
     */
    fun buildDeleteEvent(targetUid: String, targetType: String): String {
        val now = nowIso()
        val detail = buildString {
            append("<detail>")
            append("<link uid=\"").append(CotXml.escape(targetUid)).append("\" relation=\"p-p\"")
            append(" type=\"").append(CotXml.escape(targetType)).append("\"/>")
            append("<__forcedelete/>")
            append("</detail>")
        }
        return CotXml.buildEvent(
            uid = targetUid,
            type = "t-x-d-d",
            how = "h-g-i-g-o",
            lat = 0.0, lon = 0.0, hae = 0.0,
            timeIso = now,
            staleIso = isoOffset(60),
            detailXml = detail,
        )
    }

    /**
     * Resurrect a CoTEvent as a fresh CoT XML string. Used by the
     * "Send to Contacts" path so we can re-broadcast the selection to
     * a specific recipient by adding `<dest uid="..."/>` to its detail.
     * Falls back to event.rawXml when present (preserves any extension
     * detail elements like <chat>, <usericon>, mil-std symbology).
     */
    fun rebuildEvent(
        event: CoTEvent,
        destUids: List<String>,
        staleSecondsIfUnset: Long = DEFAULT_STALE_SECONDS,
    ): String {
        // If the original parsed XML is around, re-wrap it with the
        // injected <dest> elements. Otherwise synthesize a minimal CoT.
        val now = event.timeIso ?: nowIso()
        val stale = event.staleIso ?: isoOffset(staleSecondsIfUnset)
        val detail = buildString {
            append("<detail>")
            append("<contact")
            event.callsign?.let { append(" callsign=\"").append(CotXml.escape(it)).append('"') }
            append("/>")
            // ATAK / iTAK render FEMA markers (and any custom-glyph marker)
            // off the `iconsetpath` detail — emit it when present so peers
            // with the catalog show the right symbol (#29). Spot Map points
            // (#98) additionally carry their swatch in <color argb>; ATAK reads
            // the dot colour from there, not the CoT type.
            event.iconsetPath?.takeIf { it.isNotBlank() }?.let {
                append("<usericon iconsetpath=\"").append(CotXml.escape(it)).append("\"/>")
            }
            event.colorArgb?.let {
                append("<color argb=\"").append(it).append("\"/>")
            }
            if (event.remarks.isNotBlank()) {
                append("<remarks>").append(CotXml.escape(event.remarks)).append("</remarks>")
            }
            event.courseHeading?.let {
                append("<track course=\"").append(it).append("\" speed=\"0.0\"/>")
            }
            destUids.forEach { append("<dest uid=\"").append(CotXml.escape(it)).append("\"/>") }
            append("</detail>")
        }
        return CotXml.buildEvent(
            uid = event.uid,
            type = event.type,
            how = "h-g-i-g-o",
            lat = event.lat, lon = event.lon,
            hae = event.hae, ce = event.ce, le = event.le,
            timeIso = now,
            staleIso = stale,
            detailXml = detail,
        )
    }

    /**
     * UAS Position Location Information (GAP-XXX UAS support).
     *
     * MIL-STD-2525D friendly-air codes per the official ATAK UAS Tool 13.0
     * spec analysis: rotary-wing UAS is `a-f-A-M-H-Q`, fixed-wing is
     * `a-f-A-M-F-Q`. Vendors / autopilots that don't self-identify a wing
     * shape are emitted as rotary by default since that's what most
     * MAVLink platforms in the field are.
     *
     * Optional `videoUri` adds the `<video><ConnectionEntry>` detail
     * (RTSP URL) that lets other ATAK / iTAK / OmniTAK clients pick up
     * the drone's FMV stream from the same map marker.
     */
    fun buildUasPliEvent(
        uid: String,
        callsign: String,
        latDeg: Double,
        lonDeg: Double,
        haeMeters: Double,
        headingDeg: Double? = null,
        groundSpeedMps: Double? = null,
        videoUri: String? = null,
        isFixedWing: Boolean = false,
        operatorUid: String? = null,
        staleSeconds: Long = 30,
        /** Platform class — drives the MIL-STD-2525 type. Air → friendly
         *  air UAS; ground → friendly ground vehicle (a-f-G-E-V-U);
         *  surface → friendly sea-surface (a-f-S-X). Defaults to AIR for
         *  back-compat with existing UAS callers. */
        vehicleClass: soy.engindearing.omnitak.mobile.data.uas.VehicleClass =
            soy.engindearing.omnitak.mobile.data.uas.VehicleClass.AIR,
    ): String {
        val type = when (vehicleClass) {
            soy.engindearing.omnitak.mobile.data.uas.VehicleClass.GROUND -> "a-f-G-E-V-U"
            soy.engindearing.omnitak.mobile.data.uas.VehicleClass.SURFACE,
            soy.engindearing.omnitak.mobile.data.uas.VehicleClass.SUB -> "a-f-S-X"
            else -> if (isFixedWing) "a-f-A-M-F-Q" else "a-f-A-M-H-Q"
        }
        val detail = buildString {
            append("<detail>")
            append("<contact callsign=\"").append(CotXml.escape(callsign)).append("\"/>")
            append("<__group name=\"Cyan\" role=\"UAV\"/>")
            if (headingDeg != null || groundSpeedMps != null) {
                append("<track course=\"").append(headingDeg ?: 0.0)
                append("\" speed=\"").append(groundSpeedMps ?: 0.0).append("\"/>")
            }
            if (!videoUri.isNullOrBlank()) {
                append("<video><ConnectionEntry uid=\"").append(CotXml.escape(uid))
                append("-VID\" protocol=\"rtsp\" address=\"").append(CotXml.escape(videoUri))
                append("\"/></video>")
            }
            if (!operatorUid.isNullOrBlank()) {
                append("<link uid=\"").append(CotXml.escape(operatorUid))
                append("\" relation=\"p-p\" type=\"a-f-G-U-C\"/>")
            }
            append("</detail>")
        }
        return CotXml.buildEvent(
            uid = uid,
            type = type,
            how = "m-g",
            lat = latDeg, lon = lonDeg, hae = haeMeters,
            timeIso = nowIso(),
            staleIso = isoOffset(staleSeconds),
            detailXml = detail,
        )
    }

    /** Fresh random TAK-style UID. */
    fun newUid(): String = UUID.randomUUID().toString()

    /** XML escape — delegates to the shared [CotXml.escape]. Kept as a
     *  public alias because non-CoT XML emitters (KML/data-package
     *  exporters) call it too. */
    fun xmlEscape(s: String): String = CotXml.escape(s)
}
