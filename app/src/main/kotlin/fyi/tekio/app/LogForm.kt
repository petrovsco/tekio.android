package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fyi.tekio.api.Days
import fyi.tekio.api.DraftLift
import fyi.tekio.api.DraftSet
import fyi.tekio.api.Entry
import fyi.tekio.api.FinishLift
import fyi.tekio.api.LiftNames
import fyi.tekio.api.LogDraft
import fyi.tekio.api.Logged
import fyi.tekio.api.SetText
import fyi.tekio.api.problem
import fyi.tekio.api.sets
import fyi.tekio.api.timed
import fyi.tekio.client.models.LiftFill
import fyi.tekio.client.models.MovementAreaChoicesInner.Pattern
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.StartRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What this phone keeps for itself between openings, by name. */
interface DeviceStore {
    fun read(name: String): String?
    fun write(name: String, value: String?)
}

/**
 * The Weights log form and its way to the log (RFC 0106). A tick shows at once
 * and its write follows: one write at a time, in the order they were tapped, so
 * the first set of a lift makes its entry and the next ones change it.
 */
class LogForm(private val model: AppModel, private val scope: CoroutineScope, private val store: DeviceStore?) {
    var draft by mutableStateOf(LogDraft(Days.today()))
        private set
    private var owner: String? = null

    /** The lift just picked by name, until its last session fills its sets. */
    var toFill by mutableStateOf<String?>(null)
        private set

    enum class Busy { One, All }

    /** What Finish is saving: the lift on show, or everything on the form. */
    var busy by mutableStateOf<Busy?>(null)
        private set

    /** The lift whose × was tapped, waiting on the answer. */
    var dropping by mutableStateOf<String?>(null)
        private set

    /** A Finish that found rows typed and not ticked, and the lifts it is for. */
    data class Asked(val only: List<String>?)
    private var asked by mutableStateOf<Asked?>(null)

    /** The lift whose last set was just ticked. */
    private var done by mutableStateOf<String?>(null)

    private val turn = Mutex()
    private val names: LiftNames? get() = model.viewed(Ask.Lifts).view

    private fun change(to: (LogDraft) -> LogDraft) {
        draft = to(draft)
        owner?.let { store?.write(DRAFT, draft.kept(it)) }
    }
    private fun lift(to: (DraftLift) -> DraftLift) = change { d -> d.change(d.lift.id, to) }

    // ── Whose form it is ──────────────────────────────────────────────────

    /** The form as this person left it on this device; nobody's is never kept. */
    fun open(to: String?) {
        reset()
        owner = to
        draft = LogDraft.read(store?.read(DRAFT), to)
    }

    /** The same person under a new address: what is typed goes with them. */
    fun moved(to: String?) {
        if (owner == null) return
        owner = to
        change { it }
    }

    /** Nobody is signed in. What was typed waits on the device for the same
     *  person, unless they signed out themselves. */
    fun close(forget: Boolean) {
        if (forget) store?.write(DRAFT, null)
        reset()
    }

    private fun reset() {
        owner = null
        draft = LogDraft(Days.today())
        toFill = null
        busy = null
        dropping = null
        asked = null
        done = null
    }

    /** An empty form is always today's. */
    fun opened() {
        if (draft.empty) draft = LogDraft(Days.today())
    }

    /** The log was read again: a lift whose entry was deleted there starts over. */
    fun settle(rows: StartRows) {
        val ids = rows.weights.map { it.id }.toSet()
        for (l in draft.lifts) if (l.entryId != null && l.entryId !in ids) change { it.change(l.id, DraftLift::gone) }
    }

    // ── What the form knows of a lift ─────────────────────────────────────

    /** Whether a lift is a hold, logged in seconds (RFC 0107): as the API's list
     *  says, then as a new name was answered, then as it was last logged. */
    private fun known(l: DraftLift): Boolean? = names?.find(l.name)?.timed ?: l.timed
        ?: model.rows?.weights?.find { it.exercise.equals(l.name.trim(), ignoreCase = true) }?.sets?.any { it.timed }
    fun timed(l: DraftLift): Boolean = known(l) ?: false

    /** A lift is written only once it is known to be counted in reps or seconds. */
    private fun unsettled(l: DraftLift) = names == null && l.name.isNotBlank() && known(l) == null

    // ── Typing ────────────────────────────────────────────────────────────

    fun show(i: Int) = change { it.show(i) }
    fun addLift() = change(LogDraft::addLift)
    fun date(to: String) = change { it.copy(date = to) }
    fun name(to: String) {
        toFill = null
        lift { it.rename(to) }
    }
    fun hold(on: Boolean) = lift { it.copy(timed = on) }
    fun movement(to: Pattern?) = lift { it.copy(pattern = to) }
    fun type(i: Int, to: SetText) = lift { it.type(i, to) }
    fun more() = lift(DraftLift::more)
    fun less(i: Int) = lift { it.less(i) }
    fun move(from: Int, to: Int) = lift { it.move(from, to) }

    /** A lift picked from the list starts from its last session, once that is read. */
    fun pick(name: String) {
        lift { it.rename(name).copy(sets = listOf(DraftSet())) }
        toFill = draft.lift.id
    }

    /** What the picked lift was last done with, unless something was typed meanwhile. */
    fun fillPicked(id: String, last: LiftFill?) {
        if (toFill != id) return
        toFill = null
        if (last != null && draft.lift.id == id && draft.lift.texts.all { it == SetText() }) fill(last)
    }
    fun fill(with: LiftFill) = lift { it.fill(with.sets, with.from) }

    // ── From the plan ─────────────────────────────────────────────────────

    /** The plan a lift was filled from, until something else becomes of it. */
    fun planOf(l: DraftLift): PlannedExercise? =
        model.rows?.plans?.find { it.id == l.planId && (it.loggedAs == null || it.loggedAs == l.entryId) }
    fun fill(with: PlannedExercise) = lift { it.fill(with.targets, null) }

    /** The lift leaves the form and its plan waits on the Planned card again.
     *  Sets already ticked come out of the log with it. */
    fun backToPlan() {
        val id = draft.lift.id
        scope.launch {
            turn.withLock {
                val l = draft.lifts.find { it.id == id } ?: return@withLock
                val entry = l.entryId
                if (entry == null) model.say(BACK)
                else if (!model.send(BACK) { it.remove(Logged(entry, Entry.Lift(draft.date, l.name.trim(), emptyList()))) }) return@withLock
                change { it.drop(id) }
            }
        }
    }

    /** One plan joins the form on its own, whatever superset it was planned in;
     *  one already there is shown as typed. An untouched form is replaced. */
    fun log(plan: PlannedExercise) = change { d ->
        val at = d.lifts.indexOfFirst { it.planId == plan.id }
        if (at >= 0) d.show(at) else d.join(listOf(onForm(plan)), d.lifts.filter { it.touched })
    }

    /** Every open plan of a superset joins the form as one (RFC 0106), and one
     *  of them already there with nothing logged joins it too. */
    fun logTogether(first: PlannedExercise) = change { d ->
        val group = model.rows?.plans.orEmpty().filter { it.supersetId == first.supersetId && it.date == first.date && it.loggedAs == null }
        val ids = group.map { it.id }.toSet()
        val kept = d.lifts.filter { it.touched }.map { if (it.planId in ids && it.entryId == null) it.copy(supersetId = first.supersetId) else it }
        val new = group.filter { p -> kept.none { it.planId == p.id } }.map { onForm(it).copy(supersetId = first.supersetId) }
        d.join(new, kept).run { show(lifts.indexOfFirst { it.planId == first.id }) }
    }

    private fun LogDraft.join(new: List<DraftLift>, kept: List<DraftLift>) =
        copy(date = if (kept.isEmpty()) Days.today() else date, lifts = kept + new).show(kept.size)
    private fun onForm(p: PlannedExercise) =
        DraftLift(name = p.exercise, planId = p.id, timed = p.targets.takeIf { it.isNotEmpty() }?.any { it.timed }).fill(p.targets, null)

    // ── The log ───────────────────────────────────────────────────────────

    /** This one set goes into the log, or comes back out of it. */
    fun tick(i: Int) {
        val l = draft.lift
        val row = l.sets[i]
        val holds = timed(l)
        val why = when {
            row.ticked -> null
            l.name.isBlank() -> "Pick an exercise first."
            unsettled(l) -> LIST_ON_ITS_WAY
            !row.text.filled(holds) -> "Enter ${if (holds) "seconds" else "weight and reps"} for set ${i + 1} first."
            else -> row.text.toSet(holds).problem()
        }
        if (why != null) return model.say(why)
        lift { it.tick(i) }
        // The last set ticked: the lift is done, and so is its superset once
        // every lift of it is.
        done = l.id.takeIf { !row.ticked && draft.group(draft.lift).all { it.allTicked } }
        scope.launch { turn.withLock { sync(l.id, if (row.ticked) "Set ${i + 1} taken out" else "Set ${i + 1} saved") } }
    }

    /** Brings a lift's entry up to its ticks: the first set creates it, later
     *  ones change its sets, none left removes it. A refused write puts the
     *  ticks back as the log has them, and so ends the ones queued behind it. */
    private suspend fun sync(id: String, said: String?): Boolean {
        val l = draft.lifts.find { it.id == id } ?: return true
        if (l.sets.all { it.ticked == it.logged }) return true
        val rows = l.sets.filter { it.ticked }
        val holds = timed(l)
        val entry = Entry.Lift(draft.date, l.name.trim(), rows.map { it.text.toSet(holds) }, l.supersetId, l.pattern)
        val plan = l.planId?.takeIf { p -> model.rows?.plans.orEmpty().any { it.id == p && it.loggedAs == null } }
        val into = l.entryId
        var now: String? = into
        val ok = model.send(said) { to ->
            when {
                rows.isEmpty() -> {
                    if (into != null) to.remove(Logged(into, entry))
                    now = null
                }
                into == null -> now = to.add(entry)
                else -> to.edit(into, entry)
            }
            // The entry stands whether or not its plan could be ticked; the
            // next write tries that again.
            now?.let { if (plan != null) to.planLogged(plan, it) }
        }
        val carried = rows.map { it.id }.toSet()
        change { d -> d.change(id) { if (ok || now != into) it.landed(now, carried) else it.back() } }
        return ok
    }

    // ── Leaving the form ──────────────────────────────────────────────────

    fun askDrop(id: String?) {
        dropping = id
    }

    /** A lift leaves the form. Its ticked sets stay in the log; ticks still on
     *  their way land first. */
    fun drop(id: String) {
        dropping = null
        scope.launch { turn.withLock { change { it.drop(id) } } }
    }

    /** The lifts whose last set was just ticked: a dialog offers to finish them. */
    val finished: List<DraftLift>?
        get() = draft.group(draft.lift).takeIf { g -> busy == null && unticked.isEmpty() && g.any { it.id == done } && g.all { it.allTicked } }

    /** A question is up over the screen. */
    val asks: Boolean get() = dropping != null || finished != null

    fun notYet() {
        done = null
    }

    /** What the finish dialog's body map is drawn from. It is asked for when one
     *  set is left to tick, so the dialog opens with it, and only once each
     *  lift has its entry, whose place the form's sets then take. */
    val finishing: List<FinishLift>?
        get() {
            val group = draft.group(draft.lift)
            val left = group.flatMap { l -> l.sets.filter { !it.ticked }.map { l to it.text } }
            val near = left.singleOrNull()?.let { (l, s) -> s.filled(timed(l)) && s.toSet(timed(l)).problem() == null } ?: false
            if ((finished == null && !near) || group.any { it.entryId == null }) return null
            return group.map { FinishLift(draft.date, it.name.trim(), it.texts.sets(timed(it)), it.entryId) }
        }

    /** A row typed and not ticked, on a form where ticking has started: Finish
     *  asks before it logs one, since a tap meant for one lift or one set can
     *  land on Finish. */
    data class Unticked(val lift: DraftLift, val sets: List<Int>)
    val unticked: List<Unticked> get() = asked?.let { untickedOf(scope(it.only)) }.orEmpty()
    private fun untickedOf(lifts: List<DraftLift>): List<Unticked> =
        if (lifts.none { it.ticked > 0 }) emptyList()
        else lifts.filter { it.name.isNotBlank() }.map { l ->
            Unticked(l, l.sets.indices.filter { !l.sets[it].ticked && l.sets[it].text.filled(timed(l)) }.map { it + 1 })
        }.filter { it.sets.isNotEmpty() }
    private fun scope(only: List<String>?) = draft.lifts.filter { only == null || it.id in only }

    fun leaveUnticked() {
        asked = null
    }

    /** What Finish does with a filled row that is not ticked. */
    enum class Rest { Ask, Log, Leave }

    /** Saves what is typed, and takes the lifts that are then in the log off the
     *  form. A lift with nothing typed stays.
     *
     *  @param only just these lifts; the others stay on the form. */
    fun finish(only: List<String>? = null, rest: Rest = Rest.Ask) {
        if (busy != null) return
        val lifts = scope(only)
        if (rest == Rest.Ask && untickedOf(lifts).isNotEmpty()) {
            asked = Asked(only)
            return
        }
        asked = null
        done = null
        val pending = lifts.filter { it.name.isNotBlank() && it.texts.sets(timed(it)).isNotEmpty() && (rest != Rest.Leave || it.ticked > 0) }
        val why = when {
            pending.isEmpty() && draft.lift.name.isBlank() -> "Pick an exercise first."
            pending.isEmpty() -> "Add at least one set with ${if (timed(draft.lift)) "seconds" else "weight and reps"}."
            pending.any(::unsettled) -> LIST_ON_ITS_WAY
            rest == Rest.Leave -> null
            else -> pending.firstNotNullOfOrNull { l ->
                l.texts.problem(timed(l))?.let { if (draft.lifts.size > 1) "${l.name.trim()}: $it" else it }
            }
        }
        if (why != null) return model.say(why)
        busy = if (only == null) Busy.All else Busy.One
        scope.launch {
            try {
                for (l in pending) {
                    val ok = turn.withLock {
                        if (rest != Rest.Leave) change { d -> d.change(l.id) { it.tickFilled(timed(it)) } }
                        sync(l.id, null).also { if (it) change { d -> d.drop(l.id) } }
                    }
                    if (!ok) return@launch
                }
                model.say(if (pending.size > 1) "${pending.size} exercises saved!" else "Exercise saved!")
            } finally {
                busy = null
            }
        }
    }

    /** Finishes the lifts [finished] offers. */
    fun finishDone() = finish(finished.orEmpty().map { it.id })

    /** Answers the question [unticked] asks. */
    fun answer(rest: Rest) = finish(asked?.only, rest)

    private companion object {
        const val DRAFT = "draft"
        const val BACK = "Back on the plan"
        const val LIST_ON_ITS_WAY = "The exercise list is still on its way. Try again in a moment."
    }
}
