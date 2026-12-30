package fyi.tekio.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import fyi.tekio.api.BodyMap
import fyi.tekio.api.KeyStore
import fyi.tekio.api.MemoryKeyStore
import fyi.tekio.api.NoAnswer
import fyi.tekio.api.Reads
import fyi.tekio.api.Tekio
import fyi.tekio.app.ui.App
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.MuscleView
import kotlinx.coroutines.Dispatchers
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

// Every screen, drawn off the phone from the invented views in fixtures/ and
// written to app/build/shots, and the few flows that are the app's own.
@RunWith(RobolectricTestRunner::class)
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.close() }

    private fun fixture(path: String) = File("../fixtures/$path").readText()
    private fun sample(home: String, readiness: String = "readiness") = Sample(home, readiness, ::fixture)

    /** The app as opened, on a phone that remembers `keys`. */
    private fun open(keys: KeyStore = MemoryKeyStore(), sample: Reads? = null): AppModel {
        val model = AppModel(Tekio(server.url("/").toString(), keys, "A phone"), sample, Dispatchers.Unconfined)
        compose.setContent { App(model) }
        compose.runOnIdle { model.opened() }
        return model
    }

    /** The app with nobody signed in, looking around in the sample data. */
    private fun around(sample: Reads): AppModel = open(sample = sample).also { compose.runOnIdle(it::lookAround) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/shots/$name.png")
    private fun answer(body: String, code: Int = 200) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )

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
        val model = around(object : Reads by sample("home") {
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
        around(object : Reads by sample("home") {
            override fun muscle(name: String, date: String): MuscleView =
                if (up) sample("home").muscle(name) else throw NoAnswer(IOException())
        }).let { model -> compose.runOnIdle { model.open(Sheet.Muscle("Lats")) } }
        compose.onNodeWithText("Lats could not be read from the server.").assertIsDisplayed()
        shot("muscle-failed")
        up = true
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("WHAT FED IT").assertIsDisplayed()
    }

    @Test fun `the bar, the menu and a screen that is not here yet`() {
        val model = around(sample("home"))
        compose.onNodeWithText("What to do about it", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("WEIGHTS")).performClick()
        assertEquals(Tab.Weights, model.tab)
        compose.onNodeWithText("Weights is not in the phone app yet. The web app has it.").assertIsDisplayed()
        shot("weights-not-yet")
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
        assertEquals("someone@example.com", model.email)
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
