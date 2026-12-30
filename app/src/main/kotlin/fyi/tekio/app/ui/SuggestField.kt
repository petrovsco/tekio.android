package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.LiftNames
import fyi.tekio.api.offered
import fyi.tekio.client.models.ExerciseAlias

/** A typed lift, and under it the lifts it could still become. */
@Composable
fun NameField(value: String, names: LiftNames?, onChange: (String) -> Unit, onPick: (String) -> Unit) =
    Suggesting("Exercise", value, remember(value, names) { names?.suggest(value).orEmpty() }, onChange, onPick, "e.g. Bench Press")

/** A typed name, and under it the known ones it could still become. A field that
 *  opens its list needs a place above whatever follows it (`zIndex`).
 *
 *  @param aliases other spellings the known names are found by.
 *  @param onDone what the keyboard's Done does, when it is not to put it away. */
@Composable
fun SuggestField(
    label: String, value: String, known: List<String>, onChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, aliases: List<ExerciseAlias> = emptyList(), onDone: (() -> Unit)? = null,
) = Suggesting(label, value, remember(value, known, aliases) { known.offered(value, aliases) }, onChange, onChange, placeholder, modifier, onDone)

@Composable
private fun Suggesting(
    label: String, value: String, found: List<LiftNames.Match>, onChange: (String) -> Unit, onPick: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, onDone: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val corner = RoundedCornerShape(3.dp)
    Box(modifier.zIndex(1f).onFocusChanged { open = it.hasFocus }) {
        Field(label, value, { onChange(it); open = true }, bare = true, placeholder = placeholder, onDone = onDone ?: { focus.clearFocus() })
        if (open && found.isNotEmpty()) Under {
            Column(Modifier.fillMaxWidth().background(Ink.card, corner).framed(Ink.primary, corner)) {
                for (m in found) {
                    Text(
                        buildAnnotatedString {
                            append(m.name)
                            // Why this row is here, so picking it never feels like the app's guess.
                            m.via?.let {
                                withStyle(SpanStyle(color = Ink.secondary)) {
                                    append(" · matched ")
                                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(it) }
                                }
                            }
                        },
                        style = type(12, line = XS),
                        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) {
                            onPick(m.name)
                            open = false
                            focus.clearFocus()
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Content laid over whatever follows, 4 dp under its box, so that opening it
 *  moves nothing. */
@Composable
private fun BoxScope.Under(content: @Composable () -> Unit) = Box(
    Modifier.align(Alignment.BottomStart).layout { it, limits ->
        val list = it.measure(limits.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        layout(list.width, 0) { list.place(0, 4.dp.roundToPx()) }
    },
) { content() }
