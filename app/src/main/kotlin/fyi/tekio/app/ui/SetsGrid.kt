package fyi.tekio.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.DraftSet
import fyi.tekio.api.SetText
import fyi.tekio.api.problem
import kotlin.math.roundToInt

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

/** The log form's sets (RFC 0106): each goes into the log when it is ticked,
 *  and an unticked one can be dragged to another place by its number (RFC 0112).
 *  A ticked one is in the log and stays where it is; the others move around it. */
@Composable
fun TickedSets(
    lift: String, sets: List<DraftSet>, timed: Boolean,
    onType: (Int, SetText) -> Unit, onTick: (Int) -> Unit, onRemove: (Int) -> Unit, onMore: () -> Unit, onMove: (Int, Int) -> Unit,
) {
    val movable = sets.size > 1
    val first = if (movable) 36 else 28
    // The row in hand and how far it has been carried.
    var held by remember { mutableStateOf<String?>(null) }
    var carried by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(1) }
    val from = sets.indexOfFirst { it.id == held }
    val to = if (from < 0) -1 else (from + (carried / rowHeight).roundToInt()).coerceIn(sets.indices)
    Column(Modifier.fillMaxWidth()) {
        Heads(timed, first, done = true)
        for ((i, s) in sets.withIndex()) key(s.id) {
            // The rows between where it was and where it is step aside. Let go,
            // they are already in their new places, so nothing slides back.
            val aside = when {
                from < 0 || i == from -> 0
                i in (from + 1)..to -> -rowHeight
                i in to until from -> rowHeight
                else -> 0
            }
            val shift by animateFloatAsState(aside.toFloat(), if (from < 0) snap() else spring(stiffness = 900f), label = "set")
            Row(
                Modifier.onSizeChanged { rowHeight = it.height }.zIndex(if (i == from) 1f else 0f)
                    .graphicsLayer { translationY = if (i == from) carried else shift }
                    .then(if (i == from) Modifier.background(Ink.card) else Modifier).padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap,
            ) {
                if (movable && !s.ticked) {
                    val drop by rememberUpdatedState { if (from >= 0 && to != from) onMove(from, to) }
                    Grip(i, onHold = { held = s.id; carried = 0f }, onCarry = { carried += it }, onDrop = { put ->
                        if (put) drop()
                        held = null
                    })
                } else Number(i, Modifier.width(first.dp))
                Numbers(lift, i, s.text, timed, readOnly = s.ticked) { onType(i, it) }
                Done(i, s, s.text.filled(timed)) { onTick(i) }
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
    Text(
        "+ Add set", style = type(11, weight = FontWeight.SemiBold).copy(textDecoration = TextDecoration.Underline),
        modifier = Modifier.padding(top = 4.dp).clickable(role = Role.Button, onClick = onMore),
    )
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

/** A row's number, held for a moment and then dragged. The short hold keeps a
 *  scroll that starts here a scroll. */
@Composable
private fun Grip(i: Int, onHold: () -> Unit, onCarry: (Float) -> Unit, onDrop: (Boolean) -> Unit) {
    val touch = LocalViewConfiguration.current
    val quick = remember(touch) { object : ViewConfiguration by touch { override val longPressTimeoutMillis = 200L } }
    CompositionLocalProvider(LocalViewConfiguration provides quick) {
        Row(
            Modifier.size(36.dp, 32.dp).semantics { contentDescription = "Move set ${i + 1}" }.pointerInput(Unit) {
                detectDragGesturesAfterLongPress({ onHold() }, { onDrop(true) }, { onDrop(false) }) { change, by ->
                    change.consume()
                    onCarry(by.y)
                }
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        ) {
            Icon(Glyph.Drag, 12.dp, Ink.label)
            Text("${i + 1}", style = type(11, Ink.label))
        }
    }
}

/** A quiet control at the end of a row. */
@Composable
fun SmallGlyph(glyph: Glyph, says: String, onClick: () -> Unit) = Box(
    Modifier.size(28.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
    contentAlignment = Alignment.Center,
) { Icon(glyph, if (glyph == Glyph.Edit) 13.dp else 14.dp, Ink.label) }
