package fyi.tekio.app

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import fyi.tekio.api.CONSENT_NEEDED
import fyi.tekio.api.Entry
import fyi.tekio.api.NoAnswer
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import fyi.tekio.api.Setting
import fyi.tekio.api.SignedOut
import fyi.tekio.api.logs
import fyi.tekio.client.models.HealthConsent
import fyi.tekio.client.models.SyncRun
import fyi.tekio.client.models.UserProfile.HrMaxSource
import fyi.tekio.client.models.UserProfile.WeekStartDay
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The yes to keeping health data (RFC 0120), on invented rows.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ConsentScreensTest : Screens() {
    /** An account the API keeps no health data for until it agreed. */
    private inner class Careful(val log: Log = Log(), var agreed: Boolean = false) : Person by log {
        val said = mutableListOf<String>()
        var unread: Exception? = null
        private fun <T> ifAgreed(no: String, call: () -> T): T = if (agreed) call() else throw Refused(no, CONSENT_NEEDED)
        override fun add(entry: Entry) = if (entry is Entry.Lift) log.add(entry) else ifAgreed(NOT_SAVED) { log.add(entry) }
        override fun set(setting: Setting) = if (setting is Setting.HrMax) ifAgreed(NOT_SAVED) { log.set(setting) } else log.set(setting)
        override fun askSync(): SyncRun = ifAgreed("Not synced: Garmin needs your yes.") { log.askSync() }
        override fun healthConsent(): HealthConsent = unread?.let { throw it } ?: sample("home").run {
            healthConsent().let { if (agreed) agreeToHealthData(it.version) else it }
        }
        override fun agreeToHealthData(version: String): HealthConsent {
            said += "yes to $version"
            agreed = true
            return healthConsent()
        }
        override fun withdrawHealthConsent() {
            said += "taken back"
            agreed = false
        }
    }

    private val box get() = compose.onNode(isToggleable() and hasText("I agree that Tekiō", substring = true))
    private val question get() = compose.onNodeWithText("Heart rate, heart rate variability", substring = true)
    private fun press(text: String) = compose.onNodeWithText(text).performClick()
    private fun weigh(on: Careful): AppModel = around(on).also {
        compose.onNode(hasText("WEIGHT")).performScrollTo().performClick()
        press("Log 72.5 kg")
    }
    private fun health(on: Careful): AppModel = around(on).also {
        compose.runOnIdle { it.go(Tab.Settings) }
        tap("Your health data")
    }

    @Test fun `the first weight asks, and goes in after the yes`() {
        val on = Careful()
        val model = weigh(on)
        shot("consent-ask")
        box.assertIsOff()
        compose.onNodeWithText("Agree").assertIsNotEnabled()
        assertEquals(emptyList<Any>(), on.log.sent)
        box.performClick()
        shot("consent-ticked")
        press("Agree")
        shot("consent-agreed")
        question.assertDoesNotExist()
        assertEquals(listOf("yes to 2026-12-31"), on.said)
        assertEquals(listOf<Any>(Entry.Weight(today, 72.5)), on.log.sent)
        compose.runOnIdle { assertNull(model.sheet) }
    }

    @Test fun `not now says what was not saved and keeps the form`() {
        val on = Careful()
        val model = weigh(on)
        press("Not now")
        shot("consent-no")
        compose.onNodeWithText(NOT_SAVED).assertIsDisplayed()
        compose.onNodeWithText("Log 72.5 kg").assertIsDisplayed()
        // Asked again at the next one, and the way back is a no as well.
        press("Log 72.5 kg")
        question.assertIsDisplayed()
        compose.runOnIdle { back() }
        question.assertDoesNotExist()
        assertTrue(model.sheet is Sheet.Fold)
        assertEquals(emptyList<Any>(), on.log.sent)
    }

    @Test fun `an account that agreed elsewhere meanwhile is not asked`() {
        val on = object : Person by Careful(agreed = true) {
            var first = true
            val sent = mutableListOf<Entry>()
            override fun add(entry: Entry): String {
                if (first) throw Refused(NOT_SAVED, CONSENT_NEEDED).also { first = false }
                sent += entry
                return "new1"
            }
        }
        val model = around(on)
        compose.runOnIdle { model.write({ it.add(Entry.Weight(today, 72.5)) }) }
        question.assertDoesNotExist()
        assertNull(model.asking)
        assertEquals(listOf<Any>(Entry.Weight(today, 72.5)), on.sent)
    }

    @Test fun `a refused max heart rate goes back, and the next setting still goes out`() {
        val on = Careful()
        val model = around(on)
        compose.runOnIdle { model.go(Tab.Profile) }
        val before = on.log.rows().profile.hrMaxStored
        compose.onNodeWithContentDescription("Measured max (bpm)").run { performTextReplacement("191"); performImeAction() }
        question.assertIsDisplayed()
        press("Not now")
        compose.runOnIdle { assertEquals(before, model.rows!!.profile.hrMaxStored) }
        compose.runOnIdle { model.set(Setting.WeekStarts(WeekStartDay.SUNDAY)) }
        compose.waitForIdle()
        assertEquals(listOf<Any>(Setting.WeekStarts(WeekStartDay.SUNDAY)), on.log.sent)
        compose.runOnIdle { model.set(Setting.HrMax(191, HrMaxSource.TYPED)) }
        box.performClick()
        press("Agree")
        assertEquals(Setting.HrMax(191, HrMaxSource.TYPED), on.log.sent.last())
    }

    @Test fun `Garmin waits for the yes`() {
        val model = around(Careful())
        compose.runOnIdle(model::syncGarmin)
        question.assertIsDisplayed()
        press("Not now")
        assertFalse(model.sync.syncing)
        assertEquals("Not synced: Garmin needs your yes.", model.sync.failed)
    }

    @Test fun `a copy asks once and goes on where it stopped`() {
        val on = Careful()
        val all = on.log.rows().logs()
        on.log.change { it.copy(weights = it.weights.drop(1), donations = emptyList(), bodyweight = emptyList()) }
        val model = around(on)
        compose.runOnIdle { model.go(Tab.Settings) }
        compose.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("a copy", all.text))
        tap("Import from clipboard")
        press("Load")
        box.performClick()
        press("Agree")
        compose.onNodeWithText("Data imported!").assertIsDisplayed()
        assertEquals(1, on.said.size)
        assertEquals(1, on.log.sent.count { it is Entry.Lift })
        assertEquals(2, on.log.sent.count { it is Entry.Weight })
    }

    @Test fun `Settings asks, and says when the yes was given`() {
        val on = Careful()
        val model = health(on)
        shot("consent-settings")
        box.performClick()
        press("Agree")
        compose.onNodeWithText("You agreed on 29 Dec.").assertIsDisplayed()
        shot("consent-given")
        compose.onNodeWithContentDescription("Close").performClick()
        shot("consent-row")
        assertNull(model.sheet)
        // Known now, so nothing is asked again.
        compose.runOnIdle { model.write({ it.add(Entry.Weight(today, 72.5)) }) }
        question.assertDoesNotExist()
        assertEquals(1, on.log.sent.size)
    }

    @Test fun `the yes is taken back, and everything is read again`() {
        val on = Careful(agreed = true)
        val model = health(on)
        press("Take back my yes")
        shot("consent-delete")
        compose.onNodeWithText("Delete your health data?").assertIsDisplayed()
        press("Keep it")
        press("Take back my yes")
        assertEquals(emptyList<String>(), on.said)
        on.log.change { it.copy(sleep = emptyList(), bodyweight = emptyList()) }
        press("Delete health data")
        shot("consent-deleted")
        assertEquals(listOf("taken back"), on.said)
        compose.onNodeWithText("Health data deleted.").assertIsDisplayed()
        assertNull(model.sheet)
        assertEquals(emptyList<Any>(), model.rows!!.sleep)
        compose.runOnIdle { model.write({ it.add(Entry.Weight(today, 72.5)) }) }
        question.assertIsDisplayed()
    }

    @Test fun `words that cannot be read say so, and never an empty question`() {
        val on = Careful().apply { unread = NoAnswer(IOException()) }
        health(on)
        shot("consent-failed")
        compose.onNodeWithText("The text about your health data could not be read from the server.").assertIsDisplayed()
        compose.onNodeWithText("Agree").assertDoesNotExist()
        on.unread = null
        press("Try again")
        question.assertIsDisplayed()
    }

    @Test fun `a session that ended takes the question with it`() {
        val on = Careful().apply { unread = SignedOut() }
        val model = around(on)
        compose.runOnIdle { model.set(Setting.HrMax(191, HrMaxSource.TYPED)) }
        compose.waitForIdle()
        assertFalse(model.signedIn)
        assertNull(model.asking)
        // The next person's settings are not held up by it.
        on.unread = null
        compose.runOnIdle { model.lookAround(); model.set(Setting.WeekStarts(WeekStartDay.SUNDAY)) }
        compose.waitForIdle()
        assertEquals(listOf<Any>(Setting.WeekStarts(WeekStartDay.SUNDAY)), on.log.sent)
    }

    private companion object {
        const val NOT_SAVED = "Not saved: Tekiō keeps health data only if you agree."
    }
}
