package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Setting
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.client.models.ProfileViewHrMax
import fyi.tekio.client.models.ProfileViewReadiness
import fyi.tekio.client.models.ProfileViewReadinessConnect
import fyi.tekio.client.models.ReadinessMethodRow
import fyi.tekio.client.models.ReadinessMethodRowTag.Tone as TagTone
import fyi.tekio.client.models.UserProfile.HrMaxSource
import kotlin.math.roundToInt

// Profile, as the web's ProfileTab prints it: the body the reads are computed
// for, and what measures it. How the app behaves is Settings. The sentences are
// the API's; the fields hold what was set, so they follow a tap at once.

private val corner = RoundedCornerShape(3.dp)

@Composable
fun ProfileScreen(model: AppModel) {
    val (view, failed) = model.shown(Ask.Profile)
    val scroll = rememberScrollState()
    var top by remember { mutableIntStateOf(0) }
    val drawn = view != null
    // Home's readiness sheet opens this screen for its second card.
    LaunchedEffect(model.forReadiness, drawn) { if (model.forReadiness && drawn) scroll.animateScrollTo(top) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MaxHeartRate(model, view?.hrMax, failed)
        ReadinessMethods(model, view?.readiness, failed, Modifier.onGloballyPositioned { top = it.positionInParent().y.roundToInt() })
    }
}

@Composable
private fun MaxHeartRate(model: AppModel, said: ProfileViewHrMax?, failed: Boolean) = Card {
    val set = model.rows?.profile
    val birth = if (set != null) set.birthDate else said?.birthDate
    val measured = if (set != null) set.hrMaxStored.takeIf { set.hrMaxSource != null } else said?.measured
    // Typed, and not yet saved: it is when the field is left, whichever way.
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    val save by rememberUpdatedState {
        draft?.let { model.set(Setting.HrMax(it.takeWhile(Char::isDigit).toIntOrNull()?.takeIf { n -> n > 0 }, HrMaxSource.TYPED)) }
        draft = null
    }
    DisposableEffect(Unit) { onDispose { save() } }
    val focus = LocalFocusManager.current
    Column(Modifier.padding(10.dp)) {
        CardTitle("Max heart rate")
        when {
            failed -> ReadFailed("Your max heart rate", { model.read(Ask.Profile) }, Modifier.padding(bottom = 10.dp))
            said != null -> Text(said.status, style = Type.sub.merge(pretty), modifier = Modifier.padding(bottom = 10.dp))
            // Three lines held until the answer comes, so the fields stay put.
            else -> Spacer(Modifier.height(60.dp))
        }
        // The tracker's repeated peak is offered, never imposed (roadmap 060).
        said?.proposal?.let {
            Row(
                Modifier.padding(bottom = 10.dp).fillMaxWidth().framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(it.text, style = Type.body.merge(pretty), modifier = Modifier.weight(1f))
                val peak = it.`value`.roundToInt()
                Btn("Use $peak", { model.set(Setting.HrMax(peak, HrMaxSource.TRACKER)) }, small = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            DateField(
                "Birth date", birth, { if (it != birth) model.set(Setting.BirthDate(it)) }, Modifier.weight(1f),
                none = "Not set", onClear = { model.set(Setting.BirthDate(null)) },
            )
            Field(
                "Measured max (bpm)", draft ?: measured?.roundToInt()?.toString().orEmpty(), { draft = it },
                Modifier.weight(1f).onFocusChanged { if (!it.hasFocus) save() },
                placeholder = "—", keyboardType = KeyboardType.Number, onDone = { focus.clearFocus() },
            )
        }
    }
}

/** How readiness is measured (RFC 0092): one of three, best first. Picked by
 *  nobody, it is the best one there is data for. */
@Composable
private fun ReadinessMethods(model: AppModel, said: ProfileViewReadiness?, failed: Boolean, modifier: Modifier) = Card(modifier) {
    val set = model.rows?.profile
    val picked = set?.readinessMethod
    Column(Modifier.padding(10.dp)) {
        CardTitle("Readiness")
        if (failed) ReadFailed("Your readiness method", { model.read(Ask.Profile) })
        if (said == null) return@Column
        Text(said.status, style = Type.sub.merge(pretty), modifier = Modifier.padding(bottom = 10.dp))
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in said.methods) {
                val on = if (picked != null) row.method.value == picked.value else row.chosen
                Column {
                    Method(row, on) { model.set(Setting.Readiness(row.method)) }
                    if (on && row.method == ReadinessMethodRow.Method.OVERNIGHT_HRV) said.connect?.let { Connect(it) }
                }
            }
        }
        if (picked != null || (set == null && said.picked)) Text(
            "Use the best method I have data for", style = type(11, Ink.secondary).copy(textDecoration = TextDecoration.Underline),
            modifier = Modifier.padding(top = 8.dp).clickable(role = Role.Button) { model.set(Setting.Readiness(null)) },
        )
    }
}

@Composable
private fun Method(row: ReadinessMethodRow, on: Boolean, onPick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onPick).selected(on)
        .framed(if (on) Ink.primary else Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Box(
        Modifier.padding(top = 2.dp).size(12.dp).border(1.5.dp, if (on) Ink.primary else Ink.aside, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Box(Modifier.size(6.dp).background(Ink.primary, CircleShape)) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(row.label, style = type(12, weight = FontWeight.SemiBold, line = XS), modifier = Modifier.weight(1f))
            Tag(row.tag.text, row.tag.tone)
        }
        Text(row.needs, style = type(11, Ink.secondary, line = 1.4))
    }
}

/** A word on a method: what it costs, or whether its watch is connected. */
@Composable
private fun Tag(text: String, tone: TagTone) {
    val shape = RoundedCornerShape(2.dp)
    val ink = when (tone) {
        TagTone.INK -> Ink.card
        TagTone.SIGNAL -> Ink.accent
        TagTone.PLAIN -> Ink.label
    }
    val edge = when (tone) {
        TagTone.INK -> Ink.primary
        TagTone.SIGNAL -> Ink.accent
        TagTone.PLAIN -> Ink.edge
    }
    Text(
        text.uppercase(), style = Type.label(9, 0.1).copy(color = ink), maxLines = 1,
        modifier = Modifier.background(if (tone == TagTone.INK) Ink.primary else Ink.card, shape).framed(edge, shape).padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

/** What overnight HRV waits for while no watch or ring is connected. */
@Composable
private fun Connect(to: ProfileViewReadinessConnect) {
    var how by rememberSaveable { mutableStateOf(false) }
    val words = type(11, line = 1.45)
    val said = words.copy(color = Ink.secondary)
    Column(Modifier.padding(top = 4.dp).fillMaxWidth().background(Ink.paper, corner).framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(to.text, style = words.merge(pretty))
        for (source in to.sources) {
            Hairline(Modifier.padding(top = 4.dp), Ink.hairline)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(source.name, style = said, modifier = Modifier.weight(1f))
                Text(source.state, style = said)
            }
        }
        Text(
            to.title, style = type(11, weight = FontWeight.SemiBold),
            modifier = Modifier.padding(top = 6.dp).background(Ink.card, corner).clickable(role = Role.Button) { how = !how }
                .framed(Ink.primary, corner).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        if (how) Text(to.how, style = said.merge(pretty), modifier = Modifier.padding(top = 6.dp))
    }
}
