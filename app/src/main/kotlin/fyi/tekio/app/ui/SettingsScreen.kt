package fyi.tekio.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.Logs
import fyi.tekio.api.Refused
import fyi.tekio.api.Setting
import fyi.tekio.api.Terms
import fyi.tekio.api.dayInWords
import fyi.tekio.api.load
import fyi.tekio.api.logs
import fyi.tekio.api.moved
import fyi.tekio.app.AppModel
import fyi.tekio.app.BuildConfig
import fyi.tekio.app.ConsentForm
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.UserProfile.WeekStartDay
import kotlin.math.roundToInt

// Settings, as the web's SettingsTab prints it: how the app behaves.

private val corner = RoundedCornerShape(3.dp)

@Composable
fun SettingsScreen(model: AppModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WithRows(model) { rows -> Kept(model, rows) }
        Group("Data", "Export or import your entries as JSON via the clipboard.") {
            Way(Glyph.Export, "Export to clipboard") { model.open(Sheet.Export) }
            Way(Glyph.Import, "Import from clipboard") { model.open(Sheet.Import) }
        }
        Group("Legal") {
            Way(Glyph.Info, "Terms of Service") { model.open(Sheet.Terms) }
            Way(Glyph.Heart, "Your health data") { model.open(Sheet.HealthConsent(ConsentForm(model))) }
        }
        Text("v${BuildConfig.VERSION_NAME}", style = type(10, Ink.aside, align = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

/** What the API keeps for the person. */
@Composable
private fun Kept(model: AppModel, rows: StartRows) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Card {
        Column(Modifier.padding(10.dp)) {
            CardTitle("Preferences")
            Toggle(
                listOf(WeekStartDay.MONDAY to "Monday", WeekStartDay.SUNDAY to "Sunday"), rows.profile.weekStartDay,
                { model.set(Setting.WeekStarts(it)) }, label = "Week starts on",
            )
        }
    }
    Group("Sections", "Drag to reorder. Changes are reflected in the menu.") {
        // A row left over from a section the app no longer has is not offered.
        Sections(model, rows.sections.filter { it.tab != null })
    }
}

@Composable
private fun Group(title: String, about: String? = null, content: @Composable () -> Unit) = Column {
    CardTitle(title)
    about?.let { Text(it, style = Type.sub, modifier = Modifier.padding(bottom = 10.dp)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/** A line that opens something. */
@Composable
private fun Way(glyph: Glyph, says: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(Ink.card, corner).clickable(role = Role.Button, onClick = onClick).framed(Ink.edge, corner).padding(10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Icon(glyph, 13.dp, Ink.secondary)
    Text(says, style = type(12, weight = FontWeight.SemiBold, line = XS))
}

/** The menu's sections, dragged into the person's own order. */
@Composable
private fun Sections(model: AppModel, sections: List<Section>) {
    val carrying = remember { Carrying() }
    val names = sections.map { it.sectionKey }
    val at = carrying.places(names)
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    for ((i, s) in sections.withIndex()) key(s.sectionKey) {
        val title = s.sectionKey
        Row(
            Modifier.fillMaxWidth().onSizeChanged { carrying.step = it.height + gap }.carried(carrying, at, i).alpha(if (i == at.from) 0.5f else 1f)
                .background(Ink.card, corner).framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Grip("Move $title", carrying, names, i, { from, to -> model.arrange(sections.moved(from, to)) }, Modifier.offset(x = (-4).dp).size(28.dp)) {
                Icon(Glyph.Drag, 14.dp, Ink.label)
            }
            // The handle stands 4 further left, and what follows it does too.
            s.tab?.let { Icon(it.glyph, 13.dp, Ink.secondary, Modifier.offset(x = (-4).dp)) }
            Text(
                title, style = type(12, weight = FontWeight.SemiBold, line = XS), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).offset(x = (-4).dp),
            )
            Pick(
                if (s.showInMenu) "In menu" else "Hidden", s.showInMenu, { model.show(s.sectionKey, !s.showInMenu) },
                Modifier.semantics { contentDescription = "$title in menu" }, small = true,
            )
        }
    }
}

// ── The copy of the logs ──────────────────────────────────────────────────

/** More than this many characters does not fit through Android's clipboard. */
private const val MOST_COPIED = 400_000

private fun Context.clipboard() = getSystemService(ClipboardManager::class.java)

private fun AppModel.copy(logs: Logs, context: Context) {
    val text = logs.text
    val size = "${(text.length / 1024.0).roundToInt()}KB"
    if (text.length > MOST_COPIED) return say("$size is more than a phone's clipboard takes. Pick a later date.")
    val clip = ClipData.newPlainText("Tekiō", text)
    // What a body did is nobody's to read off the clipboard's preview.
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    try {
        context.clipboard().setPrimaryClip(clip)
    } catch (_: RuntimeException) {
        return say("Copy failed. Pick a later date.")
    }
    say("Copied ${logs.weights.size} weight entries ($size)")
    closeSheet()
}

private fun AppModel.loadFrom(context: Context) {
    val text = context.clipboard().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    if (text.isNullOrBlank()) return say("The clipboard is empty.")
    write({ it.load(Logs.of(text) ?: throw Refused("Invalid data format.")) }, failed = "Stopped partway. Load it again: what went in is skipped.") { n ->
        say(if (n == 0) "Nothing new in it." else "Data imported!")
        closeSheet()
    }
}

@Composable
fun ExportSheet(model: AppModel) {
    var all by rememberSaveable { mutableStateOf(false) }
    var from by rememberSaveable { mutableStateOf(Days.today()) }
    val context = LocalContext.current
    Modal("Export data", model::closeSheet, footer = {
        Btn("Copy to clipboard", { model.rows?.let { model.copy(it.logs(if (all) null else from), context) } }, Modifier.weight(1f), enabled = model.rows != null)
        Btn("Cancel", model::closeSheet, Modifier.weight(1f), tone = Tone.Outline)
    }) {
        Text("Copies your entries to the clipboard as JSON.", style = Type.sub)
        Toggle(listOf(false to "From a date", true to "Everything"), all, { all = it }, label = "Range")
        if (!all) DateField("From date", from, { from = it })
    }
}

/** The web takes a paste into a field. A phone reads the clipboard itself, on a
 *  tap: a year of entries is no text to lay out in one. */
@Composable
fun ImportSheet(model: AppModel) {
    val context = LocalContext.current
    Modal("Import data", model::closeSheet, footer = {
        Btn(if (model.writing) "Loading…" else "Load", { model.loadFrom(context) }, Modifier.weight(1f), enabled = !model.writing, working = model.writing)
        Btn("Cancel", model::closeSheet, Modifier.weight(1f), tone = Tone.Outline)
    }) {
        Text("Copy the JSON first, then load it from the clipboard. What is already in your log stays as it is.", style = Type.sub.merge(pretty))
    }
}

/** The Terms of Service (RFC 0111), in the words tekio.web keeps. */
@Composable
fun TermsSheet(model: AppModel) {
    val terms = remember { Terms.load() }
    Modal("Terms of Service", model::closeSheet, footer = null) {
        if (terms.draft) Text(
            "Draft for review. Not yet in force; bracketed details are still to be filled in.", style = Type.sub.merge(pretty),
            modifier = Modifier.fillMaxWidth().framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
        )
        Text("Last updated ${dayInWords(Days.parse(terms.updated), weekday = false)}", style = type(11, Ink.label))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (part in terms.sections) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(part.heading, style = type(14, weight = FontWeight.Bold, line = 20.0 / 14), modifier = Modifier.semantics { heading() })
                for (words in part.paragraphs) Text(words, style = type(12, Ink.secondary))
            }
        }
    }
}
