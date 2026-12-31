package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fyi.tekio.api.dayInWords
import fyi.tekio.app.ConsentForm
import java.time.Instant
import java.time.ZoneId

/** The yes to keeping health data (RFC 0120), as the web's HealthConsentSheet
 *  prints it. The words are the API's. */
@Composable
fun HealthConsentSheet(form: ConsentForm, onClose: () -> Unit) {
    val consent = form.consent
    val given = consent?.given
    // The keyboard of the form that waits would cover the question.
    val focus = LocalFocusManager.current
    LaunchedEffect(form) {
        focus.clearFocus()
        form.read()
    }
    Modal(
        (if (form.deleting) consent?.withdraw?.title else consent?.title) ?: "Your health data", onClose,
        footer = if (consent == null) null else {
            {
                val half = Modifier.weight(1f)
                when {
                    form.deleting -> {
                        Btn("Keep it", { form.askToDelete(false) }, half, tone = Tone.Outline)
                        Btn(if (form.busy) "Deleting…" else "Delete health data", form::delete, half, tone = Tone.Danger, working = form.busy)
                    }
                    given != null -> Btn("Take back my yes", { form.askToDelete(true) }, half, tone = Tone.Danger)
                    else -> {
                        Btn("Not now", onClose, half, tone = Tone.Outline)
                        Btn(if (form.busy) "Saving…" else "Agree", form::agree, half, enabled = form.ticked, working = form.busy)
                    }
                }
            }
        },
    ) {
        if (form.failed) ReadFailed("The text about your health data", form::read)
        // Held while the words are on their way, so the sheet opens at its size.
        else if (consent == null) Box(Modifier.fillMaxWidth().heightIn(min = 208.dp))
        else {
            for (line in if (form.deleting) consent.withdraw.lines else consent.lines) Text(line, style = type(13, line = 1.45))
            when {
                form.deleting -> {}
                given != null -> {
                    val on = Instant.parse(given.at).atZone(ZoneId.systemDefault()).toLocalDate()
                    Text("You agreed on ${dayInWords(on)}.", style = type(12, Ink.secondary, line = 1.4))
                }
                else -> Agreement(consent.box, form.ticked) { form.ticked = it }
            }
            form.problem?.let { Text(it, style = type(12, line = 1.4)) }
        }
    }
}

/** The box beside the words of the yes. It is never ticked beforehand. */
@Composable
private fun Agreement(words: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange)
        .framed(Ink.edge, RoundedCornerShape(3.dp)).padding(10.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    TickBox(on, Modifier.padding(top = 3.dp))
    Text(words, style = type(13, weight = FontWeight.SemiBold, line = 1.4))
}
