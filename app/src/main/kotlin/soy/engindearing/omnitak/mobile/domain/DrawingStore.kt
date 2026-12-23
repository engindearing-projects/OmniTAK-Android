package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import soy.engindearing.omnitak.mobile.data.Drawing

/**
 * In-memory roster of shapes on the map: the ones the operator has drawn, and the ones teammates draw
 * in ATAK, WebTAK or OmniTAK, which arrive from a TAK server ([receive]). Kept application-scoped so
 * screens observe reactively; persistence to DataStore is a follow-up once the format stabilizes.
 *
 * Written from the map screen and from every server's receive loop, so each change goes through
 * [MutableStateFlow.update], as [ContactStore]'s do.
 */
class DrawingStore {
    private val _drawings = MutableStateFlow<List<Drawing>>(emptyList())
    val drawings: StateFlow<List<Drawing>> = _drawings.asStateFlow()

    fun add(drawing: Drawing) {
        _drawings.update { it + drawing }
    }

    /**
     * Issue #76 — replace a drawing in place (rename / recolor / move).
     * Matched by [Drawing.id]; a no-op if the id isn't present so a stale
     * edit (drawing deleted underneath the open sheet) can't resurrect it.
     */
    fun update(drawing: Drawing) {
        _drawings.update { list -> list.map { if (it.id == drawing.id) drawing else it } }
    }

    /**
     * A shape from the team: added, or put in place of the one with its id (the CoT uid), where it is
     * redrawn. A teammate's change to one of this phone's own drawings keeps it this phone's own
     * ([Drawing.receivedFrom] stays null), so deleting it here still tells the team.
     */
    fun receive(drawing: Drawing) {
        _drawings.update { list ->
            val i = list.indexOfFirst { it.id == drawing.id }
            if (i < 0) {
                list + drawing
            } else {
                val own = list[i].receivedFrom == null
                list.toMutableList().apply { this[i] = if (own) drawing.copy(receivedFrom = null, serverId = null) else drawing }
            }
        }
    }

    /** Told of every uid [remove] is asked to take off, so nothing brings it back. */
    private val removeListeners = java.util.concurrent.CopyOnWriteArrayList<(String) -> Unit>()

    fun addRemoveListener(listener: (String) -> Unit) {
        removeListeners += listener
    }

    fun remove(id: String) {
        _drawings.update { list -> if (list.any { it.id == id }) list.filterNot { it.id == id } else list }
        removeListeners.forEach { it(id) }
    }

    fun clear() {
        _drawings.value = emptyList()
    }
}
