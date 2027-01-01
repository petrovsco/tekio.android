package fyi.tekio.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import fyi.tekio.api.LiftPlan
import fyi.tekio.api.MemoryKeyStore
import fyi.tekio.api.SetText
import fyi.tekio.api.Tekio
import fyi.tekio.app.ui.App
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.PlannedExercise
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The plan's surfaces on the Weights tab: the yellow card, the sheet a plan is
// written on and the week. The week is 28 December to 3 January, on its Wednesday.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class PlanScreensTest : Screens() {
    private val yesterday = "2026-12-29"
    private val friday = "2027-01-01"
    private fun sets(kg: Double, reps: Int, n: Int) = List(n) { LiftSet(kg, reps.toDouble()) }
    private fun plan(id: String, date: String, exercise: String) = PlannedExercise(date, exercise, sets(50.0, 10, 2), id)
    private fun describe(says: String) = compose.onNodeWithContentDescription(says)

    @Test fun `the card lists today's plan, and a tapped day's`() {
        weights(Log())
        compose.onNodeWithText("This week · 28 Dec – 3 Jan").assertIsDisplayed()
        compose.onNodeWithText("Log superset").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("AGENT").fetchSemanticsNodes().size)
        compose.onNodeWithText("Also that day: Running on Cardio").assertIsDisplayed()
        shot("plan-today")
        describe("Fri 1 Jan 2027").performClick()
        compose.onAllNodesWithText("92.5kg×5").onFirst().assertIsDisplayed()
        // Only today's plans are logged from here.
        compose.onNodeWithText("Log").assertDoesNotExist()
        compose.onNodeWithText("+ Add to Fri 1 Jan").assertExists()
        shot("plan-friday")
        describe("Thu 31 Dec").performClick()
        compose.onNodeWithText("Nothing planned that day.").assertIsDisplayed()
        compose.onNodeWithText("Also that day: Mobility").assertIsDisplayed()
        // Another week opens on its first day, and this one on today.
        describe("Next week").performClick()
        compose.onNodeWithText("Next week · 4–10 Jan").assertIsDisplayed()
        compose.onNodeWithText("MON 4 JAN 2027").assertIsDisplayed()
        describe("Previous week").performClick()
        compose.onNodeWithText("Log superset").assertIsDisplayed()
    }

    @Test fun `a missed plan stays a chip, and is moved to a new day`() {
        val (_, log) = weights(Log())
        compose.onNodeWithText("Tue 29 Dec").performClick()
        compose.onNodeWithText("Leg Extension").assertIsDisplayed()
        shot("plan-missed")
        compose.onNodeWithText("Reschedule").performClick()
        compose.onNodeWithText("Missed. Pick a new day. Nothing counts until you log it.").assertIsDisplayed()
        shot("plan-reschedule")
        compose.onNodeWithText("Save plan").performClick()
        assertEquals(listOf<Any?>(listOf("p0", LiftPlan(today, "Leg Extension", sets(45.0, 12, 3)), null)), log.sent)
        compose.onNodeWithText("Rescheduled").assertIsDisplayed()
        compose.onNodeWithText("Missed").assertDoesNotExist()
    }

    @Test fun `a folded card says what it holds, and stays folded on this phone`() {
        val store = Kept()
        fun opened() = AppModel(Tekio(server.url("/").toString(), MemoryKeyStore(), "A phone"), Window(), Log(), store, Dispatchers.Unconfined)
        val model = opened()
        compose.setContent { App(model) }
        compose.runOnIdle { model.opened(); model.lookAround(); model.go(Tab.Weights) }
        describe("Fold the plan").performClick()
        compose.onNodeWithText("3 today").assertIsDisplayed()
        compose.onNodeWithText("Log superset").assertDoesNotExist()
        shot("plan-folded")
        assertEquals(setOf("plan-Weights"), opened().folded)
        describe("Open the plan").performClick()
        compose.onNodeWithText("Log superset").assertIsDisplayed()
        assertTrue(opened().folded.isEmpty())
    }

    @Test fun `one plan goes to the form, and back to the card`() {
        val (model, log) = weights(Log())
        // Even out of the superset it was planned in.
        compose.onAllNodesWithText("Log").onFirst().performClick()
        compose.onNodeWithText("From today's plan: Lat Pulldown").assertExists()
        assertEquals(List(3) { SetText("55", "10") }, model.log.draft.lift.texts)
        shot("plan-on-form")
        compose.onNodeWithText("Back to plan").performScrollTo().performClick()
        compose.onNodeWithText("Back on the plan").assertIsDisplayed()
        assertTrue(model.log.draft.empty && log.sent.isEmpty())
        compose.onNodeWithText("Log superset").assertExists()
    }

    @Test fun `a plan with logged sets takes them back out, once asked`() {
        val (model, log) = weights(Log())
        compose.onAllNodesWithText("Log").onLast().performClick()
        compose.onNodeWithText("From today's plan: Bench Press").assertExists()
        describe("Save set 1").performScrollTo().performClick()
        describe("Save set 2").performScrollTo().performClick()
        assertEquals("p3 is new1", log.sent[1])
        compose.onNodeWithText("Back to plan").performScrollTo().performClick()
        compose.onNodeWithText("Take 2 logged sets out?").assertIsDisplayed()
        shot("plan-take-out")
        compose.onNodeWithText("Yes").performClick()
        assertEquals("remove new1", log.sent.last())
        assertTrue(model.log.draft.empty)
    }

    @Test fun `the form can be filled from the last session and from the plan again`() {
        val (model, _) = weights(Log())
        compose.onAllNodesWithText("Log").onLast().performClick()
        val planned = model.log.draft.lift.texts
        compose.onNodeWithText("Last").performScrollTo().performClick()
        assertEquals(List(4) { SetText("60", "8") }, model.log.draft.lift.texts)
        compose.onNodeWithText("Plan").performScrollTo().performClick()
        assertEquals(planned, model.log.draft.lift.texts)
        describe("Remove Bench Press").performScrollTo().performClick()
        compose.onNodeWithText("It goes back to your Planned card. Nothing in your log changes.").assertIsDisplayed()
    }

    @Test fun `a lift is planned for a day, and joins a superset there`() {
        val (_, log) = weights(Log())
        describe("Fri 1 Jan 2027").performClick()
        compose.onNodeWithText("+ Add to Fri 1 Jan").performScrollTo().performClick()
        compose.onNodeWithText("For today or a later day. Nothing counts until you log it.").assertIsDisplayed()
        compose.onNodeWithText("Save plan").assertIsNotEnabled()
        shot("plan-new")
        compose.onAllNodesWithContentDescription("Exercise").onLast().performTextReplacement("pre")
        shot("plan-suggest")
        compose.onAllNodesWithText("Bench Press").onLast().performClick()
        describe("Bench Press, set 1 weight").performScrollTo().performTextReplacement("62.5")
        describe("Bench Press, set 1 reps").performTextReplacement("8")
        describe("Superset with, None").performScrollTo().performClick()
        compose.onAllNodesWithText("Plank").onLast().performClick()
        compose.onNodeWithText("Save plan").performClick()
        val (together, added) = log.sent
        assertEquals("[p5] together", together)
        val (plan, superset) = added as Pair<*, *>
        assertEquals(LiftPlan(friday, "Bench Press", sets(62.5, 8, 1)), plan)
        assertEquals(log.rows().plans.first { it.id == "p5" }.supersetId, superset)
        compose.onNodeWithText("SUPERSET").assertExists()
    }

    @Test fun `a plan is edited out of its superset, or removed`() {
        val (_, log) = weights(Log())
        compose.onAllNodesWithContentDescription("Edit plan").onFirst().performClick()
        compose.onNodeWithText("Changes the plan, not your log. Nothing counts until you log it.").assertIsDisplayed()
        shot("plan-edit")
        describe("Superset with, Leg Curl").performClick()
        compose.onNodeWithText("None").performClick()
        compose.onNodeWithText("Save plan").performClick()
        assertEquals(listOf("p1", LiftPlan(today, "Lat Pulldown", sets(55.0, 10, 3)), "alone"), log.sent.single())
        compose.onAllNodesWithContentDescription("Remove plan").onFirst().performClick()
        compose.onNodeWithText("Yes").performClick()
        assertEquals("remove p1", log.sent.last())
        compose.onNodeWithText("Plan removed").assertIsDisplayed()
    }

    @Test fun `the week names every day's plans, and moves one`() {
        val (_, log) = weights(Log())
        compose.onNodeWithText("Week").performClick()
        compose.onNodeWithText("3 planned by your agent").assertIsDisplayed()
        compose.onNodeWithText("If you do the week's plan: still short on calves, erectors and forearms.").assertIsDisplayed()
        shot("week")
        describe("Wed 30 Dec, open").performClick()
        compose.onNodeWithText("+ Lift").assertExists()
        compose.onAllNodesWithText("Move").onFirst().performScrollTo().performClick()
        shot("week-open")
        compose.onNodeWithText("Fri 1").performClick()
        // The superset it stands in comes along.
        assertEquals(listOf(listOf("p1", LiftPlan(friday, "Lat Pulldown", sets(55.0, 10, 3)), null), "[p2] to $friday"), log.sent)
        compose.onNodeWithText("Moved to Fri 1 Jan").assertIsDisplayed()
        describe("Fri 1 Jan 2027, close").performClick()
        compose.onNodeWithText("Back Squat · Plank · Lat Pulldown · Leg Curl", substring = true).assertDoesNotExist()
        describe("Tue 29 Dec, open").performClick()
        compose.onNodeWithText("Add").assertDoesNotExist()
        describe("Sun 3 Jan 2027, open").performScrollTo().performClick()
        compose.onNodeWithText("+ Lift").performScrollTo().performClick()
        compose.onNodeWithText("ADD TO PLAN").assertIsDisplayed()
        compose.onNodeWithText("3 Jan 2027").assertIsDisplayed()
    }

    @Test fun `last week's missed plans go for good, and a finished one stays`() {
        val (model, log) = weights(Log().plans(plan("old", "2026-12-26", "Bench Press"), plan("done", "2026-12-26", "Leg Curl").copy(loggedAs = "w5"), plan("late", yesterday, "Back Squat")))
        assertEquals(listOf<Any>("forget before 2026-12-28"), log.sent)
        assertEquals(listOf("done", "late"), model.rows!!.plans.map { it.id })
    }
}
