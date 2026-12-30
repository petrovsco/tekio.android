package fyi.tekio.api

import fyi.tekio.client.models.ApiPlansSessionsPostRequestStretchesInner
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.StartRows
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// The week of plans and their writes. Every plan here is invented; Wednesday
// the 30th is today.
class PlansTest {
    private val rows = Wire.json.decodeFromString<StartRows>(javaClass.getResource("/views/start.json")!!.readText())
        .copy(plans = emptyList(), sessionPlans = emptyList(), cardio = emptyList(), sports = emptyList(), mobility = emptyList())
    private val today = "2026-12-30"
    private fun lift(id: String, day: String, vararg sets: LiftSet, group: String? = null, loggedAs: String? = null) =
        PlannedExercise(day, "Back Squat", sets.toList(), id, supersetId = group, loggedAs = loggedAs)
    private fun session(id: String, day: String, kind: PlannedSession.Kind, name: String) = PlannedSession(day, kind, name, id)

    @Test fun `a plan reads as the web prints it`() {
        val same = lift("a", today, LiftSet(85.0, 5.0), LiftSet(85.0, 5.0), LiftSet(85.0, 5.0))
        val run = session("b", today, PlannedSession.Kind.CARDIO, "Running")
            .copy(duration = 40.0, distance = 6.5, format = PlannedSession.Format.INTERVALS, boutSeconds = 240, plannedBy = PlannedSession.PlannedBy.AGENT)
        val moves = session("c", today, PlannedSession.Kind.MOBILITY, "").copy(
            stretches = listOf(ApiPlansSessionsPostRequestStretchesInner("Couch Stretch", 2.0), ApiPlansSessionsPostRequestStretchesInner("Pigeon", 0.0)),
        )
        val (l, r, m) = rows.copy(plans = listOf(same), sessionPlans = listOf(run, moves)).planned()
        assertEquals("Back Squat 3×85kg×5", l.summary)
        assertEquals("Back Squat", l.brief)
        assertEquals("Back Squat 85kg×5, 80kg×8", rows.copy(plans = listOf(lift("d", today, LiftSet(85.0, 5.0), LiftSet(80.0, 8.0)))).planned()[0].summary)
        assertEquals(listOf("40 min", "6.5 km", "Intervals, 4:00 bouts"), r.targets)
        assertEquals("Running · 40 min · 6.5 km · Intervals, 4:00 bouts", r.brief)
        assertTrue(r.byAgent)
        assertEquals("Mobility · Couch Stretch 2 min · Pigeon", m.summary)
        assertEquals("Mobility · 2 stretches · 2 min", m.brief)
    }

    @Test fun `a cardio plan is logged by any session of its name that day`() {
        val plan = session("a", today, PlannedSession.Kind.CARDIO, "running")
        val run = CardioEntry(today, CardioEntry.Type.RUNNING, 40.0, "c1")
        assertFalse(rows.copy(sessionPlans = listOf(plan)).planned()[0].logged)
        assertTrue(rows.copy(sessionPlans = listOf(plan), cardio = listOf(run)).planned()[0].logged)
        assertFalse(rows.copy(sessionPlans = listOf(plan), cardio = listOf(run.copy(date = "2026-12-29"))).planned()[0].logged)
        // A link to a session since deleted is no link.
        assertFalse(rows.copy(sessionPlans = listOf(plan.copy(loggedAs = "gone"))).planned()[0].logged)
    }

    @Test fun `the week is named, marked and lets its missed plans go when it ends`() {
        assertEquals("28 Dec – 3 Jan", weekRange("2026-12-28"))
        assertEquals("9–15 Nov", weekRange("2026-11-09"))
        assertEquals("This week · 28 Dec – 3 Jan", weekInWords("2026-12-28", "2026-12-28"))
        assertEquals("Next week · 4–10 Jan", weekInWords("2027-01-04", "2026-12-28"))
        assertEquals("21–27 Dec", weekInWords("2026-12-21", "2026-12-28"))

        val old = lift("old", "2026-12-27", LiftSet(85.0, 5.0))
        val kept = rows.copy(plans = listOf(old, old.copy(id = "done", loggedAs = "w1"), lift("missed", "2026-12-28", LiftSet(85.0, 5.0)))).withoutMissed(today)
        assertEquals(listOf("done", "missed"), kept.plans.map { it.id })

        val plans = rows.copy(
            plans = listOf(lift("a", "2026-12-28", LiftSet(85.0, 5.0)), lift("b", "2026-12-29", LiftSet(85.0, 5.0), loggedAs = "w1"), lift("c", today, LiftSet(85.0, 5.0))),
            sessionPlans = listOf(session("d", "2026-12-31", PlannedSession.Kind.SPORT, "Tennis")),
        ).planned()
        assertEquals(
            listOf(DayMark.Missed, DayMark.Logged, DayMark.Planned, DayMark.Other, null, null, null),
            weekDays("2026-12-28").map { dayMark(plans, it, setOf(PlanKind.Lifts), today) },
        )
    }

    // ── Writes, against a fake server ─────────────────────────────────────

    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.close() }
    private val tekio by lazy { Tekio(server.url("/").toString(), MemoryKeyStore().apply { sessionKey = "key" }, "An invented phone") }
    private fun answer(body: String = "", code: Int = 204) = server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())
    private fun RecordedRequest.said() = "$method ${url.encodedPath}" to Json.parseToJsonElement(body!!.utf8()).jsonObject.toString()

    private val to = LiftPlan("2026-12-31", "Back Squat", listOf(LiftSet(85.0, 5.0)))
    private val sets = """[{"weight":85.0,"reps":5.0}]"""
    private val g = "7b0c5a7e-0d0c-4a50-9f5e-2f8c0e6f1c11"
    private val plan = """{"id":"n1","date":"2026-12-31","exercise":"Back Squat","targets":$sets}"""

    @Test fun `a plan paired with a lone one starts a superset with it`() {
        answer()
        answer(plan, 201)
        val partner = lift("p", today, LiftSet(40.0, 10.0))
        tekio.savePlan(to, null, Pairing.With(partner), listOf(partner))
        val group = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals("""["p"]""", group["ids"].toString())
        assertEquals(group["supersetId"], Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject["supersetId"])
    }

    @Test fun `a grouped plan takes its open group to its new day`() {
        answer()
        answer()
        val was = lift("a", today, LiftSet(85.0, 5.0), group = g)
        val all = listOf(was, lift("b", today, LiftSet(85.0, 5.0), group = g), lift("c", today, LiftSet(85.0, 5.0), group = g, loggedAs = "w1"), lift("d", today, LiftSet(85.0, 5.0)))
        tekio.savePlan(to, was, Pairing.AsItWas, all)
        assertEquals("PUT /api/plans/lifts/a" to """{"date":"2026-12-31","exercise":"Back Squat","targets":$sets}""", server.takeRequest().said())
        assertEquals("PATCH /api/plans/lifts" to """{"ids":["b"],"date":"2026-12-31"}""", server.takeRequest().said())
    }

    @Test fun `a plan leaves its superset, and leaves the others where they are`() {
        answer()
        val was = lift("a", today, LiftSet(85.0, 5.0), group = g)
        tekio.savePlan(to, was, Pairing.Alone, listOf(was, lift("b", today, LiftSet(85.0, 5.0), group = g)))
        val sent = server.takeRequest()
        assertEquals("PUT", sent.method)
        // Said, not left out: a field left out would keep the superset.
        assertEquals(JsonNull, Json.parseToJsonElement(sent.body!!.utf8()).jsonObject["supersetId"])
        assertEquals(1, server.requestCount)
    }

    @Test fun `a session moves with everything it plans`() {
        answer()
        val run = session("a", today, PlannedSession.Kind.CARDIO, "Running").copy(duration = 40.0, format = PlannedSession.Format.STEADY, notes = "Easy")
        tekio.move(rows.copy(sessionPlans = listOf(run)).planned()[0], "2026-12-31", emptyList())
        assertEquals(
            "PUT /api/plans/sessions/a" to """{"date":"2026-12-31","kind":"cardio","name":"Running","duration":40.0,"format":"steady","notes":"Easy"}""",
            server.takeRequest().said(),
        )
        assertNull(server.takeRequest(50, java.util.concurrent.TimeUnit.MILLISECONDS))
    }
}
