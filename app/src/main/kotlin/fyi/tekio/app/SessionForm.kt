package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fyi.tekio.api.CardioDraft
import fyi.tekio.api.Entry
import fyi.tekio.api.Logged
import fyi.tekio.api.PlanKind
import fyi.tekio.api.SignedOut
import fyi.tekio.api.SportDraft
import fyi.tekio.api.cardio
import fyi.tekio.api.minutesTyped
import fyi.tekio.api.sport
import fyi.tekio.api.synced
import fyi.tekio.client.models.CardioProgressView.Lens
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.StartRows

/** The Cardio screen's lens and its log form. A sport is a cardio session with a
 *  name and a rating, so it is a second form here and not a screen of its own. */
class SessionForm(private val model: AppModel) {
    /** Which sessions the whole screen looks at (roadmap 076). */
    var lens by mutableStateOf(Lens.CARDIO)

    /** Only asked under All, where the lens does not say which form to show. */
    var mode by mutableStateOf(PlanKind.Cardio)
    var cardio by mutableStateOf(CardioDraft())
    var sport by mutableStateOf(SportDraft())
    private var from by mutableStateOf<PlannedSession?>(null)

    val kind: PlanKind get() = when (lens) {
        Lens.CARDIO -> PlanKind.Cardio
        Lens.SPORT -> PlanKind.Sport
        Lens.ALL -> mode
    }

    /** The plan the form was filled from (RFC 0104). One of the other kind than
     *  the form showing is no plan for it. */
    val plan: PlannedSession? get() = from?.takeIf { (it.kind == PlannedSession.Kind.SPORT) == (kind == PlanKind.Sport) }

    /** Moves to the plan's form and fills it. The numbers typed may then differ. */
    fun fill(p: PlannedSession) {
        mode = if (p.kind == PlannedSession.Kind.SPORT) PlanKind.Sport else PlanKind.Cardio
        if (lens != Lens.ALL) lens = if (mode == PlanKind.Sport) Lens.SPORT else Lens.CARDIO
        if (mode == PlanKind.Sport) sport = p.sport() else cardio = p.cardio()
        from = p
    }

    /** The form stays as it is typed; saving it ticks no plan. */
    fun unlink() {
        from = null
    }

    /** What the form would log, or null while it is not ready. */
    private fun entry(rows: StartRows): Entry? = if (kind == PlanKind.Sport) sport.entry(rows.sportTypes) else cardio.entry()

    fun save(rows: StartRows) {
        val entry = entry(rows) ?: return model.say(
            if (kind == PlanKind.Sport) { if (sport.sport.isBlank()) "Name the sport first." else "Heart rate takes a number." }
            else if (minutesTyped(cardio.duration) <= 0) "Type how long it was, such as 30:00." else "Distance and heart rate take a number.",
        )
        val synced: Logged<*>? = when (entry) {
            is Entry.Cardio -> rows.synced(entry)
            is Entry.Sport -> rows.synced(entry)
            else -> null
        }
        val ticks = plan
        model.write({ to ->
            val id = if (synced == null) to.add(entry) else synced.id.also { to.edit(it, synced.entry) }
            // The session is logged whether or not its plan could be ticked, so
            // that is no reason to log it again.
            if (ticks != null) try {
                to.sessionLogged(ticks.id, id)
            } catch (e: SignedOut) {
                throw e
            } catch (_: Exception) {
            }
        }, if (synced == null) "Session logged!" else "Merged with the synced session") {
            if (entry is Entry.Sport) sport = sport.logged() else cardio = cardio.logged()
            from = null
        }
    }
}
