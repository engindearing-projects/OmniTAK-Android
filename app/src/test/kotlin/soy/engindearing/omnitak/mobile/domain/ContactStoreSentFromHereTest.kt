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

    private fun event(uid: String, source: CoTSource? = null, ownedHere: Boolean = false) =
        CoTEvent(uid = uid, type = "a-f-G-U-C", lat = 38.9, lon = -77.0, source = source, ownedHere = ownedHere)

    @Test fun a_marker_made_here_was_sent_from_here() {
        assertTrue(ContactStore.sentFromHere(event("local-1765900000000", CoTSource.LOCAL, ownedHere = true)))
    }

    @Test fun a_teammate_s_marker_was_not_even_with_a_local_uid() {
        assertFalse(ContactStore.sentFromHere(event("local-1765900000000", CoTSource.takServer("HQ"))))
        assertFalse(ContactStore.sentFromHere(event("ANDROID-abc", CoTSource.takServer("HQ"))))
        assertFalse(ContactStore.sentFromHere(event("MESHTASTIC-1", CoTSource.mesh("Meshtastic"))))
    }

    @Test fun a_teammate_s_marker_edited_here_stays_theirs() {
        val store = ContactStore()
        store.ingest(event("local-1", CoTSource.takServer("HQ")))
        store.ingest(event("local-1", CoTSource.LOCAL))
        assertFalse(ContactStore.sentFromHere(store.contacts.value.getValue("local-1")))
    }

    @Test fun the_server_s_echo_of_a_marker_made_here_keeps_it_this_phone_s() {
        val store = ContactStore()
        store.ingest(event("local-1", CoTSource.LOCAL, ownedHere = true))
        store.ingest(event("local-1", CoTSource.takServer("HQ")))
        assertTrue(ContactStore.sentFromHere(store.contacts.value.getValue("local-1")))
    }

    @Test fun markers_saved_by_an_older_version_are_still_this_phone_s() {
        val old = listOf(
            event("local-1", CoTSource.LOCAL),
            event("local-2"),
            event("local-3", CoTSource.takServer("HQ")),
        )
        assertTrue(LocalMarkerStore.markOwned(old).map { ContactStore.sentFromHere(it) } == listOf(true, true, false))
    }
}
