package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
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
import fyi.tekio.app.AccountForm
import fyi.tekio.app.AppModel
import fyi.tekio.app.SignInState.Busy

// RFC 0119 — the one screen a signed-out person sees: an address, then the code
// sent to it. No password to choose, forget or leak. The account is made the
// first time an address asks, so there is no separate sign-up. A passkey is the
// quick way back in.

@Composable
fun SignInScreen(model: AppModel) {
    val state = model.signIn
    var email by rememberSaveable { mutableStateOf(state.asked?.email.orEmpty()) }
    PlainPage("Tells you what's missing.") {
        val asked = state.asked
        if (asked == null) Address(model, email) { email = it }
        else CodeForm(
            asked.id, asked.email, "Sign in", "Signing in…", state.busy, state.problem,
            onCode = model::answerCode, onResend = { model.sendCode(asked.email) }, onOther = model::startOver,
        )
    }
}

/** A page outside the app's shell: the wordmark, a line under it, and one thing to do. */
@Composable
private fun PlainPage(under: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 372.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("TEKIŌ", style = Type.wordmark)
                Text(under, style = Type.sub)
            }
            content()
        }
    }
}

/** Right after a sign-in with a code, when the API asks for no other proof.
 *  Whatever the answer, the person is signed in already. */
@Composable
fun OfferPasskey(model: AppModel, form: AccountForm) {
    BackHandler(onBack = model::offerSeen)
    PlainPage("You are signed in.") {
        ProvenFirst(model, form) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Skip the code next time?", style = type(14, line = 1.4))
                Text("With a passkey, your finger, face or screen lock signs you in on this device. Codes go on working.", style = Type.sub)
                Problem(form.problem)
                val busy = form.busy != null
                Btn(if (busy) "Adding…" else "Add a passkey", form::addPasskey, Modifier.fillMaxWidth(), working = busy)
                Btn("Not now", model::offerSeen, Modifier.fillMaxWidth(), tone = Tone.Ghost, enabled = !busy)
                Text("You can add one later in My account.", style = smallPrint)
            }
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
        val free = state.busy == null
        Btn(if (sending) "Sending…" else "Send code", send, Modifier.fillMaxWidth(), enabled = full && (free || sending), working = sending)
        if (model.passkeysWork) Btn(
            if (state.busy == Busy.Passkey) "Waiting for your passkey…" else "Use a passkey", model::usePasskey,
            Modifier.fillMaxWidth(), tone = Tone.Outline, enabled = free,
        )
        Text("New here? The same code makes your account.", style = smallPrint)
        if (model.hasSample) Btn("Look around with sample data", model::lookAround, tone = Tone.Ghost)
    }
}
