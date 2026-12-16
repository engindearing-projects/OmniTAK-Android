package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CoTEvent
import soy.engindearing.omnitak.mobile.data.CoTSource

/**
 * Only a marker this phone put on the team's map sends a delete to the team when it is deleted here;
 * a teammate's marker only leaves this map.
 */
class ContactStoreSentFromHereTest {

    private fun event(uid: String, source: CoTSource? = null) =
        CoTEvent(uid = uid, type = "a-f-G-U-C", lat = 38.9, lon = -77.0, source = source)

    @Test fun a_marker_dropped_here_was_sent_from_here() {
        assertTrue(ContactStore.sentFromHere(event("local-1765900000000")))
        assertTrue(ContactStore.sentFromHere(event("local-fema-1765900000000")))
    }

    @Test fun a_marker_saved_from_this_phone_was_sent_from_here() {
        // A report, or a teammate's marker edited and sent again from the marker sheet.
        assertTrue(ContactStore.sentFromHere(event("report-spotrep-1", CoTSource.LOCAL)))
    }

    @Test fun a_teammate_s_marker_was_not() {
        assertFalse(ContactStore.sentFromHere(event("ANDROID-abc", CoTSource.takServer("HQ"))))
        assertFalse(ContactStore.sentFromHere(event("MESHTASTIC-1", CoTSource.mesh("Meshtastic"))))
        assertFalse(ContactStore.sentFromHere(event("ANDROID-abc")))
    }
}
