package fyi.tekio.api

import fyi.tekio.client.models.ApiPlansSessionsPostRequestStretchesInner
import fyi.tekio.client.models.ExerciseAlias
import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.StartRows
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// A mobility session as it is typed, and what is sent of it. Every session here
// is invented.
class StretchesTest {
    private val day = "2026-12-30"
    private fun read(name: String) = javaClass.getResource("/views/$name.json")!!.readText()
    private val view = Wire.json.decodeFromString<MobilityView>(read("mobility"))
    private val rows = Wire.json.decodeFromString<StartRows>(read("start"))

    @Test fun `a session is its rows with a name and minutes`() {
        assertNull(MobilityDraft(day).entry())
        val d = MobilityDraft(day, listOf(StretchDraft(" Pigeon ", "2,5", "slow", listOf("Glutes")), StretchDraft("Couch Stretch"), StretchDraft("", "4")))
        assertEquals(Entry.Mobility(day, listOf(Entry.Stretch("Pigeon", 2.5, "slow", listOf("Glutes")))), d.entry())
        // A box that holds no number is never quietly left out.
        assertNull(d.with(1, StretchDraft("Couch Stretch", "long")).entry())
        assertEquals(MobilityDraft(day), d.logged())
    }

    @Test fun `what is corrected starts from what was logged`() {
        for (m in rows.mobility) m.logged().entry.let { assertEquals(it, MobilityDraft(it).entry()) }
    }

    @Test fun `a stretch logged before brings its muscles, unless some are picked`() {
        assertEquals(listOf("Hip Flexors", "Quadriceps"), StretchDraft().named("couch stretch ", view).muscles)
        assertEquals(listOf("Calves"), StretchDraft(muscles = listOf("Calves")).named("Couch Stretch", view).muscles)
        assertEquals(emptyList<String>(), StretchDraft().named("Couch", view).muscles)
        assertEquals(emptyList<String>(), StretchDraft().named("Couch Stretch", null).muscles)
        assertEquals(listOf("Lats"), StretchDraft().toggled("Calves").toggled("Lats").toggled("Calves").muscles)
    }

    @Test fun `a stretch is found by its other spellings`() {
        val names = view.stretches.map { it.name }
        assertEquals(listOf(LiftNames.Match("Couch Stretch", "Kneeling Quad Stretch")), names.offered("kneeling", rows.exerciseAliases))
        assertEquals(emptyList<LiftNames.Match>(), names.offered("kneeling"))
        // A plural explains nothing, so the row just appears.
        assertEquals(listOf(LiftNames.Match("Pigeon")), names.offered("pigeons", listOf(ExerciseAlias("Pigeons", "Pigeon", false))))
    }

    @Test fun `a plan fills the form, and is planned from rows alike`() {
        val plan = rows.sessionPlans.first { it.kind == PlannedSession.Kind.MOBILITY }
        assertEquals(
            listOf(StretchDraft("Couch Stretch", "2", muscles = listOf("Hip Flexors", "Quadriceps")), StretchDraft("Pigeon", "2", muscles = listOf("Glutes"))),
            plan.mobility(view).stretches,
        )
        assertEquals(plan, PlanDraft(plan, plan.date).plan(plan))
        val new = PlanDraft(PlannedSession.Kind.MOBILITY, day, stretches = listOf(StretchDraft("Pigeon "), StretchDraft("", "3")), minutes = "x")
        assertEquals(PlannedSession(day, PlannedSession.Kind.MOBILITY, "", "", stretches = listOf(ApiPlansSessionsPostRequestStretchesInner("Pigeon", 0.0))), new.plan())
        assertNull(new.copy(stretches = listOf(StretchDraft("", "3"))).plan())
        assertNull(new.copy(stretches = listOf(StretchDraft("Pigeon", "x"))).plan())
        // One planned without minutes leaves them to be typed.
        assertEquals("", new.plan()!!.mobility(view).stretches.single().minutes)
    }

    @Test fun `stretching is written to its own route`() {
        val server = MockWebServer().apply { start() }
        val tekio = Tekio(server.url("/").toString(), MemoryKeyStore("session-1"), "A phone")
        val entry = Entry.Mobility(day, listOf(Entry.Stretch("Pigeon", 3.0, muscles = listOf("Glutes")), Entry.Stretch("Ankle Rocks", 2.0)))
        server.enqueue(MockResponse.Builder().code(201).addHeader("Content-Type", "application/json").body("""{"id":"m1","date":"$day","duration":5,"exercises":[]}""").build())
        assertEquals("m1", tekio.add(entry))
        val sent = server.takeRequest()
        assertEquals("POST /api/mobility", "${sent.method} ${sent.url.encodedPath}")
        val moves = Wire.json.parseToJsonElement(sent.body!!.utf8()).jsonObject["exercises"]!!.jsonArray.map { it.jsonObject }
        assertEquals("""["Glutes"]""", moves[0]["muscleGroups"].toString())
        // Nothing picked changes no tags, so it is not said.
        assertEquals(false, "muscleGroups" in moves[1])
        repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
        tekio.edit("m1", entry)
        assertEquals("PUT /api/mobility/m1", server.takeRequest().run { "$method ${url.encodedPath}" })
        tekio.remove(Logged("m1", entry))
        assertEquals("DELETE /api/mobility/m1", server.takeRequest().run { "$method ${url.encodedPath}" })
        server.close()
    }
}
