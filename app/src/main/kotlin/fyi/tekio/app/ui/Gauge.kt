package fyi.tekio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fyi.tekio.client.models.GaugeNormal
import fyi.tekio.client.models.ReadinessViewReadingLabels

/** Where the reading sits and the person's normal, as shares of the track. */
class Place(val at: Double, val normal: GaugeNormal)

enum class GaugeSize(val track: Dp, val dot: Dp, val ring: Dp) {
    Card(3.dp, 9.dp, 1.5.dp),
    Sheet(6.dp, 14.dp, 2.dp),
}

/**
 * A reading against the person's own normal (the web's ReadinessGauge): a grey
 * band for the normal and a dot for the reading. Null draws the empty track.
 *
 * @param labels printed on it in the sheet: the reading over the dot, the
 *   normal's edges under the band.
 */
@Composable
fun ReadinessGauge(
    place: Place?,
    size: GaugeSize = GaugeSize.Card,
    inverted: Boolean = false,
    labels: ReadinessViewReadingLabels? = null,
) {
    val measurer = rememberTextMeasurer()
    val labelled = labels != null && place != null
    // The dot stands out of the track, over the space around it.
    val above = if (labelled) 30.dp else 0.dp
    val below = if (labelled) 22.dp else 0.dp
    Canvas(Modifier.fillMaxWidth().height(above + size.track + below)) {
        val top = above.toPx()
        val trackH = size.track.toPx()
        val dot = size.dot.toPx()
        drawRoundRect(
            if (inverted) Ink.invertLine else Ink.edge,
            topLeft = Offset(0f, top), size = Size(this.size.width, trackH), cornerRadius = CornerRadius(2.dp.toPx()),
        )
        if (place == null) return@Canvas
        // Band and dot share one inner span, inset by the dot's radius, so a
        // dot pinned to an end still sits whole on the track.
        val left = dot / 2
        val span = this.size.width - dot
        fun x(share: Double) = left + span * share.toFloat()
        drawRect(
            if (inverted) Ink.label else Ink.outline,
            topLeft = Offset(x(place.normal.from), top),
            size = Size(span * (place.normal.to - place.normal.from).toFloat(), trackH),
        )
        val at = Offset(x(place.at.coerceIn(0.0, 1.0)), top + trackH / 2)
        drawCircle(if (inverted) Ink.primary else Ink.card, dot / 2 + size.ring.toPx(), at)
        drawCircle(if (inverted) Ink.card else Ink.primary, dot / 2, at)
        if (labels == null) return@Canvas

        // A label near an end hangs inward, so it never runs off the sheet.
        val reading = measurer.measure(labels.`value`, type(12, weight = FontWeight.Bold, line = 1.0))
        val w = reading.size.width
        val hang = if (place.at < 0.15) 0f else if (place.at > 0.85) w.toFloat() else w / 2f
        drawText(reading, topLeft = Offset(at.x - hang, top - 10.dp.toPx() - reading.size.height))
        for ((text, share) in listOf(labels.low to place.normal.from, labels.high to place.normal.to)) {
            val edge = measurer.measure(text, type(11, Ink.label, line = 1.0))
            drawText(edge, topLeft = Offset(x(share) - edge.size.width / 2f, top + trackH + 9.dp.toPx()))
        }
    }
}
