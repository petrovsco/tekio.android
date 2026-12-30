package fyi.tekio.api

import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.PlannedSession

// A mobility session as it is typed: a row for each stretch.

/** The rows a log form or a plan holds at most. */
const val MOST_STRETCHES = 8

/** @property muscles the muscle groups it is tagged with, by name. */
data class StretchDraft(val name: String = "", val minutes: String = "", val notes: String = "", val muscles: List<String> = emptyList()) {
    constructor(s: Entry.Stretch) : this(s.name, plain(s.minutes), s.notes, s.muscles)

    private val box get() = Box(minutes)
    internal val value get() = box.value

    /** Whether the minutes are a number, or not typed. */
    val ok: Boolean get() = box.ok

    /** Named: a stretch logged before brings its muscles, unless some are picked. */
    fun named(to: String, view: MobilityView?) = copy(name = to, muscles = muscles.ifEmpty { view?.works(to).orEmpty() })

    fun toggled(muscle: String) = copy(muscles = if (muscle in muscles) muscles - muscle else muscles + muscle)
}

/** What a stretch of this name was tagged with before. */
private fun MobilityView.works(name: String) = stretches.find { it.name.equals(name.trim(), ignoreCase = true) }?.muscles.orEmpty()

/** @property day null is today, whichever day that is when it is saved. */
data class MobilityDraft(val day: String? = null, val stretches: List<StretchDraft> = listOf(StretchDraft())) {
    constructor(e: Entry.Mobility) : this(e.date, e.stretches.map(::StretchDraft).ifEmpty { listOf(StretchDraft()) })

    fun with(i: Int, stretch: StretchDraft) = copy(stretches = stretches.mapIndexed { j, s -> if (i == j) stretch else s })

    /** The session: every row with a name and its minutes. Null with none of
     *  those, or while a named row's minutes are no number. */
    fun entry(): Entry.Mobility? {
        val named = stretches.filter { it.name.isNotBlank() }
        val done = named.mapNotNull { s -> s.value?.let { Entry.Stretch(s.name.trim(), it, s.notes, s.muscles) } }
        return if (done.isEmpty() || named.any { !it.ok }) null else Entry.Mobility(day ?: Days.today(), done)
    }

    /** What the form holds once this is saved. */
    fun logged() = MobilityDraft(day)
}

/** The stretches of a plan as rows; one planned without minutes leaves them to be typed. */
internal fun PlannedSession.drafts(): List<StretchDraft> =
    stretches.orEmpty().map { StretchDraft(it.name, if (it.duration > 0) plain(it.duration) else "") }.ifEmpty { listOf(StretchDraft()) }

/** A plan as the form starts from it, each stretch with the muscles it is known to work. */
fun PlannedSession.mobility(view: MobilityView?) = MobilityDraft(stretches = drafts().take(MOST_STRETCHES).map { it.named(it.name, view) })
