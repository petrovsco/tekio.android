package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.Plan
import fyi.tekio.api.PlanKind
import fyi.tekio.api.move
import fyi.tekio.api.planned
import fyi.tekio.api.weekDays
import fyi.tekio.api.weekOf
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.StartRows

/** The week of plans (RFC 0114): seven days of every kind, whichever tab plans
 *  them. A day opens to move its plans to another day or to add one; today's are
 *  still logged from their card. Over the days, one line says what the lifts
 *  still to do would leave short, as the API works it out.
 *
 *  @param adds what the tab under it can add to a day: a label, and its own sheet. */
@Composable
fun WeekSheet(model: AppModel, adds: List<Pair<String, (String) -> Sheet>>) = BottomSheet("The week", model::closeSheet) {
    WithRows(model) { rows -> Column { Week(model, rows, adds) } }
}

@Composable
private fun Week(model: AppModel, rows: StartRows, adds: List<Pair<String, (String) -> Sheet>>) {
    val today = Days.today()
    val thisWeek = rows.weekOf(today)
    var start by remember { mutableStateOf(thisWeek) }
    var open by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<String?>(null) }
    val days = weekDays(start)
    val plans = rows.planned().filter { it.date in days.first()..days.last() }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("The week", style = type(17, weight = FontWeight.Bold, tracking = -0.01), modifier = Modifier.weight(1f).semantics { heading() })
        val byAgent = plans.count { it.byAgent }
        if (byAgent > 0) Text("$byAgent planned by your agent", style = type(11, Ink.label))
    }
    WeekPager(start, thisWeek, 36, 8) {
        start = Days.plus(start, it)
        open = null
        moving = null
    }
    // With no lift left to do this week there is nothing to ask.
    if (plans.any { it.kind == PlanKind.Lifts && !it.logged && it.date >= today }) Outlook(model, start)

    for ((i, d) in days.withIndex()) {
        val there = plans.filter { it.date == d }
        val on = open == d
        val toggle = { open = if (on) null else d; moving = null }
        Day(d, today, on, last = i == 6, toggle) {
            if (there.isEmpty() && !on) Text(
                "Nothing planned", style = type(11, Ink.aside), modifier = Modifier.clickable(role = Role.Button, onClick = toggle).padding(top = 3.dp),
            )
            for ((kind, its) in there.groupBy { it.kind }.toSortedMap()) Kind(kind, its, missed = d < today) { done ->
                if (!on) Text(
                    its.joinToString(" · ") { it.brief }, style = type(12, if (done) Ink.label else Ink.primary, line = 1.35),
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle),
                )
                else for (p in its) Opened(p, days.filter { it >= today && it != d }, today, moving == p.id, { moving = if (moving == p.id) null else p.id }) { to ->
                    model.write({ it.move(p, to, rows.plans) }, "Moved to ${planDay(to)}") {
                        moving = null
                        open = to
                    }
                }
            }
            if (on && d >= today && adds.isNotEmpty()) Row(
                // Under a plan, 6 dp from it with the 4 dp it keeps below itself.
                Modifier.padding(top = if (there.isEmpty()) 6.dp else 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Add", style = type(11, Ink.secondary))
                for ((label, sheet) in adds) ActChip("+ $label") { model.open(sheet(d)) }
            }
        }
    }
    Text(
        "Tap a day to move its plans or add one. Today's plans are logged from their card.",
        style = type(10, Ink.label), modifier = Modifier.padding(top = 8.dp),
    )
}

/** What the week's planned lifts would leave short, as the API prints it. */
@Composable
private fun Outlook(model: AppModel, start: String) {
    val ask = Ask.Week(start)
    val (view, failed) = model.shown(ask)
    if (failed) ReadFailed("What the week leaves short", { model.read(ask) }, Modifier.padding(bottom = 8.dp))
    view?.outlook?.let { runs ->
        Text(
            buildAnnotatedString {
                for (r in runs) withStyle(if (r.strong) SpanStyle(Ink.primary, fontWeight = FontWeight.SemiBold) else SpanStyle()) { append(r.text) }
            },
            style = type(11, Ink.secondary, line = 1.4).merge(pretty),
            modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth().background(Ink.plannedTint, RoundedCornerShape(3.dp)).dashed(Ink.planned)
                .padding(horizontal = 11.dp, vertical = 7.dp),
        )
    }
}

/** One day of the week: its name, which opens it, and what is planned on it.
 *  Today stands in a frame of its own. */
@Composable
private fun Day(day: String, today: String, on: Boolean, last: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val now = day == today
    val shape = RoundedCornerShape(3.dp)
    Row(
        (if (now) Modifier.outset(8.dp).padding(vertical = 2.dp).background(Ink.card, shape).framed(Ink.primary, shape).padding(8.dp) else Modifier.padding(vertical = 8.dp))
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.width(36.dp).clickable(role = Role.Button, onClick = onToggle)
                .semantics(mergeDescendants = true) { contentDescription = "${planDay(day, year = true)}${if (on) ", close" else ", open"}" },
        ) {
            Text((if (now) "Today" else planDay(day).substringBefore(' ')).uppercase(), style = MicroLabel.copy(color = if (now) Ink.primary else Ink.label), softWrap = false)
            Text("${Days.parse(day).dayOfMonth}", style = type(17, if (day < today) Ink.label else Ink.primary, FontWeight.Bold, line = 1.25))
        }
        Column(Modifier.weight(1f)) { content() }
    }
    if (!now && !last) Hairline(ink = Ink.hairline)
}

/** One kind's plans on a day: the edge says planned, logged or missed. */
@Composable
private fun Kind(kind: PlanKind, plans: List<Plan>, missed: Boolean, content: @Composable (done: Boolean) -> Unit) {
    val logged = plans.all { it.logged }
    val late = missed && !logged
    Row(Modifier.padding(bottom = 4.dp).height(IntrinsicSize.Min)) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(if (logged) Ink.primary else if (late) Ink.aside else Ink.planned))
        Column(Modifier.padding(start = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(kind.label.uppercase(), style = MicroLabel)
                if (logged) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(Glyph.Check, 10.dp, Ink.secondary)
                    Text("logged", style = type(10, Ink.secondary))
                }
                if (late) Text("missed", style = type(10, Ink.secondary))
                if (plans.any { it.byAgent }) ByAgent()
            }
            content(logged || late)
        }
    }
}

/** One plan of an opened day, and the days it can move to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Opened(p: Plan, days: List<String>, today: String, moving: Boolean, onMoving: () -> Unit, onMove: (String) -> Unit) = Column(Modifier.padding(vertical = 4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(p.summary, style = type(12, if (p.logged) Ink.label else Ink.primary, line = XS), modifier = Modifier.weight(1f))
        if (!p.logged && days.isNotEmpty()) ActChip("Move", onClick = onMoving)
    }
    if (moving) FlowRow(
        Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("To", style = type(11, Ink.secondary), modifier = Modifier.padding(end = 2.dp))
        for (to in days) ActChip(if (to == today) "Today" else planDay(to).split(' ').take(2).joinToString(" ")) { onMove(to) }
    }
}
