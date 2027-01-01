package fyi.tekio.app

import android.app.Application
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.FinishLift
import fyi.tekio.api.LiftPlan
import fyi.tekio.api.Logged
import fyi.tekio.api.Person
import fyi.tekio.api.Plan
import fyi.tekio.api.Refused
import fyi.tekio.api.Setting
import fyi.tekio.api.Wire
import fyi.tekio.api.words
import fyi.tekio.client.models.Account
import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.CardioProgressView
import fyi.tekio.client.models.CardioView
import fyi.tekio.client.models.CheckInAnswers
import fyi.tekio.client.models.FinishView
import fyi.tekio.client.models.HealthConsent
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.LiftView
import fyi.tekio.client.models.LiftsView
import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.MuscleLiftsView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.OneRepMax
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.ProfileView
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.SyncRun
import fyi.tekio.client.models.WeekView
import fyi.tekio.client.models.WeightsView
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** A test build's way to look around with no account: the views in fixtures/,
 *  which the API's own code wrote from invented rows. Nothing is sent. */
fun samplePerson(app: Application): Person? = Sample { app.assets.open(it).bufferedReader().use { f -> f.readText() } }

class Sample(private val home: String = "home-plan", private val readiness: String = "readiness", private val adaptations: String = "adaptations", private val profile: String = "profile", private val file: (String) -> String) : Person {
    private val run = SyncRun(1, SyncRun.Status.OK, Instant.now().toString(), Instant.now().toString())

    private fun <T> view(name: String, of: KSerializer<T>): T =
        Wire.json.decodeFromString(of, file("views/$name.json"))

    override fun home(date: String, lastNight: String): HomeView = view(home, HomeView.serializer())
    override fun readiness(date: String): ReadinessView = view(readiness, ReadinessView.serializer())
    override fun muscle(name: String, date: String): MuscleView =
        view("muscles", MapSerializer(String.serializer(), MuscleView.serializer())).getValue(name)
    override fun quality(quality: QualityView.Quality, date: String): QualityView =
        view("qualities", MapSerializer(String.serializer(), QualityView.serializer())).getValue(quality.value)
    override fun lifts(date: String): LiftsView = view("lifts", LiftsView.serializer())
    override fun muscleLifts(name: String, date: String): MuscleLiftsView =
        view("muscle-lifts", MapSerializer(String.serializer(), MuscleLiftsView.serializer())).getValue(name)
    override fun weights(date: String): WeightsView = view("weights", WeightsView.serializer())
    override fun cardio(date: String): CardioView = view("cardio", CardioView.serializer())
    override fun adaptations(date: String): AdaptationsView = view(adaptations, AdaptationsView.serializer())
    override fun profile(date: String): ProfileView = view(profile, ProfileView.serializer())
    override fun mobility(date: String): MobilityView = view("mobility", MobilityView.serializer())
    override fun cardioProgress(lens: CardioProgressView.Lens, filter: String, date: String): CardioProgressView =
        view("cardio-progress", MapSerializer(String.serializer(), CardioProgressView.serializer())).getValue("${lens.value}|$filter")
    override fun lift(exercise: String, entry: String?, date: String): LiftView =
        view("lift", MapSerializer(String.serializer(), LiftView.serializer())).getValue(exercise)
    /** Worked out by the API's own code for each session in the sample; no other sets have an answer. */
    override fun oneRepMax(sets: List<LiftSet>): OneRepMax? =
        view("one-rep-max", MapSerializer(String.serializer(), OneRepMax.serializer()))[sets.joinToString { it.words() }]
    override fun finish(lifts: List<FinishLift>, date: String): FinishView = view("finish", FinishView.serializer())

    /** The sample's plans stand around the day it is looked at, so there is a today to log. */
    override fun rows(): StartRows = view("start", StartRows.serializer()).run {
        val late = ChronoUnit.DAYS.between(Days.parse(DAY), Days.parse(Days.today()))
        copy(plans = plans.map { it.copy(date = Days.plus(it.date, late)) }, sessionPlans = sessionPlans.map { it.copy(date = Days.plus(it.date, late)) })
    }
    // The question can be answered here, to see it: nothing is sent either way.
    private var agreed = false
    override fun healthConsent(): HealthConsent = view(if (agreed) "consent-given" else "consent", HealthConsent.serializer())
    override fun agreeToHealthData(version: String): HealthConsent {
        agreed = true
        return healthConsent()
    }
    override fun withdrawHealthConsent() = nothing()
    override fun account(): Account = view("account", Account.serializer())
    override fun week(start: String, date: String): WeekView = view("week", WeekView.serializer())

    private fun nothing(): Nothing = throw Refused("This is sample data: nothing is saved.")
    override fun add(entry: Entry): String = nothing()
    override fun edit(id: String, entry: Entry) = nothing()
    override fun remove(logged: Logged<*>) = nothing()
    override fun addPlan(plan: LiftPlan, superset: String?) = nothing()
    override fun editPlan(id: String, plan: LiftPlan, superset: String?, alone: Boolean) = nothing()
    override fun addPlan(session: PlannedSession) = nothing()
    override fun editPlan(id: String, session: PlannedSession) = nothing()
    override fun groupPlans(ids: List<String>, superset: String) = nothing()
    override fun movePlans(ids: List<String>, date: String) = nothing()
    override fun removePlan(plan: Plan) = nothing()
    override fun forgetMissed(day: String) = nothing()
    override fun planLogged(plan: String, entry: String) = nothing()
    override fun sessionLogged(plan: String, entry: String) = nothing()
    override fun set(setting: Setting) = nothing()
    override fun arrange(sections: List<Section>) = nothing()
    override fun show(section: String, on: Boolean) = nothing()
    override fun morningHrv(ms: Double, date: String) = nothing()
    override fun checkIn(answers: CheckInAnswers, date: String) = nothing()
    override fun endDevice(id: String) = nothing()
    override fun endOtherDevices() = nothing()
    override fun sendConfirmCode(): String = nothing()
    override fun confirm(id: String, code: String) = nothing()
    override fun askPasskey(): String = nothing()
    override fun confirmWithPasskey(said: String) = nothing()
    override fun askNewPasskey(): String = nothing()
    override fun addPasskey(made: String) = nothing()
    override fun renamePasskey(id: String, name: String) = nothing()
    override fun removePasskey(id: String) = nothing()
    override fun sendChangeCode(email: String): String = nothing()
    override fun changeEmail(id: String, code: String, email: String) = nothing()
    override fun deleteAccount() = nothing()

    override fun lastSync(): SyncRun = run
    override fun askSync(): SyncRun = run
    override fun syncRun(id: Int): SyncRun = run

    private companion object {
        /** The day the fixtures' rows were written for. */
        const val DAY = "2026-12-28"
    }
}
