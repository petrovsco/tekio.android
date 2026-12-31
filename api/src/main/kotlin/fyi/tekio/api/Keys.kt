package fyi.tekio.api

/** The code a person was just emailed: what it is answered with, where it
 *  went, and when, because the phone may close the app while they read it. */
data class AskedCode(val id: String, val email: String, val at: Long) {
    companion object {
        /** How long a code works, in seconds (`packages/signin` in tekio.api). */
        const val LIVES = 10 * 60
    }
}

/** What the app remembers of its sign-in (RFC 0119). On the phone it is sealed
 *  with a key in the Android Keystore; in a test it is memory. */
interface KeyStore {
    /** The session's key. Whoever has it is signed in. */
    var sessionKey: String?

    /** This installation's own key, given with the first code and kept for good:
     *  a code works only on the device that asked for it. */
    var deviceKey: String?

    /** The address signed in with: a half-typed form is kept for it alone. */
    var email: String?
    var asked: AskedCode?
}

class MemoryKeyStore(
    override var sessionKey: String? = null,
    override var deviceKey: String? = null,
    override var email: String? = null,
    override var asked: AskedCode? = null,
) : KeyStore
