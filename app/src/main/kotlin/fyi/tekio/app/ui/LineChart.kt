package fyi.tekio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fyi.tekio.api.plain
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

// The full-size line chart (design-system §9), drawn as the web's: the same
// gridlines, the same smooth line, no resting dots. A touch reads a point.

private val HEIGHT = 170.dp
private val TOP = 6.dp
private val RIGHT = 12.dp

/** The second scale's numbers. */
private val SECOND = 30.dp
private val BELOW = 30.dp

/** Five gridlines on round numbers around the values, chosen the way the web's
 *  chart library chooses them, so one lift has one chart on both. */
internal fun gridlines(lo: Double, hi: Double, count: Int = 5): List<Double> {
    if (lo == hi) {
        val middle = if (lo == 0.0) (count - 1) / 2.0 else floor(lo)
        return List(count) { middle + it - (count - 1) / 2 }
    }
    val rough = (hi - lo) / (count - 1)
    val digits = floor(log10(rough)).toInt() + 1
    val unit = 10.0.pow(digits)
    val grain = if (digits == 1) 0.1 else 0.05
    var more = 0
    while (true) {
        val step = (ceil(round(rough / unit / grain)) + more) * grain * unit
        val middle = if (lo <= 0 && hi >= 0) 0.0 else ((lo + hi) / 2).let { it - it % step }
        var below = ceil(round((middle - lo) / step)).toInt()
        var above = ceil(round((hi - middle) / step)).toInt()
        val lines = below + above + 1
        if (lines > count) {
            more++
            continue
        }
        if (hi > 0) above += count - lines else below += count - lines
        return List(below + above + 1) { round(middle + (it - below) * step) }
    }
}

/** Without the last digits a binary fraction leaves behind. */
private fun round(n: Double) = Math.round(n * 1e6) / 1e6

/** Said in a chart's place when it has too little to draw. */
const val NO_CHART = "Not enough data to chart"

/** One place along the axis.
 *
 *  @property label what the axis prints under it.
 *  @property value the line's own; null is a hole in it.
 *  @property second the other line's.
 *  @property title what a reading names it.
 *  @property lone no neighbour carries the second line, so a dot shows its value. */
class Spot(val label: String, val value: Double?, val second: Double? = null, val title: String = label, val lone: Boolean = false)

/**
 * @param spots oldest first.
 * @param says the line's name, over a point's value.
 * @param words a value as the reading prints it.
 * @param second the other line's name. It has a scale of its own at the right:
 *   one line drawn on another's scale would be the pretty lie P2 forbids.
 * @param left room for the scale's numbers.
 * @param bridged a line runs over its holes instead of breaking at them.
 */
@Composable
fun LineChart(
    spots: List<Spot>, says: String, words: (Double) -> String, second: String? = null, left: Dp = 38.dp,
    fromZero: Boolean = false, bridged: Boolean = true, empty: String = NO_CHART,
) {
    if (spots.size <= 1) return Nothing(empty)
    var shown by remember(spots) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    fun scale(of: List<Double>, low: Double?) = gridlines(low ?: of.minOrNull() ?: 0.0, of.maxOrNull() ?: 0.0)
    val lines = remember(spots, fromZero) { scale(spots.mapNotNull { it.value }, 0.0.takeIf { fromZero }) }
    val others = remember(spots, second) { if (second == null) null else scale(spots.mapNotNull { it.second }, null) }
    val n = spots.size
    val right = if (others == null) RIGHT else RIGHT + SECOND
    fun share(v: Double, on: List<Double>) = (v - on.first()) / (on.last() - on.first())
    Box(Modifier.fillMaxWidth().height(HEIGHT)) {
        Canvas(
            Modifier.fillMaxWidth().height(HEIGHT)
                .semantics { contentDescription = "$says, ${listOf(spots.first(), spots.last()).joinToString(" to ") { "${it.title} ${it.value?.let(words) ?: "nothing"}" }}" }
                .read(spots, n, left, right, { shown }) { shown = it },
        ) {
            val from = left.toPx()
            val plotW = size.width - from - right.toPx()
            val plotH = size.height - TOP.toPx() - BELOW.toPx()
            fun x(i: Int) = from + plotW * i / (n - 1)
            fun y(v: Double, on: List<Double>) = TOP.toPx() + ((1 - share(v, on)) * plotH).toFloat()
            val small = type(11, Ink.label, line = 1.0)
            for (v in lines) {
                drawLine(Ink.hairline, Offset(from, y(v, lines)), Offset(from + plotW, y(v, lines)), 1.dp.toPx())
                val text = measurer.measure(plain(v), small)
                drawText(text, topLeft = Offset(from - 8.dp.toPx() - text.size.width, y(v, lines) - text.size.height / 2f))
            }
            for (v in others.orEmpty()) {
                val text = measurer.measure(plain(v), small)
                drawText(text, topLeft = Offset(from + plotW + 8.dp.toPx(), y(v, others!!) - text.size.height / 2f))
            }
            shown?.let { drawLine(Ink.hairline, Offset(x(it), TOP.toPx()), Offset(x(it), TOP.toPx() + plotH), 1.dp.toPx()) }
            fun line(ink: Color, on: List<Double>, value: (Spot) -> Double?) {
                val drawn = spots.withIndex().filter { value(it.value) != null }.map { it.index }
                for (run in if (bridged) listOf(drawn) else together(drawn)) {
                    val pts = run.map { Offset(x(it), y(value(spots[it])!!, on)) }
                    if (pts.size > 1) drawPath(monotone(pts, eased = true), ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
                }
                shown?.let { i -> value(spots[i])?.let { drawCircle(ink, 3.dp.toPx(), Offset(x(i), y(it, on))) } }
            }
            line(Ink.primary, lines) { it.value }
            if (others != null) {
                line(Ink.second, others) { it.second }
                if (!bridged) spots.forEachIndexed { i, s -> if (s.lone) s.second?.let { drawCircle(Ink.second, 2.dp.toPx(), Offset(x(i), y(it, others))) } }
            }
            // The newest day is always named, the others where there is room.
            var free = size.width
            for (i in n - 1 downTo 0) {
                val word = measurer.measure(spots[i].label, small)
                val half = word.size.width / 2f
                val at = if (i == n - 1) minOf(x(i), size.width - half) else x(i)
                if (at + half > free || at - half < 0) continue
                drawText(word, topLeft = Offset(at - half, size.height - BELOW.toPx() + 5.dp.toPx()))
                free = at - half - 5.dp.toPx()
            }
        }
        shown?.let { i ->
            val spot = spots[i]
            val high = spot.value?.let { share(it, lines) } ?: spot.second?.let { v -> others?.let { share(v, it) } } ?: 0.5
            val card = RoundedCornerShape(3.dp)
            Column(
                // Beside the point, on the side that has room.
                Modifier.layout { measurable, limits ->
                    val box = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    val at = left.toPx() + (limits.maxWidth - left.toPx() - right.toPx()) * i / (n - 1)
                    val after = at + 10.dp.toPx()
                    val px = if (after + box.width <= limits.maxWidth) after else max(0f, at - 10.dp.toPx() - box.width)
                    val py = (TOP.toPx() + (1 - high) * (HEIGHT - TOP - BELOW).toPx() + 10.dp.toPx()).coerceAtMost((HEIGHT - BELOW).toPx() - box.height.toDouble())
                    layout(box.width, box.height) { box.place(px.toInt(), max(0.0, py).toInt()) }
                }.background(Ink.card, card).framed(Ink.edge, card).padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(spot.title, style = type(11))
                spot.value?.let { Text("$says : ${words(it)}", style = type(11)) }
                if (second != null) spot.second?.let { Text("$second : ${words(it)}", style = type(11, Ink.second)) }
            }
        }
    }
}

/** The places that follow each other without a hole between them. */
private fun together(places: List<Int>): List<List<Int>> = buildList<MutableList<Int>> {
    for (i in places) if (lastOrNull()?.last() == i - 1) last() += i else add(mutableListOf(i))
}
