package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.DayMark
import fyi.tekio.api.Days
import fyi.tekio.api.Plan
import fyi.tekio.api.PlanKind
import fyi.tekio.api.dayInWords
import fyi.tekio.api.dayMark
import fyi.tekio.api.planned
import fyi.tekio.api.weekDays
import fyi.tekio.api.weekInWords
import fyi.tekio.api.weekOf
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet

/** "Wed 30 Dec": a day as the plans name it. */
fun planDay(day: String, year: Boolean = false): String = dayInWords(Days.parse(day), weekday = true, year = year)

/** The yellow card a capture tab carries above its log form (RFC 0098). A plan is
 *  a prefill, never a log: "Log" hands it to the form, and only saving the form
 *  makes it work. The week strip picks the day the card lists (RFC 0114); a
 *  missed plan's day stays a chip below it until the week ends.
 *
 *  @param kinds what this tab plans.
 *  @param onForm the plans on the tab's log form: each shows in one place.
 *  @param onLog hands one plan to the form, even out of a superset.
 *  @param onLogGroup hands a whole superset to it.
 *  @param onEdit opens a plan's own sheet, where a missed one is moved.
 *  @param onAdd opens it for a new plan, on a day when that is not today. */
@Composable
fun PlannedCard(
    model: AppModel,
    kinds: Set<PlanKind>,
    onForm: Set<String>,
    onLog: (Plan) -> Unit,
    onLogGroup: (List<Plan>) -> Unit,
    onEdit: (Plan) -> Unit,
    onAdd: (String?) -> Unit,
) {
    val rows = model.rows ?: return
    val all = rows.planned()
    val today = Days.today()
    val thisWeek = rows.weekOf(today)
    // Today until another day is tapped, and today again once the day has turned.
    var start by rememberSaveable(today, thisWeek) { mutableStateOf(thisWeek) }
    var day by rememberSaveable(today) { mutableStateOf(today) }

    val mine = all.filter { it.kind in kinds }
    val open = mine.filter { !it.logged && it.id !in onForm }
    val missed = open.filter { it.date < today && it.date >= thisWeek }.sortedBy { it.date }

    val name = kinds.first().tab
    val folded = "plan-$name" in model.folded
    val fold = { model.fold("plan-$name", !folded) }
    Card(Modifier, Ink.plannedTint, Ink.planned) {
        Column(Modifier.padding(10.dp)) {
            Row(
                Modifier.padding(bottom = if (folded) 0.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.weight(1f).clickable(role = Role.Button, onClick = fold).semantics { stateDescription = if (folded) "Folded" else "Open" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("PLANNED", style = Type.label(9, 0.14))
                    if (folded) Text(inShort(open, missed, today), style = type(11, Ink.secondary))
                }
                Row(
                    Modifier.clickable(role = Role.Button) { model.open(Sheet.Week) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Glyph.List, 13.dp, Ink.primary)
                    Text("Week", style = type(11, weight = FontWeight.SemiBold))
                }
                Icon(
                    if (folded) Glyph.ChevronDown else Glyph.ChevronUp, 14.dp, Ink.secondary,
                    Modifier.clickable(role = Role.Button, onClick = fold)
                        .semantics { contentDescription = if (folded) "Open the plan" else "Fold the plan" },
                )
            }
            if (folded) return@Column

            WeekStrip(all, kinds, start, thisWeek, day, today, onSelect = { day = it }) {
                start = Days.plus(start, it)
                // The week of today lands on today; another on its first day.
                day = if (start == thisWeek) today else start
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.planned.copy(alpha = 0.4f)))
            Text(
                (if (day == today) "Today" else planDay(day, year = true)).uppercase(), style = MicroLabel,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.5.dp),
            )
            val there = open.filter { it.date == day }
            for (run in together(there)) {
                val remove = { p: Plan -> model.write({ it.removePlan(p) }, "Plan removed") }
                // Only today's plans are logged from here; a past day's are moved.
                if (run.size == 1) PlanRow(run[0], day, today, false, onLog, onEdit, remove)
                else Group(run, if (day == today) onLogGroup else null) { p, last -> PlanRow(p, day, today, last, onLog, onEdit, remove) }
            }
            if (there.isEmpty()) {
                val done = mine.any { it.date == day && it.logged }
                Text(
                    when {
                        day != today -> if (done) "All of that day's plan is logged." else "Nothing planned that day."
                        mine.any { it.date == day && !it.logged } -> "The rest of today's plan is on the log form."
                        done -> "All of today's plan is logged."
                        else -> "Nothing planned today."
                    },
                    style = type(11, Ink.label), modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            Elsewhere(all.filter { it.date == day && it.kind !in kinds && !it.logged })
            // A missed day off the picked one, as a chip that picks it.
            Missed(missed.map { it.date }.distinct() - day) {
                start = rows.weekOf(it)
                day = it
            }
            // A plan's day is today or later: from a past day, this plans today.
            val ahead = day.takeIf { it > today }
            Underlined("+ Add to ${ahead?.let(::planDay) ?: "today"}", Modifier.padding(top = 8.dp)) { onAdd(ahead) }
        }
    }
}

/** What a folded card says it holds. */
private fun inShort(open: List<Plan>, missed: List<Plan>, today: String): String {
    val now = open.count { it.date == today }
    val later = open.count { it.date > today }
    return when {
        now > 0 -> "$now today"
        later > 0 -> "$later later"
        missed.isNotEmpty() -> "${missed.size} missed"
        else -> "nothing planned"
    }
}

/** The plans in their order, a superset gathered where its first one stands. */
private fun together(plans: List<Plan>): List<List<Plan>> = plans.groupBy { it.group ?: it.id }.values.toList()

/** A superset as one block (RFC 0106): it can be logged whole, or one row of it
 *  alone, whatever was planned. */
@Composable
private fun Group(run: List<Plan>, onLog: ((List<Plan>) -> Unit)?, row: @Composable (Plan, Boolean) -> Unit) {
    val name = groupName(run.size)
    Column(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().framed(Ink.planned, RoundedCornerShape(3.dp)).padding(start = 10.dp, end = 10.dp, top = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SupersetBadge()
            Text(name.uppercase(), style = MicroLabel, modifier = Modifier.weight(1f))
            onLog?.let { ActChip("Log ${name.lowercase()}") { it(run) } }
        }
        for ((i, p) in run.withIndex()) row(p, i == run.lastIndex)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanRow(p: Plan, day: String, today: String, last: Boolean, onLog: (Plan) -> Unit, onEdit: (Plan) -> Unit, onRemove: (Plan) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(p.title, style = type(12, weight = FontWeight.Bold, line = XS), modifier = Modifier.weight(1f, fill = false))
                if (p.byAgent) ByAgent(XS)
            }
            // Dashed in the planned yellow (§1): these have not happened.
            if (p.targets.isNotEmpty()) FlowRow(
                Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (t in p.targets) Text(
                    t, style = type(10, Ink.secondary),
                    modifier = Modifier.background(Ink.card, RoundedCornerShape(2.dp)).dashed(Ink.planned, 2.dp).padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            p.notes?.let { Text(it, style = type(11, Ink.secondary), modifier = Modifier.padding(top = 4.dp)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (day == today) ActChip("Log") { onLog(p) }
            if (day < today) ActChip("Reschedule") { onEdit(p) } else SmallGlyph(Glyph.Edit, "Edit plan") { onEdit(p) }
            Delete("Remove plan") { onRemove(p) }
        }
    }
    if (!last) Hairline(ink = Ink.hairline)
}

/** A word about a row, in a frame of its own. */
@Composable
fun Tag(text: String, line: Double = 1.5) = Text(
    text.uppercase(), style = type(8, Ink.secondary, FontWeight.Bold, line, tracking = 0.08),
    modifier = Modifier.framed(Ink.edge, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
)

/** Who wrote the plan, when it was not the person. */
@Composable
fun ByAgent(line: Double = 1.5) = Tag("Agent", line)

/** Over a log form: the plan it was filled from, and the way out of that. */
@Composable
fun FromPlan(name: String, beside: @Composable () -> Unit) = Row(
    Modifier.padding(bottom = 10.dp).fillMaxWidth().background(Ink.plannedTint, RoundedCornerShape(3.dp)).dashed(Ink.planned)
        .padding(horizontal = 11.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    // One line always: a long name is cut short, never the way out.
    Text(
        buildAnnotatedString {
            append("From today's plan: ")
            withStyle(SpanStyle(Ink.primary, fontWeight = FontWeight.Bold)) { append(name) }
        },
        style = type(11, Ink.secondary, line = 1.375), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
    )
    beside()
}

/** An action in words that stays out of the way. */
@Composable
fun Quiet(text: String, onClick: () -> Unit) =
    Text(text, style = type(11, Ink.label, line = 1.375), modifier = Modifier.clickable(role = Role.Button, onClick = onClick))

/** What the day holds for another tab's form. */
@Composable
private fun Elsewhere(plans: List<Plan>) {
    if (plans.isEmpty()) return
    Text(
        buildAnnotatedString {
            append("Also that day: ")
            for ((i, p) in plans.withIndex()) {
                if (i > 0) append(", ")
                withStyle(SpanStyle(Ink.primary, fontWeight = FontWeight.SemiBold)) { append(p.title) }
                if (p.title != p.kind.tab) append(" on ${p.kind.tab}")
            }
        },
        style = type(11, Ink.secondary), modifier = Modifier.padding(top = 6.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Missed(days: List<String>, onPick: (String) -> Unit) {
    if (days.isEmpty()) return
    FlowRow(
        Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Missed", style = type(11, Ink.secondary), modifier = Modifier.padding(end = 2.dp))
        for (d in days) ActChip(planDay(d)) { onPick(d) }
    }
}

// ── The week strip ────────────────────────────────────────────────────────

/** The week's seven days across the card (RFC 0114): a mark under each says what
 *  this tab planned there, and a tap picks the day the card lists. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekStrip(
    plans: List<Plan>, kinds: Set<PlanKind>, start: String, thisWeek: String, picked: String, today: String,
    onSelect: (String) -> Unit, onPage: (Long) -> Unit,
) = Column(Modifier.padding(bottom = 8.dp)) {
    WeekPager(start, thisWeek, 32, 6, onPage)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (d in weekDays(start)) {
            val on = d == picked
            val shape = RoundedCornerShape(3.dp)
            Column(
                Modifier.weight(1f).background(if (on) Ink.card else Color.Transparent, shape)
                    .clickable(role = Role.Tab) { onSelect(d) }.selected(on)
                    .semantics(mergeDescendants = true) { contentDescription = planDay(d, year = true) }
                    .framed(if (on) Ink.primary else Color.Transparent, shape).padding(top = 4.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(planDay(d).take(1), style = type(9, if (d == today) Ink.primary else Ink.label, FontWeight.Bold, tracking = 0.08))
                Text(
                    "${Days.parse(d).dayOfMonth}", style = type(13, if (d < today && !on) Ink.label else Ink.primary, FontWeight.Bold),
                    modifier = if (d == today) Modifier.drawBehind { drawRect(Ink.primary, Offset(0f, 17.5f.dp.toPx()), Size(size.width, 2.dp.toPx())) } else Modifier,
                )
                Box(Modifier.padding(top = 2.dp).height(12.dp), contentAlignment = Alignment.Center) {
                    dayMark(plans, d, kinds, today)?.let { Mark(it) }
                }
            }
        }
    }
    FlowRow(
        Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (m in DayMark.entries) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Mark(m)
            Text(if (m == DayMark.Other) "other tab" else m.name.lowercase(), style = type(10, Ink.label))
        }
    }
}

@Composable
private fun Mark(mark: DayMark) = when (mark) {
    DayMark.Planned -> Box(Modifier.size(7.dp).background(Ink.planned, CircleShape))
    DayMark.Logged -> Icon(Glyph.Check, 11.dp, Ink.primary)
    DayMark.Missed -> Box(Modifier.size(7.dp).framed(Ink.secondary, CircleShape))
    DayMark.Other -> Box(Modifier.size(5.dp).background(Ink.aside, CircleShape))
}

/** Which week it is, between two arrows that move a week at a time.
 *
 *  @param size the arrows' box, and `out` how far it hangs over the edge. */
@Composable
fun WeekPager(start: String, thisWeek: String, size: Int, out: Int, onPage: (Long) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val arrow = @Composable { glyph: Glyph, says: String, by: Long, x: Int ->
        Box(
            Modifier.offset(x = x.dp).size(size.dp).clickable(role = Role.Button) { onPage(by) }.semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { Icon(glyph, 14.dp, Ink.secondary) }
    }
    arrow(Glyph.ChevronLeft, "Previous week", -7, -out)
    Text(weekInWords(start, thisWeek), style = type(12, weight = FontWeight.SemiBold, line = XS, align = TextAlign.Center), modifier = Modifier.weight(1f))
    arrow(Glyph.ChevronRight, "Next week", 7, out)
}
