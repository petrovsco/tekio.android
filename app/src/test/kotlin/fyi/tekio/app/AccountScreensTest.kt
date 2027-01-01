package fyi.tekio.app

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import fyi.tekio.api.MemoryKeyStore
import fyi.tekio.api.NoAnswer
import fyi.tekio.api.Passkey
import fyi.tekio.api.PasskeyFault
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// My account (RFC 0119): the web's own cases, on an invented account.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class AccountScreensTest : Screens() {
    /** An account that notes what it was asked, and says no in the order of `noes`. */
    private inner class Mine(on: Person = sample("home"), passkeys: Boolean = false) : Person by on {
        val asked = mutableListOf<String>()
        val noes = mutableMapOf<String, ArrayDeque<Exception>>()
        private var account = on.account().run { if (passkeys) this else copy(passkeys = emptyList()) }
        private fun <T> did(what: String, vararg with: String, answer: () -> T): T {
            asked += listOf(what, *with).joinToString(" ")
            noes[what]?.removeFirstOrNull()?.let { throw it }
            return answer()
        }
        fun says(what: String, vararg no: Exception) = apply { noes[what] = ArrayDeque(no.toList()) }
        override fun account() = did("account") { account }
        override fun endDevice(id: String) = did("end", id.take(1)) { account = account.copy(devices = account.devices.filter { it.id != id }) }
        override fun endOtherDevices() = did("end others") { account = account.copy(devices = account.devices.filter { it.thisOne }) }
        override fun sendConfirmCode() = did("prove") { "proof-${asked.count { it == "prove" }}" }
        override fun confirm(id: String, code: String) = did("confirm", id, code) {}
        override fun sendChangeCode(email: String) = did("move", email) { "move-${asked.count { it.startsWith("move") }}" }
        override fun changeEmail(id: String, code: String, email: String) = did("change", id, code) { account = account.copy(email = email) }
        override fun deleteAccount() = did("delete") {}
        override fun askPasskey() = did("ask") { "the account's" }
        override fun confirmWithPasskey(said: String) = did("confirm with", said) {}
        override fun askNewPasskey() = did("ask new") { "a new one" }
        override fun addPasskey(made: String) = did("add", made) {
            account = account.copy(passkeys = account.passkeys + Passkey("66666666-6666-4666-8666-666666666666", "A phone", "2026-12-30T08:00:00.000Z", null))
        }
        override fun renamePasskey(id: String, name: String) = did("rename", id.take(1), name) {
            account = account.copy(passkeys = account.passkeys.map { if (it.id == id) it.copy(name = name) else it })
        }
        override fun removePasskey(id: String) = did("remove", id.take(1)) { account = account.copy(passkeys = account.passkeys.filter { it.id != id }) }
        val changes get() = asked.filter { it != "account" }
    }
    private fun no(code: String, tries: Int? = null) = Refused("The sign-in said no.", code, tries)
    private fun mine(on: Mine = Mine(), phone: Window = Window()): AppModel = around(on, phone).also { compose.runOnIdle { it.go(Tab.Account) } }
    private val code get() = compose.onNodeWithContentDescription("Code")
    private fun askFor(address: String) {
        compose.onNodeWithText("Change email").performClick()
        compose.onNodeWithContentDescription("New email").run { performTextInput(address); performImeAction() }
    }

    @Test fun `My account says where the codes go and what is signed in, this device first`() {
        val model = mine(Mine(passkeys = true))
        shot("account")
        compose.onNodeWithText("added 3 Dec · last used yesterday").assertIsDisplayed()
        compose.onNodeWithText("added today · not used yet").assertIsDisplayed()
        compose.onNodeWithText("or a passkey above.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("someone@example.com").assertIsDisplayed()
        compose.onNodeWithText("Sofia BG · signed in today").assertIsDisplayed()
        compose.onNodeWithText("This device").assertIsDisplayed()
        compose.onNodeWithText("Sofia BG · signed in 3 Dec · last used yesterday").assertIsDisplayed()
        compose.runOnIdle { model.go(Tab.Home) }
        compose.onNode(hasText("MORE")).performClick()
        compose.onNodeWithText("My account").performClick()
        assertEquals(Tab.Account, model.tab)
    }

    @Test fun `a device is signed out, then every other one`() {
        val on = Mine()
        mine(on)
        compose.onNodeWithContentDescription("Sign out Firefox on Linux").performClick()
        compose.onNodeWithText("Firefox on Linux").assertDoesNotExist()
        compose.onNodeWithText("Signed out there.").assertIsDisplayed()
        // With one left its own button is enough.
        compose.onNodeWithText("Sign out all other devices").assertDoesNotExist()
        assertEquals(listOf("end 1"), on.changes)
    }

    @Test fun `all others at once, and a no is said`() {
        val on = Mine().says("end others", NoAnswer(IOException()))
        mine(on)
        tap("Sign out all other devices")
        compose.onNodeWithText("Could not sign it out. Check your connection and try again.").assertIsDisplayed()
        compose.onNodeWithText("Chrome on Windows").assertExists()
        tap("Sign out all other devices")
        compose.onNodeWithText("Chrome on Windows").assertDoesNotExist()
        compose.onNodeWithText("Something you do not know?", substring = true).assertDoesNotExist()
        shot("account-alone")
    }

    @Test fun `an account that cannot be read says so, never an empty one`() {
        mine(Mine().says("account", NoAnswer(IOException())))
        compose.onNodeWithText("Your account could not be read from the server.").assertIsDisplayed()
        shot("account-failed")
        tap("Try again")
        compose.onNodeWithText("someone@example.com").assertIsDisplayed()
    }

    @Test fun `a passkey is added at the phone's own window, and closing it changes nothing`() {
        val on = Mine()
        val phone = Window()
        mine(on, phone)
        compose.onNodeWithText("Sign in with your finger, face or screen lock, without a code.").assertIsDisplayed()
        tap("Add a passkey")
        shot("account-passkey-add")
        val add = compose.onAllNodesWithText("Add a passkey").filterToOne(hasClickAction() and hasAnySibling(hasText("Add one only", substring = true)))
        phone.person = { null }
        add.performClick()
        assertEquals(listOf("ask new"), on.changes)
        phone.person = { throw PasskeyFault(PasskeyFault.Why.HasOne) }
        add.performClick()
        compose.onNodeWithText("This phone already has a passkey for your account.").assertIsDisplayed()
        shot("account-passkey-has-one")
        phone.person = { "made" }
        add.performClick()
        assertEquals("add made", on.changes.last())
        assertEquals("make a new one", phone.asked.last())
        compose.onNodeWithText("Passkey added.").assertIsDisplayed()
        compose.onNodeWithText("Add one only", substring = true).assertDoesNotExist()
        compose.onNodeWithText("added today · not used yet").assertExists()
    }

    @Test fun `whoever has a passkey shows it is them with that one first, and nothing is emailed`() {
        val on = Mine(passkeys = true).says("remove", no("FRESH_SIGN_IN_NEEDED"))
        val phone = Window()
        val model = mine(on, phone)
        compose.onNodeWithContentDescription("Remove Chrome on Windows").performScrollTo().performClick()
        compose.onNodeWithText("Chrome on Windows will not sign you in any more.").assertIsDisplayed()
        shot("account-passkey-remove")
        compose.onNodeWithText("Remove it").performClick()
        compose.onNodeWithText("Show it with your passkey, or with a code sent to your email.").assertIsDisplayed()
        shot("account-is-it-you-passkey")
        val held = CompletableDeferred<String?>()
        phone.person = { held.await() }
        compose.onNodeWithText("Use a passkey").performClick()
        compose.onNodeWithText("Waiting for your passkey…").assertIsDisplayed()
        compose.onNodeWithText("Email me a code").assertIsNotEnabled()
        held.complete("picked")
        compose.onNodeWithText("Passkey removed.").assertIsDisplayed()
        assertEquals(listOf("remove 5", "ask", "confirm with picked", "remove 5"), on.changes)
        assertNull(model.sheet)
        compose.onNodeWithContentDescription("Remove Chrome on Windows").assertDoesNotExist()
    }

    @Test fun `a passkey that is not taken leaves the code by email`() {
        val on = Mine(passkeys = true).says("move", no("FRESH_SIGN_IN_NEEDED")).says("confirm with", no("PASSKEY_REFUSED"))
        mine(on)
        askFor("new@example.com")
        compose.onNodeWithText("Use a passkey").performClick()
        compose.onNodeWithText("That passkey was not accepted. Use a code from your email instead.").assertIsDisplayed()
        compose.onNodeWithText("Email me a code").performClick()
        compose.onNodeWithText("We sent a code to someone@example.com.").assertIsDisplayed()
        code.performTextInput("11111111")
        compose.onNodeWithText("We sent a code to new@example.com.").assertIsDisplayed()
    }

    @Test fun `a passkey gets another name, which needs no proof`() {
        val on = Mine(passkeys = true).says("rename", no("NAME_NOT_VALID"))
        mine(on)
        compose.onNodeWithContentDescription("Rename Chrome on Windows").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Name").assert(hasText("Chrome on Windows")).performTextReplacement(" ")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Name").performTextReplacement("...")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("A name needs a letter or a number.").assertIsDisplayed()
        shot("account-passkey-rename")
        compose.onNodeWithContentDescription("Name").run { performTextReplacement("The laptop"); performImeAction() }
        assertEquals("rename 5 The laptop", on.changes.last())
        compose.onNodeWithText("Renamed.").assertIsDisplayed()
        compose.onNodeWithText("The laptop").assertExists()
    }

    @Test fun `where the phone cannot use one, they are listed and a code proves who it is`() {
        val on = Mine(passkeys = true).says("move", no("FRESH_SIGN_IN_NEEDED"))
        mine(on, Window(work = false))
        compose.onNodeWithText("Add a passkey").assertDoesNotExist()
        compose.onNodeWithText("You cannot make one here.").assertExists()
        shot("account-passkeys-elsewhere")
        askFor("new@example.com")
        compose.onNodeWithText("We sent a code to someone@example.com.").assertIsDisplayed()
    }

    @Test fun `after a fresh sign-in a new address asks for its own code only`() {
        val on = Mine()
        val model = mine(on)
        compose.onNodeWithText("Change email").performClick()
        shot("account-email")
        compose.onNodeWithText("Send code").assertIsNotEnabled()
        compose.onNodeWithContentDescription("New email").performTextInput(" new@example.com ")
        compose.onNodeWithText("Send code").performClick()
        compose.onNodeWithText("We sent a code to new@example.com.").assertIsDisplayed()
        shot("account-email-code")
        code.performTextInput("12345678")
        assertEquals("change move-1 12345678", on.changes.last())
        assertFalse(on.asked.contains("prove"))
        assertNull(model.sheet)
        compose.onNodeWithText("Email changed. Your other devices were signed out.").assertIsDisplayed()
    }

    @Test fun `when the API wants to know who it is, the right code goes on by itself`() {
        val on = Mine().says("move", no("FRESH_SIGN_IN_NEEDED"))
        mine(on)
        askFor("new@example.com")
        compose.onNodeWithText("Is it you?").assertIsDisplayed()
        compose.onNodeWithText("We sent a code to someone@example.com.").assertIsDisplayed()
        compose.onNodeWithText("Use a different address").assertDoesNotExist()
        shot("account-is-it-you")
        code.performTextInput("11111111")
        compose.onNodeWithText("We sent a code to new@example.com.").assertIsDisplayed()
        // The second question starts empty.
        compose.onNode(hasSetTextAction() and hasText("11111111")).assertDoesNotExist()
        code.performTextInput("22222222")
        assertEquals(listOf("move new@example.com", "prove", "confirm proof-1 11111111", "move new@example.com", "change move-2 22222222"), on.changes)
    }

    @Test fun `a proof that grew old while the code was read is asked for again`() {
        val on = Mine()
        mine(on)
        askFor("new@example.com")
        on.says("move", no("FRESH_SIGN_IN_NEEDED"))
        compose.onNodeWithText("Send a new code").performClick()
        compose.onNodeWithText("Is it you?").assertIsDisplayed()
        code.performTextInput("11111111")
        compose.onNodeWithText("We sent a code to new@example.com.").assertIsDisplayed()
    }

    @Test fun `an address that is taken leaves only another address`() {
        mine(Mine().says("change", no("EMAIL_TAKEN")))
        askFor("new@example.com")
        code.performTextInput("12345678")
        compose.onNodeWithText("Another account has that address, or had it in the last 7 days.").assertIsDisplayed()
        code.assertIsNotEnabled()
        compose.onNodeWithText("Send a new code").assertDoesNotExist()
        shot("account-email-taken")
        compose.onNodeWithText("Use a different address").performClick()
        compose.onNodeWithContentDescription("New email").assert(hasText("new@example.com"))
    }

    @Test fun `the address there is already says so`() {
        mine(Mine().says("move", no("EMAIL_TAKEN")))
        askFor("someone@example.com")
        compose.onNodeWithText("That is your address already.").assertIsDisplayed()
        compose.onNodeWithContentDescription("New email").assertIsDisplayed()
    }

    @Test fun `a wrong code says how many tries are left, and a dead one asks for another`() {
        val on = Mine().says("change", no("WRONG_CODE", 2), no("CODE_ENDED"))
        mine(on)
        askFor("new@example.com")
        code.performTextInput("11111111")
        compose.onNodeWithText("That is not the code. 2 tries left.").assertIsDisplayed()
        code.performTextReplacement("22222222")
        code.assertIsNotEnabled()
        compose.onNodeWithText("Send a new code").performClick()
        code.performTextInput("33333333")
        assertEquals("change move-2 33333333", on.changes.last())
    }

    @Test fun `deleting waits for its button and the proof, and then leaves nothing`() {
        val on = Mine().says("delete", no("FRESH_SIGN_IN_NEEDED"))
        val model = mine(on)
        compose.onNodeWithText("Delete account").performClick()
        shot("account-delete")
        assertEquals(emptyList<String>(), on.changes)
        compose.onNodeWithText("Delete my account").performClick()
        compose.onNodeWithText("Is it you?").assertIsDisplayed()
        code.performTextInput("11111111")
        assertEquals(listOf("delete", "prove", "confirm proof-1 11111111", "delete"), on.changes)
        compose.onNodeWithText("Your account and everything in it are deleted.").assertIsDisplayed()
        shot("account-deleted")
        assertFalse(model.signedIn)
        assertNull(model.home)
        assertNull(model.rows)
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Send code").assertIsDisplayed()
    }

    @Test fun `a deletion with no answer is not said to be done`() {
        val model = mine(Mine().says("delete", NoAnswer(IOException())))
        compose.onNodeWithText("Delete account").performClick()
        compose.onNodeWithText("Delete my account").performClick()
        compose.onNodeWithText("No answer from the server. Check your connection and try again.").assertIsDisplayed()
        assertTrue(model.signedIn)
        assertFalse(model.deleted)
    }

    @Test fun `a half-typed form follows the person to a new address, and goes with a deleted account`() {
        val keys = MemoryKeyStore("session-1", "device-1", "old@example.com")
        val kept = Kept("folded" to "plan")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val at = request.url.encodedPath
                val body = when {
                    at.endsWith("/view/home") -> fixture("views/home.json")
                    at.endsWith("/api/start") -> fixture("views/start.json")
                    at.endsWith("/auth/v1/account") && request.method == "GET" -> fixture("views/account.json")
                    at.endsWith("/account/email") -> """{"id":"0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11"}"""
                    at.endsWith("/sync/garmin") -> "null"
                    "/account" in at -> return MockResponse.Builder().code(204).build()
                    else -> return MockResponse.Builder().code(503).build()
                }
                return MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()
            }
        }
        val model = open(keys, store = kept)
        compose.runOnIdle { model.log.name("Back Squat") }
        assertTrue("old@example.com" in kept.all.getValue("draft")!!)
        compose.runOnIdle { model.go(Tab.Account) }
        askFor("new@example.com")
        code.performTextInput("12345678")
        assertEquals("new@example.com", keys.email)
        assertTrue("new@example.com" in kept.all.getValue("draft")!!)
        compose.onNodeWithText("Delete account").performClick()
        compose.onNodeWithText("Delete my account").performClick()
        compose.onNodeWithText("Account deleted").assertIsDisplayed()
        // Nothing of theirs is left on the phone.
        assertEquals(emptyMap<String, String?>(), kept.all)
        assertNull(keys.sessionKey)
    }
}
