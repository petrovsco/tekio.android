package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Logged
import fyi.tekio.api.oneDecimal
import fyi.tekio.api.plain
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Viewed
import fyi.tekio.client.models.StartRows
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// The pieces every capture is built from (design-system §8). A capture never
// writes on a stray tap: something is picked or stepped, then one solid button
// commits it.

private val corner = RoundedCornerShape(3.dp)

/** A view for as long as it is on screen: read when it comes, and again after
 *  every write. */
@Composable
fun <T : Any> AppModel.shown(ask: Ask<T>): Viewed<T> {
    DisposableEffect(this, ask) {
        shows(ask)
        onDispose { leaves(ask) }
    }
    return viewed(ask)
}

/** A long list, a screenful at once and the rest over the next frames, so a
 *  tap or a keystroke never waits for hundreds of rows. */
@Composable
fun <T> ByFrames(items: List<T>, row: @Composable (Int, T) -> Unit) {
    var drawn by remember(items) { mutableIntStateOf(ROWS_A_FRAME) }
    LaunchedEffect(items) {
        while (drawn < items.size) {
            withFrameNanos { }
            drawn += ROWS_A_FRAME
        }
    }
    for (i in 0 until min(drawn, items.size)) row(i, items[i])
}

private const val ROWS_A_FRAME = 16

/** Said where a list or a chart has nothing to show. */
@Composable
fun Nothing(text: String) =
    Text(text, style = type(12, Ink.label, line = XS).copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))

/** Says which of a few is picked to whoever cannot see it. */
fun Modifier.selected(on: Boolean): Modifier = semantics { selected = on }

/** One of a few, wherever they wrap: the picked one is solid ink. */
@Composable
fun Pick(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    Box(
        modifier.background(if (on) Ink.primary else Ink.card, corner).clickable(role = Role.RadioButton, onClick = onClick).selected(on)
            .framed(if (on) Ink.primary else Ink.edge, corner).padding(horizontal = if (small) 8.dp else 10.dp, vertical = if (small) 3.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = type(if (small) 10 else 11, if (on) Ink.card else Ink.secondary, FontWeight.SemiBold)) }
}

/** A chip: solid ink commits, an outline only moves a value. */
@Composable
fun Chip(text: String, onClick: () -> Unit, solid: Boolean = false, enabled: Boolean = true) {
    Text(
        text, style = type(11, if (solid) Ink.card else Ink.primary, FontWeight.SemiBold),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .background(if (solid) Ink.primary else Ink.card, corner)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .framed(Ink.primary, corner).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** A small action beside what it acts on, one that fills something in or opens it. */
@Composable
fun ActChip(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Text(
    text, style = type(11, weight = FontWeight.SemiBold),
    modifier = modifier.background(Ink.card, corner).clickable(role = Role.Button, onClick = onClick)
        .framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 3.dp),
)

/** An action in words, underlined: the way to one more of something. */
@Composable
fun Underlined(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Text(
    text, style = type(11, weight = FontWeight.SemiBold).copy(textDecoration = TextDecoration.Underline),
    modifier = modifier.clickable(role = Role.Button, onClick = onClick),
)

/** The one commit of a sheet, across its foot. */
@Composable
fun FootButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    solid: Boolean = true,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    val ink = if (solid) Ink.card else Ink.primary
    Row(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).background(if (solid) Ink.primary else Ink.card, corner)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).framed(Ink.primary, corner).heightIn(min = 46.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        glyph?.let { Icon(it, 16.dp, ink) }
        Text(text, style = type(14, ink, FontWeight.Bold))
    }
}

/** One capture's own heading: what it captures, and where it stands. */
@Composable
fun CaptureLabel(label: String, meta: String) {
    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = type(10, weight = FontWeight.Bold, tracking = 0.1), modifier = Modifier.alignByBaseline())
        Text(meta, style = type(9, Ink.label), modifier = Modifier.alignByBaseline())
    }
}

/** A step's header inside a sheet: back to where it was opened from, what this
 *  is, and the way out of the whole sheet. The phone's own back goes one step
 *  back too, so it never throws a half-typed form away with the sheet. */
@Composable
fun StepHeader(title: String, onBack: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onBack)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.offset(x = (-12).dp).size(44.dp).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Back" },
            contentAlignment = Alignment.Center,
        ) { Icon(Glyph.ArrowRight, 18.dp, Ink.secondary, Modifier.rotate(180f)) }
        Text(title, style = Type.label(10, 0.12), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(x = (-12).dp).weight(1f))
        Box(
            Modifier.size(44.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
            contentAlignment = Alignment.CenterEnd,
        ) { Icon(Glyph.Close, 18.dp, Ink.secondary) }
    }
}

/** A capture needs the logs' own rows: what it starts from, and what is there
 *  to correct. Until they are here it says so, never "no entries yet". */
@Composable
fun WithRows(model: AppModel, content: @Composable (StartRows) -> Unit) {
    val rows = model.rows
    when {
        rows != null -> content(rows)
        model.rowsFailed -> ReadFailed("Your log", model::readRows, Modifier.padding(vertical = 8.dp))
        else -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { Spinner(18.dp, Ink.label) }
    }
}

/** What was just logged, and what Undo would delete. */
data class Saved(val text: String, val undo: Logged<*>? = null)

/** How long "… saved · Undo" stays up after a log. */
private const val SAVED_NOTE_MS = 6000L

/** The last thing logged from a sheet, for as long as it can be undone there. */
@Composable
fun rememberSaved(): MutableState<Saved?> {
    val saved = remember { mutableStateOf<Saved?>(null) }
    LaunchedEffect(saved.value) {
        if (saved.value != null) {
            delay(SAVED_NOTE_MS)
            saved.value = null
        }
    }
    return saved
}

@Composable
fun SavedNote(model: AppModel, note: Saved, onGone: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).background(Ink.primary, corner)
            .heightIn(min = 44.dp).padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(note.text, style = type(13, Ink.card), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        note.undo?.let { entry ->
            val undo = {
                onGone()
                model.write({ it.remove(entry) })
            }
            Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = undo).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text("Undo", style = type(13, Ink.card, FontWeight.Bold).copy(textDecoration = TextDecoration.Underline))
            }
        }
    }
}

/** Recent entries as small chips, tap to edit: a mistyped entry is fixed where
 *  it was typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Recent(entries: List<Pair<String, Logged<*>>>, onEdit: (Logged<*>) -> Unit) {
    if (entries.isEmpty()) return
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((text, entry) in entries) {
            Text(
                text, style = type(9, Ink.secondary),
                modifier = Modifier.clickable(onClickLabel = "Edit", role = Role.Button) { onEdit(entry) }
                    .framed(Ink.edge, corner).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

/** Past entries as full-width rows, tap to edit. */
@Composable
fun EntryList(title: String, entries: List<Pair<String, Logged<*>>>, onEdit: (Logged<*>) -> Unit) {
    if (entries.isEmpty()) return
    Column(Modifier.padding(top = 16.dp)) {
        Text(
            buildAnnotatedString {
                append("$title ")
                withStyle(SpanStyle(fontWeight = FontWeight.Normal, letterSpacing = type(10).letterSpacing)) { append("· tap to fix") }
            },
            style = Type.label(10, 0.12),
        )
        for ((text, entry) in entries) {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Edit", role = Role.Button) { onEdit(entry) }.heightIn(min = 43.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = type(13), modifier = Modifier.weight(1f))
                Icon(Glyph.Edit, 14.dp, Ink.label)
            }
            Hairline()
        }
    }
}

/**
 * A number stepped to today's value, then committed once: the numeral, ± chips
 * that only move it, and the solid confirm.
 *
 * @param initial the newest value on record, read once.
 * @param steps signed, in the value's own unit. The value stays on the grid of
 *   the smallest, so a tenth never becomes 0.30000000000000004.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StepperCapture(
    initial: Double,
    unit: String,
    steps: List<Double>,
    logLabel: (String) -> String,
    busy: Boolean,
    onLog: (Double) -> Unit,
    after: @Composable () -> Unit,
) {
    var value by rememberSaveable { mutableDoubleStateOf(initial) }
    val scale = 1 / steps.minOf(::abs)
    val shown = oneDecimal(value)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(shown, style = type(25, weight = FontWeight.Bold, tracking = -0.02), modifier = Modifier.alignByBaseline())
        Text(unit, style = type(11, Ink.secondary), modifier = Modifier.alignByBaseline())
    }
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (step in steps) {
            Chip(
                "${if (step > 0) "+" else "−"} ${plain(abs(step))}",
                { value = max(0.0, ((value + step) * scale).roundToLong() / scale) },
            )
        }
    }
    Box(Modifier.padding(top = 10.dp)) {
        Chip(if (busy) "Saving…" else logLabel(shown), { onLog(value) }, solid = true, enabled = !busy)
    }
    after()
}

/** A choice among a few, one line of boxes: the picked one's edge is 2 px ink. */
@Composable
fun <T> Choices(options: List<T>, picked: T, words: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) {
            val on = o == picked
            Box(
                Modifier.weight(1f).requiredHeight(48.dp)
                    .clickable(role = Role.RadioButton) { onPick(o) }.selected(on)
                    .framed(if (on) Ink.primary else Ink.edge, corner, if (on) 2.dp else 1.dp),
                contentAlignment = Alignment.Center,
            ) { Text(words(o), style = type(14, if (on) Ink.primary else Ink.secondary, FontWeight.SemiBold)) }
        }
    }
}
