package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.dayInWords
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// Fields that are picked rather than typed, in the look of a typed one.

/** A field's box around a value that a tap changes. */
@Composable
private fun Picked(label: String, value: String, onClick: () -> Unit, glyph: Glyph? = null, enabled: Boolean = true) {
    val shape = RoundedCornerShape(3.dp)
    Row(
        Modifier.fillMaxWidth().background(Ink.card, shape).clickable(enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$label, $value" }
            .framed(Ink.edge, shape).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = type(12, line = XS), maxLines = 1, modifier = Modifier.weight(1f))
        glyph?.let { Icon(it, 12.dp, Ink.secondary) }
    }
}

/** The day something happened on, picked from a calendar.
 *
 *  @param from the first day there is to pick.
 *  @param none what no day means here.
 *  @param onClear takes the day back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, from: String? = null, none: String = "Any day", onClear: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        FieldLabel(label)
        Picked(label, value?.let { dayInWords(Days.parse(it), weekday = false) } ?: none, { open = true }, enabled = enabled)
    }
    if (!open) return
    // The system's own calendar, in the app's ink instead of its colours.
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink.primary, onPrimary = Ink.card, surface = Ink.card, surfaceContainerHigh = Ink.card,
            onSurface = Ink.primary, onSurfaceVariant = Ink.secondary, outlineVariant = Ink.edge,
        ),
    ) {
        // The calendar counts in UTC days, so the day goes in and out as one.
        val first = from?.let(::utc) ?: Long.MIN_VALUE
        val state = rememberDatePickerState(utc(value ?: Days.today()), selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= first
        })
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                Btn("Set the date", {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }, Modifier.padding(end = 12.dp, bottom = 12.dp))
            },
            dismissButton = {
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onClear != null && value != null) Btn("Clear", { onClear(); open = false }, tone = Tone.Outline)
                    Btn("Cancel", { open = false }, tone = Tone.Outline)
                }
            },
            shape = RoundedCornerShape(6.dp),
        ) { DatePicker(state, showModeToggle = false) }
    }
}

private fun utc(day: String): Long = LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** One of a short list, in a menu. */
@Composable
fun <T> SelectField(label: String, value: T, options: List<T>, words: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier, bare: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        if (!bare) FieldLabel(label)
        Box {
            Picked(label, words(value), { open = true }, Glyph.ChevronDown)
            DropdownMenu(open, { open = false }, containerColor = Ink.card, shape = RoundedCornerShape(3.dp)) {
                for (o in options) {
                    DropdownMenuItem(
                        text = { Text(words(o), style = type(13, weight = if (o == value) FontWeight.Bold else FontWeight.Normal)) },
                        onClick = { onPick(o); open = false },
                    )
                }
            }
        }
    }
}

/** A 1 to 5 rating as filled squares: ink means counted. A tap on the picked
 *  one takes the rating back. */
@Composable
fun Rating(label: String, value: Int?, onPick: (Int?) -> Unit) {
    Column {
        FieldLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (s in 1..5) {
                val on = value != null && s <= value
                val shape = RoundedCornerShape(2.dp)
                Box(
                    Modifier.size(28.dp).background(if (on) Ink.primary else Ink.card, shape)
                        .clickable(role = Role.RadioButton) { onPick(s.takeIf { it != value }) }.selected(s == value)
                        .semantics { contentDescription = "$s of 5" }.framed(if (on) Ink.primary else Ink.edge, shape),
                )
            }
            if (value != null) Text("$value/5", style = type(11, Ink.label), modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/** A rating as a history row prints it: the same squares, small. */
@Composable
fun RatingRead(value: Int) = Row(Modifier.semantics { contentDescription = "Quality $value of 5" }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    val shape = RoundedCornerShape(1.dp)
    for (s in 1..5) Box(Modifier.size(8.dp).background(if (s <= value) Ink.primary else Ink.card, shape).framed(if (s <= value) Ink.primary else Ink.edge, shape))
}
