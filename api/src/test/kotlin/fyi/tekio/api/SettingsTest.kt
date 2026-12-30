package fyi.tekio.api

import fyi.tekio.client.models.ReadinessMethodRow
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.UserProfile
import java.time.LocalDate
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// What is set rather than logged, and the copy of the logs, on invented rows.
class SettingsTest {
    private val rows = Wire.json.decodeFromString(StartRows.serializer(), javaClass.getResource("/views/start.json")!!.readText())

    @Test fun `a setting taken back is sent as null, never left out`() {
        assertEquals("""{"birthDate":null}""", Setting.BirthDate(null).sent().toString())
        assertEquals("""{"birthDate":"1990-01-01"}""", Setting.BirthDate("1990-01-01").sent().toString())
        assertEquals("""{"readinessMethod":null}""", Setting.Readiness(null).sent().toString())
        assertEquals("""{"readinessMethod":"check_in"}""", Setting.Readiness(ReadinessMethodRow.Method.CHECK_IN).sent().toString())
        assertEquals("""{"hrMax":{"value":null,"source":"typed"}}""", Setting.HrMax(null, UserProfile.HrMaxSource.TYPED).sent().toString())
        assertEquals("""{"hrMax":{"value":176,"source":"tracker"}}""", Setting.HrMax(176, UserProfile.HrMaxSource.TRACKER).sent().toString())
        assertEquals("""{"weekStartDay":"sunday"}""", Setting.WeekStarts(UserProfile.WeekStartDay.SUNDAY).sent().toString())
    }

    @Test fun `the rows say at once what was set`() {
        val set = rows.with(Setting.HrMax(185, UserProfile.HrMaxSource.TYPED)).with(Setting.Readiness(ReadinessMethodRow.Method.MORNING_HRV)).profile
        assertEquals(185.0, set.hrMaxStored!!, 0.0)
        assertEquals(UserProfile.HrMaxSource.TYPED, set.hrMaxSource)
        assertEquals(UserProfile.ReadinessMethod.MORNING_HRV, set.readinessMethod)
        val back = rows.with(Setting.HrMax(null, UserProfile.HrMaxSource.TYPED)).profile
        assertNull(back.hrMaxStored)
        assertNull(back.hrMaxSource)
    }

    @Test fun `sections move and hide`() {
        assertEquals(listOf("Cardio" to 0, "Mobility" to 1, "Weights" to 2), rows.sections.moved(0, 2).map { it.sectionKey to it.sortOrder })
        assertEquals(listOf(Section("Weights", true, 0), Section("Cardio", false, 1), Section("Mobility", true, 2)), rows.shown("Cardio", false).sections)
    }

    @Test fun `a copy of the logs goes out from a day, and comes back whole`() {
        val all = rows.logs()
        assertEquals(rows.weights, all.weights)
        assertEquals(all, Logs.of(all.text))
        assertTrue(rows.logs("2026-12-27").weights.let { it.isNotEmpty() && it.size < all.weights.size && it.all { w -> w.date >= "2026-12-27" } })
        // A lift with no superset says nothing of one, as the web's copy does.
        assertFalse(rows.logs("2026-12-27").text.contains("null"))
    }

    @Test fun `only what is missing goes in, known by its day and what it is`() {
        assertEquals(emptyList<Entry>(), rows.logs().missingFrom(rows))
        val without = rows.copy(weights = rows.weights.drop(1), sleep = rows.sleep.drop(2), sauna = emptyList())
        // The ids are another app's: they say nothing.
        val other = rows.logs().let { it.copy(weights = it.weights.map { w -> w.copy(id = "x${w.id}") }) }
        assertEquals(
            listOf(rows.weights.first().logged().entry) + rows.sleep.take(2).map { it.logged().entry } + rows.sauna.map { it.logged(Entry.Bout.Kind.Sauna).entry },
            other.missingFrom(without),
        )
    }

    @Test fun `an old copy's supersets and skills are read`() {
        val old = """{"weights":[
            {"id":"a","date":"2025-01-02","exercise":"Row","sets":[{"weight":50,"reps":8}],"supersetId":"V1StGXR8"},
            {"id":"b","date":"2025-01-02","exercise":"Dip","sets":[{"weight":0,"reps":8}],"supersetId":"V1StGXR8"},
            {"id":"c","date":"2025-01-03","exercise":"Dip","sets":[{"weight":0,"reps":8}],"supersetId":"another"}],
            "bodyweight":[],"skills":[{"id":"d","date":"2025-01-04","skill":"Tennis","duration":60,"quality":3,"notes":""}],"habits":[{"id":"gone"}]}"""
        val missing = Logs.of(old)!!.missingFrom(rows)
        val (row, dip, alone) = missing.filterIsInstance<Entry.Lift>()
        assertEquals(row.supersetId, dip.supersetId)
        assertEquals(36, row.supersetId!!.length)
        assertNotEquals(row.supersetId, alone.supersetId)
        assertEquals("Tennis", missing.filterIsInstance<Entry.Sport>().single().sport)
    }

    @Test fun `anything else is no copy of a log`() {
        for (text in listOf("", "hello", "[]", "{}", """{"weights":[]}""", """{"weights":[{"date":1}],"bodyweight":[]}""", """{"weights":[],"bodyweight":[],"skills":[{"id":"a"}]}""")) {
            assertNull(text, Logs.of(text))
        }
    }

    @Test fun `the terms are here, and dated`() {
        val terms = Terms.load()
        assertTrue(terms.sections.size > 10 && terms.sections.all { it.paragraphs.isNotEmpty() })
        LocalDate.parse(terms.updated)
        // A draft still names its gaps in brackets; what is in force has none.
        assertEquals(terms.draft, terms.sections.any { s -> s.paragraphs.any { '[' in it } })
    }

    @Test fun `each goes to its own address`() {
        MockWebServer().use { server ->
            server.start()
            repeat(3) { server.enqueue(MockResponse.Builder().code(204).build()) }
            val me = Tekio(server.url("/").toString(), MemoryKeyStore("session-1", email = "someone@example.com"), "A phone")
            me.set(Setting.BirthDate(null))
            me.arrange(rows.sections.moved(2, 0))
            me.show("Cardio", false)
            val (set, order, hidden) = List(3) { server.takeRequest() }
            assertEquals(listOf("PATCH", "/api/profile", """{"birthDate":null}"""), listOf(set.method, set.url.encodedPath, set.body!!.utf8()))
            assertEquals("PUT /api/sections", "${order.method} ${order.url.encodedPath}")
            assertEquals("""[{"sectionKey":"Mobility","showInMenu":true,"sortOrder":0},{"sectionKey":"Weights","showInMenu":true,"sortOrder":1},{"sectionKey":"Cardio","showInMenu":true,"sortOrder":2}]""", order.body!!.utf8())
            assertEquals(listOf("PATCH", "/api/sections/Cardio", """{"showInMenu":false}"""), listOf(hidden.method, hidden.url.encodedPath, hidden.body!!.utf8()))
        }
    }
}
