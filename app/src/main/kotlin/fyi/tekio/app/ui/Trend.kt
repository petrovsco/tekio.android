package fyi.tekio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.dayInWords
import fyi.tekio.api.monthInWords
import fyi.tekio.api.plain
import fyi.tekio.client.models.ReadinessTrendDaysInner
import fyi.tekio.client.models.ReadinessViewTrend
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

// The readiness sheet's chart, as the web's ReadinessTrend draws it: the days
// today's normal is built from and the days it reads, with the normal across
// them as one band and each single reading behind the line the verdict reads.
// The API says which days, which numbers and which words; this file places
// them (RFC 0109).

private val HEIGHT = 136.dp
private val TOP = 6.dp
private val RIGHT = 6.dp
private val BOTTOM = 20.dp
private val LEFT = 28.dp

/** A tap this near the day on show puts it away: a day can be narrower than a
 *  fingertip, so a second tap at the same spot often misses its day. */
private val REACH = 16.dp

/** Grid steps a value axis may use: whole numbers that read at a glance. */
private val STEPS = listOf(1, 2, 5, 10, 20, 25, 50, 100)

internal class ValueAxis(val from: Double, val to: Double, val ticks: List<Int>)

/** The span every drawn value needs, opened a little, and two to four
 *  gridlines on round numbers inside it. */
internal fun valueAxis(values: List<Double>): ValueAxis {
    val lo = values.min()
    val hi = values.max()
    val pad = max((hi - lo) * 0.08, 1.0)
    val from = lo - pad
    val to = hi + pad
    val step = STEPS.firstOrNull { floor(to / it) - ceil(from / it) + 1 <= 4 } ?: 100
    return ValueAxis(from, to, (ceil(from / step).toInt()..floor(to / step).toInt()).map { it * step })
}

/** Touching a chart reads the point under the finger, sliding moves it, and a
 *  second tap at the same place puts it away.
 *
 *  @param n how many points stand on an even step between `left` and `right`. */
internal fun Modifier.read(key: Any, n: Int, left: Dp, right: Dp, shown: () -> Int?, show: (Int?) -> Unit) = pointerInput(key) {
    val from = left.toPx()
    val plot = size.width - from - right.toPx()
    fun x(i: Int) = from + plot * i / (n - 1)
    fun showAt(at: Offset) = show((((at.x - from) / plot).coerceIn(0f, 1f) * (n - 1)).roundToInt())
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val away = shown()?.let { abs(down.position.x - x(it)) <= REACH.toPx() } == true
        if (!away) showAt(down.position)
        val slid = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
            change.consume()
            showAt(change.position)
        }
        if (slid != null) {
            horizontalDrag(slid.id) {
                it.consume()
                showAt(it.position)
            }
        } else if (away || currentEvent.changes.any { it.pressed }) {
            // A second tap, or a touch the screen took for a scroll.
            show(null)
        }
    }
}

/** A monotone cubic through points (Steffen's method, as d3's curveMonotoneX):
 *  smooth, and never past a day's own value.
 *
 *  @param eased bends into the first and last point, as the web's chart library
 *    does; the trend, which the web draws itself, runs straight into them. */
internal fun monotone(pts: List<Offset>, eased: Boolean = false): Path {
    val n = pts.size
    val s = (0 until n - 1).map { (pts[it + 1].y - pts[it].y) / (pts[it + 1].x - pts[it].x) }
    val t = FloatArray(n) { i ->
        when (i) {
            0 -> s[0]
            n - 1 -> s[n - 2]
            else -> {
                // A bridged gap makes one step longer than the next.
                val (before, after) = (pts[i].x - pts[i - 1].x) to (pts[i + 1].x - pts[i].x)
                (sign(s[i - 1]) + sign(s[i])) * minOf(abs(s[i - 1]), abs(s[i]), 0.5f * abs(s[i - 1] * after + s[i] * before) / (before + after))
            }
        }
    }
    if (eased && n > 2) {
        t[0] = (3 * s[0] - t[1]) / 2
        t[n - 1] = (3 * s[n - 2] - t[n - 2]) / 2
    }
    return Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 0 until n - 1) {
            val h = (pts[i + 1].x - pts[i].x) / 3
            cubicTo(pts[i].x + h, pts[i].y + t[i] * h, pts[i + 1].x - h, pts[i + 1].y - t[i + 1] * h, pts[i + 1].x, pts[i + 1].y)
        }
    }
}

/** Consecutive runs of days that hold a value: a gap breaks a line. */
private fun runs(days: List<ReadinessTrendDaysInner>): List<List<Int>> {
    val out = mutableListOf<MutableList<Int>>()
    days.forEachIndexed { i, d ->
        if (d.read == null) return@forEachIndexed
        if (out.lastOrNull()?.last() == i - 1) out.last() += i else out += mutableListOf(i)
    }
    return out
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadinessTrend(trend: ReadinessViewTrend, modifier: Modifier = Modifier) {
    val days = trend.`data`.days
    val normal = trend.`data`.normal
    val words = trend.words
    val n = days.size
    if (n < 2) return
    /** The day on show: it stays to be read after the finger lifts. */
    var shown by remember(trend) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val first = Days.parse(days.first().date)
    val head = if (trend.`data`.full) words.span else "SINCE ${dayInWords(first).uppercase()}"

    Column(modifier) {
        Text("${words.title} · $head", style = Type.label(10, 0.12), modifier = Modifier.padding(bottom = 4.dp))
        Canvas(
            Modifier.fillMaxWidth().height(HEIGHT)
                .semantics { contentDescription = "${words.title}: the ${words.lineName} against ${words.bandName}, ${head.lowercase()}" }
                .read(trend, n, LEFT, RIGHT, { shown }) { shown = it },
        ) {
            val left = LEFT.toPx()
            val top = TOP.toPx()
            val plotW = size.width - left - RIGHT.toPx()
            val plotH = size.height - top - BOTTOM.toPx()
            val values = days.flatMap { listOfNotNull(if (words.dots) it.single else null, it.read) } + listOfNotNull(normal?.low, normal?.high)
            if (values.isEmpty()) return@Canvas
            val axis = valueAxis(values)
            fun x(i: Int) = left + plotW * i / (n - 1)
            fun y(v: Double) = top + ((1 - (v - axis.from) / (axis.to - axis.from)) * plotH).toFloat()
            val small = type(11, Ink.label, line = 1.0)

            for (v in axis.ticks) {
                val at = y(v.toDouble())
                drawLine(Ink.hairline, Offset(left, at), Offset(left + plotW, at), 1.dp.toPx())
                val text = measurer.measure("$v", small)
                drawText(text, topLeft = Offset(left - 5.dp.toPx() - text.size.width, at - text.size.height / 2f))
            }
            normal?.let { drawRect(Ink.edge, Offset(left, y(it.high)), Size(plotW, y(it.low) - y(it.high))) }
            if (words.dots) days.forEachIndexed { i, d -> d.single?.let { drawCircle(Ink.outline, 2.dp.toPx(), Offset(x(i), y(it))) } }
            // The check-in reads each day on its own, so nothing joins its days.
            val lines = runs(days).let { r -> if (words.dots) r else r.flatten().map(::listOf) }
            for (line in lines) {
                val pts = line.map { Offset(x(it), y(days[it].read!!)) }
                if (pts.size == 1) drawCircle(Ink.primary, 2.dp.toPx(), pts[0])
                else drawPath(monotone(pts), Ink.primary, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
            }
            shown?.let { i ->
                drawLine(Ink.outline, Offset(x(i), top), Offset(x(i), top + plotH), 1.dp.toPx())
                days[i].read?.let { drawCircle(Ink.primary, 3.dp.toPx(), Offset(x(i), y(it))) }
            }

            // The window's first day and today at the ends; the months between
            // them where there is room for their names.
            fun below(text: String, i: Int, share: Float) {
                val word = measurer.measure(text, small)
                drawText(word, topLeft = Offset(x(i) - word.size.width * share, size.height - 5.dp.toPx() - word.firstBaseline))
            }
            val last = Days.parse(days.last().date)
            below(dayInWords(first, year = false), 0, 0f)
            below(if (days.last().date == Days.today()) "Today" else dayInWords(last, year = false), n - 1, 1f)
            for (i in 1 until n - 1) {
                val day = Days.parse(days[i].date)
                if (day.dayOfMonth == 1 && min(x(i) - x(0), x(n - 1) - x(i)) >= 44.dp.toPx()) below(monthInWords(day), i, 0.5f)
            }
        }

        // The day is read over the legend, which keeps its room, so the sheet
        // does not jump when a day is put away.
        Box(Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            val quiet = type(11, Ink.label, line = 1.4)
            FlowRow(
                Modifier.alpha(if (shown == null) 1f else 0f),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Key(words.lineName, if (words.dots) 14.dp else 6.dp) {
                    if (words.dots) drawLine(Ink.primary, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx())
                    else drawCircle(Ink.primary, 2.dp.toPx())
                }
                if (words.dots && days.any { it.single != null }) Key("single ${words.singleName}s", 6.dp) { drawCircle(Ink.outline, 2.dp.toPx()) }
                if (normal != null) Key(words.bandName, 12.dp) { drawRect(Ink.edge, Offset(0f, center.y - 4.dp.toPx()), Size(size.width, 8.dp.toPx())) }
                Text("touch to read a day", style = quiet.copy(color = Ink.aside))
            }
            shown?.let { i ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(readout(days[i], trend), style = quiet.copy(color = Ink.secondary))
                    Text("tap again to clear", style = quiet.copy(color = Ink.aside))
                }
            }
        }
    }
}

/** One mark of the legend and what it stands for. */
@Composable
private fun Key(says: String, width: Dp, mark: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(width, 8.dp), mark)
        Text(says, style = type(11, Ink.label, line = 1.4))
    }
}

/** One day in words (invented figures): "Wed 8 Oct · night 66 · 7‑night
 *  average 63 ms", or "Thu 9 Oct · 16 of 25". */
private fun readout(d: ReadinessTrendDaysInner, trend: ReadinessViewTrend): String {
    val w = trend.words
    val day = dayInWords(Days.parse(d.date), weekday = true)
    fun whole(v: Double?) = v?.roundToInt()?.toString() ?: "—"
    return if (w.dots) "$day · ${w.singleName} ${whole(d.single)} · ${w.lineName} ${whole(d.printed)}${w.unit}"
    else "$day · " + (d.printed?.let { "${plain(it)}${w.unit}" } ?: "no ${w.singleName}")
}
