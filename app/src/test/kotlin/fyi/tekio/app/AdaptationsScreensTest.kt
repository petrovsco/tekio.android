package fyi.tekio.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import fyi.tekio.api.Person
import fyi.tekio.client.models.AdaptationsView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

// The Adaptations screen, on invented training: its header, maps, spectrum and sheets.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class AdaptationsScreensTest : Screens() {
    private fun adaptations(on: Person = sample("home")): AppModel = around(on).also { compose.runOnIdle { it.go(Tab.Adaptations) } }
    private fun band(says: String) = compose.onNode(hasContentDescription(says, substring = true))

    @Test fun `Adaptations prints how many are on target, a map and the spectrum`() {
        adaptations()
        shot("adaptations")
        compose.onNodeWithText("LAST 14 DAYS").assertIsDisplayed()
        compose.onNodeWithText("0 of 7 on target").assertIsDisplayed()
        compose.onNodeWithText("— 10 sets/wk per muscle · 14-day window").assertIsDisplayed()
        band("ANAEROBIC — how to train it, 0/2 sessions · never").assertIsDisplayed()
        band("ENDURANCE — how to train it, 263/300 min · 1 d ago, 0 sessions at threshold").assertIsDisplayed()
    }

    @Test fun `another quality has its own map`() {
        adaptations()
        compose.onNodeWithText("HYPERTROPHY").assertIsSelected()
        tap("POWER")
        compose.onNodeWithText("POWER").assertIsSelected()
        compose.onNodeWithText("HYPERTROPHY").assertIsNotSelected()
        compose.onNodeWithText("— 2 sessions/wk per muscle · 14-day window").assertIsDisplayed()
        shot("adaptations-power")
    }

    @Test fun `how the picked quality is trained`() {
        val model = adaptations()
        tap("POWER")
        tap("How to train it")
        assertEquals(Sheet.HowTo(Adaptation.Power), model.sheet)
        shot("how-to-power")
        compose.onNodeWithText("Force × velocity — explosiveness").assertIsDisplayed()
        compose.onNodeWithText("Never to fatigue — stop when the reps slow").assertIsDisplayed()
    }

    @Test fun `a band opens how it is trained`() {
        adaptations()
        band("ENDURANCE — how").performClick()
        shot("how-to-endurance")
        compose.onNodeWithText("Long-Duration Endurance").assertIsDisplayed()
    }

    @Test fun `every muscle is listed worst first, and a row opens it`() {
        val model = adaptations()
        tap("All muscles")
        shot("all-muscles")
        compose.onNodeWithText("10 sets/wk per muscle · 14-day window · target 20 sets").assertIsDisplayed()
        tap("Calves")
        assertEquals(Sheet.Muscle("Calves"), model.sheet)
        shot("adaptations-muscle")
    }

    @Test fun `an empty log says so and leads to Weights`() {
        val model = adaptations(sample("home-empty", adaptations = "adaptations-none"))
        shot("adaptations-none")
        compose.onNodeWithText("Nothing to read yet.").assertIsDisplayed()
        tap("Log a session →")
        assertEquals(Tab.Weights, model.tab)
    }

    @Test fun `no answer says so, and is asked for again`() {
        var fails = true
        adaptations(object : Person by sample("home") {
            override fun adaptations(date: String): AdaptationsView = if (fails) throw IOException("no connection") else sample("home").adaptations(date)
        })
        compose.onNodeWithText("Adaptations", substring = true).assertIsDisplayed()
        fails = false
        tap("Try again")
        compose.onNodeWithText("0 of 7 on target").assertIsDisplayed()
    }
}
