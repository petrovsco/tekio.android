package fyi.tekio.api

import fyi.tekio.client.models.Account
import fyi.tekio.client.models.AccountDevicesInner
import fyi.tekio.client.models.AccountPasskeysInner
import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.AskFinishViewRequestLiftsInner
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

/** A lift as the form holds it when it is finished; its sets stand in for its entry's. */
typealias FinishLift = AskFinishViewRequestLiftsInner

/** A phone or a browser signed in to the account. */
typealias Device = AccountDevicesInner

/** A passkey that signs in to the account. */
typealias Passkey = AccountPasskeysInner

/** Everything the app draws, asks for or writes once somebody is signed in.
 *  [Tekio] answers it from the API; a test build's sample data from files. */
interface Person {
    /** Everything Home prints, for the person's own day and last night. */
    fun home(date: String = Days.today(), lastNight: String = Days.lastNight()): HomeView

    /** The readiness sheet: where the day's reading came from. */
    fun readiness(date: String = Days.today()): ReadinessView

    /** One muscle's sheet. */
    fun muscle(name: String, date: String = Days.today()): MuscleView

    /** The sessions that credited one whole-body quality. */
    fun quality(quality: QualityView.Quality, date: String = Days.today()): QualityView

    /** Every lift a picker offers, with its spellings, and the movements a new one is asked for. */
    fun lifts(date: String = Days.today()): LiftsView

    /** What can be logged for one muscle, each with the sets it was last done with. */
    fun muscleLifts(name: String, date: String = Days.today()): MuscleLiftsView

    /** The lift log, newest first. */
    fun weights(date: String = Days.today()): WeightsView

    /** One lift: the sessions its sets can be filled from, the sets to beat and
     *  its progress. `entry` is the one being logged, which is not its own past. */
    fun lift(exercise: String, entry: String? = null, date: String = Days.today()): LiftView

    /** Every cardio and sport session, newest first. */
    fun cardio(date: String = Days.today()): CardioView

    /** The chart of the sessions a lens and a filter admit, in every time frame. */
    fun cardioProgress(lens: CardioProgressView.Lens, filter: String, date: String = Days.today()): CardioProgressView

    /** The seven qualities over the window: a map for each that lives in muscles, a band for each that does not. */
    fun adaptations(date: String = Days.today()): AdaptationsView

    /** The week's stretching against its target, each stretch over time and every session. */
    fun mobility(date: String = Days.today()): MobilityView

    /** The max heart rate the reads use, and the ways readiness can be measured. */
    fun profile(date: String = Days.today()): ProfileView

    /** The one-rep max these sets support, or null when none does. */
    fun oneRepMax(sets: List<LiftSet>): OneRepMax?

    /** What finishing these lifts does to the body map: `change` is null when
     *  none of them is linked to a muscle. */
    fun finish(lifts: List<FinishLift>, date: String = Days.today()): FinishView

    /** The logs' own rows: what a form starts from and what can be corrected. */
    fun rows(): StartRows

    /** Logs an entry, and answers the id it can be undone by. */
    fun add(entry: Entry): String

    /** Puts `entry` in the place of the one on record under `id`. */
    fun edit(id: String, entry: Entry)

    /** Deletes the entry under `id`, which says what kind it is. */
    fun remove(logged: Logged<*>)

    /** What a week's planned lifts would leave short, over the days still to come. */
    fun week(start: String, date: String = Days.today()): WeekView

    /** Plans a lift, in `superset` when it has one. */
    fun addPlan(plan: LiftPlan, superset: String? = null)

    /** Writes a planned lift again. It stays in its superset unless it is put in
     *  another one, or `alone`. */
    fun editPlan(id: String, plan: LiftPlan, superset: String? = null, alone: Boolean = false)

    /** Plans a session. Its id is the API's to give. */
    fun addPlan(session: PlannedSession)

    /** Writes a planned session again. */
    fun editPlan(id: String, session: PlannedSession)

    /** Puts planned lifts into one superset. */
    fun groupPlans(ids: List<String>, superset: String)

    /** Puts planned lifts on another day. */
    fun movePlans(ids: List<String>, date: String)

    fun removePlan(plan: Plan)

    /** Deletes the plans of every kind from before `day` that were never logged. */
    fun forgetMissed(day: String)

    /** Ticks a planned lift: it became this entry. */
    fun planLogged(plan: String, entry: String)

    /** Ticks a planned session: it became this entry. */
    fun sessionLogged(plan: String, entry: String)

    /** Changes one setting and leaves the rest. */
    fun set(setting: Setting)

    /** The menu's sections, in their new order. */
    fun arrange(sections: List<Section>)

    /** Shows a section in the menu, or hides it. */
    fun show(section: String, on: Boolean)

    /** This morning's typed HRV, in ms. A second one replaces it. */
    fun morningHrv(ms: Double, date: String = Days.today())

    /** Today's check-in: five answers, 1 to 5. */
    fun checkIn(answers: CheckInAnswers, date: String = Days.today())

    /** The newest Garmin sync that brought data in, or null with none ever. */
    fun lastSync(): SyncRun?

    /** Asks Garmin again. The daily limit comes back as a [Refused]. */
    fun askSync(): SyncRun

    /** One sync, to follow it to its end. */
    fun syncRun(id: Int): SyncRun

    // Health data is kept only with the person's yes (RFC 0120): until then a
    // write that holds any comes back as [CONSENT_NEEDED].

    /** The words the person agrees to, and when they did. */
    fun healthConsent(): HealthConsent

    /** Records the yes to the words of this `version`, which is what was read. */
    fun agreeToHealthData(version: String): HealthConsent

    /** Takes the yes back, which deletes the health data. The training stays. */
    fun withdrawHealthConsent()

    // The account itself (RFC 0119). A new address, a passkey more or less and
    // the end of it all come back as FRESH_SIGN_IN_NEEDED until the person
    // proved lately who they are.

    /** The address and the passkeys that sign in, and every device signed in. */
    fun account(): Account

    /** Signs another device out. */
    fun endDevice(id: String)
    fun endOtherDevices()

    /** Emails a code to the account's own address; answers what it is confirmed under. */
    fun sendConfirmCode(): String
    fun confirm(id: String, code: String)

    // A passkey is asked in three steps: what to ask it with, which the phone
    // takes as it is; the phone's own window; and its answer, sent as it is.

    /** What to ask a passkey of this account with, to say "it is me". */
    fun askPasskey(): String
    fun confirmWithPasskey(said: String)

    /** What to make a new passkey with. */
    fun askNewPasskey(): String
    fun addPasskey(made: String)
    fun renamePasskey(id: String, name: String)
    fun removePasskey(id: String)

    /** Emails a code to a new address; answers what the address is changed under. */
    fun sendChangeCode(email: String): String

    /** Moves the account to `email`, where the code went. Every other device is signed out. */
    fun changeEmail(id: String, code: String, email: String)

    /** Deletes the account and everything logged in it, for good. */
    fun deleteAccount()
}
