package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import fyi.tekio.api.SignInProblem
import fyi.tekio.api.TAKEN_ALREADY
import fyi.tekio.api.TAKEN_MOVING
import fyi.tekio.api.signInProblem
import fyi.tekio.app.SignInState.Busy

/**
 * What changes the account (RFC 0119): a new address, a passkey more or less, or
 * the end of it. The API wants a proof from the last 10 minutes that it is the
 * person, and only it counts them: the change is asked for first, "Is it you?"
 * comes up when the API says so, and the right answer there runs the same change
 * again.
 */
class AccountForm(private val model: AppModel) {
    /** What "Is it you?" waits for: the code sent under `code`, or, before one
     *  was asked for, a passkey. */
    data class Proof(val code: String? = null)

    /** The new address, as typed. */
    var address by mutableStateOf("")

    /** The code sent to the new address. */
    var sent by mutableStateOf<String?>(null)
        private set

    /** There while "Is it you?" waits. */
    var proof by mutableStateOf<Proof?>(null)
        private set
    var busy by mutableStateOf<Busy?>(null)
        private set
    var problem by mutableStateOf<SignInProblem?>(null)
        private set
    private var change: () -> Unit = {}

    /** Emails a code to the new address, or another one. */
    fun sendCode() = proven { step(Busy.Sending, { it.sendChangeCode(address) }, ::refused) { sent = it } }

    fun delete() = proven { step(Busy.Sending, Person::deleteAccount, ::refused) { model.accountDeleted() } }

    fun addPasskey() = proven {
        passkey(Person::askNewPasskey, Passkeys::make, Person::addPasskey, ::refused) { model.accountChanged(this, "Passkey added.") }
    }

    fun removePasskey(id: String) = proven {
        step(Busy.Sending, { it.removePasskey(id) }, ::refused) { model.accountChanged(this, "Passkey removed.") }
    }

    fun renamePasskey(id: String, name: String) = step(Busy.Sending, { it.renamePasskey(id, name) }) { model.accountChanged(this, "Renamed.") }

    /** Emails the code that says "it is me", or another one. */
    fun sendProof() = step(Busy.Sending, Person::sendConfirmCode) { proof = Proof(it) }

    fun answerProof(code: String) {
        val id = proof?.code ?: return
        step(Busy.Checking, { it.confirm(id, code) }) { goOn() }
    }

    fun provePasskey() = passkey(Person::askPasskey, Passkeys::use, Person::confirmWithPasskey) { goOn() }

    fun answerCode(code: String) {
        val id = sent ?: return
        step(Busy.Checking, { it.changeEmail(id, code, address) }, { problem = signInProblem(it, TAKEN_MOVING) }) {
            model.emailChanged(this)
        }
    }

    /** Back to the field, for another address. */
    fun startOver() {
        sent = null
        problem = null
    }

    /** Runs a change that the API may want a proof for first. */
    private fun proven(what: () -> Unit) {
        change = what
        what()
    }

    private fun refused(e: Exception) {
        if ((e as? Refused)?.code != "FRESH_SIGN_IN_NEEDED") return told(e)
        // Nobody who has a passkey gets an email they did not ask for.
        if (model.passkeyProves) proof = Proof() else sendProof()
    }

    private fun goOn() {
        proof = null
        change()
    }

    private fun told(e: Exception) {
        problem = signInProblem(e, TAKEN_ALREADY)
    }

    private fun <T> step(what: Busy, call: (Person) -> T, failed: (Exception) -> Unit = ::told, then: (T) -> Unit) = waiting(what) {
        model.step(this, call, over(failed), over(then))
    }

    /** Asks the phone for a passkey; closing its window leaves the form as it was. */
    private fun passkey(
        ask: (Person) -> String,
        phone: suspend Passkeys.(String) -> String?,
        answer: (Person, String) -> Unit,
        failed: (Exception) -> Unit = ::told,
        then: () -> Unit,
    ) = waiting(Busy.Passkey) { model.passkey(this, ask, phone, answer, over(failed), over { if (it) then() }) }

    private fun waiting(what: Busy, start: () -> Unit) {
        if (busy != null) return
        busy = what
        problem = null
        start()
    }

    private fun <T> over(then: (T) -> Unit): (T) -> Unit = {
        busy = null
        then(it)
    }
}
