package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fyi.tekio.client.models.MovementArea
import fyi.tekio.client.models.MovementAreaChoicesInner
import fyi.tekio.client.models.MovementAreaChoicesInner.Pattern

private val corner = RoundedCornerShape(3.dp)

/**
 * Asked only for a name nothing knows (RFC 0074): a body area, then the
 * movement, each named with a lift it is like. The answer decides which muscles
 * the new exercise counts for; skipping it still saves. It also asks whether
 * the lift is counted in reps or held for time (RFC 0107).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovementQuestion(
    areas: List<MovementArea>, value: Pattern?, onChange: (Pattern?) -> Unit, timed: Boolean, onTimed: (Boolean) -> Unit,
    /** Every control a full thumb's height, for the muscle sheet (RFC 0100). */
    thumb: Boolean = false,
) {
    val tall = if (thumb) Modifier.heightIn(min = 44.dp) else Modifier
    var picked by remember { mutableStateOf(areas.find { a -> a.choices.any { it.pattern == value } }?.label) }
    val asks = type(11, Ink.secondary, line = 1.375)
    Column(
        Modifier.fillMaxWidth().background(Ink.hairline, corner).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("NEW EXERCISE", style = Type.label(9, 0.14))
            Text("Which movement is it? It decides which muscles this lift counts for.", style = asks)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (a in areas) {
                Pick(a.label, a.label == picked, {
                    picked = a.label
                    onChange(null)
                }, tall, small = !thumb)
            }
        }
        areas.find { it.label == picked }?.let { area ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (pair in area.choices.chunked(2)) {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in pair) Movement(c, c.pattern == value, thumb, Modifier.weight(1f)) { onChange(if (c.pattern == value) null else c.pattern) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Is it counted in reps or held for time?", style = asks)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (t in listOf(false, true)) Pick(if (t) "Time" else "Reps", timed == t, { onTimed(t) }, tall, small = !thumb)
            }
        }
    }
}

@Composable
private fun Movement(c: MovementAreaChoicesInner, on: Boolean, thumb: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().heightIn(min = if (thumb) 48.dp else 0.dp).background(if (on) Ink.primary else Ink.card, corner)
            .clickable(role = Role.RadioButton, onClick = onClick).selected(on)
            .framed(if (on) Ink.primary else Ink.edge, corner).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(c.label, style = type(11, if (on) Ink.card else Ink.primary, FontWeight.SemiBold))
        Text("like ${c.like}", style = type(10, if (on) Ink.card.copy(alpha = 0.8f) else Ink.label, line = 1.375))
    }
}
