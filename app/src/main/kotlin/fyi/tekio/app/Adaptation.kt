package fyi.tekio.app

import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.HowToTrain
import fyi.tekio.client.models.QualityMap
import fyi.tekio.client.models.SpectrumBand

/** The seven qualities as the Adaptations screen's controls name them, each with
 *  its own part of the view: a map for the four that live in muscles, a band for
 *  the three that are whole-body. */
enum class Adaptation(
    val short: String,
    val how: (AdaptationsView) -> HowToTrain,
    val map: ((AdaptationsView) -> QualityMap)? = null,
    val band: SpectrumBand.Key? = null,
) {
    // The force–velocity continuum, fastest first (roadmap 031).
    Power("POWER", { it.howTo.qualities.power }, { it.maps.power }),
    Strength("STRENGTH", { it.howTo.qualities.strength }, { it.maps.strength }),
    Hypertrophy("HYPERTROPHY", { it.howTo.qualities.hypertrophy }, { it.maps.hypertrophy }),
    MuscularEndurance("MUSC. END", { it.howTo.qualities.muscularEndurance }, { it.maps.muscularEndurance }),

    // By how long the effort lasts: seconds, minutes, hours.
    Anaerobic("ANAEROBIC", { it.howTo.qualities.anaerobicCapacity }, band = SpectrumBand.Key.ANAEROBIC_CAPACITY),
    Vo2max("VO₂MAX", { it.howTo.qualities.vo2max }, band = SpectrumBand.Key.VO2MAX),
    Endurance("ENDURANCE", { it.howTo.qualities.endurance }, band = SpectrumBand.Key.ENDURANCE);

    companion object {
        val inMuscles = entries.filter { it.map != null }
        val wholeBody = entries.filter { it.band != null }
    }
}
