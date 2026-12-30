package fyi.tekio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.syncStale
import fyi.tekio.api.syncWhen
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet
import fyi.tekio.app.SyncState
import fyi.tekio.app.Tab
import fyi.tekio.client.models.FoldTile
import fyi.tekio.client.models.GateColumn
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.QualityTile
import fyi.tekio.client.models.QualityView

// Home, as the web's HomeTab prints it: the whole five-second answer and
// nothing else. Every word and every state comes from GET /api/view/home; this
// file only lays them out in the SIGNAL language.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(model: AppModel) {
    val view = model.home
    PullToRefreshBox(
        isRefreshing = model.homeReading && view != null,
        onRefresh = model::readHome,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TEKIŌ", style = Type.wordmark, modifier = Modifier.weight(1f))
                SyncLine(model.sync, model::syncGarmin)
            }
            // Nothing is drawn from a guess: until the API answers, the header
            // alone; with no answer, the reason and a way to ask again.
            if (model.homeFailed) ReadFailed("Home", model::readHome, Modifier.padding(top = if (view == null) 16.dp else 0.dp, bottom = 12.dp))
            if (view != null) Home(view, model)
        }
    }
}

/** "Garmin · 08:02" beside the wordmark (RFC 0110): when Garmin last reached
 *  Tekiō, and a tap asks it again. Absent until Garmin has synced once. A day
 *  without a sync turns it to the accent, because the verdict below it is then
 *  reading yesterday's night. */
@Composable
private fun SyncLine(sync: SyncState, onAsk: () -> Unit) {
    val last = sync.last
    if (last == null && sync.failed == null) return
    val ink = when {
        sync.syncing -> Ink.primary
        sync.failed != null || syncStale(last!!) -> Ink.accent
        else -> Ink.secondary
    }
    Row(
        Modifier.clickable(enabled = !sync.syncing, onClickLabel = "Sync Garmin now", role = Role.Button, onClick = onAsk).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (sync.syncing) Spinner(13.dp, ink) else Icon(Glyph.Sync, 13.dp, ink)
        Text(if (sync.syncing) "Syncing Garmin…" else sync.failed ?: "Garmin · ${syncWhen(last!!)}", style = Type.meta.copy(color = ink))
    }
}

@Composable
private fun Home(view: HomeView, model: AppModel) {
    // The verdict: readiness gates the instruction; the sub names the gap.
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("TODAY", style = Type.label(9, 0.16))
        Spacer(Modifier.weight(1f))
        Text(view.readinessLabel, style = Type.meta)
    }
    Text(view.verdict.text, style = Type.verdict.merge(pretty))
    Text(view.verdict.sub, style = Type.sub.merge(pretty), modifier = Modifier.padding(top = 6.dp))

    ReadinessCard(view, { model.open(Sheet.Readiness) }, Modifier.padding(top = 12.dp))
    view.readiness.hint?.let {
        Text(it, style = type(10, Ink.label, line = 1.35).merge(pretty), modifier = Modifier.padding(top = 4.dp))
    }
    view.banner?.let { Banner(it) }
    Missing(view, onMuscle = { model.open(Sheet.Muscle(it)) }, onAdaptations = { model.go(Tab.Adaptations) })
    WholeBody(view, onOpen = { model.open(Sheet.Quality(QualityView.Quality.entries.first { q -> q.value == it.key.value }, it.name)) })
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        view.folds.forEach { Fold(it, { model.open(Sheet.Fold(it.kind)) }, Modifier.weight(1f)) }
    }
}

/** Bar tones on the readiness card; the held day's inversion remaps them. */
private fun tone(t: GateColumn.Tone, gated: Boolean): Color = when (t) {
    GateColumn.Tone.INK -> if (gated) Ink.card else Ink.primary
    GateColumn.Tone.MID -> if (gated) Ink.aside else Ink.ramp[2]
    GateColumn.Tone.ACCENT -> if (gated) Ink.card else Ink.accent
    GateColumn.Tone.OFF -> if (gated) Ink.aside else Ink.chrome
}

/** Systemic readiness. It inverts to ink when the day is held: the gate
 *  changes the instruction, never the facts. */
@Composable
private fun ReadinessCard(view: HomeView, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val card = view.readiness
    val gated = card.gated
    val shape = RoundedCornerShape(3.dp)
    val text = if (gated) Ink.card else Ink.primary
    val quiet = if (gated) Ink.aside else Ink.label
    val line = if (gated) Ink.invertLine else Ink.edge
    Column(
        modifier.fillMaxWidth().background(if (gated) Ink.primary else Ink.card, shape)
            .clickable(onClickLabel = "How readiness was read", role = Role.Button, onClick = onOpen).framed(Ink.primary, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Glyph.Heart, 13.dp, text)
            Text("SYSTEMIC READINESS", style = Type.label(10, 0.1).copy(color = text))
            card.method?.let { Text("· $it", style = Type.label(9, 0.1).copy(color = quiet)) }
            Spacer(Modifier.weight(1f))
            Text(card.band, style = type(13, text, FontWeight.Bold, tracking = 0.06))
            // Recovery is logged behind this tap: the card that raises "can I
            // push?" is where the input belongs (P1).
            Box(Modifier.size(15.dp).border(1.dp, line, RoundedCornerShape(2.dp)), contentAlignment = Alignment.Center) {
                Text("+", style = type(11, quiet, FontWeight.Bold, line = 1.0))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 8.dp)) {
            for (col in card.columns) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(col.label, style = type(9, quiet, tracking = 0.05), modifier = Modifier.padding(bottom = 3.dp))
                    Text(
                        col.`value`,
                        style = type(12, if (col.ask == true && !gated) Ink.accent else text, FontWeight.SemiBold, line = XS),
                    )
                    Box(Modifier.padding(top = 4.dp)) {
                        if (col.bar == GateColumn.Bar.GAUGE) ReadinessGauge(col.gauge?.let { Place(it.at, it.normal) }, inverted = gated)
                        else FillBar(col.pct ?: 0.0, tone(col.tone, gated), line)
                    }
                    col.note?.let { Text(it, style = type(10, quiet), modifier = Modifier.padding(top = 5.dp)) }
                }
            }
        }
        card.note?.let {
            Text(it, style = type(10, quiet), modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 7.dp))
        }
    }
}

/** An amount, 0–100: a 3 px track and its fill. */
@Composable
private fun FillBar(pct: Double, fill: Color, track: Color) {
    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
        val r = CornerRadius(2.dp.toPx())
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * (pct / 100).toFloat().coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(fill, size = Size(w, size.height), cornerRadius = r)
    }
}

/** The held day's banner. */
@Composable
private fun Banner(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).background(Ink.primary, RoundedCornerShape(3.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(Glyph.Pause, 13.dp, Ink.card)
        Text(text, style = type(11, Ink.card, line = 1.3).merge(pretty))
    }
}

@Composable
private fun SectionLabel(label: String, aside: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Type.label(9, 0.14))
        Text(aside, style = Type.note)
    }
}

/** What is missing is the map: the ranked callouts on the body are the list.
 *  Under it, the seven qualities by name, the untouched ones in the accent. */
@Composable
private fun Missing(view: HomeView, onMuscle: (String) -> Unit, onAdaptations: () -> Unit) {
    val planned = view.plan?.reached.orEmpty().toSet()
    Card(Modifier.padding(top = 8.dp)) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp)) {
            SectionLabel("WHAT IS MISSING", "— ranked on the body · worst first")
            BodyMapView(view.map.zones, view.map.callouts, view.zeroData, Modifier.padding(top = 2.dp), planned, onPick = onMuscle)
            MapLegend(planned.isNotEmpty(), Modifier.padding(top = 4.dp))
            // The day's plan is a layer (RFC 0098): the fill, the callouts, the
            // verdict and the line below stay logged work only.
            view.plan?.let {
                Text(it.line, style = type(11, Ink.secondary, line = 1.35).merge(pretty), modifier = Modifier.padding(top = 4.dp))
            }
            val q = view.qualities
            val line = buildAnnotatedString {
                if (q.line != null) {
                    withStyle(SpanStyle(color = if (view.zeroData) Ink.secondary else Ink.primary)) { append(q.line) }
                } else {
                    q.untouched?.let {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append("Untouched: ")
                            withStyle(SpanStyle(color = Ink.accent)) { append(it) }
                            append(".")
                        }
                    }
                    if (q.untouched != null && q.short != null) append(" ")
                    q.short?.let {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Short:") }
                        withStyle(SpanStyle(color = Ink.secondary)) { append(" $it.") }
                    }
                }
            }
            Text(line, style = Type.body.merge(pretty), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        }
        Door(onAdaptations)
    }
}

/** Out of the read and into what to do about it (0064). */
@Composable
private fun Door(onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.edge))
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("What to do about it", style = type(10, Ink.secondary), modifier = Modifier.weight(1f))
        Text("ADAPTATIONS", style = Type.label(9, 0.06))
        Icon(Glyph.ArrowRight, 12.dp, Ink.secondary)
    }
}

private fun tileFill(step: Int?): Color = if (step == null) Ink.card else Ink.ramp[step]
private fun tileEdge(edge: QualityTile.Edge): Color = when (edge) {
    QualityTile.Edge.BLANK -> Ink.edge
    QualityTile.Edge.ACCENT -> Ink.accent
    QualityTile.Edge.RAMP -> Ink.ramp[1]
    QualityTile.Edge.INK -> Ink.ramp[3]
}

/** The whole-body qualities: one state each, all cardio. */
@Composable
private fun WholeBody(view: HomeView, onOpen: (QualityTile) -> Unit) {
    Card(Modifier.padding(top = 8.dp)) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 8.dp)) {
            SectionLabel("WHOLE-BODY QUALITIES", "— all cardio · fill = ${view.windowDays} d coverage")
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in view.wholeBody) {
                    Column(
                        Modifier.weight(1f).clickable(onClickLabel = t.label, role = Role.Button) { onOpen(t) }.framed(Ink.edge, RoundedCornerShape(4.dp)).padding(start = 5.dp, end = 5.dp, top = 4.dp, bottom = 5.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Canvas(Modifier.size(8.dp)) {
                                val r = CornerRadius(1.dp.toPx())
                                val inset = 0.5.dp.toPx()
                                val s = Size(size.width - 2 * inset, size.height - 2 * inset)
                                drawRoundRect(tileFill(t.step), Offset(inset, inset), s, r)
                                drawRoundRect(tileEdge(t.edge), Offset(inset, inset), s, r, style = Stroke(1.dp.toPx()))
                            }
                            Text(t.name, style = type(9, weight = FontWeight.Bold, tracking = 0.02))
                        }
                        Text(t.note, style = type(9, Ink.secondary), modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

/** Body weight and blood, folded into Home as stats. */
@Composable
private fun Fold(t: FoldTile, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    Column(
        modifier.background(Ink.card, shape).clickable(role = Role.Button, onClick = onOpen)
            .framed(Ink.edge, shape).padding(start = 7.dp, end = 7.dp, top = 4.dp, bottom = 5.dp),
    ) {
        Text(t.label, style = type(8, Ink.label, tracking = 0.08))
        Text(t.`value`, style = type(13, weight = FontWeight.Bold), modifier = Modifier.padding(top = 1.dp))
        Text(t.note, style = type(8, if (t.accent) Ink.accent else Ink.label))
    }
}
