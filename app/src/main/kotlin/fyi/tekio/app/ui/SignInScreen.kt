package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import fyi.tekio.app.AppModel
import fyi.tekio.app.SignInState.Busy

// RFC 0119 — the one screen a signed-out person sees: an address, then the code
// sent to it. No password to choose, forget or leak. The account is made the
// first time an address asks, so there is no separate sign-up.

private val looksLikeEmail = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
private val note = TextStyle(fontSize = 11.sp, lineHeight = 15.4.sp, color = Ink.label)

@Composable
fun SignInScreen(model: AppModel) {
    val state = model.signIn
    var email by rememberSaveable { mutableStateOf(state.asked?.email.orEmpty()) }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 372.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("TEKIŌ", style = Type.wordmark)
                Text("Tells you what's missing.", style = Type.sub)
            }
            if (state.asked == null) Address(model, email) { email = it } else Code(model)
        }
    }
}

@Composable
private fun Address(model: AppModel, email: String, onEmail: (String) -> Unit) {
    val state = model.signIn
    val full = looksLikeEmail.matches(email.trim())
    val send = { if (full) model.sendCode(email) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(
            "Email", email, onEmail, placeholder = "you@example.com",
            keyboardType = KeyboardType.Email, fills = ContentType.EmailAddress, focus = focus, onDone = send,
        )
        Problem(model)
        val sending = state.busy == Busy.Sending
        Btn(if (sending) "Sending…" else "Send code", send, Modifier.fillMaxWidth(), enabled = full, working = sending)
        Text("New here? The same code makes your account.", style = note)
        if (model.hasSample) Btn("Look around with sample data", model::lookAround, solid = false)
    }
}

@Composable
private fun Code(model: AppModel) {
    val state = model.signIn
    val asked = state.asked ?: return
    val ended = state.problem?.ended == true
    val idle = state.busy == null
    var code by rememberSaveable(asked.id) { mutableStateOf("") }
    val digits = code.filter(Char::isDigit)
    val focus = remember { FocusRequester() }
    LaunchedEffect(asked.id) { focus.requestFocus() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            buildAnnotatedString {
                append("We sent a code to ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(asked.email) }
                append(".")
            },
            style = TextStyle(fontSize = 14.sp, lineHeight = 19.6.sp, color = Ink.primary),
        )
        Field(
            "Code", code,
            onValueChange = {
                val typed = it.filter(Char::isDigit)
                code = it
                // The eighth digit sends it, typed or pasted.
                if (typed.length == 8 && typed != digits) model.answerCode(typed)
            },
            placeholder = "1234 5678", keyboardType = KeyboardType.Number, enabled = !ended, focus = focus,
            selectAll = state.problem,
            textStyle = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em, fontFeatureSettings = "tnum", color = Ink.primary),
            onDone = { if (digits.length == 8) model.answerCode(digits) },
        )
        Problem(model)
        val sending = state.busy == Busy.Sending
        if (ended) {
            Btn(if (sending) "Sending…" else "Send a new code", { model.sendCode(asked.email) }, Modifier.fillMaxWidth(), working = sending)
        } else {
            val checking = state.busy == Busy.Checking
            Btn(if (checking) "Signing in…" else "Sign in", { model.answerCode(digits) }, Modifier.fillMaxWidth(), enabled = digits.length == 8, working = checking)
        }
        Text("It works for 10 minutes, on this device only. If it does not come, look in spam.", style = note)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Btn("Use a different address", model::startOver, solid = false, enabled = idle)
            if (!ended) Btn("Send a new code", { model.sendCode(asked.email) }, solid = false, enabled = idle)
        }
    }
}

@Composable
private fun Problem(model: AppModel) {
    model.signIn.problem?.let {
        Text(it.text, style = Type.body, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
    }
}
