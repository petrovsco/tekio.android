package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import fyi.tekio.client.models.HealthConsent

/**
 * The yes to keeping health data (RFC 0120): the words, a box nobody ticked
 * beforehand, and later the way to take it back. It comes up over the entry
 * that needs it, or from Settings.
 *
 * @param onAgreed sends on the entry that waits.
 */
class ConsentForm(private val model: AppModel, private val onAgreed: () -> Unit = {}) {
    var consent by mutableStateOf<HealthConsent?>(null)
        private set

    /** The words could not be read. */
    var failed by mutableStateOf(false)
        private set
    var ticked by mutableStateOf(false)

    /** Asked whether they really want it all deleted. */
    var deleting by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    fun read() {
        failed = false
        model.step(this, Person::healthConsent, { failed = true }) {
            consent = it
            // Agreed on another device since: the entry that waits can go on.
            if (it.given != null) went()
        }
    }

    fun agree() {
        val read = consent ?: return
        change({ it.agreeToHealthData(read.version) }) {
            consent = it
            went()
        }
    }

    fun askToDelete(yes: Boolean) {
        problem = null
        deleting = yes
    }

    fun delete() = change(Person::withdrawHealthConsent) { model.healthDataDeleted() }

    private fun went() {
        model.agreed(true)
        onAgreed()
    }

    private fun <T> change(call: (Person) -> T, then: (T) -> Unit) {
        if (busy) return
        busy = true
        problem = null
        model.step(this, call, {
            busy = false
            problem = (it as? Refused)?.reason ?: "That did not reach the server. Try again."
        }) {
            busy = false
            then(it)
        }
    }
}
