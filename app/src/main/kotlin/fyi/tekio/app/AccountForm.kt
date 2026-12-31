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
 * What changes the account (RFC 0119): a new address, or the end of it. The API
 * wants a proof from the last 10 minutes that it is the person, and only it
 * counts them: the change is asked for first, "Is it you?" comes up when the API
 * says so, and the right code there runs the same change again.
 */
class AccountForm(private val model: AppModel) {
    /** The new address, as typed. */
    var address by mutableStateOf("")

    /** The code sent to the new address. */
    var sent by mutableStateOf<String?>(null)
        private set

    /** The code "Is it you?" waits for. */
    var proof by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf<Busy?>(null)
        private set
    var problem by mutableStateOf<SignInProblem?>(null)
        private set
    private var change: () -> Unit = {}

    /** Emails a code to the new address, or another one. */
    fun sendCode() = ask({ it.sendChangeCode(address) }) { sent = it }

    fun delete() = ask(Person::deleteAccount) { model.accountDeleted() }

    /** Emails the code that says "it is me", or another one. */
    fun sendProof() = step(Busy.Sending, Person::sendConfirmCode, { problem = signInProblem(it, TAKEN_ALREADY) }) { proof = it }

    fun answerProof(code: String) {
        val id = proof ?: return
        step(Busy.Checking, { it.confirm(id, code) }, { problem = signInProblem(it, TAKEN_ALREADY) }) {
            proof = null
            change()
        }
    }

    fun answerCode(code: String) {
        val id = sent ?: return
        step(Busy.Checking, { it.changeEmail(id, code, address) }, { problem = signInProblem(it, TAKEN_MOVING) }) { model.emailChanged() }
    }

    /** Back to the field, for another address. */
    fun startOver() {
        sent = null
        problem = null
    }

    private fun <T> ask(call: (Person) -> T, then: (T) -> Unit) {
        change = { ask(call, then) }
        step(Busy.Sending, call, {
            if ((it as? Refused)?.code == "FRESH_SIGN_IN_NEEDED") sendProof() else problem = signInProblem(it, TAKEN_ALREADY)
        }, then)
    }

    private fun <T> step(what: Busy, call: (Person) -> T, failed: (Exception) -> Unit, then: (T) -> Unit) {
        if (busy != null) return
        busy = what
        problem = null
        model.step(this, call, {
            busy = null
            failed(it)
        }) {
            busy = null
            then(it)
        }
    }
}
