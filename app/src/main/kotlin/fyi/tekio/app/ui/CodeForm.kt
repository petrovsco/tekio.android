package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.SignInProblem
import fyi.tekio.api.SignInProblem.Next
import fyi.tekio.app.SignInState.Busy

private val emailShape = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
internal fun looksLikeEmail(typed: String) = emailShape.matches(typed.trim())
internal val smallPrint = type(11, Ink.label, line = 1.4)

/**
 * The question an emailed code answers (RFC 0119): to sign in, to say "it is
 * me", or to prove a new address.
 *
 * @param question what the code answers; another one starts from an empty field.
 * @param title why the code was sent, where the screen does not say.
 * @param onOther goes back for another address; without it there is no other.
 */
@Composable
fun CodeForm(
    question: String,
    email: String,
    submit: String,
    submitting: String,
    busy: Busy?,
    problem: SignInProblem?,
    onCode: (String) -> Unit,
    onResend: () -> Unit,
    onOther: (() -> Unit)? = null,
    title: String? = null,
) {
    var code by rememberSaveable(question) { mutableStateOf("") }
    val digits = code.filter(Char::isDigit)
    val next = problem?.next
    val focus = remember { FocusRequester() }
    LaunchedEffect(question) { focus.requestFocus() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        title?.let { FormTitle(it) }
        Text(
            buildAnnotatedString {
                append("We sent a code to ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(email) }
                append(".")
            },
            style = type(14, line = 1.4),
        )
        Field(
            "Code", code,
            onValueChange = {
                val typed = it.filter(Char::isDigit)
                code = it
                // The eighth digit sends it, typed or pasted.
                if (typed.length == 8 && typed != digits) onCode(typed)
            },
            placeholder = "1234 5678", keyboardType = KeyboardType.Number, enabled = next == null, focus = focus,
            selectAll = problem?.takeIf { it.next == null },
            textStyle = type(19, weight = FontWeight.Bold, tracking = 0.08).copy(fontFeatureSettings = "tnum"),
            onDone = { if (digits.length == 8) onCode(digits) },
        )
        Problem(problem)
        val sending = busy == Busy.Sending
        val checking = busy == Busy.Checking
        when (next) {
            Next.Code -> Btn(if (sending) "Sending…" else "Send a new code", onResend, Modifier.fillMaxWidth(), working = sending)
            Next.Address -> onOther?.let { Btn("Use a different address", it, Modifier.fillMaxWidth()) }
            null -> Btn(if (checking) submitting else submit, { onCode(digits) }, Modifier.fillMaxWidth(), enabled = digits.length == 8, working = checking)
        }
        Text("It works for 10 minutes, on this device only. If it does not come, look in spam.", style = smallPrint)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (onOther != null && next != Next.Address) Btn("Use a different address", onOther, tone = Tone.Ghost, enabled = busy == null)
            if (next == null) Btn("Send a new code", onResend, tone = Tone.Ghost, enabled = busy == null)
        }
    }
}

@Composable
internal fun FormTitle(text: String) = Text(text, style = type(14, weight = FontWeight.Bold), modifier = Modifier.semantics { heading() })

@Composable
internal fun Problem(problem: SignInProblem?) {
    problem?.let { Text(it.text, style = Type.body, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
}
