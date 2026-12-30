package fyi.tekio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fyi.tekio.app.Adaptation
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.app.Tab
import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.MuscleListRow
import fyi.tekio.client.models.SpectrumBand

// Adaptations, as the web's AdaptationsTab prints it (roadmap 031): Home names
// the gap, this says what it is made of and how to train it. The header, all four
// maps and the spectrum come in one answer, so switching asks for nothing.

@Composable
fun AdaptationsScreen(model: AppModel) {
    val (view, failed) = model.shown(Ask.Adaptations)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (failed) ReadFailed("Adaptations", { model.read(Ask.Adaptations) })
        if (view == null) return@Column
        Row(Modifier.fillMaxWidth()) {
            Text("LAST ${view.windowDays} DAYS", style = Type.label(9, 0.16), modifier = Modifier.weight(1f).alignByBaseline())
            Text(view.counts, style = type(11, Ink.secondary, tracking = 0.02), modifier = Modifier.alignByBaseline())
        }
        Text(
            view.title, style = type(19, weight = FontWeight.Bold, line = 1.25, tracking = -0.02),
            modifier = Modifier.padding(top = 4.dp).semantics { heading() },
        )
        if (view.zeroData) Row(Modifier.padding(top = 4.dp)) {
            Text("Nothing logged in the last ${view.windowDays} days. ", style = Type.sub)
            Text(
                "Log a session →", style = Type.sub.copy(color = Ink.accent, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.clickable(role = Role.Button) { model.go(Tab.Weights) },
            )
        } else Text(view.sub, style = Type.sub.merge(pretty), modifier = Modifier.padding(top = 4.dp))
        InMuscles(model, view)
        WholeBody(model, view)
    }
}

/** What a card holds, and beside it how it is counted. */
@Composable
private fun About(label: String, aside: String) = Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = Type.label(9, 0.14), modifier = Modifier.alignByBaseline())
    Text(aside, style = Type.note, modifier = Modifier.alignByBaseline())
}

/** The four that live in muscles: one map, and which of them it shows. It opens
 *  on hypertrophy, the picture closest to Home's. */
@Composable
private fun InMuscles(model: AppModel, view: AdaptationsView) = Card(Modifier.padding(top = 12.dp)) {
    var quality by rememberSaveable { mutableStateOf(Adaptation.Hypertrophy) }
    val map = quality.map!!(view)
    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 6.dp)) {
        About("MUSCLE-LINKED", "— ${map.shapeLine} · ${view.windowDays}-day window")
        val shape = RoundedCornerShape(3.dp)
        Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().height(IntrinsicSize.Min).framed(Ink.primary, shape).clip(RoundedCornerShape(2.dp))) {
            for ((i, q) in Adaptation.inMuscles.withIndex()) {
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.primary))
                val on = q == quality
                Box(
                    Modifier.weight(1f).background(if (on) Ink.primary else Ink.card).clickable(role = Role.Tab) { quality = q }.selected(on).padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(q.short, style = type(9, if (on) Ink.card else Ink.secondary, FontWeight.Bold, tracking = 0.06), maxLines = 1) }
            }
        }
        BodyMapView(map.zones, map.callouts, view.zeroData, onPick = { model.open(Sheet.Muscle(it)) })
        MapLegend(false, Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 4.dp).offset(y = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Ghost(Glyph.Info, "How to train it") { model.open(Sheet.HowTo(quality)) }
            Ghost(Glyph.List, "All muscles") { model.open(Sheet.Muscles(quality)) }
        }
    }
}

@Composable
private fun Ghost(glyph: Glyph, says: String, onClick: () -> Unit) = Btn(says, onClick, Modifier.padding(horizontal = 5.dp), tone = Tone.Ghost, small = true, glyph = glyph)

@Composable
private fun WholeBody(model: AppModel, view: AdaptationsView) = Card(Modifier.padding(top = 8.dp)) {
    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 6.dp)) {
        About("WHOLE-BODY", "— by effort duration · ${view.windowDays}-day window · tap a band")
        EffortSpectrum(view.spectrum) { model.open(Sheet.HowTo(it)) }
    }
}

// ── The effort spectrum ───────────────────────────────────────────────────

private const val WIDE = 336f
private const val TALL = 70f
private const val GAP = 8f
private const val BAND = (WIDE - 2 * GAP) / 3
private const val BAND_TOP = 13f
private const val BAND_TALL = 22f
private const val AXIS = 58f
private val lasts = listOf("SECONDS", "MINUTES", "HOURS")

/** The three whole-body qualities as regions of one axis, by how long the effort
 *  lasts, each filled by the stimulus ramp and edged in the accent when it is
 *  stale: a gap is an empty stretch of the axis (roadmap 031, doctrine P2). Its
 *  fills, edges and words come with the view. */
@Composable
private fun EffortSpectrum(bands: List<SpectrumBand>, onPick: (Adaptation) -> Unit) {
    val measurer = rememberTextMeasurer()
    Box(Modifier.fillMaxWidth().aspectRatio(WIDE / TALL)) {
        Canvas(Modifier.fillMaxSize()) {
            // In the web's own units; type is measured at the size it is drawn.
            val s = size.width / WIDE
            fun at(x: Float, y: Float) = Offset(x * s, y * s)
            fun words(text: String, x: Float, y: Float, units: Double, ink: androidx.compose.ui.graphics.Color, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) {
                fun sp(u: Double) = (u * s / density / fontScale).sp
                text(measurer, text, x * s, y * s, TextStyle(fontSize = sp(units), color = ink, fontWeight = weight, letterSpacing = sp(tracking)), Anchor.MIDDLE)
            }
            for ((i, q) in Adaptation.wholeBody.withIndex()) {
                val b = bands.find { it.key == q.band }
                val x = i * (BAND + GAP)
                val middle = x + BAND / 2
                words(q.short, middle, 8f, 8.0, Ink.primary, FontWeight.Bold, 0.8)
                val stale = b?.edge == SpectrumBand.Edge.ACCENT
                val corner = CornerRadius(2 * s)
                val box = Size((BAND - 1) * s, BAND_TALL * s)
                drawRoundRect(b?.step?.let { Ink.ramp[it] } ?: Ink.noData, at(x + 0.5f, BAND_TOP), box, corner)
                if (b == null || b.edge != SpectrumBand.Edge.NONE) {
                    drawRoundRect(if (stale) Ink.accent else Ink.edge, at(x + 0.5f, BAND_TOP), box, corner, Stroke((if (stale) 1.2f else 1f) * s))
                }
                words(b?.sub ?: "—", middle, BAND_TOP + BAND_TALL + 10, 7.5, Ink.secondary)
                // How many of the long sessions pushed the threshold: a count, never a band (roadmap 057).
                b?.threshold?.let { words(it, middle, BAND_TOP + BAND_TALL + 18, 7.0, Ink.label) }
                drawLine(Ink.outline, at(middle, AXIS - 2), at(middle, AXIS + 2), s)
                words(lasts[i], middle, AXIS + 10, 7.0, Ink.label, tracking = 1.0)
            }
            drawLine(Ink.outline, at(0f, AXIS), at(WIDE, AXIS), s)
            val tip = Path().apply {
                at(WIDE - 4, AXIS - 3).let { moveTo(it.x, it.y) }
                at(WIDE, AXIS).let { lineTo(it.x, it.y) }
                at(WIDE - 4, AXIS + 3).let { lineTo(it.x, it.y) }
            }
            drawPath(tip, Ink.outline, style = Stroke(s, cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxSize()) {
            for (q in Adaptation.wholeBody) Box(
                Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { onPick(q) }.semantics {
                    val b = bands.find { it.key == q.band }
                    contentDescription = listOfNotNull("${q.short} — how to train it", b?.sub, b?.threshold).joinToString(", ")
                },
            )
        }
    }
}

// ── The sheets ────────────────────────────────────────────────────────────

/** How one quality is trained, in the words that came with the screen. */
@Composable
fun HowToSheet(model: AppModel, quality: Adaptation) {
    val view = model.viewed(Ask.Adaptations).view ?: return
    val how = quality.how(view)
    BottomSheet("How to train ${how.title}", model::closeSheet) { close ->
        SheetHeader(close, eyebrow = "HOW TO TRAIN IT", title = how.title, sub = how.summary)
        Column(Modifier.padding(top = 12.dp).fillMaxWidth().framed(Ink.edge, RoundedCornerShape(3.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
            // The labels are as wide as the widest of them.
            Labelled(how.rows.map { it.label to it.value })
            Text(how.cue, style = Type.sub.copy(fontStyle = FontStyle.Italic).merge(pretty), modifier = Modifier.padding(top = 10.dp))
        }
        how.note?.let { Text(it, style = Type.sub.merge(pretty), modifier = Modifier.padding(top = 10.dp)) }
        Hairline(Modifier.padding(top = 12.dp), Ink.hairline)
        Text(view.howTo.principle, style = type(11, Ink.secondary, line = 1.4).merge(pretty), modifier = Modifier.padding(top = 10.dp))
        Text(view.howTo.credit, style = type(10, Ink.label, line = 1.4).merge(pretty), modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Labelled(rows: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for ((label, value) in rows) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label.uppercase(), style = Type.label(9, 0.1), modifier = Modifier.padding(top = 1.dp))
        Text(value, style = Type.body.copy(textAlign = TextAlign.End).merge(pretty), modifier = Modifier.weight(1f))
    }
}

/** Every muscle for one quality, worst first, the map's order with the muscles
 *  that earned no callout. A row opens the muscle. */
@Composable
fun MusclesSheet(model: AppModel, quality: Adaptation) {
    val view = model.viewed(Ask.Adaptations).view ?: return
    val list = quality.map?.invoke(view)?.list ?: return
    BottomSheet("${quality.short} — all muscles", model::closeSheet) { close ->
        SheetHeader(close, eyebrow = "ALL MUSCLES · WORST FIRST", title = quality.short, sub = list.sub)
        Hairline(Modifier.padding(top = 12.dp), Ink.hairline)
        for (r in list.rows) MuscleRow(r, list.target) { model.open(Sheet.Muscle(r.muscle)) }
        if (list.rows.isEmpty()) Nothing("No muscle groups yet.")
    }
}

@Composable
private fun MuscleRow(r: MuscleListRow, target: String, onPick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val shape = RoundedCornerShape(1.dp)
        Box(Modifier.size(10.dp).background(Ink.ramp[r.step], shape).framed(Ink.edge, shape))
        Text(r.muscle, style = type(12, weight = FontWeight.SemiBold, line = XS), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row {
            Text(r.value, style = type(12, line = XS))
            Text("/$target", style = type(12, Ink.label, line = XS))
        }
        Text(
            r.note, style = type(10, if (r.never) Ink.accent else Ink.secondary, if (r.never) FontWeight.SemiBold else FontWeight.Normal, align = TextAlign.End),
            modifier = Modifier.width(64.dp),
        )
    }
    Hairline(ink = Ink.hairline)
}
