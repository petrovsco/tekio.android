package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.MuscleDimension
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.MuscleViewVerdict.Standing
import fyi.tekio.client.models.MuscleViewWeeks
import fyi.tekio.client.models.MuscleWeek
import fyi.tekio.client.models.QualityMixItem
import kotlin.math.max
import kotlin.math.roundToInt

/** What a tap on the body map opens: one muscle's verdict, its two dimensions,
 *  its weeks, what fed it and its mix of qualities. Sets are logged from here
 *  in steps (RFC 0100): which exercise, then its sets. A save lands back on the
 *  exercises, ready for the next one. */
@Composable
fun MuscleSheet(model: AppModel, sheet: Sheet.Muscle) {
    val ask = Ask.Muscle(sheet.name)
    val (view, failed) = model.shown(ask)
    // Asked for with the read, so the exercises are there by the time they are opened.
    model.shown(Ask.MuscleLifts(sheet.name))
    model.shown(Ask.Lifts)
    var picking by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<LiftDraft?>(null) }
    var saved by rememberSaved()
    val lift = draft
    // Each step is a sheet of its own: its scroll and its height start afresh.
    key(picking, lift) {
        when {
            lift != null -> LogSets(model, sheet.name, lift, onBack = { draft = null }) {
                saved = it
                draft = null
            }
            picking -> PickLift(model, sheet.name, saved, onUndone = { saved = null }, onBack = { picking = false }) { draft = it }
            else -> BottomSheet(
                sheet.name, model::closeSheet,
                footer = {
                    saved?.let { SavedNote(model, it) { saved = null } }
                    FootButton("Log sets for ${sheet.name}", { picking = true }, glyph = Glyph.Plus)
                },
            ) { close ->
                SheetHeader(close, title = sheet.name)
                if (view != null) Readout(view)
                else if (failed) ReadFailed(sheet.name, { model.read(ask) }, Modifier.padding(top = 4.dp, bottom = 12.dp))
            }
        }
    }
}

/** The verdict's mark: a ring for work to do, a pause, a dash, a tick. */
private val marks = mapOf(
    Standing.UNTRAINED to Glyph.Ring, Standing.GAP to Glyph.Ring, Standing.RECOVERING to Glyph.Pause,
    Standing.OVER to Glyph.Dash, Standing.CLOSE to Glyph.Tick,
)

private val frame = RoundedCornerShape(3.dp)

@Composable
private fun Readout(view: MuscleView) {
    // The one-line verdict: both dimensions at once.
    val verdict = view.verdict
    val asks = verdict.standing == Standing.UNTRAINED || verdict.standing == Standing.GAP
    val ink = if (asks) Ink.card else Ink.primary
    Column(
        Modifier.padding(top = 8.dp).fillMaxWidth().background(if (asks) Ink.primary else Ink.card, frame)
            .framed(Ink.primary, frame).padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(marks.getValue(verdict.standing), 15.dp, ink)
            Text(verdict.text, style = type(15, ink, FontWeight.Bold, tracking = -0.01))
        }
        Text(verdict.sub, style = type(11, ink.copy(alpha = 0.82f), line = 1.35).merge(pretty), modifier = Modifier.padding(top = 4.dp))
    }
    Row(Modifier.padding(top = 10.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dimension("STIMULUS", view.stimulus, Modifier.weight(1f).fillMaxHeight())
        Dimension("RECOVERY", view.recovery, Modifier.weight(1f).fillMaxHeight())
    }
    Weeks(view.weeks)

    // Which exercises fed it, in the window.
    Text("WHAT FED IT", style = Type.label(8, 0.12), modifier = Modifier.padding(top = 10.dp, bottom = 5.dp))
    if (view.fedBy.isEmpty()) Text(view.fedByNone, style = type(11, Ink.secondary))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (f in view.fedBy) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(f.exercise, style = type(12, weight = FontWeight.SemiBold), modifier = Modifier.widthIn(max = 280.dp).alignByBaseline())
                // The dots between a name and its number stand on the line.
                Spacer(
                    Modifier.weight(1f).height(1.dp).alignBy { it.measuredHeight }.drawBehind {
                        drawLine(
                            Ink.chrome, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 1.dp.toPx())),
                        )
                    },
                )
                Text(f.sets, style = type(12, Ink.secondary), modifier = Modifier.alignByBaseline())
            }
        }
    }

    // The four muscle-linked qualities, each count on its own target (P2, 064).
    Row(Modifier.padding(top = 10.dp, bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(view.mix.title, style = Type.label(8, 0.12), modifier = Modifier.alignByBaseline())
        Text("— of its own target", style = type(8, Ink.aside), modifier = Modifier.alignByBaseline())
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (q in view.mix.items) Quality(q, Modifier.weight(1f)) }
}

/** A share of a track, 0–100. */
@Composable
private fun Bar(pct: Double, height: Int, fill: Color, modifier: Modifier = Modifier) {
    val round = RoundedCornerShape(2.dp)
    Box(modifier.fillMaxWidth().height(height.dp).clip(round).background(Ink.edge)) {
        Box(Modifier.fillMaxWidth((pct / 100).toFloat().coerceIn(0f, 1f)).height(height.dp).background(fill, round))
    }
}

@Composable
private fun Dimension(label: String, d: MuscleDimension, modifier: Modifier) {
    Column(modifier.framed(Ink.edge, frame).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 9.dp)) {
        Text(label, style = Type.label(8, 0.12))
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.`value`, style = type(25, weight = FontWeight.Bold, tracking = -0.03), modifier = Modifier.alignByBaseline())
            Text(d.unit, style = type(11, Ink.secondary), modifier = Modifier.alignByBaseline())
        }
        Bar(d.pct, 5, Ink.primary, Modifier.padding(top = 5.dp))
        Text(d.note, style = type(9, Ink.label), modifier = Modifier.padding(top = 4.dp))
    }
}

/** Recent volume, week by week: history, not the fill's window. */
@Composable
private fun Weeks(weeks: MuscleViewWeeks) {
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().framed(Ink.edge, frame).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 9.dp)) {
        Row {
            Text(weeks.title, style = Type.label(8, 0.12), modifier = Modifier.weight(1f).alignByBaseline())
            Text(weeks.target, style = type(9, Ink.label), modifier = Modifier.alignByBaseline())
        }
        Row(Modifier.padding(top = 7.dp).height(54.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Bottom) {
            for (w in weeks.bars) {
                Column(
                    Modifier.weight(1f).height(54.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom),
                ) {
                    Text(w.`value`, style = type(9, if (w.tone == MuscleWeek.Tone.NONE) Ink.outline else Ink.primary, FontWeight.SemiBold))
                    // The bar gives way when the tallest week would push its number out.
                    Box(Modifier.weight(1f, fill = false).fillMaxWidth().height(max(2, (w.share * 40).roundToInt()).dp).background(weekInk(w.tone), RoundedCornerShape(1.dp)))
                    Text(w.label, style = type(8, Ink.aside))
                }
            }
        }
        Hairline(Modifier.padding(top = 2.dp))
    }
}

private fun weekInk(tone: MuscleWeek.Tone): Color = when (tone) {
    MuscleWeek.Tone.NONE -> Ink.edge
    MuscleWeek.Tone.UNDER -> Ink.ramp[2]
    MuscleWeek.Tone.MET -> Ink.primary
}

@Composable
private fun Quality(q: QualityMixItem, modifier: Modifier) {
    Column(
        modifier.framed(Ink.edge, RoundedCornerShape(2.dp)).padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            buildAnnotatedString {
                append(q.`value`)
                withStyle(SpanStyle(fontSize = type(8).fontSize, fontWeight = FontWeight.Normal, color = Ink.label)) { append(q.of) }
            },
            style = type(13, if (q.none) Ink.aside else Ink.primary, FontWeight.Bold),
        )
        Bar(q.pct, 3, Ink.ramp[q.step], Modifier.padding(top = 4.dp))
        Text(q.label, style = type(7, Ink.label, tracking = 0.04), maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}
