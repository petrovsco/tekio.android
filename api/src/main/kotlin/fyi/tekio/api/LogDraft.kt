package fyi.tekio.api

import fyi.tekio.client.models.LiftFill
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.MovementAreaChoicesInner.Pattern
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.UUID

// The Weights log form as typed, kept on the device (RFC 0106): one lift, or
// several side by side. Each set goes into the log when it is ticked; what is
// typed and not ticked yet outlives the screen and the app.

private fun newId() = UUID.randomUUID().toString()

/** One row of the form.
 *
 *  @property ticked what was asked for, shown the moment it is tapped.
 *  @property logged what the log holds. The two differ while a write is on its way. */
@Serializable
data class DraftSet(val text: SetText = SetText(), val ticked: Boolean = false, val logged: Boolean = false, val id: String = newId())

@Serializable
data class DraftLift(
    val id: String = newId(),
    val name: String = "",
    val sets: List<DraftSet> = listOf(DraftSet()),
    /** The plan it was filled from, and the superset it is done in. */
    val planId: String? = null,
    val supersetId: String? = null,
    /** The log entry its ticked sets are in; none before the first one lands. */
    val entryId: String? = null,
    /** A new name's answer to "reps or time?" (RFC 0107). A name the app knows decides for itself. */
    val timed: Boolean? = null,
    /** A new name's movement (RFC 0074). */
    val pattern: Pattern? = null,
    /** The past session its sets were filled from (RFC 0117). */
    val from: LiftFill.From? = null,
) {
    val touched: Boolean get() = name.isNotBlank() || sets.any { it.text != SetText() }
    val ticked: Int get() = sets.count { it.ticked }
    val allTicked: Boolean get() = sets.all { it.ticked }
    val texts: List<SetText> get() = sets.map { it.text }

    /** In the log, or on its way there: its name and its day are settled. */
    val saved: Boolean get() = entryId != null || ticked > 0

    /** A session picked to fill from, and a movement, belong to the name they were picked for. */
    fun rename(to: String) = copy(name = to, from = null, pattern = pattern.takeIf { nameKey(to) == nameKey(name) })

    fun type(i: Int, to: SetText) = row(i) { it.copy(text = to) }
    fun tick(i: Int) = row(i) { it.copy(ticked = !it.ticked) }
    private fun row(i: Int, to: (DraftSet) -> DraftSet) = copy(sets = sets.mapIndexed { j, s -> if (j == i) to(s) else s })

    /** The next set starts from the last one's load; its reps are today's to say. */
    fun more() = copy(sets = sets + DraftSet(SetText(sets.lastOrNull()?.text?.weight.orEmpty())))
    fun less(i: Int) = copy(sets = sets.filterIndexed { j, _ -> j != i })
    fun move(from: Int, to: Int) = copy(sets = sets.toMutableList().apply { add(to, removeAt(from)) })
    fun fill(with: List<LiftSet>, from: LiftFill.From?) = copy(sets = with.map { DraftSet(it.text()) }.ifEmpty { listOf(DraftSet()) }, from = from)

    /** Ticks every row that is filled in. */
    fun tickFilled(timed: Boolean) = copy(sets = sets.map { it.copy(ticked = it.ticked || it.text.filled(timed)) })

    /** A write went in: the log holds the rows it carried. */
    fun landed(entry: String?, rows: Set<String>) = copy(entryId = entry, sets = sets.map { it.copy(logged = it.id in rows) })

    /** A write did not go in: the ticks go back to what the log holds. */
    fun back() = copy(sets = sets.map { it.copy(ticked = it.logged) })

    /** Its entry is not in the log any more. */
    fun gone() = landed(null, emptySet()).back()
}

@Serializable
data class LogDraft(val date: String, val lifts: List<DraftLift> = listOf(DraftLift()), private val at: Int = 0) {
    val active: Int get() = at.coerceIn(lifts.indices)

    /** The lift the form is showing. */
    val lift: DraftLift get() = lifts[active]
    val empty: Boolean get() = lifts.size == 1 && !lift.touched

    /** Every lift on the form is one superset's, or one circuit's. */
    val together: Boolean get() = lifts.size > 1 && lifts.all { it.supersetId != null && it.supersetId == lift.supersetId }

    /** The lifts that finish with `one`: its superset's, or itself alone. */
    fun group(one: DraftLift): List<DraftLift> = if (one.supersetId == null) listOf(one) else lifts.filter { it.supersetId == one.supersetId }

    fun show(i: Int) = copy(at = i)
    fun change(id: String, to: (DraftLift) -> DraftLift) = copy(lifts = lifts.map { if (it.id == id) to(it) else it })

    /** Takes a lift off the form; the next one along shows. */
    fun drop(id: String): LogDraft {
        val rest = lifts.filter { it.id != id }
        return if (rest.isEmpty()) LogDraft(Days.today()) else copy(lifts = rest, at = minOf(active, rest.lastIndex))
    }

    /** An empty lift joins the form and shows. One already waiting empty shows
     *  instead of a second, and an untouched one is dropped. */
    fun addLift(): LogDraft {
        val waiting = lifts.indexOfFirst { !it.touched && it.planId == null }
        if (waiting >= 0 && lifts.size > 1) return show(waiting)
        val kept = lifts.filter { it.touched }
        return copy(lifts = kept + DraftLift(), at = kept.size)
    }

    companion object {
        /** The form as `owner` left it, or an empty one. A tick whose write
         *  never landed comes back unticked. */
        fun read(kept: String?, owner: String?): LogDraft {
            val was = kept?.let { runCatching { Wire.json.decodeFromString<Kept>(it) }.getOrNull() }
            return was?.draft?.takeIf { was.owner == owner && it.lifts.isNotEmpty() }?.run { copy(lifts = lifts.map { it.back() }) } ?: LogDraft(Days.today())
        }
    }

    /** What the device keeps, or null with nothing worth keeping. */
    fun kept(owner: String): String? = if (empty) null else Wire.json.encodeToString(Kept(owner, this))
}

@Serializable
private data class Kept(val owner: String, val draft: LogDraft)
