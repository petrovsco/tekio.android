package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** Shown before the rest is asked for. */
private const val PREVIEW = 3

/** A log longer than this can be narrowed by date and by kind. */
private const val FILTER_AT = 30

private data class Narrowed(val from: String? = null, val to: String? = null, val kind: String? = null)

/** What was logged, newest first: a few, then all of it on a tap.
 *
 *  @param kindLabel what a kind is called here: "Exercise", "Type".
 *  @param row draws an entry; it is told when it is the last. */
@Composable
fun <T> HistoryList(
    items: List<T>,
    day: (T) -> String,
    kinds: List<String>,
    kindLabel: String,
    ofKind: (T, String) -> Boolean,
    row: @Composable (T, Boolean) -> Unit,
) {
    if (items.isEmpty()) return Nothing("No entries yet")
    var open by remember { mutableStateOf(false) }
    var only by remember { mutableStateOf(Narrowed()) }
    val visible = remember(items, open, only) {
        if (!open) items.take(PREVIEW)
        else items.filter { i ->
            day(i).let { (only.from == null || it >= only.from!!) && (only.to == null || it <= only.to!!) } && (only.kind == null || ofKind(i, only.kind!!))
        }
    }
    val narrowed = only != Narrowed()
    if (open && items.size > FILTER_AT) {
        Column(
            Modifier.padding(bottom = 12.dp).fillMaxWidth().background(Ink.hairline, RoundedCornerShape(3.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("From", only.from, { only = only.copy(from = it) }, Modifier.weight(1f))
                DateField("To", only.to, { only = only.copy(to = it) }, Modifier.weight(1f))
            }
            if (kinds.isNotEmpty()) {
                SelectField(kindLabel, only.kind, listOf(null) + kinds, { it ?: "All ${kindLabel}s" }, { only = only.copy(kind = it) })
            }
            if (narrowed) {
                Text(
                    "Clear filters", style = type(11, weight = FontWeight.SemiBold).copy(textDecoration = TextDecoration.Underline),
                    modifier = Modifier.clickable(role = Role.Button) { only = Narrowed() },
                )
            }
        }
        if (narrowed) Text("Showing ${visible.size} of ${items.size}", style = type(11, Ink.label), modifier = Modifier.padding(bottom = 8.dp))
    }
    if (visible.isEmpty()) Nothing("No results match the filters")
    ByFrames(visible) { i, item -> row(item, i == visible.lastIndex) }
    if (!open && items.size > PREVIEW) {
        More("Show ${items.size - PREVIEW} more", Glyph.ChevronDown, Ink.primary, Modifier.padding(top = 8.dp), 8) { open = true }
    }
    if (open) {
        More("Show less", Glyph.ChevronUp, Ink.secondary, Modifier.padding(top = 12.dp), 6) {
            open = false
            only = Narrowed()
        }
    }
}

@Composable
private fun More(text: String, glyph: Glyph, ink: androidx.compose.ui.graphics.Color, modifier: Modifier, tall: Int, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).framed(Ink.edge, RoundedCornerShape(3.dp)).padding(vertical = tall.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
) {
    Text(text, style = type(11, ink, FontWeight.SemiBold))
    Icon(glyph, 13.dp, ink)
}

/** A history row's day, and what can be done to it. Deleting asks first. */
@Composable
fun RowActions(day: String, onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    var asks by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(day, style = type(11, Ink.label))
        SmallGlyph(Glyph.Edit, "Edit", onEdit)
        if (!asks) SmallGlyph(Glyph.Trash, "Delete") { asks = true }
        else YesNo({ asks = false; onDelete() }, { asks = false })
    }
}

@Composable
fun YesNo(onYes: () -> Unit, onNo: () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    for ((text, tap) in listOf("Yes" to onYes, "No" to onNo)) {
        val solid = text == "Yes"
        Box(
            Modifier.background(if (solid) Ink.primary else Ink.card, RoundedCornerShape(3.dp)).clickable(role = Role.Button, onClick = tap)
                .framed(Ink.primary, RoundedCornerShape(3.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
        ) { Text(text, style = type(11, if (solid) Ink.card else Ink.primary, FontWeight.SemiBold)) }
    }
}
