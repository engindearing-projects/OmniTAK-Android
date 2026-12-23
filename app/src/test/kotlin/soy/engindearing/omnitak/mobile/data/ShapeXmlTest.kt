package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Shapes from ATAK and WebTAK read into drawings, and OmniTAK's drawings written in ATAK's form.
 *
 * The events below are written the way ATAK 5.6 and WebTAK 4.10.5 write them, element for element:
 * ATAK's `EditablePolyline.toCot` (a vertex per `<link point>`, a closed shape repeating its first point),
 * its rectangle (four corners), `DrawingCircle.toCot` (`<shape>`, `<ellipse>`, the `b-x-KmlStyle` link) and
 * its shape and label detail handlers (`<strokeColor>`, `<strokeWeight>`, `<fillColor>`, `<labels_on>`);
 * WebTAK's polygon and circle details (its circle's style link typed `b-xKmlStyle`).
 */
class ShapeXmlTest {

    private fun event(uid: String, type: String, lat: Double, lon: Double, detail: String) =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<event version="2.0" uid="$uid" type="$type" time="2026-12-16T10:00:00.000Z" """ +
            """start="2026-12-16T10:00:00.000Z" stale="2026-12-17T10:00:00.000Z" how="h-e">""" +
            """<point lat="$lat" lon="$lon" hae="9999999.0" ce="9999999.0" le="9999999.0"/>""" +
            """<detail>$detail</detail></event>"""

    // A closed shape drawn in ATAK: four corners, the first again at the end, filled red at half alpha.
    private val atakPolygon = event(
        "0b2c6a3e-6a2f-4d1e-9a5c-2f3b5e6d7c8a", "u-d-f", 38.8895, -77.0352,
        """<link point="38.8900000,-77.0360000"/>""" +
            """<link point="38.8900000,-77.0344000"/>""" +
            """<link point="38.8890000,-77.0344000"/>""" +
            """<link point="38.8890000,-77.0360000"/>""" +
            """<link point="38.8900000,-77.0360000"/>""" +
            """<strokeColor value="-65536"/><strokeWeight value="4.0"/><strokeStyle value="solid"/>""" +
            """<fillColor value="-2130771968"/><contact callsign="Shape 1"/><remarks/><archive/>""" +
            """<labels_on value="false"/><__shapeExtras editable="true" cpvis="true"/>""",
    )

    @Test fun an_atak_closed_shape_is_a_polygon_without_its_repeated_point() {
        val d = ShapeXml.parse(atakPolygon, receivedFrom = "HQ")!!
        assertEquals("0b2c6a3e-6a2f-4d1e-9a5c-2f3b5e6d7c8a", d.id)
        assertEquals(DrawingKind.POLYGON, d.kind)
        assertEquals(
            listOf(38.89 to -77.036, 38.89 to -77.0344, 38.889 to -77.0344, 38.889 to -77.036),
            d.points,
        )
        assertEquals("#FF0000", d.colorHex)
        assertEquals(4f, d.widthPx)
        assertEquals(0x80 / 255f, d.fillAlpha, 1e-6f)
        assertEquals("Shape 1", d.name)
        assertFalse(d.labelsOn)
        assertEquals("HQ", d.receivedFrom)
        assertNull(d.cotType)
        assertEquals(ShapeXml.TYPE_POLYLINE, ShapeXml.typeOf(d))
        assertTrue(ShapeXml.canSend(d))
    }

    @Test fun an_atak_open_line_is_a_line_and_keeps_points_with_a_height() {
        val xml = event(
            "line-1", "u-d-f", 38.0, -77.0,
            """<link point="38.0000000,-77.0000000,12.345"/><link point="38.0010000,-77.0010000"/>""" +
                """<link point="38.0020000,-77.0000000"/><strokeColor value="-16776961"/>""" +
                """<strokeWeight value="6.0"/><contact callsign="Route in"/><labels_on value="true"/>""",
        )
        val d = ShapeXml.parse(xml, receivedFrom = "HQ")!!
        assertEquals(DrawingKind.LINE, d.kind)
        assertEquals(listOf(38.0 to -77.0, 38.001 to -77.001, 38.002 to -77.0), d.points)
        assertEquals("#0000FF", d.colorHex)
        assertEquals(6f, d.widthPx)
        // No <fillColor>: ATAK draws it unfilled.
        assertEquals(0f, d.fillAlpha)
        assertTrue(d.labelsOn)
    }

    @Test fun three_points_with_the_first_again_stay_a_line() {
        val xml = event(
            "back-and-forth", "u-d-f", 38.0, -77.0,
            """<link point="38.0,-77.0"/><link point="38.1,-77.1"/><link point="38.0,-77.0"/>""",
        )
        assertEquals(DrawingKind.LINE, ShapeXml.parse(xml, "HQ")!!.kind)
    }

    @Test fun an_atak_rectangle_keeps_its_four_corners_and_its_type() {
        val xml = event(
            "rect-1", "u-d-r", 38.8895, -77.0352,
            """<link point="38.89,-77.036"/><link point="38.89,-77.0344"/>""" +
                """<link point="38.889,-77.0344"/><link point="38.889,-77.036"/>""" +
                """<__shapeExtras editable="true" cpvis="true"/><strokeColor value="-256"/>""" +
                """<strokeWeight value="4.0"/><fillColor value="1627389696"/><contact callsign="Rectangle 1"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(DrawingKind.POLYGON, d.kind)
        assertEquals(4, d.points.size)
        assertEquals(ShapeXml.TYPE_RECTANGLE, d.cotType)
        assertEquals("#FFFF00", d.colorHex)
        assertEquals(0x60 / 255f, d.fillAlpha, 1e-6f)
        assertTrue(ShapeXml.canSend(d))
    }

    @Test fun a_webtak_box_with_its_ring_closed_has_four_corners() {
        // WebTAK writes a box's corners from OpenLayers' ring, which repeats the first point.
        val xml = event(
            "box-1", "u-d-r", 38.8895, -77.0352,
            """<link point="38.89,-77.036"/><link point="38.89,-77.0344"/><link point="38.889,-77.0344"/>""" +
                """<link point="38.889,-77.036"/><link point="38.89,-77.036"/><archive></archive>""" +
                """<strokeColor value="-16777216"/><fillColor value="1342177280"/><strokeWeight value="2"/>""" +
                """<height value="1"/><contact callsign="Box-a1b2"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(4, d.points.size)
        assertEquals("#000000", d.colorHex)
        assertEquals(2f, d.widthPx)
        assertEquals(0x50 / 255f, d.fillAlpha, 1e-6f)
        assertEquals("Box-a1b2", d.name)
    }

    @Test fun a_webtak_polygon_is_read_like_atak_s() {
        val xml = event(
            "poly-w", "u-d-f", 38.8895, -77.0352,
            """<link point="38.89,-77.036"/><link point="38.89,-77.0344"/><link point="38.889,-77.0344"/>""" +
                """<link point="38.89,-77.036"/><archive></archive><strokeColor value="-16777216"/>""" +
                """<fillColor value="1342177280"/><strokeWeight value="2"/><height value="1"/>""" +
                """<contact callsign="Polygon-9f3c"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(DrawingKind.POLYGON, d.kind)
        assertEquals(3, d.points.size)
    }

    private val atakCircle = event(
        "circle-1", "u-d-c-c", 38.8895, -77.0352,
        """<shape><ellipse major="250.0" minor="250.0" angle="360"/>""" +
            """<link type="b-x-KmlStyle" uid="circle-1.Style" relation="p-c"><Style>""" +
            """<LineStyle><color>ff00ff00</color><width>3.0</width></LineStyle>""" +
            """<PolyStyle><color>4000ff00</color></PolyStyle></Style></link></shape>""" +
            """<__shapeExtras cpvis="true" editable="true"/><strokeColor value="-16711936"/>""" +
            """<strokeWeight value="5.0"/><strokeStyle value="solid"/><fillColor value="1073807104"/>""" +
            """<contact callsign="Circle 1"/><remarks/><archive/><labels_on value="true"/>""",
    )

    @Test fun an_atak_circle_is_a_circle_of_its_radius_round_the_event_point() {
        val d = ShapeXml.parse(atakCircle, "HQ")!!
        assertEquals(DrawingKind.CIRCLE, d.kind)
        assertEquals(38.8895 to -77.0352, d.points[0])
        val r = GeoMath.haversineMeters(d.points[0].first, d.points[0].second, d.points[1].first, d.points[1].second)
        assertEquals(250.0, r, 0.01)
        assertEquals("#00FF00", d.colorHex)
        // The detail handlers' values win over the KML style, as ATAK applies them after it.
        assertEquals(5f, d.widthPx)
        assertEquals(0x40 / 255f, d.fillAlpha, 1e-6f)
        assertEquals("Circle 1", d.name)
        assertTrue(d.labelsOn)
        assertNull(d.cotType)
        assertEquals(ShapeXml.TYPE_CIRCLE, ShapeXml.typeOf(d))
    }

    @Test fun a_circle_with_only_its_kml_style_takes_its_colours_from_it() {
        val xml = event(
            "circle-2", "u-d-c-c", 38.0, -77.0,
            """<shape><ellipse major="100" minor="100" angle="360"/>""" +
                """<link type="b-x-KmlStyle" uid="circle-2.Style" relation="p-c"><Style>""" +
                """<LineStyle><color>ffff8000</color><width>2.5</width></LineStyle>""" +
                """<PolyStyle><color>33ff8000</color></PolyStyle></Style></link></shape>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals("#FF8000", d.colorHex)
        assertEquals(2.5f, d.widthPx)
        assertEquals(0x33 / 255f, d.fillAlpha, 1e-6f)
    }

    @Test fun a_webtak_circle_with_its_style_link_typed_b_xKmlStyle_is_read() {
        val xml = event(
            "circle-w", "u-d-c-c", 38.0, -77.0,
            """<archive></archive><shape><ellipse major="420.5" minor="420.5" angle="360"/>""" +
                """<link type="b-xKmlStyle" uid="circle-w.Style" relation="p-c"><Style>""" +
                """<LineStyle><color>ff000000</color><width>2.0</width></LineStyle>""" +
                """<PolyStyle><color>50000000</color></PolyStyle></Style></link></shape>""" +
                """<fillColor value="1342177280"/><strokeColor value="-16777216"/><strokeWeight value="2.0"/>""" +
                """<contact callsign="Circle-77aa"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(DrawingKind.CIRCLE, d.kind)
        val r = GeoMath.haversineMeters(d.points[0].first, d.points[0].second, d.points[1].first, d.points[1].second)
        assertEquals(420.5, r, 0.01)
        assertEquals("#000000", d.colorHex)
        assertEquals(0x50 / 255f, d.fillAlpha, 1e-6f)
    }

    @Test fun a_circle_of_several_rings_is_drawn_at_its_first_ring() {
        val xml = event(
            "rings", "u-d-c-c", 38.0, -77.0,
            """<shape><ellipse major="100.0" minor="100.0" angle="360"/>""" +
                """<ellipse major="200.0" minor="200.0" angle="360"/>""" +
                """<ellipse major="300.0" minor="300.0" angle="360"/></shape>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        val r = GeoMath.haversineMeters(d.points[0].first, d.points[0].second, d.points[1].first, d.points[1].second)
        assertEquals(100.0, r, 0.01)
    }

    @Test fun an_atak_ellipse_is_its_outline_with_the_major_axis_on_its_bearing() {
        // ATAK writes an ellipse's whole axes, and the bearing of its major axis.
        val xml = event(
            "ellipse-1", "u-d-c-e", 38.0, -77.0,
            """<shape><ellipse major="400.0" minor="200.0" angle="90.0" swapAxis="true"/>""" +
                """<link type="b-x-KmlStyle" uid="ellipse-1.Style" relation="p-c"><Style>""" +
                """<LineStyle><color>ffffffff</color><width>4.0</width></LineStyle>""" +
                """<PolyStyle><color>00ffffff</color></PolyStyle></Style></link></shape>""" +
                """<contact callsign="Ellipse 1"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(DrawingKind.POLYGON, d.kind)
        assertEquals(ShapeXml.TYPE_ELLIPSE, d.cotType)
        assertFalse(ShapeXml.canSend(d))
        val distances = d.points.map { GeoMath.haversineMeters(38.0, -77.0, it.first, it.second) }
        assertEquals(200.0, distances.max(), 0.5)
        assertEquals(100.0, distances.min(), 0.5)
        val far = d.points[distances.indexOf(distances.max())]
        // The farthest point is east or west of the centre: the major axis on bearing 90.
        assertEquals(38.0, far.first, 1e-5)
    }

    @Test fun a_route_is_a_line_through_its_points_drawn_as_it_came() {
        // An ATAK route: EditablePolyline's links (a waypoint carries its own uid and callsign), then
        // <link_attr> with the route's colour and width.
        val xml = event(
            "route-1", "b-m-r", 38.0, -77.0,
            """<link uid="wp-1" callsign="SP" type="b-m-p-w" point="38.0,-77.0" remarks="" relation="c"/>""" +
                """<link point="38.005,-77.002"/>""" +
                """<link uid="wp-2" callsign="VDO" type="b-m-p-w" point="38.01,-77.004" remarks="" relation="c"/>""" +
                """<link_attr planningmethod="Infil" color="-16776961" method="Driving" prefix="CP" """ +
                """type="On Foot" stroke="3" direction="Infil" routetype="Primary" order="Ascending Check Points"/>""" +
                """<contact callsign="Route 1"/><labels_on value="true"/>""",
        )
        val d = ShapeXml.parse(xml, "HQ")!!
        assertEquals(DrawingKind.LINE, d.kind)
        assertEquals(3, d.points.size)
        assertEquals("#0000FF", d.colorHex)
        assertEquals(3f, d.widthPx)
        assertEquals(ShapeXml.TYPE_ROUTE, d.cotType)
        assertFalse(ShapeXml.canSend(d))
        assertNull(ShapeXml.build(d))
    }

    @Test fun what_is_not_a_drawable_shape_is_null() {
        assertNull(ShapeXml.parse(event("p", "a-f-G-U-C", 38.0, -77.0, """<contact callsign="A"/>"""), "HQ"))
        assertNull(ShapeXml.parse(event("one", "u-d-f", 38.0, -77.0, """<link point="38.0,-77.0"/>"""), "HQ"))
        assertNull(ShapeXml.parse(event("bad", "u-d-f", 38.0, -77.0, """<link point="x,y"/><link point="91,0"/>"""), "HQ"))
        assertNull(ShapeXml.parse(event("c", "u-d-c-c", 38.0, -77.0, """<shape/>"""), "HQ"))
        assertNull(ShapeXml.parse("<event uid=\"x\" type=\"u-d-f\"><detail><link point=", "HQ"))
        assertNull(ShapeXml.parse("", "HQ"))
    }

    @Test fun a_name_is_written_on_the_map_only_when_labels_on_says_so() {
        val polygon = ShapeXml.parse(atakPolygon, "HQ")!!
        assertNull(polygon.withNameLabel().label)
        val labelled = polygon.copy(labelsOn = true).withNameLabel().label!!
        assertEquals("Shape 1", labelled.text)
        assertEquals(38.8895, labelled.lat, 1e-9)
        assertEquals(-77.0352, labelled.lon, 1e-9)
        val circle = ShapeXml.parse(atakCircle, "HQ")!!.withNameLabel().label!!
        assertEquals(38.8895 to -77.0352, circle.lat to circle.lon)
        // A line's name sits at the middle of its middle segment.
        val line = Drawing("l", DrawingKind.LINE, "Axis", listOf(0.0 to 0.0, 2.0 to 2.0), labelsOn = true)
        assertEquals(DrawingLabel("Axis", 1.0, 1.0), line.withNameLabel().label)
    }

    // ---- OmniTAK's drawings, written in ATAK's form ----

    private val now = 1_786_000_000_000L // 2026-08-06T...Z

    private fun values(xml: String, element: String): List<String> =
        Regex("<$element value=\"([^\"]*)\"/>").findAll(xml).map { it.groupValues[1] }.toList()

    @Test fun an_own_polygon_goes_out_as_a_closed_u_d_f() {
        val d = Drawing(
            id = "6f1c2a9e-0000-4000-8000-000000000001",
            kind = DrawingKind.POLYGON,
            points = listOf(38.89 to -77.036, 38.89 to -77.0344, 38.889 to -77.0344),
        )
        val xml = ShapeXml.build(d, nowMs = now)!!
        assertTrue(xml, xml.contains("uid=\"6f1c2a9e-0000-4000-8000-000000000001\" type=\"u-d-f\""))
        assertTrue(xml, xml.contains("how=\"h-e\""))
        assertTrue(xml, xml.contains("time=\"${CotXml.isoSeconds(now)}\""))
        assertTrue(xml, xml.contains("stale=\"${CotXml.isoSeconds(now + 86_400_000L)}\""))
        val links = Regex("<link point=\"([^\"]*)\"/>").findAll(xml).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("38.8900000,-77.0360000", "38.8900000,-77.0344000", "38.8890000,-77.0344000", "38.8900000,-77.0360000"),
            links,
        )
        // #4ADE80 opaque, then filled at 30 percent (alpha 77).
        assertEquals(listOf(0xFF4ADE80.toInt().toString()), values(xml, "strokeColor"))
        assertEquals(listOf(((77 shl 24) or 0x4ADE80).toString()), values(xml, "fillColor"))
        assertEquals(listOf("3.0"), values(xml, "strokeWeight"))
        assertTrue(xml, xml.contains("<contact callsign=\"Polygon\"/>"))
        assertEquals(listOf("false"), values(xml, "labels_on"))
        assertTrue(xml, xml.contains("<archive/>"))
        // The event's point is the middle of the shape, with no height.
        val point = CoTParser.parse(xml)!!
        assertEquals(38.8895, point.lat, 1e-9)
        assertEquals(-77.0352, point.lon, 1e-9)
        assertEquals(CotXml.UNKNOWN_METERS, point.hae, 0.0)
    }

    @Test fun an_own_line_goes_out_open_and_unfilled() {
        val d = Drawing("line", DrawingKind.LINE, "Phase line", listOf(38.0 to -77.0, 38.1 to -77.1), colorHex = "#F44336", widthPx = 5f)
        val xml = ShapeXml.build(d, nowMs = now)!!
        assertEquals(2, Regex("<link point=").findAll(xml).count())
        assertTrue(values(xml, "fillColor").isEmpty())
        assertEquals(listOf(0xFFF44336.toInt().toString()), values(xml, "strokeColor"))
        assertEquals(listOf("5.0"), values(xml, "strokeWeight"))
        assertTrue(xml, xml.contains("<contact callsign=\"Phase line\"/>"))
    }

    @Test fun an_own_circle_goes_out_as_atak_s_u_d_c_c() {
        val centre = 38.0 to -77.0
        val edge = ShapeXml.parse(
            event("tmp", "u-d-c-c", 38.0, -77.0, """<shape><ellipse major="150" minor="150" angle="360"/></shape>"""),
            "HQ",
        )!!.points[1]
        val d = Drawing("circ", DrawingKind.CIRCLE, points = listOf(centre, edge), colorHex = "#2196F3")
        val xml = ShapeXml.build(d, nowMs = now)!!
        assertTrue(xml, xml.contains("type=\"u-d-c-c\""))
        assertTrue(xml, xml.contains("<ellipse major=\"150.00\" minor=\"150.00\" angle=\"360\"/>"))
        assertTrue(xml, xml.contains("<link type=\"b-x-KmlStyle\" uid=\"circ.Style\" relation=\"p-c\">"))
        assertTrue(xml, xml.contains("<LineStyle><color>ff2196f3</color><width>3.0</width></LineStyle>"))
        assertTrue(xml, xml.contains("<PolyStyle><color>4d2196f3</color></PolyStyle>"))
        assertEquals(listOf(((77 shl 24) or 0x2196F3).toString()), values(xml, "fillColor"))
        val point = CoTParser.parse(xml)!!
        assertEquals(38.0, point.lat, 0.0)
        assertEquals(-77.0, point.lon, 0.0)
    }

    @Test fun a_teammate_s_rectangle_goes_back_out_as_a_rectangle() {
        val rect = Drawing(
            "rect-1", DrawingKind.POLYGON, "Rectangle 1",
            listOf(38.89 to -77.036, 38.89 to -77.0344, 38.889 to -77.0344, 38.889 to -77.036),
            receivedFrom = "HQ", cotType = ShapeXml.TYPE_RECTANGLE,
        )
        val xml = ShapeXml.build(rect, nowMs = now)!!
        assertTrue(xml, xml.contains("type=\"u-d-r\""))
        // Four corners, none repeated.
        assertEquals(4, Regex("<link point=").findAll(xml).count())
    }

    @Test fun what_is_written_reads_back_as_the_same_drawing() {
        val own = listOf(
            Drawing("a", DrawingKind.LINE, "L", listOf(10.123456 to 20.654321, 10.2 to 20.7, 10.3 to 20.6), "#FFC107", 7f),
            Drawing("b", DrawingKind.POLYGON, "P", listOf(-33.9 to 151.2, -33.8 to 151.3, -33.95 to 151.35), "#FFFFFF", 2f, 0.5f, labelsOn = true),
            Drawing("c", DrawingKind.POLYGON, "R", listOf(1.0 to 1.0, 1.0 to 2.0, 0.0 to 2.0, 0.0 to 1.0), cotType = ShapeXml.TYPE_RECTANGLE),
        )
        for (d in own) {
            val back = ShapeXml.parse(ShapeXml.build(d, nowMs = now)!!, "HQ")!!
            assertEquals(d.id, back.id)
            assertEquals(d.kind, back.kind)
            assertEquals(d.points.size, back.points.size)
            d.points.zip(back.points).forEach { (a, b) ->
                assertEquals(a.first, b.first, 1e-7)
                assertEquals(a.second, b.second, 1e-7)
            }
            assertEquals(d.colorHex, back.colorHex)
            assertEquals(d.widthPx, back.widthPx, 0.05f)
            if (d.kind != DrawingKind.LINE) assertEquals(d.fillAlpha, back.fillAlpha, 1f / 255f)
            assertEquals(d.name, back.name)
            assertEquals(d.labelsOn, back.labelsOn)
            assertEquals(d.cotType, back.cotType)
        }
        val circle = ShapeXml.parse(atakCircle, "HQ")!!
        val again = ShapeXml.parse(ShapeXml.build(circle, nowMs = now)!!, "HQ")!!
        assertEquals(circle.points[0], again.points[0])
        val r = GeoMath.haversineMeters(again.points[0].first, again.points[0].second, again.points[1].first, again.points[1].second)
        assertEquals(250.0, r, 0.01)
    }

    @Test fun numbers_are_written_with_a_dot_whatever_the_phone_s_language() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val d = Drawing("de", DrawingKind.LINE, points = listOf(48.137154 to 11.576124, 48.2 to 11.6), widthPx = 2.5f)
            val xml = ShapeXml.build(d, nowMs = now)!!
            assertTrue(xml, xml.contains("<link point=\"48.1371540,11.5761240\"/>"))
            assertTrue(xml, xml.contains("<strokeWeight value=\"2.5\"/>"))
            assertNotNull(ShapeXml.parse(xml, "HQ"))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun a_name_and_uid_are_escaped() {
        val d = Drawing("id\"<&", DrawingKind.LINE, "A & B <\"x\">", listOf(1.0 to 1.0, 2.0 to 2.0))
        val back = ShapeXml.parse(ShapeXml.build(d, nowMs = now)!!, "HQ")!!
        assertEquals("id\"<&", back.id)
        assertEquals("A & B <\"x\">", back.name)
    }

    @Test fun an_ellipse_with_a_bearing_that_is_not_a_number_is_not_drawn_from_it() {
        for (angle in listOf("NaN", "Infinity", "-Infinity")) {
            val xml = event(
                "bad", "u-d-c-e", 38.0, -77.0,
                """<shape><ellipse major="200" minor="100" angle="$angle"/></shape>""",
            )
            assertNull(angle, ShapeXml.parse(xml, receivedFrom = "HQ"))
        }
    }

    @Test fun an_edited_teammate_s_shape_keeps_what_isn_t_edited_here() {
        val xml = event(
            "theirs", "u-d-f", 38.0005, -77.0005,
            """<link point="38.0000000,-77.0000000,12.5"/><link point="38.0010000,-77.0010000"/>""" +
                """<strokeColor value="-65536"/><contact callsign="Old"/><remarks>Gate &lt;locked&gt;</remarks>""" +
                """<link relation="p-p" uid="ANDROID-abc" type="a-f-G"/><__shapeExtras cpvis="true"/>""" +
                """<marti><dest callsign="ME"/></marti>""",
        )
        val out = ShapeXml.build(ShapeXml.parse(xml, receivedFrom = "HQ")!!.copy(name = "New"))!!
        assertTrue(out, out.contains("<remarks>Gate &lt;locked&gt;</remarks>"))
        assertTrue(out, out.contains("""<link point="38.0000000,-77.0000000,12.5"/>"""))
        assertTrue(out, out.contains("""uid="ANDROID-abc""""))
        assertTrue(out, out.contains("__shapeExtras"))
        assertTrue(out, out.contains("""callsign="New""""))
        assertFalse(out, out.contains("Old"))
        assertFalse(out, out.contains("marti"))
        assertNotNull(ShapeXml.parse(out, receivedFrom = "HQ"))
    }
}
