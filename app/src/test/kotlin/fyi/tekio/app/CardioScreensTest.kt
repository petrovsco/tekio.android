package fyi.tekio.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.Person
import fyi.tekio.api.Refused
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.CardioProgressView
import fyi.tekio.client.models.CardioView
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.SportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The Cardio screen, on invented sessions: its lens, form, chart, history and plans.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class CardioScreensTest : Screens() {
    private fun cardio(log: Person = Log()): AppModel = around(log).also { compose.runOnIdle { it.go(Tab.Cardio) } }
    private fun type(label: String, text: String) = compose.onNodeWithContentDescription(label).performScrollTo().performTextReplacement(text)
    private fun press(label: String) = compose.onNodeWithContentDescription(label).performScrollTo().performClick()
    /** The lens' own switch is the first of its name, over the form's. */
    private fun lens(name: String) = compose.onAllNodesWithText(name).onFirst().performScrollTo().performClick()

    @Test fun `Cardio prints its plan, form, chart and sessions`() {
        cardio()
        shot("cardio")
        compose.onNodeWithText("SESSIONS").performScrollTo()
        compose.onNodeWithText("Show 10 more").performScrollTo()
        shot("cardio-below")
        compose.onNodeWithText("40:00 · 7 km · 5:43/km · 150 bpm — Four by four").assertIsDisplayed()
        compose.onNodeWithText("INTERVALS · 4:00").assertIsDisplayed()
        tap("Show 10 more")
        compose.onNodeWithText("Show less").performScrollTo().assertIsDisplayed()
    }

    @Test fun `the lens moves every card`() {
        cardio()
        lens("Sport")
        shot("cardio-sport")
        compose.onAllNodesWithText("vs Rival A").onFirst().performScrollTo()
        shot("cardio-sport-below")
        lens("All")
        shot("cardio-all")
        compose.onNodeWithText("Show 17 more").performScrollTo()
        shot("cardio-all-below")
    }

    @Test fun `a chip asks for its own chart, and one sport shows its record`() {
        cardio()
        lens("Sport")
        compose.onAllNodesWithText("Tennis").onLast().performScrollTo()
        compose.onNode(hasText("Tennis") and isSelectable()).performScrollTo().performClick()
        compose.onAllNodesWithText("LOSS").onFirst().performScrollTo()
        shot("cardio-record")
        press("Competitor, All competitors")
        compose.onNodeWithText("Rival B").performClick()
        compose.onNodeWithContentDescription("Competitor, Rival B").assertIsDisplayed()
        press("Time frame, Last 90 days")
        compose.onNodeWithText("This year").performClick()
        compose.onNodeWithText("per week").performScrollTo().assertIsDisplayed()
    }

    @Test fun `a touch on the chart reads both lines`() {
        cardio()
        press("Time frame, Last 90 days")
        compose.onNodeWithText("This year").performClick()
        val chart = compose.onNode(hasContentDescription("Duration (min), ", substring = true)).performScrollTo()
        chart.performTouchInput { down(Offset(width * 0.52f, height / 2f)); up() }
        shot("cardio-chart")
        compose.onAllNodesWithText("Pace (min/km) : ", substring = true).onFirst().assertIsDisplayed()
    }

    @Test fun `a session is logged once it has a length`() {
        val log = Log().plans()
        cardio(log)
        tap("Log session")
        compose.onNodeWithText("Type how long it was, such as 30:00.").assertIsDisplayed()
        assertTrue(log.sent.isEmpty())
        type("Duration (H:MM:SS)", "30:00")
        type("Distance (km, opt.)", "5.7")
        type("Avg HR (bpm, opt.)", "148")
        compose.onNodeWithText("5:16/km").assertIsDisplayed()
        compose.onNodeWithText("Not read yet", substring = true).assertIsDisplayed()
        shot("cardio-typed")
        press("Format (opt.) Intervals")
        type("Bout (MM:SS, opt.)", "4:00")
        compose.onNodeWithText("Not read yet", substring = true).assertDoesNotExist()
        shot("cardio-intervals")
        tap("Log session")
        assertEquals(listOf(Entry.Cardio(today, CardioEntry.Type.RUNNING, 30.0, 5.7, 148, CardioEntry.Format.INTERVALS, 240)), log.sent)
        compose.onNodeWithText("Session logged!").assertIsDisplayed()
        // The numbers go; the type and the day stay for the next one.
        compose.onNodeWithText("5:16/km").assertDoesNotExist()
        compose.onNodeWithContentDescription("Bout (MM:SS, opt.)").assertDoesNotExist()
    }

    @Test fun `a refused session stays on the form`() {
        val log = Log().plans().apply { refuses = "Duration must be at most 1440." }
        cardio(log)
        type("Duration (H:MM:SS)", "99:00:00")
        tap("Log session")
        compose.onNodeWithText("Duration must be at most 1440.").assertIsDisplayed()
        compose.onNodeWithText("Log session").assertIsEnabled()
    }

    @Test fun `a sport is logged with who was there`() {
        val log = Log().plans()
        cardio(log)
        lens("Sport")
        type("Sport", "ten")
        shot("cardio-suggest")
        compose.onAllNodesWithText("Tennis").onLast().performClick()
        // Its last game's trainer and rating come with it.
        compose.onNodeWithText("4/5").assertIsDisplayed()
        type("Add competitor", "Rival C")
        tap("Add")
        press("Result Win")
        shot("cardio-game")
        press("Remove Rival C")
        type("Add competitor", "Rival A")
        tap("Add")
        type("Duration (H:MM:SS, opt.)", "90")
        tap("Log session")
        assertEquals(
            listOf(Entry.Sport(today, "Tennis", true, 4, 90.0, competitors = listOf("Rival A"), result = SportEntry.Result.WIN)), log.sent,
        )
    }

    @Test fun `a sport typed for the first time asks what it tracks`() {
        val log = Log().plans()
        cardio(log)
        lens("Sport")
        type("Sport", "Squash")
        tap("Competitor (opponent + win/loss)")
        shot("cardio-new-sport")
        tap("Log session")
        assertEquals(SportType("Squash", true, false), (log.sent.single() as Entry.Sport).newSport)
    }

    @Test fun `a plan fills the form, and saving it ticks the plan`() {
        val log = Log()
        val model = cardio(log)
        lens("Sport")
        // The planned run shows under every lens; logging it moves the lens to it.
        compose.onNodeWithText("Log").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CardioProgressView.Lens.CARDIO, model.sessions.lens)
        compose.onNodeWithText("From today's plan: Running").assertIsDisplayed()
        shot("cardio-from-plan")
        tap("Log session")
        assertEquals(listOf(Entry.Cardio(today, CardioEntry.Type.RUNNING, 30.0, format = CardioEntry.Format.STEADY), "q1 is new1"), log.sent)
        compose.onNodeWithText("From today's plan: Running").assertDoesNotExist()
        compose.onNodeWithText("All of today's plan is logged.").performScrollTo().assertIsDisplayed()
    }

    @Test fun `an unlinked form ticks nothing`() {
        val log = Log()
        cardio(log)
        compose.onNodeWithText("Log").performScrollTo().performClick()
        tap("Unlink")
        tap("Log session")
        assertEquals(1, log.sent.size)
    }

    @Test fun `what is typed completes the session the watch synced`() {
        val watch = CardioEntry(today, CardioEntry.Type.RUNNING, 31.0, "g1", 5.7, 150, source = CardioEntry.Source.GARMIN)
        val log = Log().plans()
        val rows = log.rows().run { copy(cardio = listOf(watch) + cardio) }
        cardio(object : Person by log { override fun rows() = rows })
        type("Duration (H:MM:SS)", "30:00")
        tap("Log session")
        assertEquals(listOf("g1" to Entry.Cardio(today, CardioEntry.Type.RUNNING, 30.0, 5.7, 150)), log.sent)
        compose.onNodeWithText("Merged with the synced session").assertIsDisplayed()
    }

    @Test fun `a session is corrected and deleted from its row`() {
        val log = Log()
        cardio(log)
        compose.onAllNodesWithContentDescription("Edit").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Edit Cardio Session").assertIsDisplayed()
        shot("edit-cardio")
        compose.onAllNodesWithText("1:02:30").onLast().performTextReplacement("1:00:00")
        compose.onNodeWithText("Save").performClick()
        assertEquals("c2" to Entry.Cardio("2026-12-27", CardioEntry.Type.CYCLING, 60.0, 24.0, 128), log.sent.single())
        lens("Sport")
        compose.onAllNodesWithContentDescription("Edit").onFirst().performScrollTo().performClick()
        shot("edit-sport")
        compose.onNodeWithText("Cancel").performClick()
        compose.onAllNodesWithContentDescription("Delete").onFirst().performScrollTo().performClick()
        compose.onAllNodesWithText("Yes").onFirst().performClick()
        assertEquals("remove sp1", log.sent.last())
    }

    @Test fun `a session is planned, rewritten and moved in its own sheet`() {
        val log = Log()
        cardio(log)
        tap("+ Add to today")
        shot("cardio-plan-new")
        compose.onNodeWithContentDescription("Minutes (opt.)").performTextReplacement("40")
        compose.onNodeWithText("Save plan").performClick()
        assertEquals(PlannedSession(today, PlannedSession.Kind.CARDIO, "Running", "", 40.0), log.sent.single())
        compose.onNodeWithText("Planned").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sat 2 Jan 2027").performScrollTo().performClick()
        compose.onNodeWithText("16:00, court 3").assertIsDisplayed()
        press("Edit plan")
        shot("cardio-plan-edit")
        compose.onNodeWithText("Add to plan").assertDoesNotExist()
        compose.onNodeWithContentDescription("Minutes (opt.)").performTextReplacement("75")
        compose.onNodeWithText("Save plan").performClick()
        val (id, plan) = log.sent.last() as Pair<*, *>
        assertEquals("q3", id)
        assertEquals(PlannedSession("2027-01-02", PlannedSession.Kind.SPORT, "Tennis", "q3", 75.0, notes = "16:00, court 3"), plan)
    }

    @Test fun `the week adds both kinds from here`() {
        val model = cardio()
        tap("Week")
        compose.onNodeWithContentDescription("Fri 1 Jan 2027, open").performClick()
        compose.onNodeWithText("+ Cardio").assertIsDisplayed()
        compose.onNodeWithText("+ Sport").performClick()
        assertEquals("2027-01-01", (model.sheet as Sheet.Session).day)
        compose.onNodeWithText("Save plan").assertIsNotEnabled()
    }

    @Test fun `a session behind a tile on Home is corrected there`() {
        val model = around(Log())
        compose.runOnIdle { model.open(Sheet.Quality(QualityView.Quality.ENDURANCE, "ENDURANCE")) }
        compose.onAllNodesWithText("Cycling").onLast().performClick()
        compose.onNodeWithText("Edit Cardio Session").assertIsDisplayed()
    }

    @Test fun `an answer that does not come is said where it belongs`() {
        val log = Log()
        val model = cardio(object : Person by log {
            override fun cardio(date: String): CardioView = throw Refused("no")
            override fun cardioProgress(lens: CardioProgressView.Lens, filter: String, date: String) =
                if (filter == "All") log.cardioProgress(lens, filter, date) else throw Refused("no")
        })
        compose.onNodeWithText("Your sessions could not be read from the server.").performScrollTo().assertIsDisplayed()
        tap("Cycling")
        compose.onNodeWithText("This chart could not be read from the server.").performScrollTo().assertIsDisplayed()
        assertNull(model.viewed(Ask.Cardio).view)
        assertTrue(Days.today() == today)
    }
}
