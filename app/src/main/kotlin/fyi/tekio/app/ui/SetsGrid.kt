package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fyi.tekio.api.DraftSet
import fyi.tekio.api.SetText
import fyi.tekio.api.problem

/** The tighter of the two 9 px section labels (§5). */
val MicroLabel = Type.label(9, 0.10)

private val gap = Arrangement.spacedBy(6.dp)

/** A lift's sets as a plain form, saved as a whole. */
@Composable
fun SetsGrid(lift: String, sets: List<SetText>, timed: Boolean, onChange: (List<SetText>) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Heads(timed, first = 28, done = false)
        for ((i, s) in sets.withIndex()) {
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                Number(i, Modifier.width(28.dp))
                Numbers(lift, i, s, timed) { to -> onChange(sets.mapIndexed { j, x -> if (j == i) to else x }) }
                Box(Modifier.width(28.dp)) {
                    if (sets.size > 1) SmallGlyph(Glyph.Trash, "Remove set ${i + 1}") { onChange(sets.filterIndexed { j, _ -> j != i }) }
                }
            }
        }
        // The next set starts from the last one's load; its reps are today's to say.
        Foot(sets, timed) { onChange(sets + SetText(sets.lastOrNull()?.weight.orEmpty())) }
    }
}

/** A lift's sets, each of which can be dragged to another place by its number
 *  (RFC 0112). A ticked one is in the log and stays where it is; the others move
 *  around it.
 *
 *  @param onTick puts a set into the log or takes it out (RFC 0106); without it
 *    the sets are only typed. */
@Composable
fun MovableSets(
    lift: String, sets: List<DraftSet>, timed: Boolean,
    onType: (Int, SetText) -> Unit, onRemove: (Int) -> Unit, onMore: () -> Unit, onMove: (Int, Int) -> Unit, onTick: ((Int) -> Unit)? = null,
) {
    val movable = sets.size > 1
    val first = if (movable) 36 else 28
    val carrying = remember { Carrying() }
    val ids = sets.map { it.id }
    val at = carrying.places(ids)
    Column(Modifier.fillMaxWidth()) {
        Heads(timed, first, done = onTick != null)
        for ((i, s) in sets.withIndex()) key(s.id) {
            Row(
                Modifier.onSizeChanged { carrying.step = it.height }.carried(carrying, at, i)
                    .then(if (i == at.from) Modifier.background(Ink.card) else Modifier).padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap,
            ) {
                if (movable && !s.ticked) {
                    Grip("Move set ${i + 1}", carrying, ids, i, onMove, Modifier.size(36.dp, 32.dp)) {
                        Icon(Glyph.Drag, 12.dp, Ink.label)
                        Text("${i + 1}", style = type(11, Ink.label))
                    }
                } else Number(i, Modifier.width(first.dp))
                Numbers(lift, i, s.text, timed, readOnly = s.ticked) { onType(i, it) }
                if (onTick != null) Done(i, s, s.text.filled(timed)) { onTick(i) }
                Box(Modifier.width(28.dp)) {
                    if (movable && !s.ticked) SmallGlyph(Glyph.Trash, "Remove set ${i + 1}") { onRemove(i) }
                }
            }
        }
        Foot(sets.map { it.text }, timed, onMore)
    }
}

@Composable
private fun Heads(timed: Boolean, first: Int, done: Boolean) = Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = gap) {
    Text("#", style = MicroLabel, modifier = Modifier.width(first.dp))
    Text(if (timed) "ADDED KG" else "WEIGHT KG", style = MicroLabel, modifier = Modifier.weight(1f))
    Text(if (timed) "SECONDS" else "REPS", style = MicroLabel, modifier = Modifier.weight(1f))
    if (done) Text("DONE", style = MicroLabel, softWrap = false, modifier = Modifier.width(32.dp))
    Box(Modifier.width(28.dp))
}

@Composable
private fun Number(i: Int, modifier: Modifier) =
    Text("${i + 1}", style = type(11, Ink.label, align = TextAlign.Center), modifier = modifier)

/** The two typed columns: weight and reps, or on a hold its added load and seconds (RFC 0107). */
@Composable
private fun RowScope.Numbers(
    lift: String, i: Int, s: SetText, timed: Boolean, readOnly: Boolean = false, onChange: (SetText) -> Unit,
) {
    Field(
        "$lift, set ${i + 1} ${if (timed) "added kg" else "weight"}", s.weight, { onChange(s.copy(weight = it)) },
        Modifier.weight(1f), bare = true, placeholder = if (timed) "0" else "60", keyboardType = KeyboardType.Decimal, readOnly = readOnly,
    )
    Field(
        "$lift, set ${i + 1} ${if (timed) "seconds" else "reps"}", s.count, { onChange(s.copy(count = it)) },
        Modifier.weight(1f), bare = true, placeholder = if (timed) "30" else "10", keyboardType = KeyboardType.Number, readOnly = readOnly,
    )
}

/** What is wrong with the sets, and the way to one more. */
@Composable
private fun Foot(sets: List<SetText>, timed: Boolean, onMore: () -> Unit) {
    sets.problem(timed)?.let {
        Text(it, style = type(11, Ink.accent, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
    Underlined("+ Add set", Modifier.padding(top = 4.dp), onMore)
}

/** Puts a set into the log and takes it out again. Never disabled: a tap on a
 *  row not filled in yet says what is missing. It is drawn 32 and takes a
 *  touch over 44. */
@Composable
private fun Done(i: Int, s: DraftSet, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(3.dp)
    val ink = if (s.ticked) Ink.card else Ink.label
    val saving = s.ticked != s.logged
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.requiredSize(44.dp).clickable(interactionSource = null, indication = null, role = Role.Checkbox, onClick = onClick).semantics {
                contentDescription = when {
                    saving -> "Set ${i + 1} saving"
                    s.ticked -> "Set ${i + 1} saved. Tap to take it out of the log"
                    else -> "Save set ${i + 1}"
                }
                toggleableState = ToggleableState(s.ticked)
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(32.dp).alpha(if (s.ticked || filled) 1f else 0.4f).background(if (s.ticked) Ink.primary else Ink.card, shape)
                    .framed(if (s.ticked) Ink.primary else Ink.edge, shape),
                contentAlignment = Alignment.Center,
            ) { if (saving) Spinner(14.dp, ink) else Icon(Glyph.Check, 14.dp, ink) }
        }
    }
}

/** A quiet control at the end of a row. */
@Composable
fun SmallGlyph(glyph: Glyph, says: String, onClick: () -> Unit) = Box(
    Modifier.size(28.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
    contentAlignment = Alignment.Center,
) { Icon(glyph, if (glyph == Glyph.Edit) 13.dp else 14.dp, Ink.label) }
