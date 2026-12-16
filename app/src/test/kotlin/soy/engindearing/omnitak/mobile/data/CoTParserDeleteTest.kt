package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The uid a TAK delete (`t-x-d-d`) names, read by [CoTParser.deleteTarget]: ATAK's delete of a shape or
 * marker (the item's own event with its type swapped, a `<link relation="p-p">` naming it,
 * `<__forcedelete/>`), and GoATAK's notice that a client went away (`cot.MakeOfflineMsg`: a fresh
 * uid, a link with no type, no force).
 */
class CoTParserDeleteTest {

    private fun event(uid: String, type: String, detail: String) =
        """<event version="2.0" uid="$uid" type="$type" time="2026-12-16T10:00:00Z" start="2026-12-16T10:00:00Z" """ +
            """stale="2026-12-16T10:01:00Z" how="h-g-i-g-o"><point lat="0.0" lon="0.0" hae="0.0" ce="9999999.0" le="9999999.0"/>""" +
            """<detail>$detail</detail></event>"""

    @Test fun atak_s_delete_of_a_shape_names_it() {
        val xml = event(
            "0b2c6a3e-6a2f-4d1e-9a5c-2f3b5e6d7c8a", "t-x-d-d",
            """<link relation="p-p" type="u-d-f" uid="0b2c6a3e-6a2f-4d1e-9a5c-2f3b5e6d7c8a"/><__forcedelete/>""",
        )
        assertEquals("0b2c6a3e-6a2f-4d1e-9a5c-2f3b5e6d7c8a", CoTParser.deleteTarget(xml))
    }

    @Test fun goatak_s_offline_notice_names_the_client() {
        val xml = event("5d1f0c3a-1111-4222-8333-944455556666", "t-x-d-d", """<link uid="ANDROID-abc" relation="p-p"/>""")
        assertEquals("ANDROID-abc", CoTParser.deleteTarget(xml))
    }

    @Test fun the_p_p_link_wins_over_another_link() {
        val xml = event("d", "t-x-d-d", """<link uid="parent" relation="p-c" type="a-f-G"/><link uid="target" relation="p-p" type="b-m-p-s-m"/>""")
        assertEquals("target", CoTParser.deleteTarget(xml))
        val noPp = event("d", "t-x-d-d", """<link uid="only" relation="c" type="a-f-G"/>""")
        assertEquals("only", CoTParser.deleteTarget(noPp))
    }

    @Test fun anything_else_names_nothing() {
        assertNull(CoTParser.deleteTarget(event("u", "u-d-f", """<link point="1,1"/><link relation="p-p" uid="x"/>""")))
        assertNull(CoTParser.deleteTarget(event("u", "t-x-d-d", """<__forcedelete/>""")))
        assertNull(CoTParser.deleteTarget(event("u", "t-x-d-d", """<link relation="p-p" uid=""/>""")))
        assertNull(CoTParser.deleteTarget("<event type=\"t-x-d-d\"><detail><link uid="))
    }
}
