package fyi.tekio.api

import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.CardioProgressView
import fyi.tekio.client.models.CardioView
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.GateColumn
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.MobilityView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import fyi.tekio.client.models.LiftName
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.LiftView
import fyi.tekio.client.models.LiftsView
import fyi.tekio.client.models.MovementAreaChoicesInner.Pattern
import fyi.tekio.client.models.MuscleLiftsView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.ProfileView
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.SpectrumBand
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.WeightsView
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate
import fyi.tekio.api.SignInProblem.Next
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

// The app's door to the API, against a fake server. Every key, address and
// reading is invented; views/*.json were written by @tekio/core's homeView from
// invented rows.
class TekioTest {
    private lateinit var server: MockWebServer
    private val homeJson = javaClass.getResource("/views/home.json")!!.readText()
    private val codeId = "0b8f4c1e-5a0e-4c53-9d58-3c1f6d6f2a11"
    private var now = 1_800_000_000L

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.close() }

    private fun answer(body: String, code: Int = 200) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )
    private fun refuse(code: String, status: Int, more: String = "") =
        answer("""{"error":"The sign-in said no.","code":"$code"$more}""", status)
    private fun tekio(keys: KeyStore) = Tekio(server.url("/").toString(), keys, "Pixel – invented", clock = { now })
    private fun sent(body: okio.ByteString?) = Json.parseToJsonElement(body!!.utf8()).jsonObject

    @Test fun `a code is asked for and answered on the same device, which keeps its own key`() {
        val keys = MemoryKeyStore()
        val tekio = tekio(keys)
        answer("""{"id":"$codeId","deviceKey":"device-1"}""")
        tekio.sendCode(" someone@example.com ")
        val asked = server.takeRequest()
        assertEquals("someone@example.com", sent(asked.body)["email"]!!.jsonPrimitive.content)
        assertNull(asked.headers["X-Device-Key"])
        assertEquals("Pixel  invented", asked.headers["X-Device-Name"])
        // What a browser adds by itself would make the API answer with a cookie.
        assertNull(asked.headers["Origin"])

        answer("""{"sessionKey":"session-1"}""")
        tekio.answerCode("1234 5678")
        val answered = server.takeRequest()
        assertEquals("/api/auth/v1/codes/$codeId", answered.url.encodedPath)
        assertEquals("device-1", answered.headers["X-Device-Key"])
        assertEquals("1234 5678", sent(answered.body)["code"]!!.jsonPrimitive.content)
        assertTrue(tekio.signedIn)
        assertEquals("someone@example.com", tekio.email)
        assertNull(tekio.asked)

        // The next code is asked for with the key this device already has.
        answer("""{"id":"$codeId"}""")
        tekio.sendCode("someone@example.com")
        assertEquals("device-1", server.takeRequest().headers["X-Device-Key"])
        assertEquals("device-1", keys.deviceKey)
    }

    /** What a phone says of a passkey, with more in it than the API reads. Invented. */
    private val picked = """{"id":"cred-1","rawId":"cred-1","type":"public-key","authenticatorAttachment":null,
        "clientExtensionResults":{"credProps":{"rk":true}},
        "response":{"clientDataJSON":"c","authenticatorData":"a","signature":"s","userHandle":null}}"""
    private val pickedAsSent = """{"id":"cred-1","rawId":"cred-1","type":"public-key","clientExtensionResults":{},
        "response":{"clientDataJSON":"c","authenticatorData":"a","signature":"s"}}"""

    @Test fun `a passkey is asked with the API's own question, and signs in whoever it belongs to`() {
        val keys = MemoryKeyStore(asked = AskedCode(codeId, "other@example.com", now))
        val tekio = tekio(keys)
        answer("""{"options":{"challenge":"ch","rpId":"tekio.fyi","timeout":300000},"deviceKey":"device-1"}""")
        assertEquals("""{"challenge":"ch","rpId":"tekio.fyi","timeout":300000}""", tekio.askSignInPasskey())
        val asked = server.takeRequest()
        assertEquals("POST /api/auth/v1/passkey/start", "${asked.method} ${asked.url.encodedPath}")
        assertNull(asked.headers["Origin"])

        answer("""{"sessionKey":"session-1"}""")
        answer(javaClass.getResource("/views/account.json")!!.readText())
        tekio.answerPasskey(picked)
        val answered = server.takeRequest()
        assertEquals("/api/auth/v1/passkey", answered.url.encodedPath)
        // The device that asked is the one that answers.
        assertEquals("device-1", answered.headers["X-Device-Key"])
        assertEquals(Json.parseToJsonElement(pickedAsSent), sent(answered.body))
        assertEquals("Bearer session-1", server.takeRequest().headers["Authorization"])
        assertEquals("someone@example.com", tekio.email)
        assertNull(tekio.asked)
    }

    @Test fun `a passkey that is refused, or whose account cannot be read, signs nobody in`() {
        val tekio = tekio(MemoryKeyStore(deviceKey = "device-1"))
        refuse("PASSKEY_REFUSED", 400)
        assertEquals("PASSKEY_REFUSED", assertThrows(Refused::class.java) { tekio.answerPasskey(picked) }.code)
        assertFalse(tekio.signedIn)
        answer("""{"sessionKey":"session-1"}""")
        refuse("UNAVAILABLE", 503)
        assertThrows(NoAnswer::class.java) { tekio.answerPasskey(picked) }
        assertFalse(tekio.signedIn)
    }

    @Test fun `the account's passkeys prove who it is, and are added, renamed and removed`() {
        val tekio = tekio(MemoryKeyStore("session-1", "device-1"))
        answer("""{"challenge":"ch","allowCredentials":[{"id":"cred-1","type":"public-key"}]}""")
        assertEquals("""{"challenge":"ch","allowCredentials":[{"id":"cred-1","type":"public-key"}]}""", tekio.askPasskey())
        answer("", 204)
        tekio.confirmWithPasskey(picked)
        answer("""{"challenge":"ch","rp":{"id":"tekio.fyi","name":"Tekiō"}}""")
        assertEquals("""{"challenge":"ch","rp":{"id":"tekio.fyi","name":"Tekiō"}}""", tekio.askNewPasskey())
        answer("""{"id":"$codeId","name":"Pixel"}""")
        tekio.addPasskey("""{"id":"cred-2","rawId":"cred-2","type":"public-key","clientExtensionResults":{},"response":{"clientDataJSON":"c","attestationObject":"o","transports":["internal","hybrid"]}}""")
        repeat(2) { answer("", 204) }
        tekio.renamePasskey(codeId, "My phone")
        tekio.removePasskey(codeId)
        val asked = List(6) { server.takeRequest() }
        assertEquals(
            listOf("POST /confirm/start", "POST /confirm", "POST /start", "POST ", "PATCH /$codeId", "DELETE /$codeId"),
            asked.map { "${it.method} ${it.url.encodedPath.removePrefix("/api/auth/v1/account/passkeys")}" },
        )
        assertEquals(setOf("Bearer session-1" to "device-1"), asked.map { it.headers["Authorization"] to it.headers["X-Device-Key"] }.toSet())
        assertEquals(Json.parseToJsonElement(pickedAsSent), sent(asked[1].body))
        assertEquals("""{"clientDataJSON":"c","attestationObject":"o","transports":["internal","hybrid"]}""", sent(asked[3].body)["response"].toString())
        assertEquals("My phone", sent(asked[4].body)["name"]!!.jsonPrimitive.content)
        refuse("FRESH_SIGN_IN_NEEDED", 403)
        assertEquals("FRESH_SIGN_IN_NEEDED", assertThrows(Refused::class.java) { tekio.askNewPasskey() }.code)
    }

    @Test fun `a code outlives a closed app, for as long as it works`() {
        val keys = MemoryKeyStore(asked = AskedCode(codeId, "someone@example.com", now))
        now += 599
        assertEquals("someone@example.com", tekio(keys).asked!!.email)
        now += 1
        assertNull(tekio(keys).asked)
    }

    @Test fun `a refusal says why, with the tries and the seconds left`() {
        val tekio = tekio(MemoryKeyStore(deviceKey = "d", asked = AskedCode(codeId, "someone@example.com", now)))
        refuse("WRONG_CODE", 400, ""","triesLeft":2""")
        val wrong = assertThrows(Refused::class.java) { tekio.answerCode("00000000") }
        assertEquals("WRONG_CODE" to 2, wrong.code to wrong.triesLeft)
        assertFalse(tekio.signedIn)
        refuse("TOO_MANY_CODES", 429, ""","waitSeconds":40""")
        assertEquals(40, assertThrows(Refused::class.java) { tekio.sendCode("someone@example.com") }.waitSeconds)
        // A 502 that names its reason is an answer, not a lost server.
        refuse("EMAIL_NOT_SENT", 502)
        assertEquals("EMAIL_NOT_SENT", assertThrows(Refused::class.java) { tekio.sendCode("someone@example.com") }.code)
    }

    @Test fun `Home is read with the session's key, for the person's own day and night`() {
        answer(homeJson)
        val view = tekio(MemoryKeyStore("session-1")).home("2026-12-28", "2026-12-28")
        val asked = server.takeRequest()
        assertEquals("Bearer session-1", asked.headers["Authorization"])
        assertNull(asked.headers["X-Device-Key"])
        assertEquals("2026-12-28", asked.url.queryParameter("lastNight"))
        assertEquals(GateColumn.Bar.GAUGE, view.readiness.columns[1].bar)
    }

    @Test fun `a sheet is read by its muscle or quality`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        val file = { name: String -> Json.parseToJsonElement(javaClass.getResource("/views/$name.json")!!.readText()).jsonObject }
        answer(file("muscles").getValue("Upper Back / Traps").toString())
        assertEquals("Upper Back / Traps", tekio.muscle("Upper Back / Traps", "2026-12-28").muscle)
        assertEquals("Upper Back / Traps", server.takeRequest().url.queryParameter("muscle"))
        answer(file("qualities").getValue("vo2max").toString())
        assertEquals(QualityView.Quality.VO2MAX, tekio.quality(QualityView.Quality.VO2MAX, "2026-12-28").quality)
        assertEquals("vo2max", server.takeRequest().url.queryParameter("quality"))
        answer(file("readiness").toString())
        assertEquals("OK", tekio.readiness("2026-12-28").reading!!.band)
        answer(file("weights").toString())
        assertEquals("Bench Press", tekio.weights("2026-12-28").log.first().lifts.first().exercise)
        assertEquals(listOf("/api/view/readiness", "/api/view/weights"), List(2) { server.takeRequest().url.encodedPath })
        answer(file("lift").getValue("Bench Press").toString())
        // The entry being logged is not its own last session, so it is named; without one the field is left out.
        assertEquals(false, tekio.lift("Bench Press", "w1", "2026-12-28").progress.timed)
        assertEquals("w1", server.takeRequest().url.queryParameter("entry"))
        answer(file("lift").getValue("Plank").toString())
        assertEquals(true, tekio.lift("Plank", null, "2026-12-28").progress.timed)
        assertNull(server.takeRequest().url.queryParameter("entry"))
    }

    @Test fun `the form's own questions carry its sets`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        val sets = listOf(LiftSet(90.0, 5.0))
        answer("""{"oneRepMax":{"label":"Est. 1RM","value":"≈102.5 kg","note":"Brzycki"}}""")
        assertEquals("≈102.5 kg", tekio.oneRepMax(sets)!!.value)
        assertEquals("""{"sets":[{"weight":90.0,"reps":5.0}]}""", server.takeRequest().body!!.utf8())
        answer("""{"oneRepMax":null}""")
        assertNull(tekio.oneRepMax(emptyList()))
        server.takeRequest()
        answer(javaClass.getResource("/views/finish.json")!!.readText())
        assertEquals("CHEST", tekio.finish(listOf(FinishLift("2026-12-28", "Bench Press", sets, "e1")), "2026-12-28").change!!.rows.first().muscle)
        assertEquals(
            """{"date":"2026-12-28","lifts":[{"date":"2026-12-28","exercise":"Bench Press","sets":[{"weight":90.0,"reps":5.0}],"id":"e1"}]}""",
            server.takeRequest().body!!.utf8(),
        )
        answer("""{"date":"2026-12-28","change":null}""")
        assertNull(tekio.finish(listOf(FinishLift("2026-12-28", "Sled Drag", sets)), "2026-12-28").change)
        server.takeRequest()
        answer("", 204)
        tekio.planLogged("p1", "e1")
        assertEquals("PUT /api/plans/lifts/p1/logged", server.takeRequest().run { "$method ${url.encodedPath}" })
    }

    @Test fun `a log is written to its own route, and an empty field is left out of it`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        answer("""{"id":"c1","date":"2026-12-28","duration":3}""")
        assertEquals("c1", tekio.add(Entry.Bout(Entry.Bout.Kind.Cold, "2026-12-28", 3.0)))
        val cold = server.takeRequest()
        assertEquals("POST /api/cold", "${cold.method} ${cold.url.encodedPath}")
        // A null would be refused: the API knows an absent temperature, not an empty one.
        assertEquals(setOf("date", "duration"), sent(cold.body).keys)

        answer("""{"id":"n1","date":"2026-12-28","hours":7.5,"quality":4}""")
        tekio.edit("n1", Entry.Sleep("2026-12-28", 7.5, quality = 4))
        val sleep = server.takeRequest()
        assertEquals("PUT /api/sleep/n1", "${sleep.method} ${sleep.url.encodedPath}")
        assertEquals("4", sent(sleep.body)["quality"]!!.jsonPrimitive.content)

        answer("""{"id":"d1","date":"2026-12-28","type":"Full Blood","notes":""}""")
        assertEquals("d1", tekio.add(Entry.Donation("2026-12-28", DonationEntry.Type.FULL_BLOOD)))
        assertEquals("Full Blood", sent(server.takeRequest().body)["type"]!!.jsonPrimitive.content)

        server.enqueue(MockResponse.Builder().code(204).build())
        tekio.remove(Logged("w1", Entry.Weight("2026-12-28", 72.5)))
        val gone = server.takeRequest()
        assertEquals("DELETE /api/bodyweight/w1", "${gone.method} ${gone.url.encodedPath}")

        answer("""{"entry":{"id":"w1","date":"2026-12-28","exercise":"Plank","sets":[{"weight":0,"reps":1,"seconds":30}]},"linked":true}""", 201)
        val hold = Entry.Lift("2026-12-28", "Invented lean", listOf(LiftSet(0.0, 1.0, 30.0)), pattern = Pattern.SQUAT)
        assertEquals("w1", tekio.add(hold))
        val lift = server.takeRequest()
        assertEquals("POST /api/weights", "${lift.method} ${lift.url.encodedPath}")
        assertEquals(setOf("date", "exercise", "sets", "pattern"), sent(lift.body).keys)
        assertEquals("squat", sent(lift.body)["pattern"]!!.jsonPrimitive.content)
        server.enqueue(MockResponse.Builder().code(204).build())
        tekio.remove(Logged("w1", hold))
        assertEquals("/api/weights/w1", server.takeRequest().url.encodedPath)

        answer("""{"error":"Hours must be at most 24."}""", 400)
        assertEquals("Hours must be at most 24.", assertThrows(Refused::class.java) { tekio.add(Entry.Sleep("2026-12-28", 25.0)) }.reason)
    }

    @Test fun `only SIGNED_OUT signs the app out`() {
        val keys = MemoryKeyStore("session-1", email = "someone@example.com")
        val tekio = tekio(keys)
        refuse("UNAVAILABLE", 503)
        assertThrows(NoAnswer::class.java) { tekio.home() }
        answer("<html>", 500)
        assertThrows(NoAnswer::class.java) { tekio.home() }
        answer("""{"error":"Sign in again: no valid access token."}""", 401)
        assertThrows(Refused::class.java) { tekio.home() }
        assertTrue(tekio.signedIn)
        refuse("SIGNED_OUT", 401)
        assertThrows(SignedOut::class.java) { tekio.home() }
        assertFalse(tekio.signedIn)
        assertNull(tekio.email)
        // And with no session there is nothing to ask.
        val before = server.requestCount
        assertThrows(SignedOut::class.java) { tekio.home() }
        assertEquals(before, server.requestCount)
    }

    @Test fun `the account is read, and its devices are signed out one by one or all at once`() {
        val tekio = tekio(MemoryKeyStore("session-1", "device-1"))
        answer(javaClass.getResource("/views/account.json")!!.readText())
        val account = tekio.account()
        assertEquals("Bearer session-1", server.takeRequest().headers["Authorization"])
        assertEquals(listOf(false, true, false), account.devices.map { it.thisOne })
        val sofia = ZoneId.of("Europe/Sofia")
        Days.clock = { LocalDateTime.parse("2026-12-30T10:00") }
        try {
            assertEquals("Sofia BG · signed in 3 Dec · last used yesterday", account.devices[0].words(sofia))
            assertEquals("Sofia BG · signed in today", account.devices[1].words(sofia))
            assertEquals("signed in 19 Oct · last used 2 Nov", account.devices[2].words(sofia))
            assertEquals("added 3 Dec · last used yesterday", account.passkeys[0].words(sofia))
            assertEquals("added today · not used yet", account.passkeys[1].words(sofia))
        } finally {
            Days.clock = LocalDateTime::now
        }
        repeat(2) { answer("", 204) }
        tekio.endDevice(account.devices[0].id)
        tekio.endOtherDevices()
        assertEquals("DELETE /api/auth/v1/account/sessions/${account.devices[0].id}", server.takeRequest().run { "$method ${url.encodedPath}" })
        assertEquals("DELETE /api/auth/v1/account/sessions", server.takeRequest().run { "$method ${url.encodedPath}" })
    }

    @Test fun `a new address is proved with a code, and is the one signed in with from then on`() {
        val keys = MemoryKeyStore("session-1", "device-1", "old@example.com")
        val tekio = tekio(keys)
        refuse("FRESH_SIGN_IN_NEEDED", 403)
        assertEquals("FRESH_SIGN_IN_NEEDED", assertThrows(Refused::class.java) { tekio.sendChangeCode("new@example.com") }.code)
        answer("""{"id":"$codeId"}""")
        answer("", 204)
        tekio.confirm(tekio.sendConfirmCode(), "11111111")
        answer("""{"id":"$codeId"}""")
        val id = tekio.sendChangeCode(" new@example.com ")
        refuse("EMAIL_TAKEN", 409)
        assertThrows(Refused::class.java) { tekio.changeEmail(id, "22222222", "new@example.com") }
        assertEquals("old@example.com", keys.email)
        answer("", 204)
        tekio.changeEmail(id, "22222222", " new@example.com ")
        assertEquals("new@example.com", keys.email)
        assertEquals("session-1", keys.sessionKey)
        val asked = List(6) { server.takeRequest() }
        assertEquals(
            listOf("email", "confirm", "confirm/$codeId", "email", "email/$codeId", "email/$codeId"),
            asked.map { it.url.encodedPath.removePrefix("/api/auth/v1/account/") },
        )
        // A code works only on the device that asked for it.
        assertEquals(setOf("device-1"), asked.map { it.headers["X-Device-Key"] }.toSet())
        assertEquals("new@example.com", sent(asked[3].body)["email"]!!.jsonPrimitive.content)
    }

    @Test fun `only a deletion that was answered forgets the session`() {
        val keys = MemoryKeyStore("session-1", "device-1", "someone@example.com")
        val tekio = tekio(keys)
        refuse("FRESH_SIGN_IN_NEEDED", 403)
        assertThrows(Refused::class.java) { tekio.deleteAccount() }
        refuse("UNAVAILABLE", 503)
        assertThrows(NoAnswer::class.java) { tekio.deleteAccount() }
        assertTrue(tekio.signedIn)
        answer("", 204)
        tekio.deleteAccount()
        assertFalse(tekio.signedIn)
        assertNull(keys.email)
    }

    @Test fun `health data waits for the yes, which is sent with the words' version and can be taken back`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        refuse(CONSENT_NEEDED, 403)
        assertEquals(CONSENT_NEEDED, assertThrows(Refused::class.java) { tekio.add(Entry.Weight("2026-12-30", 72.5)) }.code)
        answer(javaClass.getResource("/views/consent.json")!!.readText())
        val asked = tekio.healthConsent()
        assertNull(asked.given)
        assertEquals("Delete your health data?", asked.withdraw.title)
        answer(javaClass.getResource("/views/consent-given.json")!!.readText())
        assertEquals("2026-12-29T18:20:00+00:00", tekio.agreeToHealthData(asked.version).given!!.at)
        answer("", 204)
        tekio.withdrawHealthConsent()
        val sent = List(4) { server.takeRequest() }.drop(1)
        assertEquals(listOf("GET", "PUT", "DELETE").map { "$it /api/consent/health" }, sent.map { "${it.method} ${it.url.encodedPath}" })
        assertEquals(asked.version, sent(sent[1].body)["version"]!!.jsonPrimitive.content)
        assertTrue(tekio.signedIn)
    }

    @Test fun `a server in trouble is not blamed on the connection`() {
        val tekio = tekio(MemoryKeyStore())
        fun words() = signInProblem(assertThrows(Exception::class.java) { tekio.sendCode("someone@example.com") }, TAKEN_MOVING).text
        val trouble = "Tekiō's server has a problem right now. It is not your connection. Try again later."
        // Switched off, in trouble, answering with something else, or refusing for a reason with no words here.
        refuse("UNAVAILABLE", 503)
        assertEquals(trouble, words())
        answer("<html>", 502)
        assertEquals(trouble, words())
        answer("[]")
        assertEquals(trouble, words())
        refuse("NOT_ALLOWED", 403)
        assertEquals(trouble, words())
        server.close()
        assertEquals("No answer from the server. Check your connection and try again.", words())
    }

    @Test fun `no connection is no answer, and the session stands`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        server.close()
        assertThrows(NoAnswer::class.java) { tekio.home() }
        assertTrue(tekio.signedIn)
    }

    @Test fun `a key is renewed only when the API says so`() {
        val keys = MemoryKeyStore("session-1")
        val tekio = tekio(keys)
        answer("""{"userId":"u","renewalDue":false}""")
        tekio.renewIfDue()
        assertEquals(1, server.requestCount)
        answer("""{"userId":"u","renewalDue":true}""")
        answer("""{"sessionKey":"session-2"}""")
        tekio.renewIfDue()
        assertEquals("session-2", keys.sessionKey)
        // Asked again too soon, the API gives none: the key in use stays.
        answer("""{"userId":"u","renewalDue":true}""")
        answer("{}")
        tekio.renewIfDue()
        assertEquals("session-2", keys.sessionKey)
    }

    @Test fun `a call that was under way when the key changed is sent again, not signed out`() {
        val keys = object : KeyStore by MemoryKeyStore("old") {
            var reads = 0
            override var sessionKey: String? = "old"
                // The third look, after the refusal, finds the renewed key.
                get() = if (++reads > 2) "new" else field
        }
        refuse("SIGNED_OUT", 401)
        answer(homeJson)
        tekio(keys).home()
        assertEquals("Bearer old", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer new", server.takeRequest().headers["Authorization"])
    }

    @Test fun `Garmin's last sync may be none at all`() {
        val tekio = tekio(MemoryKeyStore("session-1"))
        answer("null")
        assertNull(tekio.lastSync())
        assertEquals("Bearer session-1", server.takeRequest().headers["Authorization"])
        answer("""{"id":7,"status":"ok","requestedAt":"2026-12-28T06:00:00.000Z","finishedAt":"2026-12-28T06:00:40.000Z"}""")
        assertEquals("2026-12-28T06:00:40.000Z", tekio.lastSync()!!.finishedAt)
        answer("""{"error":"Six syncs today is the most. Try again tomorrow."}""", 400)
        assertEquals("Six syncs today is the most. Try again tomorrow.", assertThrows(Refused::class.java) { tekio.askSync() }.reason)
    }

    @Test fun `an answer this version cannot read is no answer`() {
        answer("""{"date":7}""")
        assertThrows(NoAnswer::class.java) { tekio(MemoryKeyStore("session-1")).home() }
    }

    @Test fun `signing out ends the session on the server, or says that it did not`() {
        val tekio = tekio(MemoryKeyStore("session-1", deviceKey = "device-1"))
        refuse("UNAVAILABLE", 503)
        assertThrows(NoAnswer::class.java) { tekio.signOut() }
        assertTrue(tekio.signedIn)
        server.takeRequest()
        server.enqueue(MockResponse.Builder().code(204).build())
        tekio.signOut()
        assertEquals("DELETE", server.takeRequest().method)
        assertFalse(tekio.signedIn)
    }
}

class SharedTest {
    @Test fun `last night turns over at four in the morning`() {
        assertEquals("2026-10-19", Days.lastNight(LocalDateTime.of(2026, 10, 20, 3, 59)))
        assertEquals("2026-10-20", Days.lastNight(LocalDateTime.of(2026, 10, 20, 4, 0)))
    }

    @Test fun `a day is printed day first, with its year only when it is another one`() {
        val now = LocalDate.of(2026, 12, 28)
        assertEquals("Mon 28 Dec", dayInWords(now, now, weekday = true))
        assertEquals("8 Sept 2025", dayInWords(LocalDate.of(2025, 9, 8), now))
        assertEquals("8 Sept", dayInWords(LocalDate.of(2025, 9, 8), now, year = false))
        assertEquals("18", plain(18.0))
        assertEquals("7.5", plain(7.5))
        assertEquals("Yesterday", dayAmongOthers("2026-12-27", today = now))
        assertEquals("Sat 26 Dec", dayAmongOthers("2026-12-26", weekday = true, today = now))
        assertEquals("2026-12-28", Days.startOfWeek("2027-01-03"))
        assertEquals("2026-12-27", Days.startOfWeek("2026-12-28", sunday = true))
        assertEquals("2027-01-03", Days.startOfWeek("2027-01-03", sunday = true))
    }

    @Test fun `a number is read as typed on any keyboard`() {
        assertEquals(72.5, typed("72,5")!!, 0.0)
        assertEquals(72.5, typed(" 72.5 ")!!, 0.0)
        for (not in listOf("", "-", "7.5.1", "NaN", "Infinity", "0x1p3", "7f")) assertNull(not, typed(not))
        assertEquals("80.0", oneDecimal(80.0))
        assertEquals("72.3", oneDecimal(72.25 + 0.05))
    }

    @Test fun `the sync line says when, on the phone's clock`() {
        val now = ZonedDateTime.of(2026, 12, 28, 10, 0, 0, 0, ZoneId.of("Europe/Sofia"))
        assertEquals("just now", syncWhen("2026-12-28T07:59:30.000Z", now))
        assertEquals("08:02", syncWhen("2026-12-28T06:02:00.000Z", now))
        assertEquals("yesterday 23:30", syncWhen("2026-12-27T21:30:00.000Z", now))
        assertEquals("8 Oct", syncWhen("2026-10-08T06:00:00.000Z", now))
        assertEquals("31 Dec 2025", syncWhen("2025-12-31T06:00:00.000Z", now))
        assertFalse(syncStale("2026-12-27T08:00:01.000Z", now.toInstant()))
        assertTrue(syncStale("2026-12-27T07:59:59.000Z", now.toInstant()))
    }

    @Test fun `every refusal of the sign-in has the app's own words`() {
        fun words(code: String?, tries: Int? = null, wait: Int? = null) = signInProblem(Refused("x", code, tries, wait), TAKEN_MOVING)
        assertEquals("You can ask for another code in 40 seconds.", words("TOO_MANY_CODES", wait = 40).text)
        assertEquals("You can ask for another code in 12 minutes.", words("TOO_MANY_CODES", wait = 661).text)
        assertEquals("You can ask for another code in 2 hours.", words("TOO_MANY_CODES", wait = 5401).text)
        assertEquals("That is not the code. 1 try left.", words("WRONG_CODE", tries = 1).text)
        assertEquals(Next.Code, words("WRONG_CODE", tries = 0).next)
        assertEquals(Next.Code, words("CODE_ENDED").next)
        assertEquals(SignInProblem(TAKEN_MOVING, Next.Address), words("EMAIL_TAKEN"))
        assertNull(words("EMAIL_NOT_VALID").next)
        assertEquals("Too many tries. Use a code from your email, or wait 20 minutes.", words("TOO_MANY_TRIES", wait = 1200).text)
        // None of these is said to be the server's trouble or the connection's.
        for (code in listOf("PASSKEY_REFUSED", "TOO_MANY_PASSKEYS", "NAME_NOT_VALID")) assertFalse("server" in words(code).text)
        for (why in PasskeyFault.Why.entries) assertFalse("server" in signInProblem(PasskeyFault(why), TAKEN_MOVING).text)
    }

    @Test fun `the body map has a zone for every anchor`() {
        val map = BodyMap.load()
        val zoned = (map.front + map.back).map { it.muscle }.toSet()
        assertEquals(20, map.anchors.size)
        assertTrue(map.anchors.keys.all { it in zoned })
    }

    @Test fun `every home view decodes whole`() {
        fun view(name: String) = Wire.json
            .decodeFromString(HomeView.serializer(), javaClass.getResource("/views/$name.json")!!.readText())
        assertNull(view("home").plan)
        assertTrue(view("home-plan").plan!!.reached.isNotEmpty())
        assertTrue(view("home-held").readiness.gated)
        assertTrue(view("home-empty").zeroData)
        assertEquals(listOf("weight", "blood"), view("home").folds.map { it.kind.value })
    }

    @Test fun `the logs' own rows decode whole`() {
        val rows = Wire.json.decodeFromString(StartRows.serializer(), javaClass.getResource("/views/start.json")!!.readText())
        assertEquals(70, rows.sleep.size)
        assertEquals("hypertrophy", rows.exerciseAdaptations["lat pulldown"])
        assertEquals(15.0, rows.sauna.first().logged(Entry.Bout.Kind.Sauna).entry.minutes, 0.0)
    }

    @Test fun `a lift is known by any spelling of its name`() {
        fun lift(name: String, from: LiftName.From, vararg spellings: String) = LiftName(name, spellings.toList(), false, from)
        val names = LiftNames(LiftsView("2026-12-28", listOf(
            lift("Push-ups", LiftName.From.LOG, "Press ups", "Dips"), lift("Dips", LiftName.From.CATALOGUE),
            lift("Old lift", LiftName.From.FILE), lift("Planned lift", LiftName.From.NAMED), lift("Known hold", LiftName.From.SPELLING),
        ), emptyList()))
        assertEquals("Push-ups", names.find("PUSH UPS")!!.name)
        assertEquals("Push-ups", names.find("press-ups")!!.name)
        // A name wins over another lift's spelling.
        assertEquals("Dips", names.find("dips")!!.name)
        assertTrue(names.matches("Push-ups", nameKey("press u")))
        assertFalse(names.matches("Dips", nameKey("press u")))
        assertEquals(listOf("Never heard of", "Old lift", "Planned lift"), listOf("Never heard of", "Push ups", "Old lift", "Planned lift", "Known hold").filter(names::unknown))
        assertEquals(listOf("Dips", "Push-ups"), names.searchable.map { it.name })
    }

    @Test fun `a set is typed as text and refused before it is sent`() {
        assertEquals(LiftSet(62.5, 8.0), SetText("62,5", "8").toSet(false))
        assertEquals(LiftSet(0.0, 1.0, 45.0), SetText("", "45").toSet(true))
        assertFalse(SetText("", "8").filled(false))
        assertEquals(SetText("62.5", "45"), LiftSet(62.5, 1.0, 45.0).text())
        assertEquals("60kg×8", LiftSet(60.0, 8.0).words())
        assertEquals(listOf("45 s", "2.5kg · 45 s"), listOf(0.0, 2.5).map { LiftSet(it, 1.0, 45.0).words() })
        // Half-typed rows are no problem, and no set either.
        val rows = listOf(SetText("60", "8"), SetText("60", ""))
        assertNull(rows.problem(false))
        assertEquals(1, rows.sets(false).size)
        for ((row, why) in mapOf(SetText("60", "8.5") to "Reps must be a whole number.", SetText("60", "0") to "Reps must be a whole number.",
            SetText("-5", "8") to "Weight must be a number of 0 or more.", SetText("6-", "8") to "Weight must be a number of 0 or more.",
        )) assertEquals("Set 2: $why", listOf(rows[0], row).problem(false))
        assertEquals("Set 1: Seconds must be a whole number.", listOf(SetText("", "0.5")).problem(true))
    }

    @Test fun `a set beats the lift's best ones, or it does not`() {
        val bests = listOf(LiftSet(60.0, 8.0), LiftSet(70.0, 3.0), LiftSet(0.0, 1.0, 60.0))
        for ((set, best) in mapOf(
            LiftSet(60.0, 8.0) to false, LiftSet(60.0, 9.0) to true, LiftSet(62.5, 3.0) to false, LiftSet(62.5, 8.0) to true, LiftSet(0.0, 30.0) to false,
            LiftSet(0.0, 1.0, 60.0) to false, LiftSet(0.0, 1.0, 61.0) to true, LiftSet(5.0, 1.0, 20.0) to true, LiftSet(60.0, 8.5) to false,
        )) assertEquals(set.words(), best, set.beats(bests))
        assertTrue(LiftSet(20.0, 5.0).beats(emptyList()))
    }

    @Test fun `a half-filled form waits on the device for the one who typed it`() {
        val sets = listOf(DraftSet(SetText("60", "8"), ticked = true, logged = true), DraftSet(SetText("60", "8"), ticked = true), DraftSet(SetText("60")))
        val form = LogDraft("2026-12-27", listOf(DraftLift(name = "Bench Press", sets = sets, entryId = "e1"), DraftLift(name = "Plank", timed = true))).show(1)
        val back = LogDraft.read(form.kept("someone@example.com"), "someone@example.com")
        assertEquals("Plank", back.lift.name)
        assertEquals("2026-12-27", back.date)
        // A tick whose write never landed is not in the log, whatever the screen said.
        assertEquals(listOf(true, false, false), back.lifts[0].sets.map { it.ticked })
        assertEquals(form.lifts[0].texts, back.lifts[0].texts)
        assertTrue(LogDraft.read(form.kept("someone@example.com"), "somebody.else@example.com").empty)
        assertTrue(LogDraft.read("{not a draft", "someone@example.com").empty)
        assertNull(LogDraft("2026-12-27").kept("someone@example.com"))
    }

    @Test fun `a form's rows and lifts keep what is theirs`() {
        val lift = DraftLift(name = "Bench Press").type(0, SetText("60", "8")).more().type(1, SetText("62.5", "6")).tick(0)
        assertEquals("62.5", lift.more().texts.last().weight)
        assertEquals(listOf("62.5", "60"), lift.move(1, 0).texts.map { it.weight })
        // The tick moves with its row.
        assertEquals(listOf(false, true), lift.move(1, 0).sets.map { it.ticked })
        assertEquals(listOf(true, false), lift.landed("e1", setOf(lift.sets[0].id)).tick(1).back().sets.map { it.ticked })
        assertFalse(lift.landed("e1", setOf(lift.sets[0].id)).gone().saved)

        val two = LogDraft("2026-12-28", listOf(lift)).addLift()
        assertEquals("", two.lift.name)
        // One empty lift is enough, and dropping the last one leaves an empty form.
        assertEquals(two.lifts, two.show(0).addLift().lifts)
        assertEquals(1, two.show(0).addLift().active)
        assertEquals("Bench Press", two.drop(two.lift.id).lift.name)
        assertTrue(two.drop(two.lifts[1].id).drop(lift.id).empty)
        assertFalse(two.together)
    }

    @Test fun `a picker offers what the typed text could still become`() {
        val lifts = LiftNames(LiftsView("2026-12-28", listOf(
            LiftName("Bench Press", listOf("Flat Bench", "Bench Presses"), false, LiftName.From.LOG),
            LiftName("Kettlebell Swing", listOf("KB Swing"), false, LiftName.From.CATALOGUE),
            LiftName("Press-up", listOf("Push-up"), false, LiftName.From.SPELLING),
            LiftName("Sled Drag", emptyList(), false, LiftName.From.NAMED),
        ), emptyList()))
        assertEquals(listOf(LiftNames.Match("Bench Press")), lifts.suggest("press"))
        assertEquals(listOf(LiftNames.Match("Kettlebell Swing", "KB Swing")), lifts.suggest("kb-sw"))
        assertEquals(listOf(LiftNames.Match("Bench Press")), lifts.suggest("bench presses"))
        assertEquals(emptyList<LiftNames.Match>(), lifts.suggest("Bench Press"))
        assertTrue(lifts.isNew("sled drag") && lifts.isNew("Zercher Carry"))
        assertFalse(lifts.isNew("push up"))
    }

    @Test fun `every sheet's view decodes whole`() {
        fun <T> views(name: String, of: KSerializer<T>): T = Wire.json
            .decodeFromString(of, javaClass.getResource("/views/$name.json")!!.readText())
        val muscles = views("muscles", MapSerializer(String.serializer(), MuscleView.serializer()))
        assertEquals(emptySet<String>(), BodyMap.load().run { front + back }.map { it.muscle }.toSet() - muscles.keys)
        assertEquals(6, muscles.getValue("Lats").weeks.bars.size)
        assertEquals(muscles.keys, views("muscle-lifts", MapSerializer(String.serializer(), MuscleLiftsView.serializer())).keys)
        val log = views("weights", WeightsView.serializer())
        assertEquals("Superset", log.log.first { it.group != null }.group)
        assertEquals(log.exercises.toSet(), views("lift", MapSerializer(String.serializer(), LiftView.serializer())).keys)
        assertTrue(views("lifts", LiftsView.serializer()).movements.isNotEmpty())
        val seven = views("adaptations", AdaptationsView.serializer())
        assertEquals(SpectrumBand.Key.entries, seven.spectrum.map { it.key })
        assertEquals("Power", seven.howTo.qualities.power.title)
        assertEquals(listOf(null, null, null), views("adaptations-none", AdaptationsView.serializer()).spectrum.map { it.step })
        assertEquals(176.0, views("profile", ProfileView.serializer()).hrMax.proposal!!.value, 0.0)
        assertEquals("How to connect Garmin", views("profile-set", ProfileView.serializer()).readiness.connect!!.title)
        val stretching = views("mobility", MobilityView.serializer())
        assertEquals(listOf(false, true), stretching.volume.rows.map { it.met }.distinct())
        assertEquals("left side tighter", stretching.sessions.first().stretches.last().notes)
        val sessions = views("cardio", CardioView.serializer())
        assertEquals(setOf("cardio", "sport"), sessions.sessions.map { it.kind.value }.toSet())
        val charts = views("cardio-progress", MapSerializer(String.serializer(), CardioProgressView.serializer()))
        assertEquals(setOf("cardio|All", "sport|Tennis", "all|Sport"), charts.keys.intersect(setOf("cardio|All", "sport|Tennis", "all|Sport")))
        assertEquals(3, charts.getValue("sport|Tennis").record!!.results.first { it.competitor == null }.win)
        val qualities = views("qualities", MapSerializer(String.serializer(), QualityView.serializer()))
        assertEquals(QualityView.Quality.entries.map { it.value }.toSet(), qualities.keys)
        assertTrue(views("readiness", ReadinessView.serializer()).trend!!.`data`.full)
        assertFalse(views("readiness-check-in", ReadinessView.serializer()).trend!!.words.dots)
        assertNull(views("readiness-none", ReadinessView.serializer()).reading)
    }
}
