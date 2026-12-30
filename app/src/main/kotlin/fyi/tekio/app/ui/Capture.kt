package fyi.tekio.app.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Logged
import fyi.tekio.api.oneDecimal
import fyi.tekio.api.plain
import fyi.tekio.app.AppModel
import fyi.tekio.client.models.StartRows
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

// The pieces every capture is built from (design-system §8). A capture never
// writes on a stray tap: something is picked or stepped, then one solid button
// commits it.

private val corner = RoundedCornerShape(3.dp)

/** Says which of a few is picked to whoever cannot see it. */
fun Modifier.selected(on: Boolean): Modifier = semantics { selected = on }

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

/** The one commit of a sheet, across its foot. */
@Composable
fun FootButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, glyph: Glyph? = null) {
    Row(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).background(Ink.primary, corner)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        glyph?.let { Icon(it, 16.dp, Ink.card) }
        Text(text, style = type(14, Ink.card, FontWeight.Bold))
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
 *  is, and the way out of the whole sheet. */
@Composable
fun StepHeader(title: String, onBack: () -> Unit, onClose: () -> Unit) {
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
