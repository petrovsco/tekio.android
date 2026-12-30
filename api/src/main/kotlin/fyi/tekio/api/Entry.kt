package fyi.tekio.api

import fyi.tekio.client.models.BodyweightEntry
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.ExposureBout
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.MobilityEntry
import fyi.tekio.client.models.MovementAreaChoicesInner
import fyi.tekio.client.models.SleepEntry
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.SportType
import fyi.tekio.client.models.WeightEntry

/** What can be logged, one row of one log. The API says what it means for the
 *  reads; the phone only sends it. */
sealed interface Entry {
    val date: String

    /** One lift's sets. `pattern` answers which movement a name nobody knows
     *  yet is (RFC 0074); the API ignores it for a lift it knows. */
    data class Lift(
        override val date: String,
        val exercise: String,
        val sets: List<LiftSet>,
        val supersetId: String? = null,
        val pattern: MovementAreaChoicesInner.Pattern? = null,
    ) : Entry

    /** Sauna and cold: minutes, and °C when it was measured. */
    data class Bout(val kind: Kind, override val date: String, val minutes: Double, val tempC: Double? = null, val notes: String? = null) : Entry {
        enum class Kind { Sauna, Cold }
    }

    data class Sleep(override val date: String, val hours: Double, val quality: Int? = null, val notes: String? = null) : Entry

    data class Weight(override val date: String, val kg: Double) : Entry

    data class Cardio(
        override val date: String,
        val type: CardioEntry.Type,
        val minutes: Double,
        val km: Double? = null,
        val avgHr: Int? = null,
        val format: CardioEntry.Format? = null,
        val boutSeconds: Int? = null,
        val notes: String? = null,
    ) : Entry

    /** A game or a practice. `newSport` says what a sport typed for the first
     *  time records; the API ignores it for one it knows. */
    data class Sport(
        override val date: String,
        val sport: String,
        val withTrainer: Boolean = false,
        val quality: Int? = null,
        val minutes: Double? = null,
        val avgHr: Int? = null,
        val competitors: List<String>? = null,
        val result: SportEntry.Result? = null,
        val teammates: List<String>? = null,
        val notes: String = "",
        val newSport: SportType? = null,
    ) : Entry

    data class Mobility(override val date: String, val stretches: List<Stretch>) : Entry

    /** @property muscles the muscle groups it works, as the API names them. */
    data class Stretch(val name: String, val minutes: Double, val notes: String = "", val muscles: List<String> = emptyList())

    data class Donation(override val date: String, val type: DonationEntry.Type, val notes: String = "") : Entry
}

/** An entry on record: what it holds, and the id it is corrected by. */
data class Logged<out E : Entry>(val id: String, val entry: E)

fun WeightEntry.logged() = Logged(id, Entry.Lift(date, exercise, sets, supersetId))
fun ExposureBout.logged(kind: Entry.Bout.Kind) = Logged(id, Entry.Bout(kind, date, duration, tempC, notes))
fun SleepEntry.logged() = Logged(id, Entry.Sleep(date, hours, quality, notes))
fun BodyweightEntry.logged() = Logged(id, Entry.Weight(date, weight))
fun CardioEntry.logged() = Logged(id, Entry.Cardio(date, type, duration, distance, avgHr, format, boutSeconds, notes))
fun SportEntry.logged() = Logged(id, Entry.Sport(date, sport, withTrainer == true, rating, duration, avgHr, competitorNames, result, teammateNames, notes.orEmpty()))
fun MobilityEntry.logged() = Logged(id, Entry.Mobility(date, exercises.map { Entry.Stretch(it.name, it.duration, it.notes.orEmpty(), it.muscleGroups.orEmpty()) }))
fun DonationEntry.logged() = Logged(id, Entry.Donation(date, type, notes.orEmpty()))
