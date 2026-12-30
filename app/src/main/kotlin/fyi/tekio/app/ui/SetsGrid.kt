package fyi.tekio.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import fyi.tekio.api.SetText
import fyi.tekio.api.problem

/** The tighter of the two 9 px section labels (§5). */
val MicroLabel = Type.label(9, 0.10)

/** A lift's sets as typed, a row each: weight and reps, or on a hold its added
 *  load and seconds (RFC 0107).
 *
 *  @param lift whose sets they are, for whoever hears the fields. */
@Composable
fun SetsGrid(lift: String, sets: List<SetText>, timed: Boolean, onChange: (List<SetText>) -> Unit) {
    val gap = Arrangement.spacedBy(6.dp)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = gap) {
            Text("#", style = MicroLabel, modifier = Modifier.width(28.dp))
            Text(if (timed) "ADDED KG" else "WEIGHT KG", style = MicroLabel, modifier = Modifier.weight(1f))
            Text(if (timed) "SECONDS" else "REPS", style = MicroLabel, modifier = Modifier.weight(1f))
            Box(Modifier.width(28.dp))
        }
        for ((i, s) in sets.withIndex()) {
            val change = { to: SetText -> onChange(sets.mapIndexed { j, x -> if (j == i) to else x }) }
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                Text("${i + 1}", style = type(11, Ink.label).copy(textAlign = TextAlign.Center), modifier = Modifier.width(28.dp))
                Field(
                    "$lift, set ${i + 1} ${if (timed) "added kg" else "weight"}", s.weight, { change(s.copy(weight = it)) },
                    Modifier.weight(1f), bare = true, placeholder = if (timed) "0" else "60", keyboardType = KeyboardType.Decimal,
                )
                Field(
                    "$lift, set ${i + 1} ${if (timed) "seconds" else "reps"}", s.count, { change(s.copy(count = it)) },
                    Modifier.weight(1f), bare = true, placeholder = if (timed) "30" else "10", keyboardType = KeyboardType.Number,
                )
                Box(Modifier.width(28.dp)) {
                    if (sets.size > 1) SmallGlyph(Glyph.Trash, "Remove set ${i + 1}") { onChange(sets.filterIndexed { j, _ -> j != i }) }
                }
            }
        }
        sets.problem(timed)?.let {
            Text(it, style = type(11, Ink.accent, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        // The next set starts from the last one's load; its reps are today's to say.
        Text(
            "+ Add set", style = type(11, weight = FontWeight.SemiBold).copy(textDecoration = TextDecoration.Underline),
            modifier = Modifier.padding(top = 4.dp).clickable(role = Role.Button) { onChange(sets + SetText(sets.lastOrNull()?.weight.orEmpty())) },
        )
    }
}

/** A quiet control at the end of a row. */
@Composable
fun SmallGlyph(glyph: Glyph, says: String, onClick: () -> Unit) = Box(
    Modifier.size(28.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
    contentAlignment = Alignment.Center,
) { Icon(glyph, if (glyph == Glyph.Edit) 13.dp else 14.dp, Ink.label) }
