package soy.engindearing.omnitak.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.Drawing
import soy.engindearing.omnitak.mobile.data.DrawingKind

/**
 * Issue #76 — DrawingStore edit/delete used by the drawing edit sheet and the
 * move overlay.
 */
class DrawingStoreTest {

    private fun line(id: String) =
        Drawing(id = id, kind = DrawingKind.LINE, points = listOf(0.0 to 0.0, 1.0 to 1.0))

    @Test fun add_then_update_replaces_in_place() {
        val store = DrawingStore()
        store.add(line("d1"))
        store.update(line("d1").copy(name = "Alpha", colorHex = "#FF0000"))
        val list = store.drawings.value
        assertEquals(1, list.size)
        assertEquals("Alpha", list[0].name)
        assertEquals("#FF0000", list[0].colorHex)
    }

    @Test fun update_preserves_order() {
        val store = DrawingStore()
        store.add(line("a"))
        store.add(line("b"))
        store.add(line("c"))
        store.update(line("b").copy(name = "edited"))
        val ids = store.drawings.value.map { it.id }
        assertEquals(listOf("a", "b", "c"), ids)
        assertEquals("edited", store.drawings.value[1].name)
    }

    @Test fun update_unknown_id_is_noop() {
        val store = DrawingStore()
        store.add(line("a"))
        store.update(line("ghost").copy(name = "should-not-appear"))
        val list = store.drawings.value
        assertEquals(1, list.size)
        assertEquals("a", list[0].id)
        assertEquals("", list[0].name)
    }

    @Test fun remove_drops_only_matching_id() {
        val store = DrawingStore()
        store.add(line("a"))
        store.add(line("b"))
        store.remove("a")
        assertEquals(listOf("b"), store.drawings.value.map { it.id })
    }

    // A shape from the team, as ServerManager hands it over.
    private fun received(id: String, name: String = "") = line(id).copy(name = name, receivedFrom = "HQ")

    @Test fun receive_adds_a_shape_from_the_team() {
        val store = DrawingStore()
        store.add(line("mine"))
        store.receive(received("theirs"))
        assertEquals(listOf("mine", "theirs"), store.drawings.value.map { it.id })
        assertEquals("HQ", store.drawings.value[1].receivedFrom)
    }

    @Test fun receive_redraws_a_shape_in_place_when_it_comes_again() {
        val store = DrawingStore()
        store.receive(received("a"))
        store.receive(received("b"))
        store.receive(received("a", name = "moved").copy(points = listOf(5.0 to 5.0, 6.0 to 6.0)))
        val list = store.drawings.value
        assertEquals(listOf("a", "b"), list.map { it.id })
        assertEquals("moved", list[0].name)
        assertEquals(listOf(5.0 to 5.0, 6.0 to 6.0), list[0].points)
    }

    @Test fun a_teammate_s_change_to_an_own_drawing_keeps_it_own() {
        val store = DrawingStore()
        store.add(line("mine"))
        store.receive(received("mine", name = "renamed by a teammate"))
        val d = store.drawings.value.single()
        assertEquals("renamed by a teammate", d.name)
        assertNull(d.receivedFrom)
    }

    @Test fun remove_of_an_unknown_id_changes_nothing() {
        val store = DrawingStore()
        store.add(line("a"))
        val before = store.drawings.value
        store.remove("ghost")
        assertSame(before, store.drawings.value)
    }
}
