package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fyi.tekio.app.AppModel
import fyi.tekio.app.SignInState.Busy

// RFC 0119 — the one screen a signed-out person sees: an address, then the code
// sent to it. No password to choose, forget or leak. The account is made the
// first time an address asks, so there is no separate sign-up.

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
            val asked = state.asked
            if (asked == null) Address(model, email) { email = it }
            else CodeForm(
                asked.id, asked.email, "Sign in", "Signing in…", state.busy, state.problem,
                onCode = model::answerCode, onResend = { model.sendCode(asked.email) }, onOther = model::startOver,
            )
        }
    }
}

@Composable
private fun Address(model: AppModel, email: String, onEmail: (String) -> Unit) {
    val state = model.signIn
    val full = looksLikeEmail(email)
    val send = { if (full) model.sendCode(email) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(
            "Email", email, onEmail, placeholder = "you@example.com",
            keyboardType = KeyboardType.Email, fills = ContentType.EmailAddress, focus = focus, onDone = send,
        )
        Problem(state.problem)
        val sending = state.busy == Busy.Sending
        Btn(if (sending) "Sending…" else "Send code", send, Modifier.fillMaxWidth(), enabled = full, working = sending)
        Text("New here? The same code makes your account.", style = smallPrint)
        if (model.hasSample) Btn("Look around with sample data", model::lookAround, tone = Tone.Ghost)
    }
}
