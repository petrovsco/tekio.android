package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Device
import fyi.tekio.api.Passkey
import fyi.tekio.api.words
import fyi.tekio.app.AccountForm
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.app.SignInState.Busy
import fyi.tekio.client.models.Account

// My account (RFC 0119), as the web's AccountTab prints it: the address and the
// passkeys that sign in, every device signed in to it, and the end of it all.

private val corner = RoundedCornerShape(3.dp)

@Composable
fun AccountScreen(model: AppModel) {
    val (account, failed) = model.shown(Ask.Account)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when {
            account != null -> Known(model, account)
            failed -> ReadFailed("Your account", { model.read(Ask.Account) })
        }
    }
}

@Composable
private fun Known(model: AppModel, account: Account) {
    Card {
        Column(Modifier.padding(10.dp)) {
            CardTitle("Email")
            Text(account.email, style = type(12, weight = FontWeight.SemiBold, line = XS))
            Text("Your sign-in codes go here.", style = Type.sub, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Btn("Change email", { model.open(Sheet.ChangeEmail(AccountForm(model))) }, tone = Tone.Outline, small = true)
        }
    }
    val passkeys = account.passkeys
    Column {
        CardTitle("Passkeys")
        Text(
            if (passkeys.isEmpty()) "Sign in with your finger, face or screen lock, without a code." else "Each of these signs you in without a code.",
            style = Type.sub, modifier = Modifier.padding(bottom = 10.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (p in passkeys) PasskeyRow(model, p) }
        if (model.passkeysWork) Btn(
            "Add a passkey", { model.open(Sheet.AddPasskey(AccountForm(model))) },
            if (passkeys.isEmpty()) Modifier else Modifier.padding(top = 10.dp), tone = Tone.Outline, small = true,
        ) else Text("You cannot make one here.", style = smallPrint, modifier = if (passkeys.isEmpty()) Modifier else Modifier.padding(top = 10.dp))
    }
    Column {
        CardTitle("Signed-in devices")
        val devices = account.devices.sortedByDescending { it.thisOne }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (d in devices) DeviceRow(model, d) }
        val others = devices.count { !it.thisOne }
        if (others > 0) Text(
            "Something you do not know? Sign it out. Nobody gets back in without a new code from your email" +
                (if (passkeys.isEmpty()) "." else " or a passkey above."),
            style = Type.sub, modifier = Modifier.padding(vertical = 10.dp),
        )
        if (others > 1) Btn(
            if (model.ending == AppModel.OTHERS) "Signing out…" else "Sign out all other devices", model::endOtherDevices,
            tone = Tone.Outline, enabled = model.ending == null,
        )
    }
    Column {
        CardTitle("Delete account")
        Text("Your account and everything you logged, at once and for good.", style = Type.sub, modifier = Modifier.padding(bottom = 10.dp))
        Btn("Delete account", { model.open(Sheet.DeleteAccount(AccountForm(model))) }, tone = Tone.Outline, small = true)
    }
}

@Composable
private fun Named(name: String, words: String, actions: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().background(Ink.card, corner).framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(name, style = type(12, weight = FontWeight.SemiBold, line = XS))
        Text(words, style = type(11, Ink.secondary, line = 1.4))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = actions)
}

@Composable
private fun PasskeyRow(model: AppModel, passkey: Passkey) = Named(passkey.name, passkey.words()) {
    for ((what, sheet) in listOf("Rename" to Sheet::RenamePasskey, "Remove" to Sheet::RemovePasskey)) Btn(
        what, { model.open(sheet(AccountForm(model), passkey)) }, Modifier.semantics { contentDescription = "$what ${passkey.name}" },
        tone = Tone.Outline, small = true,
    )
}

@Composable
private fun DeviceRow(model: AppModel, device: Device) = Named(device.name, device.words()) {
    if (device.thisOne) Text("This device", style = type(11, Ink.label))
    else Btn(
        "Sign out", { model.endDevice(device.id) }, Modifier.semantics { contentDescription = "Sign out ${device.name}" },
        tone = Tone.Outline, small = true, enabled = model.ending == null,
    )
}

private const val IS_IT_YOU = "Is it you?"

/** Up while the API wants a proof that it is the person; then `change` goes on. */
@Composable
internal fun ProvenFirst(model: AppModel, form: AccountForm, change: @Composable () -> Unit) {
    val proof = form.proof ?: return change()
    if (proof.code == null) PasskeyOrCode(form)
    else CodeForm(
        proof.code, model.address, "It is me", "Checking…", form.busy, form.problem,
        onCode = form::answerProof, onResend = form::sendProof, title = IS_IT_YOU,
    )
}

@Composable
private fun PasskeyOrCode(form: AccountForm) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FormTitle(IS_IT_YOU)
    Text("Show it with your passkey, or with a code sent to your email.", style = type(14, line = 1.4))
    Problem(form.problem)
    val waiting = form.busy == Busy.Passkey
    val free = form.busy == null
    Btn(if (waiting) "Waiting for your passkey…" else "Use a passkey", form::provePasskey, Modifier.fillMaxWidth(), enabled = free || waiting, working = waiting)
    Btn(if (form.busy == Busy.Sending) "Sending…" else "Email me a code", form::sendProof, Modifier.fillMaxWidth(), tone = Tone.Outline, enabled = free)
}

@Composable
fun ChangeEmailSheet(model: AppModel, form: AccountForm) = Modal("Change email", model::closeSheet, footer = null) {
    ProvenFirst(model, form) {
        val sent = form.sent
        if (sent == null) NewAddress(form)
        else CodeForm(
            sent, form.address.trim(), "Change email", "Changing…", form.busy, form.problem,
            onCode = form::answerCode, onResend = form::sendCode, onOther = form::startOver,
        )
    }
}

@Composable
private fun NewAddress(form: AccountForm) {
    val full = looksLikeEmail(form.address)
    val send = { if (full) form.sendCode() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Everything you logged stays. Your sign-in codes go to the new address, and your other devices are signed out.", style = Type.sub)
        Field(
            "New email", form.address, { form.address = it }, placeholder = "you@example.com",
            keyboardType = KeyboardType.Email, fills = ContentType.EmailAddress, focus = focus, onDone = send,
        )
        Problem(form.problem)
        val busy = form.busy != null
        Btn(if (busy) "Sending…" else "Send code", send, Modifier.fillMaxWidth(), enabled = full, working = busy)
    }
}

@Composable
fun AddPasskeySheet(model: AppModel, form: AccountForm) = Modal("Add a passkey", model::closeSheet, footer = null) {
    ProvenFirst(model, form) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your finger, face or screen lock signs you in, in place of a code.", style = type(14, line = 1.4))
            Text("Add one only on a device that is yours: whoever can unlock it can sign in. Codes go on working.", style = Type.sub)
            Problem(form.problem)
            val busy = form.busy != null
            Btn(if (busy) "Adding…" else "Add a passkey", form::addPasskey, Modifier.fillMaxWidth(), working = busy)
        }
    }
}

@Composable
fun RemovePasskeySheet(model: AppModel, form: AccountForm, passkey: Passkey) = Modal("Remove passkey", model::closeSheet, footer = null) {
    ProvenFirst(model, form) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(passkey.name) }
                    append(" will not sign you in any more.")
                },
                style = type(14, line = 1.4),
            )
            Text(
                "Your phone or browser may go on showing it until you delete it there too. Devices that are signed in stay signed in.",
                style = Type.sub,
            )
            Problem(form.problem)
            val busy = form.busy != null
            Btn(if (busy) "Removing…" else "Remove it", { form.removePasskey(passkey.id) }, Modifier.fillMaxWidth(), tone = Tone.Danger, working = busy)
        }
    }
}

@Composable
fun RenamePasskeySheet(model: AppModel, form: AccountForm, passkey: Passkey) = Modal("Rename passkey", model::closeSheet, footer = null) {
    var name by rememberSaveable { mutableStateOf(passkey.name) }
    val save = { if (name.isNotBlank()) form.renamePasskey(passkey.id, name) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Name", name, { name = it.take(60) }, focus = focus, onDone = save)
        Problem(form.problem)
        val busy = form.busy != null
        Btn(if (busy) "Saving…" else "Save", save, Modifier.fillMaxWidth(), enabled = name.isNotBlank(), working = busy)
    }
}

@Composable
fun DeleteAccountSheet(model: AppModel, form: AccountForm) = Modal("Delete account", model::closeSheet, footer = null) {
    ProvenFirst(model, form) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("This deletes your account and everything you logged, at once. It cannot be taken back.", style = type(14, line = 1.4))
            Text("Want to keep a copy? Export your data in Settings first.", style = Type.sub)
            Problem(form.problem)
            val busy = form.busy != null
            Btn(if (busy) "Deleting…" else "Delete my account", form::delete, Modifier.fillMaxWidth(), tone = Tone.Danger, working = busy)
        }
    }
}

/** Said over an empty screen: none of the account is left to stand behind it. */
@Composable
fun AccountDeleted(model: AppModel) = Box(Modifier.fillMaxSize()) {
    Modal("Account deleted", model::deletedSeen, footer = null) {
        Text("Your account and everything in it are deleted.", style = type(14, line = 1.4))
        Btn("Close", model::deletedSeen, Modifier.fillMaxWidth())
    }
}
