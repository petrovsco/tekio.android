package fyi.tekio.api

import fyi.tekio.client.models.LiftName
import fyi.tekio.client.models.LiftsView

/** The match key for an exercise name: lower case, letters and digits only, so
 *  "pushups", "push ups" and "Push-Ups" are one name. The API matches a written
 *  name the same way. */
fun nameKey(name: String): String = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

/** The API's lifts (RFC 0118), ready to match what is typed against. */
class LiftNames(view: LiftsView) {
    val lifts: List<LiftName> = view.lifts
    val movements = view.movements
    private val byKey = buildMap {
        // A lift's own name wins over another's spelling of it.
        for (l in lifts) putIfAbsent(nameKey(l.name), l)
        for (l in lifts) for (s in l.spellings) putIfAbsent(nameKey(s), l)
    }

    /** The lift a typed name means, or null for one the API did not list. */
    fun find(typed: String): LiftName? = byKey[nameKey(typed)]

    /** A name whose movement nobody has said yet, so the app asks (RFC 0074). */
    fun unknown(typed: String): Boolean = find(typed).let { it == null || it.from == LiftName.From.FILE || it.from == LiftName.From.NAMED }

    /** A name nothing is on file for, muscles or movement: the log form asks. */
    fun isNew(typed: String): Boolean = find(typed).let { it == null || it.from == LiftName.From.NAMED }

    /** Whether a lift is found by `key`, a [nameKey] of what was typed so far:
     *  by its name or by any of its spellings. */
    fun matches(name: String, key: String): Boolean =
        key in nameKey(name) || find(name)?.spellings.orEmpty().any { key in nameKey(it) }

    /** Lifts a search finds beside the ones already listed: those logged and
     *  the catalogue's. */
    val searchable: List<LiftName> =
        lifts.filter { it.from == LiftName.From.LOG || it.from == LiftName.From.CATALOGUE }.sortedBy { it.name.lowercase() }

    /** What the log form's picker offers, in the API's order. */
    val offered: List<LiftName> = lifts.filter { it.from != LiftName.From.SPELLING && it.from != LiftName.From.NAMED }

    /** One row under the form's name field, and the spelling that found it. */
    data class Match(val name: String, val via: String? = null)

    /** The first lifts that what was typed so far could still become. */
    fun suggest(typed: String): List<Match> {
        val key = nameKey(typed)
        return offered.asSequence().filter { it.name != typed }.mapNotNull { match(it.name, it.spellings, key, ::nameKey) }.take(SUGGESTED).toList()
    }
}

/** How many rows a field offers under itself. */
internal const val SUGGESTED = 8

/** The row a name makes under what is typed: while `key` is in it, or in one of
 *  its spellings, and none otherwise. */
internal fun match(name: String, spellings: List<String>, key: String, keyed: (String) -> String): LiftNames.Match? {
    val own = keyed(name)
    if (key in own) return LiftNames.Match(name)
    val via = spellings.find { key in keyed(it) } ?: return null
    // The spelling is there to explain a row that would look like a guess; a
    // plural or a suffix explains nothing.
    val said = keyed(via)
    return LiftNames.Match(name, via.takeUnless { said.startsWith(own) || own.startsWith(said) })
}
