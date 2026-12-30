package fyi.tekio.api

import fyi.tekio.client.models.ReadinessMethodRow
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.UserProfile
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** One thing a person sets rather than logs. The API changes what it is sent
 *  and leaves the rest, so each goes alone; null takes a setting back. */
sealed interface Setting {
    data class WeekStarts(val on: UserProfile.WeekStartDay) : Setting

    /** Beats per minute: typed, or the tracker's peak once it was accepted. */
    data class HrMax(val bpm: Int?, val from: UserProfile.HrMaxSource) : Setting

    data class BirthDate(val day: String?) : Setting

    /** How readiness is measured; null is the best way there is data for. */
    data class Readiness(val method: ReadinessMethodRow.Method?) : Setting
}

/** The change as it is sent. A null here says "take it back", which the
 *  generated client would leave out. */
internal fun Setting.sent(): JsonObject = buildJsonObject {
    when (val s = this@sent) {
        is Setting.WeekStarts -> put("weekStartDay", s.on.value)
        is Setting.HrMax -> putJsonObject("hrMax") {
            put("value", s.bpm)
            put("source", s.from.value)
        }
        is Setting.BirthDate -> put("birthDate", s.day)
        is Setting.Readiness -> put("readinessMethod", s.method?.value)
    }
}

/** The rows once this is set, for a screen that does not wait to hear it was. */
fun StartRows.with(setting: Setting): StartRows = copy(
    profile = when (setting) {
        is Setting.WeekStarts -> profile.copy(weekStartDay = setting.on)
        is Setting.HrMax -> profile.copy(hrMaxStored = setting.bpm?.toDouble(), hrMaxSource = setting.from.takeIf { setting.bpm != null })
        is Setting.BirthDate -> profile.copy(birthDate = setting.day)
        is Setting.Readiness -> profile.copy(readinessMethod = UserProfile.ReadinessMethod.entries.find { it.value == setting.method?.value })
    },
)

/** The menu's sections with one shown or hidden. */
fun StartRows.shown(section: String, on: Boolean): StartRows =
    copy(sections = sections.map { if (it.sectionKey == section) it.copy(showInMenu = on) else it })

/** These sections in a new order, and only these: a section the app no longer
 *  has keeps no place among them. */
fun List<Section>.moved(from: Int, to: Int): List<Section> =
    toMutableList().apply { add(to, removeAt(from)) }.mapIndexed { i, s -> s.copy(sortOrder = i) }
