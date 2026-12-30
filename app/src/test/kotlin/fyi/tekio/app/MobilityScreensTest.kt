package fyi.tekio.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.PlannedSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The Mobility screen, on invented stretching: its form, week, chart, history and plans.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class MobilityScreensTest : Screens() {
    private fun mobility(log: Person = Log()): AppModel = around(log).also { compose.runOnIdle { it.go(Tab.Mobility) } }
    private fun type(label: String, text: String) = compose.onNodeWithContentDescription(label).performScrollTo().performTextReplacement(text)
    private fun press(label: String) = compose.onNodeWithContentDescription(label).performScrollTo().performClick()

    /** The invented rows, their one stretching plan moved onto today. */
    private inner class Planned(on: Person = sample("home")) : Person by on {
        private val all = on.rows()
        override fun rows() = all.copy(sessionPlans = all.sessionPlans.map { if (it.kind == PlannedSession.Kind.MOBILITY) it.copy(date = today) else it })
    }

    @Test fun `Mobility prints its plan, form, week, chart and sessions`() {
        mobility()
        shot("mobility")
        compose.onNodeWithText("THIS WEEK'S STRETCH VOLUME").performScrollTo()
        compose.onNodeWithText("Show 3 more").performScrollTo()
        shot("mobility-below")
        compose.onNodeWithText("Couch Stretch — 6 min · Hip Flexors, Quadriceps").assertIsDisplayed()
        compose.onNodeWithText("Pigeon — 3 min (left side tighter) · Glutes").assertIsDisplayed()
        tap("Show 3 more")
        compose.onNodeWithText("Show less").performScrollTo().assertIsDisplayed()
    }

    @Test fun `another stretch has its own chart, and one session is not enough for one`() {
        mobility()
        compose.onNodeWithText("Not enough data to chart").performScrollTo().assertIsDisplayed()
        press("Stretch, Ankle Rocks")
        compose.onAllNodesWithText("Couch Stretch").onLast().performClick()
        compose.onNodeWithText("PROGRESS — COUCH STRETCH").assertIsDisplayed()
        compose.onNode(hasContentDescription("Duration, 4 Dec 2 min to 28 Dec 6 min")).assertExists()
    }

    @Test fun `a session is logged from the rows with a name and minutes, with the muscles each works`() {
        val log = Log()
        mobility(log)
        tap("Log session")
        compose.onNodeWithText("Name a stretch and type its minutes first.").assertIsDisplayed()
        type("Exercise 1", "Couch Stretch")
        type("Exercise 1, minutes", "4")
        tap("+ Add exercise")
        type("Exercise 2", "Pigeon")
        compose.onNodeWithText("Hip Flexors, Quadriceps").assertExists()
        tap("Muscles (1)")
        shot("mobility-typed")
        tap("Adductors")
        type("Exercise 2, minutes", "2.5")
        type("Exercise 2, notes", "Slow")
        tap("+ Add exercise")
        type("Exercise 3", "Never timed")
        tap("Log session")
        assertEquals(
            listOf(Entry.Mobility(today, listOf(
                Entry.Stretch("Couch Stretch", 4.0, "", listOf("Hip Flexors", "Quadriceps")), Entry.Stretch("Pigeon", 2.5, "Slow", listOf("Glutes", "Adductors")),
            ))),
            log.sent,
        )
        compose.onNodeWithText("Session logged!").assertIsDisplayed()
        compose.onNodeWithContentDescription("Exercise 2").assertDoesNotExist()
        compose.onNodeWithText("Couch Stretch").assertDoesNotExist()
    }

    @Test fun `a stretch is found by another of its names`() {
        mobility()
        type("Exercise 1", "kneeling")
        shot("mobility-suggest")
        compose.onNodeWithText("Couch Stretch · matched Kneeling Quad Stretch").performClick()
        compose.onNodeWithText("Muscles (2)").assertIsDisplayed()
    }

    @Test fun `eight rows are the most there are`() {
        mobility()
        repeat(7) { tap("+ Add exercise") }
        compose.onNodeWithContentDescription("Exercise 8").assertExists()
        compose.onNodeWithText("+ Add exercise").assertDoesNotExist()
    }

    @Test fun `a refused session stays on the form`() {
        val log = Log().apply { refuses = "Not today." }
        mobility(log)
        type("Exercise 1", "Pigeon")
        type("Exercise 1, minutes", "4")
        tap("Log session")
        compose.onNodeWithText("Not today.").assertIsDisplayed()
        compose.onNodeWithText("Muscles (1)").assertExists()
    }

    @Test fun `a plan fills the form and is ticked once it is logged`() {
        val log = Log(Planned())
        val model = mobility(log)
        compose.onAllNodesWithText("Log").onFirst().performScrollTo().performClick()
        shot("mobility-from-plan")
        compose.onNodeWithText("From today's plan: Mobility").assertIsDisplayed()
        compose.onNodeWithText("Muscles (2)").assertExists()
        tap("Log session")
        assertEquals("q2 is new1", log.sent.last())
        assertEquals(listOf("Couch Stretch", "Pigeon"), (log.sent.first() as Entry.Mobility).stretches.map { it.name })
        compose.runOnIdle { assertNull(model.stretching.plan) }
    }

    @Test fun `an unlinked plan is left for later`() {
        val log = Log(Planned())
        mobility(log)
        compose.onAllNodesWithText("Log").onFirst().performScrollTo().performClick()
        tap("Unlink")
        compose.onNodeWithText("From today's plan: Mobility").assertDoesNotExist()
        tap("Log session")
        assertEquals(1, log.sent.size)
    }

    @Test fun `a session is corrected and deleted from its row`() {
        val log = Log()
        val model = mobility(log)
        compose.onAllNodesWithContentDescription("Edit").onFirst().performScrollTo().performClick()
        shot("edit-mobility")
        type("Exercise 1, minutes", "7")
        press("Remove exercise 2")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(listOf("mo1" to Entry.Mobility("2026-12-28", listOf(Entry.Stretch("Couch Stretch", 7.0, "", listOf("Hip Flexors", "Quadriceps"))))), log.sent)
        compose.runOnIdle { assertTrue(model.editing.isEmpty()) }
        compose.onAllNodesWithContentDescription("Delete").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Yes").performScrollTo().performClick()
        assertEquals("remove mo1", log.sent.last())
    }

    @Test fun `a correction needs one stretch with its minutes`() {
        mobility()
        compose.onAllNodesWithContentDescription("Edit").onFirst().performScrollTo().performClick()
        press("Remove exercise 2")
        type("Exercise 1, minutes", "")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        type("Exercise 1, minutes", "long")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        tap("+ Add exercise")
        compose.onNodeWithContentDescription("Exercise 2").assertExists()
    }

    @Test fun `stretching is planned for a day`() {
        val log = Log()
        val model = mobility(log)
        tap("+ Add to today")
        compose.onNodeWithText("Save plan").assertIsNotEnabled()
        type("Stretch 1", "Pigeon")
        compose.onNodeWithText("+ Add stretch").performClick()
        shot("mobility-plan-new")
        type("Stretch 2", "Couch Stretch")
        type("Stretch 2, minutes", "3")
        type("Notes (opt.)", "Easy")
        compose.onNodeWithText("Save plan").assertIsEnabled().performClick()
        val sent = log.sent.single() as PlannedSession
        assertEquals(listOf("Pigeon" to 0.0, "Couch Stretch" to 3.0), sent.stretches!!.map { it.name to it.duration })
        assertEquals(listOf(today, "", "Easy", null), listOf(sent.date, sent.name, sent.notes, sent.duration))
        compose.runOnIdle { assertNull(model.sheet) }
        compose.onNodeWithText("Couch Stretch 3 min").performScrollTo().assertIsDisplayed()
    }

    @Test fun `the week adds stretching to a day, and a planned one is rewritten`() {
        val log = Log()
        val model = mobility(log)
        tap("Week")
        shot("mobility-week")
        compose.runOnIdle { model.open(Sheet.Session(fyi.tekio.api.PlanKind.Mobility, model.rows!!.sessionPlans.first { it.id == "q2" })) }
        compose.onNodeWithText("EDIT PLAN").assertIsDisplayed()
        type("Stretch 1, minutes", "4")
        compose.onNodeWithText("Save plan").performClick()
        val (id, now) = log.sent.single() as Pair<*, *>
        assertEquals("q2", id)
        assertEquals(listOf(4.0, 2.0), (now as PlannedSession).stretches!!.map { it.duration })
    }

    @Test fun `sessions that cannot be read say so, and are asked for again`() {
        var down = true
        val log = Log()
        mobility(object : Person by log {
            override fun mobility(date: String): MobilityView = if (down) throw Refused("no") else log.mobility(date)
        })
        compose.onNodeWithText("Your sessions could not be read from the server.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("THIS WEEK'S STRETCH VOLUME").assertDoesNotExist()
        down = false
        tap("Try again")
        compose.onNodeWithText("Show 3 more").performScrollTo().assertIsDisplayed()
        assertEquals(today, Days.today())
    }
}
