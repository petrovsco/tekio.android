package fyi.tekio.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import fyi.tekio.api.AskedCode
import fyi.tekio.api.BodyMap
import fyi.tekio.api.Days
import fyi.tekio.api.DraftLift
import fyi.tekio.api.DraftSet
import fyi.tekio.api.Entry
import fyi.tekio.api.LogDraft
import fyi.tekio.api.Logged
import fyi.tekio.api.MemoryKeyStore
import fyi.tekio.api.NoAnswer
import fyi.tekio.api.PasskeyFault
import fyi.tekio.api.Person
import fyi.tekio.api.SetText
import fyi.tekio.api.Tekio
import fyi.tekio.api.logged
import fyi.tekio.app.ui.gridlines
import fyi.tekio.client.models.CheckInAnswers
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.MovementAreaChoicesInner
import fyi.tekio.client.models.MuscleLiftsView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.StartRows
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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

// Every screen, drawn off the phone from the invented views in fixtures/ and
// written to app/build/shots, and the few flows that are the app's own.
@RunWith(RobolectricTestRunner::class)
class ScreensTest : Screens() {
    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `Home on an ordinary day`() {
        around(sample("home"))
        compose.onNodeWithText("What to do about it").assertIsDisplayed()
        shot("home")
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `Home with a plan for the day`() {
        around(sample("home-plan"))
        compose.onNodeWithText("planned").assertIsDisplayed()
        shot("home-plan")
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `Home on a held day`() {
        around(sample("home-held"))
        shot("home-held")
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `Home with nothing logged`() {
        around(sample("home-empty"))
        shot("home-empty")
    }

    @Test fun `Home that cannot be read says so, and asks again`() {
        var up = false
        val model = around(object : Person by sample("home") {
            override fun home(date: String, lastNight: String): HomeView =
                if (up) sample("home").home() else throw NoAnswer(IOException())
        })
        compose.onNodeWithText("Home could not be read from the server.").assertIsDisplayed()
        shot("home-failed")
        up = true
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertFalse(model.homeFailed)
    }

    @Test fun `the readiness card opens where the reading came from, and a day of the chart can be read`() {
        val model = around(sample("home"))
        compose.onNodeWithText("SYSTEMIC READINESS").performClick()
        compose.onNodeWithText("· from overnight HRV", substring = true).assertIsDisplayed()
        shot("readiness")
        val chart = compose.onNodeWithContentDescription("HRV: the 7‑night average", substring = true)
        chart.performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        compose.onNodeWithText("tap again to clear").assertExists()
        shot("readiness-day")
        chart.performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        compose.onNodeWithText("tap again to clear").assertDoesNotExist()
        compose.onNodeWithText("Change method in Profile →").performClick()
        assertEquals(Tab.Profile, model.tab)
        assertEquals(null, model.sheet)
    }

    @Test fun `the readiness sheet for a check-in, and with nothing to read`() {
        around(sample("home", "readiness-check-in"))
        compose.onNodeWithText("SYSTEMIC READINESS").performClick()
        shot("readiness-check-in")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("CHECK-IN ·", substring = true).assertDoesNotExist()
    }

    @Test fun `the readiness sheet with nothing to read`() {
        around(sample("home-empty", "readiness-none"))
        compose.onNodeWithText("SYSTEMIC READINESS").performClick()
        compose.onNodeWithText("No readiness yet.", substring = true).assertIsDisplayed()
        shot("readiness-none")
    }

    @Test fun `a tap on the body map opens the muscle under it, or the nearest one`() {
        val model = around(sample("home"))
        val map = BodyMap.load()
        fun tap(muscle: String, aside: Float = 0f) {
            val a = map.anchors.getValue(muscle)
            val at = if (a.fig == "front") map.figures.front else map.figures.back
            compose.onNodeWithContentDescription("Muscle gap map").performTouchInput {
                val s = width / map.viewBox[0].toFloat()
                click(Offset((at.x + a.x * map.figures.scale).toFloat() * s + aside * density, (at.y + a.y * map.figures.scale).toFloat() * s))
            }
        }
        for (muscle in listOf("Lats", "Quadriceps", "Calves")) {
            tap(muscle)
            assertEquals(Sheet.Muscle(muscle), model.sheet)
            if (muscle == "Lats") shot("muscle")
            if (muscle == "Calves") shot("muscle-untrained")
            compose.onNodeWithContentDescription("Close").performClick()
            compose.runOnIdle { assertEquals(null, model.sheet) }
        }
        // Beside the leg, where nothing is drawn: a fingertip's reach finds it.
        tap("Calves", aside = 12f)
        assertEquals(Sheet.Muscle("Calves"), model.sheet)
    }

    @Test fun `a whole-body tile opens the sessions behind it`() {
        around(sample("home"))
        compose.onNode(hasText("ENDURANCE")).performScrollTo().performClick()
        compose.onNodeWithText("193 of 300 min").assertIsDisplayed()
        shot("quality")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNode(hasText("VO₂MAX")).performScrollTo().performClick()
        shot("quality-none")
    }

    @Test fun `a sheet that cannot be read says so, and asks again`() {
        var up = false
        around(object : Person by sample("home") {
            override fun muscle(name: String, date: String): MuscleView =
                if (up) sample("home").muscle(name) else throw NoAnswer(IOException())
        }).let { model -> compose.runOnIdle { model.open(Sheet.Muscle("Lats")) } }
        compose.onNodeWithText("Lats could not be read from the server.").assertIsDisplayed()
        shot("muscle-failed")
        up = true
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("WHAT FED IT").assertIsDisplayed()
    }

    private fun readinessSheet(log: Log) = around(log).also { compose.onNodeWithText("SYSTEMIC READINESS").performClick() }

    @Test fun `a sauna is picked, logged once and can be undone`() {
        val log = Log()
        readinessSheet(log)
        tap("SAUNA")
        // The last bout's length is the one offered.
        compose.onNodeWithText("Log 15 min sauna").assertIsDisplayed()
        shot("log-sauna")
        compose.onNodeWithText("20 min").performClick()
        compose.onNodeWithText("Log 20 min sauna").performClick()
        assertEquals(listOf<Any>(Entry.Bout(Entry.Bout.Kind.Sauna, today, 20.0, 80.0)), log.sent)
        compose.onNodeWithText("Sauna 20 min saved").assertIsDisplayed()
        shot("log-saved")
        compose.onNodeWithText("Undo").performClick()
        assertEquals("remove new1", log.sent.last())
        compose.onNodeWithText("Sauna 20 min saved").assertDoesNotExist()
        tap("COLD")
        compose.onNodeWithText("Log 3 min cold").assertIsDisplayed()
        compose.onNodeWithText("THIS WEEK", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("LOG").assertExists()
    }

    @Test fun `a night the watch missed is stepped and logged, and one it has is never undone`() {
        val log = Log()
        readinessSheet(log)
        tap("SLEEP")
        shot("log-sleep")
        compose.onNodeWithContentDescription("Half an hour more").performClick()
        // Back on the half hours, whatever the watch wrote.
        compose.onNodeWithText("Log 7.5 h for last night").performClick()
        assertEquals(listOf<Any>(Entry.Sleep(today, 7.5)), log.sent)
        compose.onNodeWithText("Sleep 7.5 h saved").assertIsDisplayed()
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test fun `the morning's HRV waits for a number that can be one`() {
        val log = Log(sample("home", "readiness-morning"))
        // Nothing typed this morning is what is missing, so the sheet opens on it.
        readinessSheet(log)
        compose.onNodeWithText("Type a reading to log it").assertIsNotEnabled()
        shot("log-hrv")
        compose.onNodeWithContentDescription("Morning HRV in ms").performTextInput("61,5")
        compose.onNodeWithText("Log 61.5 ms").performClick()
        assertEquals(listOf<Any>(61.5), log.sent)
        compose.onNodeWithText("Morning HRV saved").assertIsDisplayed()
    }

    @Test fun `a check-in is saved on its fifth answer`() {
        val log = Log(sample("home", "readiness-check-in"))
        readinessSheet(log)
        tap("CHECK-IN")
        for ((i, item) in listOf("Energy", "Soreness", "Sleep", "Stress", "Mood").withIndex()) {
            assertEquals(emptyList<Any>(), log.sent)
            if (i == 3) shot("log-check-in")
            compose.onNodeWithContentDescription("$item ${i + 1} of 5").performClick()
        }
        assertEquals(listOf<Any>(CheckInAnswers(1, 2, 3, 4, 5)), log.sent)
        compose.onNodeWithText("Check-in saved").assertIsDisplayed()
    }

    @Test fun `weight is stepped by tenths, and blood logged, from their tiles`() {
        val log = Log()
        val model = around(log)
        compose.onNode(hasText("WEIGHT")).performScrollTo().performClick()
        shot("log-weight")
        repeat(3) { compose.onNodeWithText("+ 0.1").performClick() }
        compose.onNodeWithText("Log 72.8 kg").performClick()
        assertEquals(listOf<Any>(Entry.Weight(today, 72.8)), log.sent)
        compose.runOnIdle { assertEquals(null, model.sheet) }
        compose.onNode(hasText("BLOOD")).performScrollTo().performClick()
        shot("log-blood")
        compose.onNodeWithText("Full donation — today").performClick()
        assertEquals(Entry.Donation(today, DonationEntry.Type.FULL_BLOOD), log.sent.last())
    }

    @Test fun `an entry is corrected where it was logged, and a refused one keeps its form`() {
        val log = Log()
        readinessSheet(log)
        tap("SAUNA")
        compose.onNodeWithText("Today · 15 min").performClick()
        shot("edit-sauna")
        compose.onNodeWithContentDescription("Minutes").performTextReplacement("")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Minutes").performTextReplacement("12")
        compose.onNodeWithContentDescription("°C (opt.)").performTextReplacement("")
        log.refuses = "Minutes must be at most 10."
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Minutes must be at most 10.").assertIsDisplayed()
        compose.onNodeWithText("Edit Sauna Session").assertIsDisplayed()
        log.refuses = null
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf<Any>("sa1" to Entry.Bout(Entry.Bout.Kind.Sauna, today, 12.0)), log.sent)
        compose.onNodeWithText("Edit Sauna Session").assertDoesNotExist()
        compose.onNodeWithText("Updated!").assertIsDisplayed()

        compose.onNodeWithContentDescription("Back").performClick()
        tap("SLEEP")
        compose.onNodeWithText("Today · 7.2 h · score 81").performClick()
        shot("edit-sleep")
        compose.onNodeWithText("Delete entry").performClick()
        assertEquals("remove sl1", log.sent.last())
    }

    @Test fun `a day is picked from a calendar, and a donation's kind from a list`() {
        val log = Log()
        around(log)
        compose.onNode(hasText("BLOOD")).performScrollTo().performClick()
        compose.onNodeWithText("Yesterday · Full Blood").performClick()
        compose.onNodeWithText("Full Blood").performClick()
        compose.onNodeWithText("Plasma").performClick()
        shot("edit-donation")
        compose.onNodeWithContentDescription("Date, ", substring = true).performClick()
        compose.onNodeWithText("Set the date").performClick()
        compose.onNodeWithText("Save").performClick()
        val yesterday = Days.plus(today, -1)
        assertEquals(listOf<Any>("do1" to Entry.Donation(yesterday, DonationEntry.Type.PLASMA)), log.sent)
    }

    @Test fun `a log that cannot be read is never shown as an empty one`() {
        var up = false
        around(object : Person by sample("home") {
            override fun rows(): StartRows = if (up) sample("home").rows() else throw NoAnswer(IOException())
        })
        compose.onNode(hasText("WEIGHT")).performScrollTo().performClick()
        compose.onNodeWithText("Your log could not be read from the server.").assertIsDisplayed()
        compose.onNodeWithText("no entries yet", substring = true).assertDoesNotExist()
        up = true
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Log 72.5 kg").assertIsDisplayed()
    }

    @Test fun `sets are logged from a muscle, starting from last time, and can be undone`() {
        val log = Log()
        val model = around(log)
        compose.runOnIdle { model.open(Sheet.Muscle("Chest")) }
        compose.onNodeWithText("Log sets for Chest").performClick()
        compose.onNodeWithText("LOG SETS FOR CHEST").assertIsDisplayed()
        shot("lift-pick")
        compose.onNodeWithText("Bench Press").performClick()
        compose.onNodeWithText("From last time. Step the numbers to today’s.").assertIsDisplayed()
        shot("lift-sets")
        compose.onNodeWithContentDescription("More, Set 1 weight").performClick()
        compose.onNodeWithContentDescription("Less, Set 1 reps").performClick()
        // An emptied field stays empty, so the next digit is all there is.
        compose.onNodeWithContentDescription("Set 2 weight").performTextReplacement("")
        compose.onNodeWithContentDescription("Set 2 weight").performTextInput("61,25")
        compose.onNodeWithContentDescription("Remove set 4").performClick()
        compose.onNodeWithText("+ Add a set").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Remove set 4").performClick()
        compose.onNodeWithText("Save 3 sets").performClick()
        val sets = listOf(LiftSet(62.5, 7.0), LiftSet(61.25, 8.0), LiftSet(60.0, 8.0))
        assertEquals(listOf<Any>(Entry.Lift(today, "Bench Press", sets)), log.sent)
        // Back on the list, ready for the next one.
        compose.onNodeWithText("ADD ANOTHER FOR CHEST").assertIsDisplayed()
        compose.onNodeWithText("Bench Press: 3 sets saved").assertIsDisplayed()
        shot("lift-saved")
        compose.onNodeWithText("Undo").performClick()
        assertEquals("remove new1", log.sent.last())
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("WHAT FED IT").assertExists()
    }

    @Test fun `a search finds lifts by any spelling, and says which do not count`() {
        val model = around(Log())
        compose.runOnIdle { model.open(Sheet.Muscle("Chest")) }
        compose.onNodeWithText("Log sets for Chest").performClick()
        val search = compose.onNodeWithContentDescription("Search exercises")
        search.performTextInput("flat bench")
        compose.onNodeWithText("Bench Press").assertIsDisplayed()
        search.performTextReplacement("SQUAT")
        compose.onNodeWithText("Back Squat").assertIsDisplayed()
        compose.onAllNodesWithText("does not count for Chest").onFirst().assertIsDisplayed()
        shot("lift-search")
        compose.onNodeWithText("Log “SQUAT” as a new exercise").assertDoesNotExist()
        // One letter finds most of the catalogue, down to its last row.
        search.performTextReplacement("s")
        compose.onNodeWithText("Zottman Curl").performScrollTo().assertIsDisplayed()
    }

    @Test fun `a name nothing knows is asked its movement, and may be a hold`() {
        val log = Log()
        val model = around(log)
        compose.runOnIdle { model.open(Sheet.Muscle("Chest")) }
        compose.onNodeWithText("Log sets for Chest").performClick()
        compose.onNodeWithContentDescription("Search exercises").performTextInput("Invented wall lean")
        shot("lift-new")
        compose.onNodeWithText("Log “Invented wall lean” as a new exercise").performClick()
        compose.onNodeWithText("Legs").performClick()
        compose.onNodeWithText("Squat").performClick()
        compose.onNodeWithText("That movement does not count for Chest.").assertExists()
        compose.onNodeWithText("Time").performClick()
        shot("lift-movement")
        compose.onNodeWithContentDescription("More, Set 1 seconds").performScrollTo().performClick()
        compose.onNodeWithText("Save 1 set").performClick()
        val hold = listOf(LiftSet(0.0, 1.0, 35.0))
        assertEquals(listOf<Any>(Entry.Lift(today, "Invented wall lean", hold, pattern = MovementAreaChoicesInner.Pattern.SQUAT)), log.sent)
    }

    @Test fun `refused sets stay on their form, and unread exercises are never shown as none`() {
        val log = Log()
        var up = false
        val model = around(object : Person by log {
            override fun muscleLifts(name: String, date: String): MuscleLiftsView = if (up) log.muscleLifts(name) else throw NoAnswer(IOException())
        })
        compose.runOnIdle { model.open(Sheet.Muscle("Chest")) }
        compose.onNodeWithText("Log sets for Chest").performClick()
        compose.onNodeWithText("The exercises for Chest could not be read from the server.").assertIsDisplayed()
        compose.onNodeWithText("Nothing in your log", substring = true).assertDoesNotExist()
        up = true
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Bench Press").performClick()
        log.refuses = "Reps must be a whole number from 1."
        compose.onNodeWithText("Save 4 sets").performClick()
        compose.onNodeWithText("Reps must be a whole number from 1.").assertIsDisplayed()
        compose.onNodeWithText("Save 4 sets").assertIsDisplayed()
        // The phone's own back is one step back, not the way out of the sheet.
        compose.runOnIdle { back() }
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.runOnIdle { back() }
        compose.onNodeWithText("WHAT FED IT").assertExists()
        assertEquals(emptyList<Any>(), log.sent)
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `the lift log opens in full, and draws a lift's progress`() {
        weights()
        compose.onNodeWithText("Show 11 more").performScrollTo().assertIsDisplayed()
        // One session is no progress to draw.
        compose.onNodeWithText("Not enough data to chart").assertIsDisplayed()
        compose.onNodeWithContentDescription("Exercise, Back Squat").performClick()
        compose.onAllNodesWithText("Bench Press").onLast().performClick()
        compose.onNodeWithContentDescription("Exercise, Bench Press").assertIsDisplayed()
        shot("weights-log")
        val chart = compose.onNodeWithContentDescription("Max weight, ", substring = true)
        chart.performTouchInput { click(Offset(width * 0.55f, height * 0.4f)) }
        compose.onNodeWithText("Max weight : ", substring = true).assertIsDisplayed()
        shot("weights-point")
        compose.onNodeWithText("Volume").performClick()
        compose.onNodeWithContentDescription("Volume, ", substring = true).assertIsDisplayed()
        // A hold is drawn by its seconds, and has no volume to pick.
        compose.onNodeWithContentDescription("Exercise, Bench Press").performClick()
        compose.onNodeWithText("Plank").performClick()
        compose.onNodeWithText("LONGEST HOLD").assertIsDisplayed()
        shot("weights-hold")
        compose.onNodeWithText("Show 11 more").performScrollTo().performClick()
        compose.onAllNodesWithText("S1: 57.5kg×8").onFirst().performScrollTo()
        compose.onNodeWithText("SS").assertIsDisplayed()
        shot("weights-open")
        compose.onNodeWithText("Show less").performScrollTo().performClick()
        compose.onNodeWithText("Show 11 more").assertExists()
    }

    private fun tick(set: Int) = compose.onNodeWithContentDescription("Save set $set").performScrollTo().performClick()
    private fun bench(vararg reps: Int, kg: Double = 60.0) = Entry.Lift(today, "Bench Press", reps.map { LiftSet(kg, it.toDouble()) })

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `a lift is picked, logged set by set and finished`() {
        val (model, log) = weights()
        compose.onNodeWithContentDescription("Exercise").run {
            performClick()
            performTextReplacement("pre")
        }
        shot("form-suggest")
        // The list is drawn over the log's own rows, so it comes after them.
        compose.onAllNodesWithText("Bench Press").onLast().performClick()
        compose.waitForIdle()
        // It starts from its last session.
        assertEquals(List(4) { SetText("60", "8") }, model.log.draft.lift.texts)
        compose.onNodeWithText("Last (yesterday): 60kg×8 · 60kg×8 · 60kg×8 · 60kg×8").assertExists()
        shot("form-filled")
        compose.onNodeWithText("Save exercise").assertExists()

        tick(1)
        assertEquals(listOf<Any>(bench(8)), log.sent)
        // In the log: its name and its day are settled, and its row can only come back out.
        compose.onNodeWithContentDescription("Exercise").assertDoesNotExist()
        compose.onNodeWithContentDescription("Set 1 saved. Tap to take it out of the log").assertExists()
        compose.onNodeWithContentDescription("Remove set 1").assertDoesNotExist()
        compose.onNodeWithText("Finish exercise").assertExists()
        compose.onNodeWithContentDescription("Bench Press, set 2 reps").performTextReplacement("9")
        compose.onNodeWithText("PERSONAL BEST").assertExists()
        tick(2)
        assertEquals("new1" to bench(8, 9), log.sent.last())
        shot("form-ticked")
        compose.onNodeWithContentDescription("Set 1 saved. Tap to take it out of the log").performClick()
        assertEquals("new1" to bench(9), log.sent.last())
        tick(1)
        tick(3)
        compose.onNodeWithText("Finish Bench Press?").assertDoesNotExist()
        tick(4)
        compose.onNodeWithText("Finish Bench Press?").assertIsDisplayed()
        shot("form-finish")
        compose.onNodeWithText("Not yet").performClick()
        compose.onNodeWithText("Finish Bench Press?").assertDoesNotExist()
        val writes = log.sent.size
        compose.onNodeWithText("Finish exercise").performScrollTo().performClick()
        // Every set is in the log already, so finishing writes nothing.
        assertEquals(writes, log.sent.size)
        compose.onNodeWithText("Exercise saved!").assertIsDisplayed()
        assertTrue(model.log.draft.empty)
    }

    @Test fun `a refused tick goes back, and what was typed stays`() {
        val (model, log) = weights()
        tick(1)
        compose.onNodeWithText("Pick an exercise first.").assertIsDisplayed()
        name("Bench Press")
        tick(1)
        compose.onNodeWithText("Enter weight and reps for set 1 first.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Bench Press, set 1 weight").performTextReplacement("62,5")
        compose.onNodeWithContentDescription("Bench Press, set 1 reps").performTextReplacement("6")
        log.refuses = "Not today."
        tick(1)
        compose.onNodeWithText("Not today.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Save set 1").assertExists()
        compose.onNodeWithContentDescription("Exercise").assertExists()
        assertEquals(listOf(SetText("62,5", "6")), model.log.draft.lift.texts)
        log.refuses = null
        tick(1)
        assertEquals(listOf<Any>(bench(6, kg = 62.5)), log.sent)
        // Taking the only set out takes the entry with it.
        compose.onNodeWithText("Not yet").performClick()
        compose.onNodeWithContentDescription("Set 1 saved. Tap to take it out of the log").performScrollTo().performClick()
        assertEquals("remove new1", log.sent.last())
        compose.onNodeWithContentDescription("Exercise").assertExists()
    }

    @Test fun `Finish asks about the sets nobody ticked`() {
        val (model, log) = weights()
        compose.runOnIdle { model.log.pick("Bench Press") }
        tick(1)
        compose.onNodeWithText("Finish exercise").performScrollTo().performClick()
        compose.onNodeWithText("3 sets aren’t ticked: Bench Press sets 2, 3, 4. Log them as done?").assertIsDisplayed()
        shot("form-unticked")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Finish exercise").performScrollTo().performClick()
        compose.onNodeWithText("Log all").performClick()
        assertEquals("new1" to bench(8, 8, 8, 8), log.sent.last())
        assertTrue(model.log.draft.empty)

        // Only the ticked ones: nothing more is written.
        compose.runOnIdle { model.log.pick("Bench Press") }
        tick(2)
        val writes = log.sent.size
        compose.onNodeWithText("Finish exercise").performScrollTo().performClick()
        compose.onNodeWithText("Only ticked").performClick()
        assertEquals(writes, log.sent.size)
        assertTrue(model.log.draft.empty)
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `a superset is logged side by side and finished as one`() {
        val plan = { id: String, name: String, kg: Double -> PlannedExercise(today, name, List(2) { LiftSet(kg, 10.0) }, id, supersetId = "s1") }
        val (model, log) = weights(Log().plans(plan("p1", "Lat Pulldown", 55.0), plan("p2", "Leg Curl", 40.0)))
        compose.runOnIdle { model.log.logTogether(model.rows!!.plans.first()) }
        compose.onNodeWithText("SUPERSET").assertExists()
        compose.onNodeWithText("Save superset").assertExists()
        shot("form-superset")
        tick(1)
        assertEquals(listOf(Entry.Lift(today, "Lat Pulldown", listOf(LiftSet(55.0, 10.0)), "s1"), "p1 is new1"), log.sent)
        tick(2)
        // One of the two is done; the question waits for the other.
        compose.onNodeWithText("Finish the superset?").assertDoesNotExist()
        compose.onNodeWithText("Leg Curl").performScrollTo().performClick()
        tick(1)
        tick(2)
        compose.onNodeWithText("Every set of Lat Pulldown and Leg Curl is ticked.").assertIsDisplayed()
        compose.onNodeWithText("Finish").performClick()
        compose.onNodeWithText("2 exercises saved!").assertIsDisplayed()
        assertTrue(model.log.draft.empty)
    }

    @Test @Config(qualifiers = "w412dp-h1060dp-420dpi")
    fun `a new lift is asked its movement, and joins another on the form`() {
        val (model, log) = weights()
        name("Zercher Hold")
        compose.onNodeWithText("NEW EXERCISE").assertExists()
        compose.onNodeWithText("Legs").performScrollTo().performClick()
        compose.onNodeWithText("Squat").performScrollTo().performClick()
        compose.onNodeWithText("Time").performScrollTo().performClick()
        compose.onNodeWithText("SECONDS").assertExists()
        shot("form-new")
        compose.onNodeWithContentDescription("Zercher Hold, set 1 seconds").performTextReplacement("30")
        compose.onNodeWithText("+ Exercise").performScrollTo().performClick()
        name("Back Squat")
        compose.onNodeWithContentDescription("Back Squat, set 1 weight").performTextReplacement("90")
        compose.onNodeWithContentDescription("Back Squat, set 1 reps").performTextReplacement("5")
        compose.onNodeWithText("Save 2 exercises").assertExists()
        compose.onNodeWithText("Estimate 1RM").performScrollTo().performClick()
        shot("form-two")
        compose.onNodeWithText("Save this one").performScrollTo().performClick()
        assertEquals(listOf<Any>(Entry.Lift(today, "Back Squat", listOf(LiftSet(90.0, 5.0)))), log.sent)
        compose.onNodeWithText("Save exercise").performScrollTo().performClick()
        assertEquals(Entry.Lift(today, "Zercher Hold", listOf(LiftSet(0.0, 1.0, 30.0)), pattern = MovementAreaChoicesInner.Pattern.SQUAT), log.sent.last())
        assertTrue(model.log.draft.empty)
    }

    @Test fun `a one-rep max is said only of a set taken to failure`() {
        val (model, _) = weights()
        compose.runOnIdle { model.log.pick("Back Squat") }
        compose.onNodeWithText("Estimate 1RM").performScrollTo().performClick()
        compose.onNodeWithText("Yes").performClick()
        compose.onNodeWithText("≈102.5 kg").performScrollTo().assertIsDisplayed()
        shot("form-max")
        // Other numbers are another question.
        compose.onNodeWithContentDescription("Back Squat, set 1 reps").performTextReplacement("4")
        compose.onNodeWithText("Estimate 1RM").performScrollTo().performClick()
        compose.onNodeWithText("No").performClick()
        compose.onNodeWithText("≈102.5 kg").assertDoesNotExist()
        compose.onNodeWithText("failure", substring = true).assertExists()
    }

    @Test fun `a lift leaves the form when asked twice, and its ticked sets stay`() {
        val (model, log) = weights()
        compose.runOnIdle { model.log.pick("Bench Press") }
        tick(1)
        compose.onNodeWithContentDescription("Remove Bench Press").performScrollTo().performClick()
        compose.onNodeWithText("Its logged set stays in your log, dated today. The 3 unticked sets are dropped.").assertIsDisplayed()
        shot("form-drop")
        compose.onNodeWithText("Cancel").performClick()
        assertFalse(model.log.draft.empty)
        compose.onNodeWithContentDescription("Remove Bench Press").performClick()
        compose.onNodeWithText("Remove").performClick()
        assertTrue(model.log.draft.empty)
        assertEquals(1, log.sent.size)

        // Deleted from the log itself, a lift on the form starts over.
        compose.runOnIdle { model.log.pick("Bench Press") }
        tick(1)
        compose.runOnIdle { model.write({ it.remove(Logged("new2", bench(8))) }) }
        compose.onNodeWithContentDescription("Save set 1").assertExists()
        compose.onNodeWithContentDescription("Exercise").assertExists()
    }

    @Test fun `an unticked set is dragged by its number`() {
        val (model, _) = weights()
        name("Bench Press")
        val rows = listOf("50" to "10", "60" to "8", "70" to "6")
        rows.forEachIndexed { i, (kg, reps) ->
            if (i > 0) compose.onNodeWithText("+ Add set").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Bench Press, set ${i + 1} weight").performTextReplacement(kg)
            compose.onNodeWithContentDescription("Bench Press, set ${i + 1} reps").performTextReplacement(reps)
        }
        val grip = compose.onNodeWithContentDescription("Move set 1")
        val row = compose.onNodeWithContentDescription("Move set 2").fetchSemanticsNode().positionInRoot.y - grip.fetchSemanticsNode().positionInRoot.y
        grip.performTouchInput {
            down(center)
            advanceEventTime(300)
            moveBy(Offset(0f, row))
            moveBy(Offset(0f, row * 0.8f))
        }
        shot("form-drag")
        grip.performTouchInput { up() }
        assertEquals(listOf("60", "70", "50"), model.log.draft.lift.texts.map { it.weight })
    }

    @Test fun `a half-typed form outlives the app, and a sign-out ends it`() {
        val store = Kept("draft" to LogDraft("2026-12-27", listOf(DraftLift(name = "Sled Drag", sets = listOf(DraftSet(SetText("80", "")))))).kept("someone@example.com"))
        val keys = MemoryKeyStore("session-1").apply { email = "someone@example.com" }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse.Builder().code(if (request.url.encodedPath.startsWith("/api/auth")) 204 else 500).build()
        }
        val model = AppModel(Tekio(server.url("/").toString(), keys, "A phone"), Window(), null, store, Dispatchers.Unconfined)
        assertEquals("Sled Drag", model.log.draft.lift.name)
        model.log.type(0, SetText("80", "12"))
        assertEquals("12", LogDraft.read(store.read("draft"), "someone@example.com").lift.texts.single().count)
        model.signOut()
        compose.waitUntil { !model.signedIn }
        assertEquals(null, store.read("draft"))
        assertTrue(model.log.draft.empty)
    }

    /** What recharts' own getNiceTickValues answers for the same ranges. */
    @Test fun `the chart has the web's gridlines`() {
        val web = mapOf(
            (50.0 to 60.0) to listOf(48.0, 51.0, 54.0, 57.0, 60.0), (20.0 to 22.5) to listOf(19.5, 20.25, 21.0, 21.75, 22.5),
            (1500.0 to 4200.0) to listOf(1400.0, 2100.0, 2800.0, 3500.0, 4200.0), (0.0 to 0.0) to listOf(0.0, 1.0, 2.0, 3.0, 4.0),
            (60.0 to 60.0) to listOf(58.0, 59.0, 60.0, 61.0, 62.0), (97.5 to 102.5) to listOf(96.0, 98.0, 100.0, 102.0, 104.0),
            (0.0 to 45.0) to listOf(0.0, 15.0, 30.0, 45.0, 60.0), (33.0 to 181.0) to listOf(0.0, 50.0, 100.0, 150.0, 200.0),
        )
        assertEquals(web, web.mapValues { (range, _) -> gridlines(range.first, range.second) })
    }

    @Test fun `a logged lift is corrected and deleted, a superset as one`() {
        val log = Log()
        val model = around(log)
        compose.runOnIdle { model.go(Tab.Weights) }
        compose.onAllNodesWithContentDescription("Edit").onFirst().performScrollTo().performClick()
        shot("edit-lift")
        compose.onNodeWithContentDescription("Bench Press, set 1 reps").performTextReplacement("8.5")
        compose.onNodeWithText("Set 1: Reps must be a whole number.").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Bench Press, set 1 reps").performTextReplacement("9")
        compose.onNodeWithContentDescription("Remove set 4").performClick()
        // A new row is not a set until its reps are typed.
        compose.onNodeWithText("+ Add set").performClick()
        compose.onNodeWithText("Save").performClick()
        val day = log.rows().weights.first { it.id == "w1" }.date
        val sets = listOf(LiftSet(60.0, 9.0), LiftSet(60.0, 8.0), LiftSet(60.0, 8.0))
        assertEquals(listOf<Any>("w1" to Entry.Lift(day, "Bench Press", sets)), log.sent)
        compose.onNodeWithText("Edit Exercise").assertDoesNotExist()

        compose.onAllNodesWithContentDescription("Delete").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("No").performClick()
        assertEquals(1, log.sent.size)
        compose.onAllNodesWithContentDescription("Delete").onFirst().performClick()
        compose.onNodeWithText("Yes").performClick()
        assertEquals("remove w1", log.sent.last())

        compose.onNodeWithText("Show 11 more").performScrollTo().performClick()
        log.sent.clear()
        compose.runOnIdle { model.edit(log.rows().weights.filter { it.supersetId != null }.map { it.logged() }) }
        compose.onNodeWithText("Edit Superset").assertIsDisplayed()
        shot("edit-superset")
        compose.onNodeWithContentDescription("Leg Extension, set 3 weight").performScrollTo().performTextReplacement("50")
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("h1", "h2"), log.sent.map { (it as Pair<*, *>).first })
        assertEquals(50.0, ((log.sent.last() as Pair<*, *>).second as Entry.Lift).sets.last().weight, 0.0)
    }

    @Test fun `the bar and the menu`() {
        val model = around(sample("home"))
        compose.onNodeWithText("What to do about it", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("MOBILITY")).performClick()
        assertEquals(Tab.Mobility, model.tab)
        compose.onNode(hasText("MORE")).performClick()
        compose.waitForIdle()
        shot("menu")
        compose.onNodeWithText("Adaptations").performClick()
        assertEquals(Tab.Adaptations, model.tab)
    }

    @Test fun `signing in with a code`() {
        val keys = MemoryKeyStore()
        val model = open(keys)
        shot("sign-in")
        compose.onNodeWithText("Send code").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Email").performTextInput("someone@example.com")
        answer("""{"error":"The sign-in did not answer. Try again.","code":"UNAVAILABLE"}""", 503)
        compose.onNodeWithText("Send code").performClick()
        compose.onNodeWithText("Tekiō's server has a problem right now. It is not your connection. Try again later.").assertIsDisplayed()
        shot("sign-in-trouble")
        answer("""{"id":"0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11","deviceKey":"device-1"}""")
        compose.onNodeWithText("Send code").performClick()
        compose.onNodeWithText("We sent a code to someone@example.com.").assertIsDisplayed()
        shot("sign-in-code")

        answer("""{"error":"The sign-in said no.","code":"WRONG_CODE","triesLeft":4}""", 400)
        compose.onNodeWithContentDescription("Code").performTextInput("11112222")
        compose.onNodeWithText("That is not the code. 4 tries left.").assertIsDisplayed()
        shot("sign-in-wrong")
        assertFalse(model.signedIn)

        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse {
                val body = when (request.url.encodedPath) {
                    "/api/auth/v1/codes/0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11" -> """{"sessionKey":"session-1"}"""
                    "/api/view/home" -> fixture("views/home.json")
                    "/api/sync/garmin" -> "null"
                    else -> """{"userId":"u","renewalDue":false}"""
                }
                return MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()
            }
        }
        compose.onNodeWithContentDescription("Code").performTextReplacement("1234 5678")
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertTrue(model.signedIn)
        assertEquals("session-1", keys.sessionKey)
        assertEquals("someone@example.com", keys.email)
    }

    /** A server that signs in and has an account to show; `code` is what it says of a new passkey. */
    private fun letIn(passkeyAdded: Int = 200) {
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse {
                val at = request.url.encodedPath.removePrefix("/api")
                val body = when {
                    at == "/auth/v1/codes" -> """{"id":"0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11","deviceKey":"device-1"}"""
                    at == "/auth/v1/passkey/start" -> """{"options":{"challenge":"ch"},"deviceKey":"device-1"}"""
                    at == "/auth/v1/account/passkeys/start" -> """{"challenge":"new"}"""
                    at == "/auth/v1/account/passkeys" && passkeyAdded != 200 ->
                        return MockResponse.Builder().code(passkeyAdded).body("""{"error":"The sign-in said no.","code":"EMAIL_NOT_SENT"}""").build()
                    at == "/auth/v1/account/passkeys" -> """{"id":"p","name":"A phone"}"""
                    at == "/auth/v1/account" -> fixture("views/account.json")
                    at.startsWith("/auth/v1/codes/") || at == "/auth/v1/passkey" -> """{"sessionKey":"session-1"}"""
                    at == "/view/home" -> fixture("views/home.json")
                    at == "/start" -> fixture("views/start.json")
                    at == "/sync/garmin" -> "null"
                    else -> """{"userId":"u","renewalDue":false}"""
                }
                return MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()
            }
        }
    }

    @Test fun `signing in with a passkey`() {
        letIn()
        val keys = MemoryKeyStore()
        val phone = Window()
        val kept = Kept()
        val model = open(keys, store = kept, passkeys = phone)
        val held = CompletableDeferred<String?>()
        phone.person = { held.await() }
        compose.onNodeWithContentDescription("Email").performTextInput("someone@example.com")
        compose.onNodeWithText("Use a passkey").performClick()
        compose.onNodeWithText("Waiting for your passkey…").assertIsNotEnabled()
        compose.onNodeWithText("Send code").assertIsNotEnabled()
        shot("sign-in-passkey")
        // Closing the phone's window is no fault, and a phone with none says so.
        held.complete(null)
        compose.onNodeWithText("Send code").assertIsEnabled()
        phone.person = { throw PasskeyFault(PasskeyFault.Why.HasNone) }
        compose.onNodeWithText("Use a passkey").performClick()
        compose.onNodeWithText("This phone has no passkey for Tekiō. Use a code from your email instead.").assertIsDisplayed()
        shot("sign-in-passkey-none")
        assertFalse(model.signedIn)

        phone.person = { """{"id":"cred-1"}""" }
        compose.onNodeWithText("Use a passkey").performClick()
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertEquals("""use {"challenge":"ch"}""", phone.asked.last())
        assertEquals("session-1" to "someone@example.com", keys.sessionKey to keys.email)
        // Whoever signs in with one is not offered one.
        assertNull(model.offer)
    }

    @Test fun `after a code a passkey is offered, once on each phone`() {
        letIn(passkeyAdded = 502)
        val phone = Window()
        val kept = Kept()
        val model = open(MemoryKeyStore(), store = kept, passkeys = phone)
        fun signIn() {
            compose.onNodeWithContentDescription("Email").performTextReplacement("someone@example.com")
            compose.onNodeWithText("Send code").performClick()
            compose.onNodeWithContentDescription("Code").performTextInput("12345678")
        }
        signIn()
        compose.onNodeWithText("Skip the code next time?").assertIsDisplayed()
        shot("sign-in-offer")
        phone.person = { null }
        compose.onNodeWithText("Add a passkey").performClick()
        phone.person = { """{"id":"cred-2"}""" }
        compose.onNodeWithText("Add a passkey").performClick()
        compose.onNodeWithText("The email could not be sent. Try again in a moment.").assertIsDisplayed()
        letIn()
        compose.onNodeWithText("Add a passkey").performClick()
        assertEquals("""make {"challenge":"new"}""", phone.asked.last())
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertNull(model.offer)
        compose.runOnIdle { model.signOut() }
        signIn()
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
    }

    @Test fun `Back says not now to the passkey`() {
        letIn()
        val model = open(MemoryKeyStore(deviceKey = "d", asked = AskedCode("0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11", "someone@example.com", System.currentTimeMillis() / 1000)), store = Kept())
        compose.onNodeWithContentDescription("Code").performTextInput("12345678")
        compose.onNodeWithText("Not now").assertIsDisplayed()
        compose.runOnIdle { back() }
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertTrue(model.signedIn)
    }

    @Test fun `a phone with no screen lock can use a passkey but is not offered one`() {
        letIn()
        val model = open(MemoryKeyStore(), store = Kept(), passkeys = Window(work = true, ready = false))
        compose.onNodeWithText("Use a passkey").assertIsEnabled()
        compose.onNodeWithContentDescription("Email").performTextInput("someone@example.com")
        compose.onNodeWithText("Send code").performClick()
        compose.onNodeWithContentDescription("Code").performTextInput("12345678")
        compose.onNodeWithText("WHAT IS MISSING").assertExists()
        assertNull(model.offer)
    }

    @Test fun `a session ended elsewhere brings the sign-in back, and leaves nothing behind`() {
        val keys = MemoryKeyStore("session-1", email = "someone@example.com")
        repeat(3) { answer("""{"error":"The sign-in said no.","code":"SIGNED_OUT"}""", 401) }
        val model = open(keys)
        compose.onNodeWithText("Send code").assertIsDisplayed()
        assertEquals(null, keys.sessionKey)
        assertEquals(null, model.home)
    }

    @Test fun `signing out with no connection says so and stays signed in`() {
        val keys = MemoryKeyStore("session-1", email = "someone@example.com")
        repeat(3) { answer("{}", 500) }
        val model = open(keys)
        answer("{}", 500)
        compose.runOnIdle(model::signOut)
        compose.onNodeWithText("Could not sign out. Check your connection and try again.").assertIsDisplayed()
        assertTrue(model.signedIn)
        shot("sign-out-failed")
    }
}
