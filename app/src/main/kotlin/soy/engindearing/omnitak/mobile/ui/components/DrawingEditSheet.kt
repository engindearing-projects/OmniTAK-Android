package soy.engindearing.omnitak.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import soy.engindearing.omnitak.mobile.data.Drawing
import soy.engindearing.omnitak.mobile.data.DrawingKind
import soy.engindearing.omnitak.mobile.data.ShapeXml
import soy.engindearing.omnitak.mobile.i18n.Loc

/**
 * Issue #76 — edit / move / delete a placed drawing (parity with the marker
 * edit sheet). Opens when the operator taps a circle / line / polygon on the
 * map. A modal bottom sheet (never a side panel — the full-screen map is
 * sacred) lets them rename, recolor, start a move (drag-to-reposition on the
 * map), or delete the shape.
 *
 * "Move" dismisses the sheet and flips the caller into a drag mode; the actual
 * translation happens on the map surface so the operator sees the shape track
 * their finger.
 *
 * A shape from the team that is drawn here only as its outline (an ellipse or a
 * route, [editable] false) can't be changed or sent back; the sheet offers only
 * to take it off this map.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingEditSheet(
    drawing: Drawing,
    editable: Boolean = true,
    onApply: (Drawing) -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    /** Data Sync: the subscribed missions this drawing is in. */
    missionNames: List<String> = emptyList(),
    /** Data Sync: when non-null, "Add to mission…" (drawn on this phone, and a mission it may add to). */
    onAddToMission: (() -> Unit)? = null,
    /** Data Sync: when non-null, "Remove from mission…" (in a mission this phone may change). */
    onRemoveFromMission: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState()
    // Only what was changed here is held: the rest follows the drawing, so saving doesn't put back
    // what a teammate has changed since the sheet opened.
    var typedName by remember(drawing.id) { mutableStateOf<String?>(null) }
    var pickedColor by remember(drawing.id) { mutableStateOf<String?>(null) }
    val name = typedName ?: drawing.name
    val colorHex = pickedColor ?: drawing.colorHex

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1A1F2E),
    ) {
        // #222: fits a landscape phone only when fully expanded and the keyboard
        // is down; with the keyboard up the label field and the Save / Move /
        // Delete row sat behind it with no way to scroll to them.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                kindTitle(drawing),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            if (editable) Text(
                "${drawing.points.size} point${if (drawing.points.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                fontFamily = FontFamily.Monospace,
            )

            if (!editable) {
                if (drawing.name.isNotBlank()) {
                    Text(drawing.name, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                }
                Text(
                    "Drawn by a teammate and shown here as its outline, so it can't be edited on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }

            // -------- Name --------
            if (editable) TextField(
                value = name,
                onValueChange = { typedName = it },
                label = { Text("Label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // -------- Color --------
            if (editable) Text(
                "Color",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFF00E5FF),
            )
            if (editable) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DRAWING_PALETTE.forEach { hex ->
                    val selected = hex.equals(colorHex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.4f),
                                shape = CircleShape,
                            )
                            .clickable { pickedColor = hex },
                    )
                }
            }

            // -------- Actions --------
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                ) { Text("Delete", color = Color(0xFFFF3B30)) }
                if (editable) OutlinedButton(
                    onClick = {
                        // Persist any pending rename / recolor before handing
                        // off to the on-map move so edits aren't lost.
                        onApply(drawing.copy(name = name, colorHex = colorHex))
                        onMove()
                        onDismiss()
                    },
                ) {
                    Icon(
                        Icons.Filled.OpenWith,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("  Move", color = Color(0xFF00E5FF))
                }
                if (editable) Button(
                    onClick = {
                        onApply(drawing.copy(name = name, colorHex = colorHex))
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF34C759),
                        contentColor = Color.Black,
                    ),
                ) { Text("Save") }
            }

            // -------- Data Sync --------
            if (missionNames.isNotEmpty()) {
                Text(
                    Loc.t("mission.in", missionNames.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            if (onAddToMission != null || onRemoveFromMission != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    onAddToMission?.let { add ->
                        OutlinedButton(onClick = {
                            add()
                            onDismiss()
                        }) { Text(Loc.t("mission.add"), color = Color(0xFF00E5FF)) }
                    }
                    onRemoveFromMission?.let { remove ->
                        OutlinedButton(onClick = {
                            remove()
                            onDismiss()
                        }) { Text(Loc.t("mission.removeFrom"), color = Color(0xFFFF3B30)) }
                    }
                }
            }
        }
    }
}

/** What a drawing is, as the sheet's title and the map's messages name it. */
internal fun kindTitle(drawing: Drawing): String = when (ShapeXml.typeOf(drawing)) {
    ShapeXml.TYPE_RECTANGLE -> "Rectangle"
    ShapeXml.TYPE_ELLIPSE -> "Ellipse"
    ShapeXml.TYPE_ROUTE -> "Route"
    else -> when (drawing.kind) {
        DrawingKind.LINE -> "Line"
        DrawingKind.POLYGON -> "Polygon"
        DrawingKind.CIRCLE -> "Circle"
    }
}

/** Common tactical drawing colors. First entry matches the drawing default. */
private val DRAWING_PALETTE = listOf(
    "#4ADE80", // green (default)
    "#FFC107", // amber
    "#F44336", // red
    "#2196F3", // blue
    "#FFFFFF", // white
)
