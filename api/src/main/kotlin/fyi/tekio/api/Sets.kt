package fyi.tekio.api

import fyi.tekio.client.models.LiftSet
import kotlinx.serialization.Serializable

// Sets while they are typed. The API refuses an impossible set itself; this
// says so on the form, before anything is sent.

/** A set as a form holds it: text, so a half-typed "6" survives a keystroke.
 *  `count` is the reps, or on a hold its seconds (RFC 0107). */
@Serializable
data class SetText(val weight: String = "", val count: String = "") {
    /** Filled in enough to save. A hold's added load may be left empty: an
     *  empty one is bodyweight. */
    fun filled(timed: Boolean): Boolean = count.isNotBlank() && (timed || weight.isNotBlank())

    /** The set it stores; what is not a number is kept as one that [problem]
     *  refuses. A hold is one rep held for its seconds, so a reader that knows
     *  nothing of time still reads a valid set. */
    fun toSet(timed: Boolean): LiftSet {
        val load = if (weight.isBlank()) 0.0 else typed(weight) ?: Double.NaN
        val n = typed(count) ?: Double.NaN
        return if (timed) LiftSet(load, 1.0, n) else LiftSet(load, n)
    }
}

/** A hold measured in seconds rather than reps (RFC 0107). */
val LiftSet.timed: Boolean get() = seconds != null

fun LiftSet.text() = SetText(plain(weight), plain(seconds ?: reps))

/** One set as every list prints it: "60kg×8", or a hold's "45 s" and
 *  "10kg · 30 s". */
fun LiftSet.words(): String = seconds.let { s ->
    when {
        s == null -> "${plain(weight)}kg×${plain(reps)}"
        weight > 0 -> "${plain(weight)}kg · ${plain(s)} s"
        else -> "${plain(s)} s"
    }
}

/** Why a set cannot be saved, or null when it can. Reps, or a hold's seconds,
 *  are a whole count of at least one; a load is zero or more. */
fun LiftSet.problem(): String? {
    fun whole(n: Double) = n >= 1 && n % 1.0 == 0.0
    val s = seconds
    return when {
        s != null && !whole(s) -> "Seconds must be a whole number."
        s == null && !whole(reps) -> "Reps must be a whole number."
        !(weight >= 0) -> "Weight must be a number of 0 or more."
        else -> null
    }
}

/** Why a form's sets cannot be saved, or null when they can: an impossible
 *  value blocks the save rather than being rounded or dropped, so what is
 *  stored is what was typed. */
fun List<SetText>.problem(timed: Boolean): String? = withIndex().firstNotNullOfOrNull { (i, s) ->
    if (s.filled(timed)) s.toSet(timed).problem()?.let { "Set ${i + 1}: $it" } else null
}

/** The sets a form would store: the filled rows. */
fun List<SetText>.sets(timed: Boolean): List<LiftSet> = filter { it.filled(timed) }.map { it.toSet(timed) }

/** Whether a set is a personal best: none of the lift's best ones matched it
 *  at its load and its reps, or on a hold at its load and its seconds. A hold
 *  counts at bodyweight; a set of reps has to carry something. */
fun LiftSet.beats(bests: List<LiftSet>): Boolean {
    fun count(s: LiftSet) = s.seconds ?: s.reps
    if (problem() != null || (!timed && weight <= 0)) return false
    return bests.none { it.timed == timed && count(it) >= count(this) && it.weight >= weight }
}
