package fyi.tekio.api

import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.CardioProgressView
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.SportType
import fyi.tekio.client.models.StartRows
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// A cardio or sport session as it is typed, and what is sent of it. Every
// session here is invented.
class SessionsTest {
    private val day = "2026-12-30"
    private val rows = Wire.json.decodeFromString<StartRows>(javaClass.getResource("/views/start.json")!!.readText())
        .copy(cardio = emptyList(), sports = emptyList())
    private val run = CardioDraft(CardioEntry.Type.RUNNING, day, "30:00")

    @Test fun `a length is read as a clock or as minutes`() {
        assertEquals(30.0, minutesTyped("30:00"), 0.0)
        assertEquals(62.5, minutesTyped("1:02:30"), 0.0)
        assertEquals(45.0, minutesTyped(" 45 "), 0.0)
        assertEquals(30.5, minutesTyped("30:30"), 0.0)
        assertEquals(0.0, minutesTyped("soon"), 0.0)
        assertEquals(0.0, minutesTyped("-5"), 0.0)
        assertEquals("30:00", minutesInWords(30.0))
        assertEquals("1:02:30", minutesInWords(62.5))
        assertEquals("1:00:00", minutesInWords(59.9999))
        assertEquals(240, secondsTyped("4:00"))
        assertNull(secondsTyped(""))
    }

    @Test fun `the pace is read back once both are typed`() {
        assertNull(run.pace)
        assertEquals("5:16/km", run.copy(distance = "5.7").pace)
        assertEquals("5:16/km", run.copy(distance = "5,7").pace)
        // A slow walk's pace stays in minutes, as the API prints it.
        assertEquals("75:00/km", CardioDraft(duration = "1:15:00", distance = "1").pace)
    }

    @Test fun `a cardio session is ready once it has a length, and a box holds a number or nothing`() {
        assertNull(CardioDraft().entry())
        assertNull(run.copy(avgHr = "fast").entry())
        assertNull(run.copy(distance = "5.").entry()?.km?.takeIf { it != 5.0 })
        val e = run.copy(distance = "5.7", avgHr = "148", format = CardioEntry.Format.STEADY, bout = "4:00", notes = " ").entry()!!
        assertEquals(Entry.Cardio(day, CardioEntry.Type.RUNNING, 30.0, 5.7, 148, CardioEntry.Format.STEADY), e)
        assertEquals(240, run.copy(format = CardioEntry.Format.INTERVALS, bout = "4:00").entry()!!.boutSeconds)
        // What is corrected starts from what was logged.
        assertEquals(e, CardioDraft(e).entry())
        // The type and the day stay for the next one.
        assertEquals(CardioDraft(CardioEntry.Type.CYCLING, day), CardioDraft(CardioEntry.Type.CYCLING, day, "20:00", "9", notes = "x").logged())
    }

    @Test fun `a sport brings its last trainer and rating, and what it tracks`() {
        val types = listOf(SportType("Tennis", true, false))
        val played = listOf(
            SportEntry(day, "Tennis", 4.0, "s2", withTrainer = true), SportEntry("2026-12-01", "Tennis", 2.0, "s1"),
            SportEntry("2026-12-02", "Padel", 0.0, "s3"),
        )
        val tennis = SportDraft(day = day).named("tennis", played)
        assertEquals(4, tennis.quality)
        assertTrue(tennis.withTrainer)
        assertNull(SportDraft().named("Padel", played).quality)
        assertFalse(tennis.isNew(types))
        assertTrue(tennis.hasOpponent(types))
        val game = tennis.copy(competitors = listOf("A rival"), result = SportEntry.Result.WIN, teammates = listOf("Nobody"))
        assertEquals(Entry.Sport(day, "tennis", true, 4, competitors = listOf("A rival"), result = SportEntry.Result.WIN), game.entry(types))
        // The same words under a sport that tracks no opponent are left out.
        assertEquals(Entry.Sport(day, "Climbing", newSport = SportType("Climbing", false, false)), SportDraft("Climbing ", day, result = SportEntry.Result.TIE).entry(types))
        val squash = SportDraft("Squash", day, newOpponent = true, newTeam = true, teammates = listOf("A friend"))
        assertEquals(listOf("A friend"), squash.entry(types)!!.teammates)
        assertNull(SportDraft(day = day).entry(types))
        assertEquals(SportDraft(day = day), game.logged())
    }

    @Test fun `what is typed completes the session the watch already synced`() {
        val watch = CardioEntry(day, CardioEntry.Type.RUNNING, 31.2, "g1", 5.71, 151, source = CardioEntry.Source.GARMIN)
        val there = rows.copy(cardio = listOf(watch))
        val (id, to) = there.synced(run.copy(avgHr = "148", notes = "Easy").entry()!!)!!
        assertEquals("g1", id)
        assertEquals(Entry.Cardio(day, CardioEntry.Type.RUNNING, 30.0, 5.71, 148, notes = "Easy"), to)
        assertNull(there.synced(run.copy(day = "2026-12-29").entry()!!))
        assertNull(there.synced(run.copy(type = CardioEntry.Type.CYCLING).entry()!!))
        // A session typed by hand is never written over by another.
        assertNull(rows.copy(cardio = listOf(watch.copy(source = null))).synced(run.entry()!!))

        val game = SportEntry(day, "Tennis", 0.0, "g2", duration = 88.0, avgHr = 139, notes = "Court 3", source = SportEntry.Source.GARMIN)
        val (gid, played) = rows.copy(sports = listOf(game)).synced(Entry.Sport(day, "tennis", quality = 4))!!
        assertEquals("g2", gid)
        assertEquals(Entry.Sport(day, "Tennis", quality = 4, minutes = 88.0, avgHr = 139, notes = "Court 3"), played)
    }

    @Test fun `a form starts from a plan, and a plan is typed like one`() {
        val plan = PlannedSession(day, PlannedSession.Kind.CARDIO, "running", "p1", 40.0, 6.5, PlannedSession.Format.INTERVALS, 240, notes = "Flat road")
        assertEquals(CardioDraft(CardioEntry.Type.RUNNING, null, "40:00", "6.5", "", CardioEntry.Format.INTERVALS, "4:00", "Flat road"), plan.cardio())
        assertEquals(CardioEntry.Type.RUNNING, plan.copy(name = "Elliptical").cardio().type)
        assertEquals(SportDraft("Padel", duration = "1:30:00"), PlannedSession(day, PlannedSession.Kind.SPORT, "Padel", "p2", 90.0).sport())

        val typed = PlanDraft(plan, day)
        assertEquals(plan, typed.plan(plan))
        assertEquals(plan.copy(name = "Rowing", format = null, boutSeconds = null), typed.copy(type = "Rowing", format = null).plan(plan))
        assertNull(typed.copy(minutes = "long").plan(plan))
        assertNull(PlanDraft(PlannedSession.Kind.SPORT, day).plan())
        assertEquals(PlannedSession(day, PlannedSession.Kind.SPORT, "Padel", "", 90.0), PlanDraft(PlannedSession.Kind.SPORT, day, sport = " Padel", minutes = "90", distance = "x").plan())
    }

    @Test fun `a field offers what was typed before, in any alphabet`() {
        val before = listOf("Padel", "", "Тенис", "Padel", "Tennis").once()
        assertEquals(listOf("Padel", "Tennis", "Тенис"), before)
        assertEquals(listOf("Тенис"), before.offered("тен").map { it.name })
        assertEquals(listOf("Padel", "Tennis"), before.offered("e").map { it.name }.sorted())
        assertTrue(before.offered("Padel").isEmpty())
    }

    @Test fun `a session is written to its own route`() {
        val server = MockWebServer().apply { start() }
        fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())
        val tekio = Tekio(server.url("/").toString(), MemoryKeyStore("session-1"), "A phone")
        answer("""{"id":"c1","date":"$day","type":"Running","duration":30}""", 201)
        assertEquals("c1", tekio.add(run.copy(avgHr = "148").entry()!!))
        val sent = server.takeRequest()
        assertEquals("POST /api/cardio", "${sent.method} ${sent.url.encodedPath}")
        // An empty field is left out: the API refuses a null one.
        assertEquals(setOf("date", "type", "duration", "avgHr"), Wire.json.parseToJsonElement(sent.body!!.utf8()).jsonObject.keys)
        answer("""{"id":"s1","date":"$day","sport":"Squash","quality":0,"withTrainer":false,"notes":""}""")
        tekio.edit("s1", Entry.Sport(day, "Squash", newSport = SportType("Squash", true, false)))
        val sport = server.takeRequest()
        assertEquals("PUT /api/sport/s1", "${sport.method} ${sport.url.encodedPath}")
        val body = Wire.json.parseToJsonElement(sport.body!!.utf8()).jsonObject
        assertEquals("true", body["newSport"]!!.jsonObject["hasCompetitor"]!!.jsonPrimitive.content)
        assertFalse("quality" in body)
        server.enqueue(MockResponse.Builder().code(204).build())
        tekio.remove(Logged("s1", Entry.Sport(day, "Squash")))
        assertEquals("/api/sport/s1", server.takeRequest().url.encodedPath)
        server.enqueue(MockResponse.Builder().code(204).build())
        tekio.sessionLogged("p1", "c1")
        assertEquals("PUT /api/plans/sessions/p1/logged", server.takeRequest().run { "$method ${url.encodedPath}" })
        answer("""{"date":"$day","lens":"sport","filter":"Tennis","filters":["All","Tennis"],"second":{"kind":"avgHr","label":"Avg HR (bpm)"},"frames":[],"record":null}""")
        assertNull(tekio.cardioProgress(CardioProgressView.Lens.SPORT, "Tennis", day).record)
        val asked = server.takeRequest().url
        assertEquals(listOf("sport", "Tennis"), listOf(asked.queryParameter("lens"), asked.queryParameter("filter")))
        server.close()
    }
}
