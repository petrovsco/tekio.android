package fyi.tekio.app

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import fyi.tekio.api.Entry
import fyi.tekio.api.Logs
import fyi.tekio.api.Person
import fyi.tekio.api.Setting
import fyi.tekio.api.logs
import fyi.tekio.client.models.UserProfile.WeekStartDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The Settings screen, on invented rows: the week, the menu, the copy of the logs and the terms.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1060dp-420dpi")
class SettingsScreensTest : Screens() {
    private fun settings(on: Person = Log()): AppModel = around(on).also { compose.runOnIdle { it.go(Tab.Settings) } }
    /** A button at a sheet's foot, which never scrolls. */
    private fun press(text: String) = compose.onNodeWithText(text).performClick()
    private val clipboard get() = compose.activity.getSystemService(ClipboardManager::class.java)

    @Test fun `Settings prints the week, the sections and the version`() {
        settings()
        shot("settings")
        compose.onNodeWithContentDescription("Week starts on Monday").assertIsSelected()
        compose.onNodeWithContentDescription("Mobility in menu").assertIsSelected()
        compose.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }

    @Test fun `the week and the menu follow a tap`() {
        val log = Log()
        settings(log)
        compose.onNodeWithContentDescription("Week starts on Sunday").performClick()
        compose.onNodeWithContentDescription("Week starts on Sunday").assertIsSelected()
        compose.onNodeWithContentDescription("Cardio in menu").performClick()
        shot("settings-hidden")
        assertEquals(listOf<Any>(Setting.WeekStarts(WeekStartDay.SUNDAY), "Cardio hidden"), log.sent)
        compose.onNode(hasText("MORE")).performClick()
        compose.waitForIdle()
        shot("settings-menu")
        compose.onNodeWithText("Cardio").assertDoesNotExist()
        compose.onNodeWithText("Mobility").assertIsDisplayed()
        // It leaves the menu; the bar keeps its way to it.
        compose.onNodeWithContentDescription("Close menu").performClick()
        compose.onNode(hasText("CARDIO")).assertIsDisplayed()
    }

    @Test fun `a section is dragged to its new place`() {
        val log = Log()
        settings(log)
        compose.onNodeWithContentDescription("Move Weights").performTouchInput {
            down(center)
            advanceEventTime(400)
            repeat(10) { moveBy(Offset(0f, 11f * density)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf<Any>(listOf("Cardio", "Mobility", "Weights")), log.sent)
        shot("settings-moved")
    }

    @Test fun `the logs go to the clipboard, from a day or whole`() {
        val log = Log()
        val model = settings(log)
        tap("Export to clipboard")
        shot("settings-export")
        tap("Everything")
        shot("settings-export-all")
        press("Copy to clipboard")
        assertNull(model.sheet)
        val copied = clipboard.primaryClip!!
        assertEquals(log.rows().logs(), Logs.of(copied.getItemAt(0).text.toString()))
        assertTrue(copied.description.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
        compose.onNodeWithText("Copied ${log.rows().weights.size} weight entries", substring = true).assertIsDisplayed()
    }

    @Test fun `a copy fills in only what is missing`() {
        val log = Log()
        val all = log.rows().logs()
        log.change { it.copy(weights = it.weights.drop(1), donations = emptyList()) }
        val model = settings(log)
        clipboard.setPrimaryClip(ClipData.newPlainText("a copy", all.text))
        tap("Import from clipboard")
        shot("settings-import")
        press("Load")
        assertNull(model.sheet)
        compose.onNodeWithText("Data imported!").assertIsDisplayed()
        assertEquals(listOf(all.weights.first().exercise, null), log.sent.map { (it as? Entry.Lift)?.exercise })
    }

    @Test fun `anything else on the clipboard is refused`() {
        val log = Log()
        val model = settings(log)
        tap("Import from clipboard")
        press("Load")
        compose.onNodeWithText("The clipboard is empty.").assertIsDisplayed()
        clipboard.setPrimaryClip(ClipData.newPlainText("a word", "hello"))
        press("Load")
        compose.onNodeWithText("Invalid data format.").assertIsDisplayed()
        assertEquals(Sheet.Import, model.sheet)
        assertEquals(emptyList<Any>(), log.sent)
    }

    @Test fun `the terms are here to read`() {
        val model = settings()
        tap("Terms of Service")
        shot("settings-terms")
        compose.onNodeWithText("Who we are").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        assertNull(model.sheet)
    }
}
