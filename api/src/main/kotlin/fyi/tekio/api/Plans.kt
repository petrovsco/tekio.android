package fyi.tekio.api

import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.UserProfile
import java.util.Locale
import java.util.UUID

// Plans (RFC 0098, 0104) and the week they stand in (RFC 0114), as the web's
// week.ts reads them. A plan is a prefill, never a log: it counts for nothing
// until the work it plans is logged.

/** What a plan plans, and the tab that plans it. */
enum class PlanKind(val label: String, val tab: String) {
    Lifts("Lifts", "Weights"), Cardio("Cardio", "Cardio"), Sport("Sport", "Cardio"), Mobility("Mobility", "Mobility")
}

/** One plan of any kind, as a card and the week list it.
 *
 *  @property title the name its row prints.
 *  @property targets what to aim at, one chip each.
 *  @property summary the name with its targets, on one line.
 *  @property brief what a folded day of the week prints.
 *  @property notes what the person or their agent wrote beside it.
 *  @property group the superset it is planned in (RFC 0106).
 *  @property lift the plan itself, or [session]. */
data class Plan(
    val id: String,
    val date: String,
    val kind: PlanKind,
    val title: String,
    val targets: List<String>,
    val summary: String,
    val brief: String,
    val byAgent: Boolean,
    val logged: Boolean,
    val notes: String? = null,
    val group: String? = null,
    val lift: PlannedExercise? = null,
    val session: PlannedSession? = null,
)

/** Every plan of every kind, lifts first. */
fun StartRows.planned(): List<Plan> = plans.map(PlannedExercise::plan) + sessionPlans.map { it.plan(logged(it)) }

/** The rows without the plans of earlier weeks that were never logged: a missed
 *  plan stays to be moved or removed until its week ends (RFC 0104). */
fun StartRows.withoutMissed(today: String): StartRows = weekOf(today).let { week ->
    copy(plans = plans.filter { it.loggedAs != null || it.date >= week }, sessionPlans = sessionPlans.filter { it.loggedAs != null || it.date >= week })
}

/** The first day of the week `day` is in, as this person counts weeks. */
fun StartRows.weekOf(day: String): String = Days.startOfWeek(day, profile.weekStartDay == UserProfile.WeekStartDay.SUNDAY)

private fun PlannedExercise.plan(): Plan {
    val sets = targets.map { it.words() }
    // "3×85kg×5" when every target is the same, else each one.
    val each = if (sets.size > 1 && sets.distinct().size == 1) "${sets.size}×${sets[0]}" else sets.joinToString()
    return Plan(
        id, date, PlanKind.Lifts, exercise, sets, "$exercise $each".trim(), exercise,
        plannedBy == PlannedExercise.PlannedBy.AGENT, loggedAs != null, group = supersetId, lift = this,
    )
}

private fun PlannedSession.plan(logged: Boolean): Plan {
    val mobility = kind == PlannedSession.Kind.MOBILITY
    val title = if (mobility) "Mobility" else name
    val moves = stretches.orEmpty()
    val targets = if (mobility) moves.map { if (it.duration > 0) "${it.name} ${plain(it.duration)} min" else it.name } else listOfNotNull(
        duration?.let { "${plain(it)} min" },
        distance?.let { "${plain(it)} km" },
        when (format) {
            PlannedSession.Format.INTERVALS -> boutSeconds?.let { "Intervals, ${clock(it)} bouts" } ?: "Intervals"
            PlannedSession.Format.STEADY -> "Steady"
            null -> null
        },
    )
    val summary = (listOf(title) + targets).joinToString(" · ")
    val minutes = moves.sumOf { it.duration }
    return Plan(
        id, date,
        when (kind) {
            PlannedSession.Kind.CARDIO -> PlanKind.Cardio
            PlannedSession.Kind.SPORT -> PlanKind.Sport
            PlannedSession.Kind.MOBILITY -> PlanKind.Mobility
        },
        title, targets, summary,
        if (!mobility) summary
        else "Mobility · ${moves.size} ${if (moves.size == 1) "stretch" else "stretches"}" + if (minutes > 0) " · ${plain(minutes)} min" else "",
        plannedBy == PlannedSession.PlannedBy.AGENT, logged, notes?.ifBlank { null }, session = this,
    )
}

/** "4:00", or "1:05:00" from an hour on, unless only minutes are asked for. */
internal fun clock(seconds: Int, hours: Boolean = true): String =
    if (hours && seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

/** Whether a session plan has become work: logged from its card, or, for cardio
 *  and sport, a session of the same name on its day by any route, a Garmin sync
 *  included (RFC 0104). A link to an entry since deleted is no link. */
private fun StartRows.logged(p: PlannedSession): Boolean {
    fun same(name: String) = name.trim().equals(p.name.trim(), ignoreCase = true)
    return when (p.kind) {
        PlannedSession.Kind.CARDIO -> cardio.any { it.id == p.loggedAs || (it.date == p.date && same(it.type.value)) }
        PlannedSession.Kind.SPORT -> sports.any { it.id == p.loggedAs || (it.date == p.date && same(it.sport)) }
        PlannedSession.Kind.MOBILITY -> p.loggedAs != null && mobility.any { it.id == p.loggedAs }
    }
}

// ── The week ──────────────────────────────────────────────────────────────

/** The seven days from `start`. */
fun weekDays(start: String): List<String> = Days.parse(start).let { d -> (0L..6L).map { d.plusDays(it).toString() } }

/** "9–15 Nov", or "30 Nov – 6 Dec" across a month. */
fun weekRange(start: String): String {
    val from = Days.parse(start)
    val to = from.plusDays(6)
    val end = dayInWords(to, year = false)
    return if (from.month == to.month) "${from.dayOfMonth}–$end" else "${dayInWords(from, year = false)} – $end"
}

/** "This week · 28 Dec – 3 Jan": the week, as its arrows page through it. */
fun weekInWords(start: String, thisWeek: String): String = when (start) {
    thisWeek -> "This week · ${weekRange(start)}"
    Days.plus(thisWeek, 7) -> "Next week · ${weekRange(start)}"
    else -> weekRange(start)
}

enum class DayMark { Planned, Logged, Missed, Other }

/** One day's mark on the strip: this tab's plans first; a day with only another
 *  tab's plans gets the grey dot, and an empty one none. */
fun dayMark(plans: List<Plan>, day: String, kinds: Set<PlanKind>, today: String): DayMark? {
    val there = plans.filter { it.date == day }
    val mine = there.filter { it.kind in kinds }
    return when {
        there.isEmpty() -> null
        mine.isEmpty() -> DayMark.Other
        mine.all { it.logged } -> DayMark.Logged
        day < today -> DayMark.Missed
        else -> DayMark.Planned
    }
}

// ── Writing a plan ────────────────────────────────────────────────────────

/** A planned lift, as it is written. */
data class LiftPlan(val date: String, val exercise: String, val targets: List<LiftSet>)

/** What a planned lift is done back to back with (RFC 0106). */
sealed interface Pairing {
    data object AsItWas : Pairing
    data object Alone : Pairing
    data class With(val partner: PlannedExercise) : Pairing
}

/** Writes a planned lift: a new one, or `was` again. Paired with another it joins
 *  that one's superset, or starts one with it. A grouped plan that changes day
 *  takes its open group along, so a superset never splits across days.
 *
 *  @param all every planned lift there is. */
fun Person.savePlan(to: LiftPlan, was: PlannedExercise?, pairing: Pairing, all: List<PlannedExercise>) {
    val joins = (pairing as? Pairing.With)?.partner?.let { p ->
        p.supersetId ?: UUID.randomUUID().toString().also { groupPlans(listOf(p.id), it) }
    }
    if (was == null) return addPlan(to, joins)
    editPlan(was.id, to, joins, alone = pairing == Pairing.Alone)
    val group = if (pairing == Pairing.AsItWas) was.supersetId else joins
    if (group == null || group != was.supersetId || to.date == was.date) return
    val rest = all.filter { it.id != was.id && it.supersetId == group && it.loggedAs == null }.map { it.id }
    if (rest.isNotEmpty()) movePlans(rest, to.date)
}

/** Puts a plan of any kind on another day, everything it plans kept. */
fun Person.move(plan: Plan, to: String, all: List<PlannedExercise>) {
    plan.lift?.let { savePlan(LiftPlan(to, it.exercise, it.targets), it, Pairing.AsItWas, all) }
    plan.session?.let { editPlan(it.id, it.copy(date = to)) }
}
