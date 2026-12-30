package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/** A button's rank (§8), never by colour: solid ink commits, an outline backs
 *  out, a 2 px outline destroys, a ghost is the third-rank action. */
enum class Tone { Solid, Outline, Danger, Ghost }

/** Buttons in the chip tones one size up (§8). A spinner shows while a commit
 *  is on its way. */
@Composable
fun Btn(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Solid,
    small: Boolean = false,
    enabled: Boolean = true,
    working: Boolean = false,
    glyph: Glyph? = null,
) {
    val shape = RoundedCornerShape(3.dp)
    val edge = when (tone) {
        Tone.Solid, Tone.Outline -> 1.dp
        Tone.Danger -> 2.dp
        Tone.Ghost -> 0.dp
    }
    val ink = when (tone) {
        Tone.Solid -> Ink.card
        Tone.Outline, Tone.Danger -> Ink.primary
        Tone.Ghost -> Ink.label
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .then(if (tone == Tone.Ghost) Modifier else Modifier.background(if (tone == Tone.Solid) Ink.primary else Ink.card, shape))
            .clickable(enabled = enabled && !working, role = Role.Button, onClick = onClick)
            .then(if (tone == Tone.Ghost) Modifier.padding(1.dp) else Modifier.framed(Ink.primary, shape, edge))
            .padding(horizontal = if (tone == Tone.Ghost) 0.dp else if (small) 10.dp else 12.dp, vertical = if (small) 4.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (working) Spinner(13.dp, ink) else if (glyph != null) Icon(glyph, 13.dp, ink)
        Text(text, style = type(if (small) 11 else 12, ink, FontWeight.SemiBold, line = if (small) 1.5 else XS))
    }
}

/** The 9 px tracked label above a field or a control. */
@Composable
fun FieldLabel(text: String) = Text(text.uppercase(), style = Type.label(9, 0.14), modifier = Modifier.padding(bottom = 4.dp))

/** A field (§8): white ground, a hairline that goes ink on focus, and a 9 px
 *  tracked label above it. No focus glow; the border is the focus signal. */
@Composable
fun Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** The label is only said, where a column's head or a card already prints it. */
    bare: Boolean = false,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    /** What a password manager may fill in here. */
    fills: ContentType? = null,
    textStyle: TextStyle = type(12, line = XS),
    focus: FocusRequester = remember { FocusRequester() },
    /** When this changes to something, the whole value is selected, so typing
     *  replaces it and a tap still corrects one character. */
    selectAll: Any? = null,
    /** What the keyboard's Done does; by itself it puts the keyboard away. */
    onDone: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (held.text == value) held else TextFieldValue(value, TextRange(value.length))
    LaunchedEffect(selectAll) { if (selectAll != null) held = TextFieldValue(value, TextRange(0, value.length)) }
    Column(modifier) {
        if (!bare) FieldLabel(label)
        BasicTextField(
            value = shown,
            onValueChange = {
                val changed = it.text != value
                held = it
                if (changed) onValueChange(it.text)
            },
            singleLine = true,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            cursorBrush = SolidColor(Ink.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            keyboardActions = onDone?.let { KeyboardActions(onDone = { it() }) } ?: KeyboardActions.Default,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    fills?.let { contentType = it }
                },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Ink.card, RoundedCornerShape(3.dp))
                        .framed(if (focused) Ink.primary else Ink.edge, RoundedCornerShape(3.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (value.isEmpty()) Text(placeholder, style = textStyle.copy(color = Ink.aside, fontWeight = FontWeight.Normal))
                    inner()
                }
            },
        )
    }
}

/** A card's heading: what it holds, and what can be picked beside it. The title keeps its own margin, as on the web. */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier, beside: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = if (beside == null) 0.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = Type.label(9, 0.14), modifier = Modifier.weight(1f).padding(bottom = 8.dp).semantics { heading() })
        beside?.invoke()
    }
}

/** A white card with the 1 px edge and 3 px radius (§2). The edge is under what
 *  the card holds, so a list that opens past the card is not crossed by it. */
@Composable
fun Card(modifier: Modifier = Modifier, ground: Color = Ink.card, edge: Color = Ink.edge, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(edge, RoundedCornerShape(3.dp)).padding(1.dp)
            .background(ground, RoundedCornerShape(2.dp)),
    ) { content() }
}

/** Said where a view belongs when it could not be read, with a way to ask
 *  again: never an empty record in its place. */
@Composable
fun ReadFailed(what: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$what could not be read from the server.", style = Type.sub)
        Btn("Try again", onRetry, small = true)
    }
}
