package fyi.tekio.api

import fyi.tekio.client.models.BodyweightEntry
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.ExposureBout
import fyi.tekio.client.models.MobilityEntry
import fyi.tekio.client.models.SleepEntry
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.WeightEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.UUID

/** Every log and nothing else, in the JSON the web app exports and imports, so
 *  a copy made in one goes into the other. */
@Serializable
data class Logs(
    // The two that say this is a copy of a log at all.
    val weights: List<WeightEntry>,
    val bodyweight: List<BodyweightEntry>,
    val cardio: List<CardioEntry> = emptyList(),
    val mobility: List<MobilityEntry> = emptyList(),
    val sports: List<SportEntry> = emptyList(),
    val donations: List<DonationEntry> = emptyList(),
    val sleep: List<SleepEntry> = emptyList(),
    val sauna: List<ExposureBout> = emptyList(),
    val cold: List<ExposureBout> = emptyList(),
) {
    val text: String get() = Wire.json.encodeToString(serializer(), this)

    /**
     * What is in here and not in `rows`. The two may have been written by
     * different apps, so an entry is known by its day and what it is, never by
     * its id, and the one on record wins.
     */
    fun missingFrom(rows: StartRows): List<Entry> {
        val groups = mutableMapOf<String, String>()
        return buildList {
            addAll(weights.unless(rows.weights) { it.date to it.exercise }.map { it.logged().entry.regrouped(groups) })
            addAll(bodyweight.unless(rows.bodyweight) { it.date }.map { it.logged().entry })
            addAll(cardio.unless(rows.cardio) { it.date to it.type }.map { it.logged().entry })
            addAll(mobility.unless(rows.mobility) { it.date }.map { it.logged().entry })
            addAll(sports.unless(rows.sports) { it.date to it.sport }.map { it.logged().entry })
            addAll(donations.unless(rows.donations) { it.date to it.type }.map { it.logged().entry })
            addAll(sleep.unless(rows.sleep) { it.date }.map { it.logged().entry })
            addAll(sauna.unless(rows.sauna) { it.date to it.duration }.map { it.logged(Entry.Bout.Kind.Sauna).entry })
            addAll(cold.unless(rows.cold) { it.date to it.duration }.map { it.logged(Entry.Bout.Kind.Cold).entry })
        }
    }

    companion object {
        /** Reads a copy; null when this is not one. */
        fun of(text: String): Logs? = try {
            Wire.json.decodeFromJsonElement(serializer(), Wire.json.parseToJsonElement(text).jsonObject.modern())
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        /** Copies from before sports had that name called them skills. */
        private fun JsonObject.modern(): JsonObject {
            val sports = (this["sports"] ?: this["skills"])?.jsonArray ?: return this
            return JsonObject(this + ("sports" to JsonArray(sports.map { JsonObject(it.jsonObject + ("sport" to (it.jsonObject["sport"] ?: it.jsonObject["skill"] ?: JsonNull))) })))
        }
    }
}

private fun <T> List<T>.unless(known: List<T>, by: (T) -> Any): List<T> = known.mapTo(HashSet(), by).let { have -> filter { by(it) !in have } }

/** A superset is known by a UUID; an old copy's own names for them get one each. */
private fun Entry.Lift.regrouped(groups: MutableMap<String, String>): Entry.Lift = copy(
    supersetId = supersetId?.let { was ->
        try {
            UUID.fromString(was).toString()
        } catch (_: IllegalArgumentException) {
            groups.getOrPut(was) { UUID.randomUUID().toString() }
        }
    },
)

/** The logs from `from` on, or all of them. */
fun StartRows.logs(from: String? = null): Logs {
    fun <T> List<T>.since(day: (T) -> String) = if (from == null) this else filter { day(it) >= from }
    return Logs(
        weights.since { it.date }, bodyweight.since { it.date }, cardio.since { it.date }, mobility.since { it.date }, sports.since { it.date },
        donations.since { it.date }, sleep.since { it.date }, sauna.since { it.date }, cold.since { it.date },
    )
}

/**
 * Logs what a copy holds and this person's log does not.
 *
 * One at a time: two lifts of one day at once would each start a session for
 * it. Stopped halfway, a second try goes on where this one ended, because what
 * went in is no longer missing.
 *
 * @return how many went in.
 */
fun Person.load(copy: Logs): Int {
    val missing = copy.missingFrom(rows())
    missing.forEachIndexed { i, entry ->
        try {
            add(entry)
        } catch (no: Refused) {
            throw Refused("Stopped after $i of ${missing.size}: ${no.reason}", no.code)
        }
    }
    return missing.size
}
