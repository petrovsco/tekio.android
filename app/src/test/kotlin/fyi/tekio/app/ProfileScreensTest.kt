package fyi.tekio.app

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import fyi.tekio.api.Person
import fyi.tekio.api.Setting
import fyi.tekio.client.models.ProfileView
import fyi.tekio.client.models.ReadinessMethodRow
import fyi.tekio.client.models.UserProfile
import fyi.tekio.client.models.UserProfile.HrMaxSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

// The Profile screen, on an invented person: the max heart rate and the readiness method.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class ProfileScreensTest : Screens() {
    private fun profile(on: Person = sample("home")): AppModel = around(on).also { compose.runOnIdle { it.go(Tab.Profile) } }
    private val everything = UserProfile(UserProfile.WeekStartDay.MONDAY, 185.0, HrMaxSource.TYPED, "1990-01-01", UserProfile.ReadinessMethod.OVERNIGHT_HRV)
    private fun set() = Log(sample("home", profile = "profile-set")).change { it.copy(profile = everything) }
    private val bpm get() = compose.onNodeWithContentDescription("Measured max (bpm)")

    @Test fun `Profile says what is read and where it came from`() {
        profile()
        shot("profile")
        compose.onNodeWithText("No number yet", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Reading overnight HRV, the best you have data for.").assertIsDisplayed()
        compose.onNode(hasText("Overnight HRV")).assertIsSelected()
        compose.onNode(hasText("Check-in")).assertIsNotSelected()
        compose.onNodeWithText("Use the best method I have data for").assertDoesNotExist()
    }

    @Test fun `with no watch connected it says how`() {
        profile(set())
        tap("How to connect Garmin")
        shot("profile-set")
        compose.onNodeWithText("Garmin reaches Tekiō through a daily sync", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Birth date, 1 Jan 1990").assertIsDisplayed()
    }

    @Test fun `the tracker's peak is taken with a tap`() {
        val log = Log()
        profile(log)
        tap("Use 176")
        assertEquals(listOf<Any>(Setting.HrMax(176, HrMaxSource.TRACKER)), log.sent)
        bpm.assert(hasText("176"))
    }

    @Test fun `a typed number is saved when the field is left, and an empty one takes it back`() {
        val log = set()
        profile(log)
        bpm.performTextReplacement("191")
        assertEquals(emptyList<Any>(), log.sent)
        bpm.performImeAction()
        compose.waitForIdle()
        assertEquals(listOf<Any>(Setting.HrMax(191, HrMaxSource.TYPED)), log.sent)
        bpm.performTextReplacement("")
        bpm.performImeAction()
        compose.waitForIdle()
        assertEquals(Setting.HrMax(null, HrMaxSource.TYPED), log.sent.last())
        assertNull(log.rows().profile.hrMaxStored)
    }

    @Test fun `a number typed on the way out is saved too`() {
        val log = Log()
        val model = profile(log)
        bpm.performTextReplacement("188")
        compose.onNode(hasText("WEIGHTS")).performClick()
        compose.waitForIdle()
        assertEquals(Tab.Weights, model.tab)
        assertEquals(listOf<Any>(Setting.HrMax(188, HrMaxSource.TYPED)), log.sent)
    }

    @Test fun `a method is picked, and given back`() {
        val log = Log()
        profile(log)
        compose.onNode(hasText("Check-in")).performClick()
        compose.onNode(hasText("Check-in")).assertIsSelected()
        compose.onNode(hasText("Overnight HRV")).assertIsNotSelected()
        tap("Use the best method I have data for")
        compose.onNode(hasText("Overnight HRV")).assertIsSelected()
        assertEquals(listOf<Any>(Setting.Readiness(ReadinessMethodRow.Method.CHECK_IN), Setting.Readiness(null)), log.sent)
    }

    @Test fun `a birth date is cleared from its calendar`() {
        val log = set()
        profile(log)
        compose.onNodeWithContentDescription("Birth date, 1 Jan 1990").performClick()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithContentDescription("Birth date, Not set").assertIsDisplayed()
        assertEquals(listOf<Any>(Setting.BirthDate(null)), log.sent)
    }

    @Test fun `a refused change says why and is put back`() {
        val log = Log().apply { refuses = "Not today." }
        profile(log)
        compose.onNode(hasText("Check-in")).performClick()
        compose.onNodeWithText("Not today.").assertIsDisplayed()
        compose.onNode(hasText("Overnight HRV")).assertIsSelected()
    }

    @Test @Config(qualifiers = "w412dp-h500dp-420dpi") fun `the readiness sheet opens Profile at its card`() {
        val model = around(sample("home"))
        compose.onNodeWithText("SYSTEMIC READINESS", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Change method in Profile →").performScrollTo().performClick()
        assertEquals(Tab.Profile, model.tab)
        compose.onNodeWithText("Reading overnight HRV, the best you have data for.").assertIsDisplayed()
    }

    @Test fun `no answer says so, and is asked for again`() {
        var fails = true
        profile(object : Person by sample("home") {
            override fun profile(date: String): ProfileView = if (fails) throw IOException("no connection") else sample("home").profile(date)
        })
        compose.onNodeWithText("Your max heart rate could not be read from the server.").assertIsDisplayed()
        compose.onNodeWithText("Your readiness method could not be read from the server.").assertIsDisplayed()
    }
}
