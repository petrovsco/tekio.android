package fyi.tekio.api

import fyi.tekio.client.models.BodyweightEntry
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.ExposureBout
import fyi.tekio.client.models.SleepEntry

/** What can be logged beside training, one row of one log. The API says what
 *  it means for the reads; the phone only sends it. */
sealed interface Entry {
    val date: String

    /** Sauna and cold: minutes, and °C when it was measured. */
    data class Bout(val kind: Kind, override val date: String, val minutes: Double, val tempC: Double? = null, val notes: String? = null) : Entry {
        enum class Kind { Sauna, Cold }
    }

    data class Sleep(override val date: String, val hours: Double, val quality: Int? = null, val notes: String? = null) : Entry

    data class Weight(override val date: String, val kg: Double) : Entry

    data class Donation(override val date: String, val type: DonationEntry.Type, val notes: String = "") : Entry
}

/** An entry on record: what it holds, and the id it is corrected by. */
data class Logged<out E : Entry>(val id: String, val entry: E)

fun ExposureBout.logged(kind: Entry.Bout.Kind) = Logged(id, Entry.Bout(kind, date, duration, tempC, notes))
fun SleepEntry.logged() = Logged(id, Entry.Sleep(date, hours, quality, notes))
fun BodyweightEntry.logged() = Logged(id, Entry.Weight(date, weight))
fun DonationEntry.logged() = Logged(id, Entry.Donation(date, type, notes.orEmpty()))
