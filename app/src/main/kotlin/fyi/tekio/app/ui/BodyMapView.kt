package fyi.tekio.app.ui

import android.graphics.Region as AndroidRegion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fyi.tekio.api.BodyMap
import fyi.tekio.client.models.MapCallout
import fyi.tekio.client.models.ZoneFill
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.floor
import kotlin.math.sqrt

// The "what is missing" map, as the web's GapMap draws it: the API's figure
// (api/spec/bodyMap.json) recoloured by the stimulus ramp, a white 45° hatch
// for muscles still recovering, and the ranked callouts the API names drawn
// onto it — the callouts ARE the missing list, worst first. Each zone's step
// and hatch arrive in the view: the phone draws, it does not decide.

private class Shapes(map: BodyMap) {
    private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()
    val mirror = Matrix().apply {
        values[Matrix.ScaleX] = map.mirror.scaleX.toFloat()
        values[Matrix.TranslateX] = map.mirror.translateX.toFloat()
    }
    private fun mirrored(p: Path) = Path().apply { addPath(p); transform(mirror) }

    val half = parse(map.half)
    val halfMirrored = mirrored(half)
    val silhouette = Path().apply { addPath(half); addPath(halfMirrored) }
    val abs = parse(map.absLines)

    /** Each zone as the map gives it: one side, where it is mirrored. */
    val own = (map.front + map.back).associateWith { parse(it.d) }

    /** Each zone's shape, both sides joined where it is mirrored. */
    val front = map.front.map { it to zonePath(it) }
    val back = map.back.map { it to zonePath(it) }
    private fun zonePath(z: BodyMap.Zone): Path {
        val p = own.getValue(z)
        return if (z.mirrored) Path().apply { addPath(p); addPath(mirrored(p)) } else p
    }
}

@Composable
fun BodyMapView(
    zones: List<ZoneFill>,
    callouts: List<MapCallout> = emptyList(),
    zeroData: Boolean = false,
    modifier: Modifier = Modifier,
    /** Muscles today's open plan would reach (RFC 0098): outlined, never filled. */
    planned: Set<String> = emptySet(),
    /** Muscles the entry being finished reaches: edged in ink, so a set that
     *  does not move a muscle's band still shows where it landed. */
    trained: Set<String> = emptySet(),
    /** Figures only, for the finish dialog's before and after side by side. */
    compact: Boolean = false,
    /** Opens a muscle: the one tapped, by its zone or its callout. */
    onPick: ((String) -> Unit)? = null,
) {
    val map = remember { BodyMap.load() }
    val shapes = remember(map) { Shapes(map) }
    val measurer = rememberTextMeasurer()
    val byMuscle = remember(zones) { zones.associateBy { it.muscle } }

    val placed = remember(map, callouts, zeroData) { if (zeroData) emptyList() else place(map, callouts) }
    val picker = remember(shapes) { Picker(map, shapes) }
    val pick by rememberUpdatedState(onPick)
    val taps = if (onPick == null) Modifier else Modifier.pointerInput(zones, placed) {
        detectTapGestures { at ->
            val s = size.width / map.viewBox[0].toFloat()
            val words = placed.map { it.words(measurer, density * fontScale) }
            picker.nearest(at / s, 1.dp.toPx() / s, placed, words)?.let { m -> pick?.invoke(byMuscle[m]?.pick ?: m) }
        }
    }
    val shownWidth = if (compact) COMPACT_WIDTH else map.viewBox[0]
    Canvas(
        modifier.fillMaxWidth().aspectRatio((shownWidth / map.viewBox[1]).toFloat())
            .semantics { contentDescription = "Muscle gap map" }.then(taps),
    ) {
        val s = size.width / shownWidth.toFloat()
        // Map units → pixels for type: the map scales, so its text does too.
        fun units(u: Double): TextUnit = (u * s / density / fontScale).sp

        // Shapes in the map's own units, scaled; type in pixels, at the
        // scaled place, so it is measured at the size it is drawn.
        val from = if (compact) COMPACT_FROM else 0f
        withTransform({
            scale(s, s, pivot = Offset.Zero)
            translate(-from, 0f)
        }) {
            figure(map, shapes, shapes.front, map.figures.front, byMuscle, planned, trained, abs = true)
            figure(map, shapes, shapes.back, map.figures.back, byMuscle, planned, trained, abs = false)
            leaders(placed)
        }
        val label = TextStyle(fontSize = units(7.0), color = Ink.label, letterSpacing = units(1.0))
        text(measurer, "FRONT", (117f - from) * s, 8f * s, label, Anchor.MIDDLE)
        text(measurer, "BACK", (215f - from) * s, 8f * s, label, Anchor.MIDDLE)
        for (p in placed) {
            val x = (if (p.left) 80f else 254f) * s
            val anchor = if (p.left) Anchor.END else Anchor.START
            val major = p.callout.rank != null
            text(
                measurer, p.callout.label, x, (p.labelY + 3f) * s,
                TextStyle(fontSize = units(9.0), color = if (major) Ink.accent else Ink.secondary, fontWeight = if (major) FontWeight.Bold else FontWeight.Normal),
                anchor,
            )
            text(measurer, p.callout.sub, x, (p.labelY + 13f) * s, TextStyle(fontSize = units(7.5), color = Ink.secondary), anchor)
        }
    }
}

private fun DrawScope.figure(
    map: BodyMap,
    shapes: Shapes,
    zones: List<Pair<BodyMap.Zone, Path>>,
    at: BodyMap.Offset,
    fills: Map<String, ZoneFill>,
    planned: Set<String>,
    trained: Set<String>,
    abs: Boolean,
) {
    val k = map.figures.scale.toFloat()
    withTransform({
        translate(at.x.toFloat(), at.y.toFloat())
        scale(k, k, pivot = Offset.Zero)
    }) {
        val head = map.head
        drawCircle(Ink.card, head.r.toFloat(), Offset(head.cx.toFloat(), head.cy.toFloat()))
        drawCircle(Ink.outline, head.r.toFloat(), Offset(head.cx.toFloat(), head.cy.toFloat()), style = Stroke(1f))
        for (half in listOf(shapes.half, shapes.halfMirrored)) {
            drawPath(half, Ink.card)
            drawPath(half, Ink.outline, style = Stroke(1f))
        }
        clipPath(shapes.silhouette) {
            for ((zone, path) in zones) {
                val fill = fills[zone.muscle]
                val step = fill?.step
                drawPath(path, if (step == null) Ink.noData else Ink.ramp[step])
                drawPath(path, Ink.card, style = Stroke(0.7f))
                if (fill?.recovering == true) {
                    val side = shapes.own.getValue(zone)
                    hatch(side)
                    // The other side's lines lean the other way, like the side itself.
                    if (zone.mirrored) withTransform({ transform(shapes.mirror) }) { hatch(side) }
                }
            }
            if (abs) drawPath(shapes.abs, Ink.card.copy(alpha = 0.5f), style = Stroke(0.5f))
        }
        // Outside the clip, so the edge is not cut in half at the silhouette, and
        // after every fill, so a neighbour never covers it.
        for ((zone, path) in zones) {
            if (zone.muscle in planned) drawPath(path, Ink.planned, style = plannedEdge(1.4f))
            if (zone.muscle in trained) drawPath(path, Ink.primary, style = Stroke(1.4f, join = StrokeJoin.Round))
        }
    }
}

/** The part of the map the figures themselves take, without the callouts' margins. */
private const val COMPACT_FROM = 64f
private const val COMPACT_WIDTH = 210.0

private fun plannedEdge(width: Float) =
    Stroke(width, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 1.2f)))

/** What the map's three marks mean, under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapLegend(planned: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.hairline))
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Mark("darker = more trained · light = the gap", 46.dp) {
                Ink.ramp.forEachIndexed { i, ink ->
                    drawRect(ink, Offset(i * 11.5f, 0f), Size(11f, 8f))
                }
            }
            Mark("still recovering", 11.dp) {
                val box = Path().apply { addRect(Rect(0f, 0f, 11f, 8f)) }
                drawPath(box, Ink.invertLine)
                hatch(box)
            }
            if (planned) Mark("planned", 11.dp) {
                drawRect(Ink.plannedTint, Offset(0.6f, 0.6f), Size(9.8f, 6.8f))
                drawRect(Ink.planned, Offset(0.6f, 0.6f), Size(9.8f, 6.8f), style = plannedEdge(1.1f))
            }
        }
    }
}

/** One mark of the legend, drawn in units of 1 dp, and what it says. */
@Composable
private fun Mark(says: String, width: Dp, draw: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(width, 8.dp)) {
            val k = density
            withTransform({ scale(k, k, pivot = Offset.Zero) }) { draw() }
        }
        Text(says, style = Type.note.copy(color = Ink.secondary))
    }
}

/** The recovery hatch (§1): white 45° lines, 4 apart, 0.8 wide. */
private fun DrawScope.hatch(path: Path) {
    val b = path.getBounds()
    val step = 4f * sqrt(2f)
    clipPath(path) {
        var c = floor((b.left + b.top) / step) * step + 0.4f * sqrt(2f)
        while (c < b.right + b.bottom + step) {
            // The line x + y = c, across the zone's bounds.
            drawLine(Ink.card, Offset(c - b.top, b.top), Offset(c - b.bottom, b.bottom), strokeWidth = 0.8f)
            c += step
        }
    }
}

private class Placed(val callout: MapCallout, val dot: Offset, val left: Boolean, var labelY: Float = 0f) {
    /** The ground its two lines of type cover, in map units. */
    fun words(measurer: TextMeasurer, perSp: Float): List<Rect> = listOf(
        Triple(callout.label, 9f, 3f), Triple(callout.sub, 7.5f, 13f),
    ).map { (text, units, below) ->
        // Measured ten times over, so that whole pixels round nothing off.
        val bold = if (callout.rank != null && units == 9f) FontWeight.Bold else FontWeight.Normal
        val w = measurer.measure(text, TextStyle(fontSize = (units * 10 / perSp).sp, fontWeight = bold)).size.width / 10f
        val x = if (left) 80f - w else 254f
        Rect(x, labelY + below - units, x + w, labelY + below + units * 0.25f)
    }
}

/** Finds the muscle a finger means. Most zones are 3 to 16 dp wide and a
 *  fingertip lands 6 to 8 from where it aims (RFC 0100), so an exact hit wins,
 *  and otherwise the muscle most of the nearest ring of points lands on. */
private class Picker(private val map: BodyMap, shapes: Shapes) {
    private val whole = AndroidRegion(-FINE * 200, -FINE * 200, FINE * 400, FINE * 400)
    private fun region(p: Path): AndroidRegion {
        val scaled = Path().apply { addPath(p); transform(Matrix().apply { scale(FINE.toFloat(), FINE.toFloat()) }) }
        return AndroidRegion().apply { setPath(scaled.asAndroidPath(), whole) }
    }
    private val body = AndroidRegion(region(shapes.half)).apply { op(region(shapes.halfMirrored), AndroidRegion.Op.UNION) }
    private val zones = listOf(map.figures.back to shapes.back, map.figures.front to shapes.front).map { (at, zones) ->
        at to zones.map { (zone, path) -> zone.muscle to region(path) }.asReversed()
    }

    private fun at(p: Offset, placed: List<Placed>, words: List<List<Rect>>): String? {
        placed.forEachIndexed { i, c ->
            if ((p - c.dot).getDistance() <= 2.9f || words[i].any { it.contains(p) }) return c.callout.muscle
        }
        for ((figure, list) in zones) {
            val x = ((p.x - figure.x) / map.figures.scale * FINE).toInt()
            val y = ((p.y - figure.y) / map.figures.scale * FINE).toInt()
            if (body.contains(x, y)) list.firstOrNull { it.second.contains(x, y) }?.let { return it.first }
        }
        return null
    }

    /** @param dp one dp in map units. */
    fun nearest(p: Offset, dp: Float, placed: List<Placed>, words: List<List<Rect>>): String? {
        at(p, placed, words)?.let { return it }
        for (ring in RINGS) {
            val hits = (0 until SPOKES).mapNotNull { i ->
                val a = 2 * PI * i / SPOKES
                at(p + Offset(cos(a).toFloat(), sin(a).toFloat()) * (ring * dp), placed, words)
            }
            if (hits.isNotEmpty()) return hits.groupingBy { it }.eachCount().maxBy { it.value }.key
        }
        return null
    }

    private companion object {
        /** Regions hold whole numbers, so shapes are measured this much larger. */
        const val FINE = 16
        /** How far from the finger a tap still finds a muscle, in dp. */
        val RINGS = listOf(4f, 8f, 11f, 14f)
        const val SPOKES = 12
    }
}

/** Positions for the callouts: front muscles label to the left, back to the
 *  right; labels on one side are nudged apart and the leader follows. */
private fun place(map: BodyMap, callouts: List<MapCallout>): List<Placed> {
    val k = map.figures.scale
    val placed = callouts.mapNotNull { c ->
        val a = map.anchors[c.muscle] ?: return@mapNotNull null
        val f = if (a.fig == "front") map.figures.front else map.figures.back
        Placed(c, Offset((f.x + a.x * k).toFloat(), (f.y + a.y * k).toFloat()), a.fig == "front")
    }
    for (side in listOf(true, false)) {
        var prev = Float.NEGATIVE_INFINITY
        for (p in placed.filter { it.left == side }.sortedBy { it.dot.y }) {
            p.labelY = min(max(p.dot.y, max(prev + 24f, 16f)), 208f)
            prev = p.labelY
        }
    }
    return placed
}

/** Each callout's leader line and dot, in map units. */
private fun DrawScope.leaders(placed: List<Placed>) {
    for (p in placed) {
        drawLine(Ink.secondary, Offset(if (p.left) 83f else 251f, p.labelY), p.dot, strokeWidth = 1f)
        drawCircle(Ink.card, 2.3f, p.dot)
        drawCircle(Ink.accent, 2.3f, p.dot, style = Stroke(1.2f))
    }
}

internal enum class Anchor { START, MIDDLE, END }

/** Text placed as SVG places it: `y` is the baseline, `x` its start, middle or end. */
internal fun DrawScope.text(measurer: TextMeasurer, text: String, x: Float, y: Float, style: TextStyle, anchor: Anchor) {
    val layout = measurer.measure(text, style)
    val w = layout.size.width.toFloat()
    val left = when (anchor) {
        Anchor.START -> x
        Anchor.MIDDLE -> x - w / 2
        Anchor.END -> x - w
    }
    drawText(layout, topLeft = Offset(left, y - layout.firstBaseline))
}
