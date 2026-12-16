package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTParser

/**
 * OmniTAK's delete in ATAK's own form: ATAK takes a delete only when its link names the item's uid, a
 * relation and the item's type (its CotDeleteImporter), and removes the item when `<__forcedelete/>` is
 * there.
 */
class CotBuildersDeleteTest {

    @Test fun a_delete_names_the_item_s_uid_and_type_and_forces_it() {
        val xml = CotBuilders.buildDeleteEvent(targetUid = "6f1c2a9e-0000-4000-8000-000000000001", targetType = "u-d-c-c")
        assertTrue(xml, xml.contains("type=\"t-x-d-d\""))
        assertTrue(xml, xml.contains("how=\"h-g-i-g-o\""))
        assertTrue(xml, xml.contains("<link uid=\"6f1c2a9e-0000-4000-8000-000000000001\" relation=\"p-p\" type=\"u-d-c-c\"/>"))
        assertTrue(xml, xml.contains("<__forcedelete/>"))
        assertEquals("6f1c2a9e-0000-4000-8000-000000000001", CoTParser.deleteTarget(xml))
    }

    @Test fun a_delete_goes_under_the_item_s_uid_not_the_sender_s() {
        // Under the sender's uid, a client or server keeping the latest event per uid put the delete in
        // place of the sender's own position report.
        val event = CoTParser.parse(CotBuilders.buildDeleteEvent(targetUid = "local-1765880000000", targetType = "a-h-G"))!!
        assertEquals("local-1765880000000", event.uid)
        assertEquals("t-x-d-d", event.type)
    }

    @Test fun uid_and_type_are_escaped() {
        val xml = CotBuilders.buildDeleteEvent(targetUid = "a\"b<c", targetType = "x&y")
        assertTrue(xml, xml.contains("uid=\"a&quot;b&lt;c\""))
        assertTrue(xml, xml.contains("type=\"x&amp;y\""))
        assertEquals("a\"b<c", CoTParser.deleteTarget(xml))
    }
}
