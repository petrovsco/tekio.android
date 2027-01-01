package fyi.tekio.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureRoboImage
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.KeyStore
import fyi.tekio.api.LiftPlan
import fyi.tekio.api.Logged
import fyi.tekio.api.MemoryKeyStore
import fyi.tekio.api.Person
import fyi.tekio.api.Plan
import fyi.tekio.api.Refused
import fyi.tekio.api.Setting
import fyi.tekio.api.Tekio
import fyi.tekio.api.logged
import fyi.tekio.api.shown
import fyi.tekio.api.with
import fyi.tekio.app.ui.App
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.BodyweightEntry
import fyi.tekio.client.models.CheckInAnswers
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.ExposureBout
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.SleepEntry
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.WeightEntry
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Rule

/** What every test of the screens stands on: the app opened on invented rows on
 *  a day that never changes, and a picture of it written to app/build/shots. */
abstract class Screens {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    protected lateinit var server: MockWebServer

    /** The day it is on every screen: a Wednesday, two days into the week the plans stand in. */
    protected val today = "2026-12-30"

    @Before fun start() {
        server = MockWebServer().apply { start() }
        Days.clock = { LocalDateTime.parse("${today}T10:00") }
    }
    @After fun stop() {
        server.close()
        Days.clock = LocalDateTime::now
    }

    protected fun fixture(path: String) = File("../fixtures/$path").readText()
    protected fun sample(home: String, readiness: String = "readiness", adaptations: String = "adaptations", profile: String = "profile") =
        Sample(home, readiness, adaptations, profile, ::fixture)

    /** What a phone keeps between two openings of the app. */
    protected class Kept(vararg of: Pair<String, String?>) : DeviceStore {
        val all = mutableMapOf(*of)
        override fun read(name: String) = all[name]
        override fun write(name: String, value: String?) { if (value == null) all -= name else all[name] = value }
    }

    /** The phone's passkey window, with somebody at it: what they were asked, and what they do. */
    protected class Window(override val work: Boolean = true, override val ready: Boolean = work) : Passkeys {
        val asked = mutableListOf<String>()
        var person: suspend () -> String? = { """{"id":"cred-1"}""" }
        override suspend fun use(question: String): String? = person().also { asked += "use $question" }
        override suspend fun make(question: String): String? = person().also { asked += "make $question" }
    }

    /** The app as opened, on a phone that remembers `keys`. */
    protected fun open(keys: KeyStore = MemoryKeyStore(), sample: Person? = null, store: DeviceStore? = null, passkeys: Passkeys = Window()): AppModel {
        val model = AppModel(Tekio(server.url("/").toString(), keys, "A phone"), passkeys, sample, store, io = Dispatchers.Unconfined)
        compose.setContent { App(model) }
        compose.runOnIdle { model.opened() }
        return model
    }

    /** The app with nobody signed in, looking around in the sample data. */
    protected fun around(sample: Person, passkeys: Passkeys = Window()): AppModel =
        open(sample = sample, passkeys = passkeys).also { compose.runOnIdle(it::lookAround) }
    protected fun back() = compose.activity.onBackPressedDispatcher.onBackPressed()
    protected fun shot(name: String) = compose.onRoot().captureRoboImage("build/shots/$name.png")
    protected fun answer(body: String, code: Int = 200) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )

    /** Invented rows on days near today, and every write that reached them. */
    protected inner class Log(on: Person = sample("home")) : Person by on {
        val sent = mutableListOf<Any>()
        var refuses: String? = null
        private var made = 0
        private fun day(ago: Long) = Days.plus(today, -ago)
        private var rows = on.rows().copy(
            sauna = listOf(ExposureBout(day(0), 15.0, "sa1", tempC = 80.0)),
            cold = emptyList(),
            sleep = listOf(SleepEntry(day(0), 7.2, "sl1", quality = 4, score = 81.0, scoreQualifier = "GOOD"), SleepEntry(day(1), 6.5, "sl2")),
            bodyweight = listOf(BodyweightEntry(day(2), 72.5, "bw1"), BodyweightEntry(day(9), 72.9, "bw2")),
            donations = listOf(DonationEntry(day(1), DonationEntry.Type.FULL_BLOOD, "do1")),
        )
        private fun <T> write(what: Any, id: () -> T): T {
            refuses?.let { throw Refused(it) }
            sent += what
            return id()
        }
        private fun write(what: Any, nothing: Unit) = write(what) { nothing }
        override fun rows() = rows
        // A lift's entry is really there afterwards: the form asks.
        override fun add(entry: Entry): String = write(entry) { "new${++made}" }.also { id ->
            if (entry is Entry.Cardio) rows = rows.copy(cardio = listOf(CardioEntry(entry.date, entry.type, entry.minutes, id)) + rows.cardio)
            if (entry is Entry.Lift) rows = rows.copy(weights = listOf(WeightEntry(id, entry.date, entry.exercise, entry.sets, entry.supersetId)) + rows.weights)
        }
        override fun edit(id: String, entry: Entry) = write(id to entry, Unit)
        override fun remove(logged: Logged<*>) = write("remove ${logged.id}", Unit).also { rows = rows.copy(weights = rows.weights.filter { it.id != logged.id }) }
        override fun planLogged(plan: String, entry: String) = write("$plan is $entry", Unit).also { plan(plan) { it.copy(loggedAs = entry) } }
        private fun plan(vararg ids: String, now: (PlannedExercise) -> PlannedExercise) { rows = rows.copy(plans = rows.plans.map { if (it.id in ids) now(it) else it }) }
        override fun addPlan(plan: LiftPlan, superset: String?) {
            val id = write(plan to superset) { "plan${++made}" }
            rows = rows.copy(plans = rows.plans + PlannedExercise(id = id, date = plan.date, exercise = plan.exercise, targets = plan.targets, supersetId = superset, plannedBy = PlannedExercise.PlannedBy.USER))
        }
        override fun editPlan(id: String, plan: LiftPlan, superset: String?, alone: Boolean) = write(listOf(id, plan, if (alone) "alone" else superset), Unit).also {
            plan(id) { it.copy(date = plan.date, exercise = plan.exercise, targets = plan.targets, supersetId = if (alone) null else superset ?: it.supersetId) }
        }
        override fun addPlan(session: PlannedSession) = write(session, Unit).also {
            rows = rows.copy(sessionPlans = rows.sessionPlans + session.copy(id = "plan${++made}"))
        }
        override fun sessionLogged(plan: String, entry: String) = write("$plan is $entry", Unit).also {
            rows = rows.copy(sessionPlans = rows.sessionPlans.map { if (it.id == plan) it.copy(loggedAs = entry) else it })
        }
        override fun editPlan(id: String, session: PlannedSession) = write(id to session, Unit).also {
            rows = rows.copy(sessionPlans = rows.sessionPlans.map { if (it.id == id) session else it })
        }
        override fun groupPlans(ids: List<String>, superset: String) = write("$ids together", Unit).also { plan(*ids.toTypedArray()) { it.copy(supersetId = superset) } }
        override fun movePlans(ids: List<String>, date: String) = write("$ids to $date", Unit).also { plan(*ids.toTypedArray()) { it.copy(date = date) } }
        override fun removePlan(plan: Plan) = write("remove ${plan.id}", Unit).also {
            rows = rows.copy(plans = rows.plans.filter { it.id != plan.id }, sessionPlans = rows.sessionPlans.filter { it.id != plan.id })
        }
        override fun forgetMissed(day: String) = write("forget before $day", Unit)
        fun plans(vararg of: PlannedExercise) = apply { rows = rows.copy(plans = of.toList(), sessionPlans = emptyList()) }
        override fun set(setting: Setting) = write(setting, Unit).also { rows = rows.with(setting) }
        override fun arrange(sections: List<Section>) = write(sections.map { it.sectionKey }, Unit).also { rows = rows.copy(sections = sections) }
        override fun show(section: String, on: Boolean) = write("$section ${if (on) "shown" else "hidden"}", Unit).also { rows = rows.shown(section, on) }
        fun change(how: (StartRows) -> StartRows) = apply { rows = how(rows) }
        override fun morningHrv(ms: Double, date: String) = write(ms, Unit)
        override fun checkIn(answers: CheckInAnswers, date: String) = write(answers, Unit)
    }

    /** The app on the Weights tab, over rows that keep what is written to them:
     *  with nothing planned, unless `log` has it. */
    protected fun weights(log: Log = Log().plans()): Pair<AppModel, Log> {
        val model = around(log)
        compose.runOnIdle { model.go(Tab.Weights) }
        return model to log
    }
    protected fun name(typed: String) = compose.onNodeWithContentDescription("Exercise").run {
        performTextReplacement(typed)
        performImeAction()
    }
    protected fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
}
