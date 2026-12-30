package fyi.tekio.api

import fyi.tekio.client.models.ApiPlansSessionsPostRequestStretchesInner
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.ExerciseAlias
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.SportType
import fyi.tekio.client.models.StartRows
import kotlin.math.roundToInt

// A cardio or a sport session as it is typed, before it is one. The log form and
// the correction of a logged session hold the same fields, as the web's do.

/** "30:00" and "1:02:30" in minutes. A number alone is minutes already; 0 when
 *  no length can be read. */
fun minutesTyped(text: String): Double {
    if (':' !in text) return typed(text)?.takeIf { it > 0 } ?: 0.0
    val parts = text.trim().split(':').map { p -> p.trim().takeWhile { it in '0'..'9' }.toIntOrNull() ?: 0 }
    val (h, m, s) = if (parts.size >= 3) parts else listOf(0) + parts
    return h * 60 + m + minOf(s, 59) / 60.0
}

/** "42:10", or "1:05:00" from an hour on. */
fun minutesInWords(minutes: Double): String = clock((minutes * 60).roundToInt())

/** A bout's length as typed, in whole seconds, or null with none. */
fun secondsTyped(text: String): Int? = (minutesTyped(text) * 60).roundToInt().takeIf { it > 0 }

/** A box that may stay empty: its number, and whether what is in it is one. */
internal class Box(text: String) {
    val value = typed(text)?.takeIf { it > 0 }
    val ok = text.isBlank() || typed(text) != null
}

/** @property day null is today, whichever day that is when it is saved. */
data class CardioDraft(
    val type: CardioEntry.Type = CardioEntry.Type.RUNNING,
    val day: String? = null,
    val duration: String = "",
    val distance: String = "",
    val avgHr: String = "",
    val format: CardioEntry.Format? = null,
    val bout: String = "",
    val notes: String = "",
) {
    constructor(e: Entry.Cardio) : this(
        e.type, e.date, minutesInWords(e.minutes), e.km?.let(::plain).orEmpty(), e.avgHr?.toString().orEmpty(),
        e.format, e.boutSeconds?.let(::clock).orEmpty(), e.notes.orEmpty(),
    )

    /** The pace read back beside the distance, "5:16/km", once both are typed. */
    val pace: String? get() {
        val km = Box(distance).value ?: return null
        val minutes = minutesTyped(duration).takeIf { it > 0 } ?: return null
        return "${clock((minutes / km * 60).roundToInt(), hours = false)}/km"
    }

    /** The session, or null while it has no length or a box holds no number. */
    fun entry(): Entry.Cardio? {
        val minutes = minutesTyped(duration)
        val km = Box(distance)
        val hr = Box(avgHr)
        if (minutes <= 0 || !km.ok || !hr.ok) return null
        return Entry.Cardio(
            day ?: Days.today(), type, minutes, km.value, hr.value?.roundToInt(), format,
            // How long a work bout was is only asked of an intervals session.
            if (format == CardioEntry.Format.INTERVALS) secondsTyped(bout) else null, notes.ifBlank { null },
        )
    }

    /** What the form holds once this is saved. */
    fun logged() = CardioDraft(type, day)
}

data class SportDraft(
    val sport: String = "",
    val day: String? = null,
    val withTrainer: Boolean = false,
    val quality: Int? = null,
    val duration: String = "",
    val avgHr: String = "",
    val competitors: List<String> = emptyList(),
    val result: SportEntry.Result? = null,
    val teammates: List<String> = emptyList(),
    val notes: String = "",
    /** What a sport typed for the first time is to track. */
    val newOpponent: Boolean = false,
    val newTeam: Boolean = false,
) {
    constructor(e: Entry.Sport) : this(
        e.sport, e.date, e.withTrainer, e.quality, e.minutes?.let(::minutesInWords).orEmpty(), e.avgHr?.toString().orEmpty(),
        e.competitors.orEmpty(), e.result, e.teammates.orEmpty(), e.notes,
    )

    private fun known(types: List<SportType>) = types.find { it.name.equals(sport.trim(), ignoreCase = true) }
    fun isNew(types: List<SportType>) = sport.isNotBlank() && known(types) == null
    fun hasOpponent(types: List<SportType>) = known(types)?.hasCompetitor ?: (sport.isNotBlank() && newOpponent)
    fun hasTeam(types: List<SportType>) = known(types)?.hasTeammate ?: (sport.isNotBlank() && newTeam)

    /** The sport is named: one played before brings its last trainer and rating. */
    fun named(name: String, played: List<SportEntry>): SportDraft {
        val last = played.filter { it.sport.equals(name.trim(), ignoreCase = true) }.maxByOrNull { it.date }
        return if (last == null) copy(sport = name) else copy(sport = name, withTrainer = last.withTrainer == true, quality = last.rating)
    }

    fun entry(types: List<SportType>): Entry.Sport? {
        val hr = Box(avgHr)
        if (sport.isBlank() || !hr.ok) return null
        val opponent = hasOpponent(types)
        return Entry.Sport(
            day ?: Days.today(), sport.trim(), withTrainer, quality, minutesTyped(duration).takeIf { it > 0 }, hr.value?.roundToInt(),
            competitors.takeIf { opponent && it.isNotEmpty() }, result.takeIf { opponent }, teammates.takeIf { hasTeam(types) }, notes,
            if (isNew(types)) SportType(sport.trim(), newOpponent, newTeam) else null,
        )
    }

    fun logged() = SportDraft(day = day)
}

/** 1 to 5, or null while a synced session is not rated yet. */
val SportEntry.rating: Int? get() = quality.toInt().takeIf { it > 0 }

/** The session the watch already synced for what is typed, completed by it: the
 *  typed values win, and a box left empty keeps what the watch measured. The
 *  sync does the same the other way round. */
fun StartRows.synced(typed: Entry.Cardio): Logged<Entry.Cardio>? =
    cardio.find { it.source == CardioEntry.Source.GARMIN && it.date == typed.date && it.type == typed.type }?.logged()?.let { (id, e) ->
        Logged(id, typed.copy(
            km = typed.km ?: e.km, avgHr = typed.avgHr ?: e.avgHr, format = typed.format ?: e.format,
            boutSeconds = typed.boutSeconds ?: e.boutSeconds, notes = typed.notes ?: e.notes,
        ))
    }

fun StartRows.synced(typed: Entry.Sport): Logged<Entry.Sport>? =
    sports.find { it.source == SportEntry.Source.GARMIN && it.date == typed.date && it.sport.trim().equals(typed.sport, ignoreCase = true) }?.logged()?.let { (id, e) ->
        Logged(id, typed.copy(sport = e.sport, minutes = typed.minutes ?: e.minutes, avgHr = typed.avgHr ?: e.avgHr, notes = typed.notes.ifEmpty { e.notes }))
    }

/** The names a field offers under itself, each once: what was typed before. */
fun List<String>.once(): List<String> = distinct().filter { it.isNotEmpty() }.sorted()

/** A plan as the form starts from it. The numbers typed may differ from its. */
fun PlannedSession.cardio() = CardioDraft(
    // An assistant may have planned a type the app does not list.
    CardioEntry.Type.entries.find { it.value.equals(name.trim(), ignoreCase = true) } ?: CardioEntry.Type.RUNNING,
    duration = duration?.let(::minutesInWords).orEmpty(), distance = distance?.let(::plain).orEmpty(),
    format = format?.let { f -> CardioEntry.Format.entries.first { it.value == f.value } },
    bout = boutSeconds?.let(::clock).orEmpty(), notes = notes.orEmpty(),
)
fun PlannedSession.sport() = SportDraft(name, duration = duration?.let(::minutesInWords).orEmpty())

/** The names a field offers under itself for what is typed so far. A name in any
 *  alphabet is matched by its letters and digits alone, and by its other
 *  spellings where it has some. */
fun List<String>.offered(typed: String, aliases: List<ExerciseAlias> = emptyList()): List<LiftNames.Match> {
    fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val sought = key(typed)
    val spellings = aliases.groupBy({ key(it.canonicalName) }, { it.alias })
    return asSequence().filter { it != typed }.mapNotNull { match(it, spellings[key(it)].orEmpty(), sought, ::key) }.take(SUGGESTED).toList()
}

/** A planned session as it is typed (RFC 0104).
 *
 *  @property type a cardio type; an assistant may have planned one of its own. */
data class PlanDraft(
    val kind: PlannedSession.Kind,
    val day: String,
    val type: String = CardioEntry.Type.RUNNING.value,
    val sport: String = "",
    val minutes: String = "",
    val distance: String = "",
    val format: PlannedSession.Format? = null,
    val bout: String = "",
    val stretches: List<StretchDraft> = listOf(StretchDraft()),
    val notes: String = "",
) {
    /** @param day where it opens: a missed plan opens on today, to be moved. */
    constructor(p: PlannedSession, day: String) : this(
        p.kind, day, if (p.kind == PlannedSession.Kind.CARDIO) p.name else CardioEntry.Type.RUNNING.value,
        if (p.kind == PlannedSession.Kind.SPORT) p.name else "", p.duration?.let(::plain).orEmpty(), p.distance?.let(::plain).orEmpty(),
        p.format, p.boutSeconds?.let(::clock).orEmpty(), p.drafts(), p.notes.orEmpty(),
    )

    /** The plan, or null while it has no name or a box holds no number. A new
     *  one's id is the API's to give.
     *
     *  @param was the plan this rewrites. */
    fun plan(was: PlannedSession? = null): PlannedSession? {
        val cardio = kind == PlannedSession.Kind.CARDIO
        val mobility = kind == PlannedSession.Kind.MOBILITY
        // Mobility has no name of its own: its stretches say what it is.
        val name = if (mobility) "" else if (cardio) type else sport.trim()
        val long = Box(minutes)
        val far = Box(distance)
        val named = stretches.filter { it.name.isNotBlank() }
        if (if (mobility) named.isEmpty() || named.any { !it.ok } else name.isEmpty() || !long.ok || (cardio && !far.ok)) return null
        val typed = PlannedSession(
            day, kind, name, "", long.value.takeIf { !mobility }, notes = notes.trim().ifEmpty { null },
            distance = far.value.takeIf { cardio }, format = format.takeIf { cardio },
            boutSeconds = if (cardio && format == PlannedSession.Format.INTERVALS) secondsTyped(bout) else null,
            stretches = if (mobility) named.map { ApiPlansSessionsPostRequestStretchesInner(it.name.trim(), it.value ?: 0.0) } else null,
        )
        return if (was == null) typed else typed.copy(id = was.id, plannedBy = was.plannedBy, loggedAs = was.loggedAs)
    }
}
