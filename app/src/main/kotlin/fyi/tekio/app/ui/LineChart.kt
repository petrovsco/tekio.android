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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fyi.tekio.api.plain
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

// The full-size line chart (design-system §9), drawn as the web's: the same
// gridlines, the same smooth line, no resting dots. A touch reads a point.

private val HEIGHT = 170.dp
private val TOP = 6.dp
private val LEFT = 38.dp
private val RIGHT = 12.dp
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

/**
 * @param points a label under the axis and a value each, oldest first.
 * @param says the line's name, over a point's value.
 * @param words a value as the reading prints it.
 */
@Composable
fun LineChart(points: List<Pair<String, Double>>, says: String, words: (Double) -> String) {
    if (points.size <= 1) return Nothing("Not enough data to chart")
    var shown by remember(points) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val lines = remember(points) { gridlines(points.minOf { it.second }, points.maxOf { it.second }) }
    val n = points.size
    Box(Modifier.fillMaxWidth().height(HEIGHT)) {
        Canvas(
            Modifier.fillMaxWidth().height(HEIGHT)
                .semantics { contentDescription = "$says, ${points.first().first} ${words(points.first().second)} to ${points.last().first} ${words(points.last().second)}" }
                .read(points, n, LEFT, RIGHT, { shown }) { shown = it },
        ) {
            val left = LEFT.toPx()
            val plotW = size.width - left - RIGHT.toPx()
            val plotH = size.height - TOP.toPx() - BELOW.toPx()
            fun x(i: Int) = left + plotW * i / (n - 1)
            fun y(v: Double) = TOP.toPx() + ((1 - (v - lines.first()) / (lines.last() - lines.first())) * plotH).toFloat()
            val small = type(11, Ink.label, line = 1.0)
            for (v in lines) {
                drawLine(Ink.hairline, Offset(left, y(v)), Offset(left + plotW, y(v)), 1.dp.toPx())
                val text = measurer.measure(plain(v), small)
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y(v) - text.size.height / 2f))
            }
            shown?.let { drawLine(Ink.hairline, Offset(x(it), TOP.toPx()), Offset(x(it), TOP.toPx() + plotH), 1.dp.toPx()) }
            drawPath(monotone(points.mapIndexed { i, p -> Offset(x(i), y(p.second)) }), Ink.primary, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
            shown?.let { drawCircle(Ink.primary, 3.dp.toPx(), Offset(x(it), y(points[it].second))) }
            // The newest day is always named, the others where there is room.
            var free = size.width
            for (i in n - 1 downTo 0) {
                val word = measurer.measure(points[i].first, small)
                val half = word.size.width / 2f
                val at = if (i == n - 1) minOf(x(i), size.width - half) else x(i)
                if (at + half > free || at - half < left - LEFT.toPx() / 2) continue
                drawText(word, topLeft = Offset(at - half, size.height - BELOW.toPx() + 5.dp.toPx()))
                free = at - half - 5.dp.toPx()
            }
        }
        shown?.let { i ->
            val (label, value) = points[i]
            val card = RoundedCornerShape(3.dp)
            Column(
                // Beside the point, on the side that has room.
                Modifier.layout { measurable, limits ->
                    val box = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    val at = LEFT.toPx() + (limits.maxWidth - LEFT.toPx() - RIGHT.toPx()) * i / (n - 1)
                    val right = at + 10.dp.toPx()
                    val px = if (right + box.width <= limits.maxWidth) right else max(0f, at - 10.dp.toPx() - box.width)
                    val share = (value - lines.first()) / (lines.last() - lines.first())
                    val py = (TOP.toPx() + (1 - share) * (HEIGHT - TOP - BELOW).toPx() + 10.dp.toPx()).coerceAtMost((HEIGHT - BELOW).toPx() - box.height.toDouble())
                    layout(box.width, box.height) { box.place(px.toInt(), max(0.0, py).toInt()) }
                }.background(Ink.card, card).framed(Ink.edge, card).padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(label, style = type(11))
                Text("$says : ${words(value)}", style = type(11))
            }
        }
    }
}
