package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fyi.tekio.api.AskedCode
import fyi.tekio.api.CONSENT_NEEDED
import fyi.tekio.api.Days
import fyi.tekio.api.Device
import fyi.tekio.api.FinishLift
import fyi.tekio.api.LiftNames
import fyi.tekio.api.Logged
import fyi.tekio.api.Passkey
import fyi.tekio.api.Person
import fyi.tekio.api.PlanKind
import fyi.tekio.api.Refused
import fyi.tekio.api.Setting
import fyi.tekio.api.shown
import fyi.tekio.api.with
import fyi.tekio.api.SignInProblem
import fyi.tekio.api.SignedOut
import fyi.tekio.api.Tekio
import fyi.tekio.api.TAKEN_SIGNING_IN
import fyi.tekio.api.signInProblem
import fyi.tekio.api.weekOf
import fyi.tekio.api.withoutMissed
import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.CardioProgressView
import fyi.tekio.client.models.CardioView
import fyi.tekio.client.models.FinishView
import fyi.tekio.client.models.FoldTile
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.LiftView
import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.MuscleLiftsView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.OneRepMax
import fyi.tekio.client.models.PlannedExercise
import fyi.tekio.client.models.PlannedSession
import fyi.tekio.client.models.ProfileView
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.Section
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.SyncRun
import fyi.tekio.client.models.WeekView
import fyi.tekio.client.models.WeightsView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The app's screens. The first four are the bottom bar's, in its order; the
 *  rest are behind More. */
enum class Tab(val title: String) {
    Home("Home"), Weights("Weights"), Cardio("Cardio"), Mobility("Mobility"),
    Adaptations("Adaptations"), Account("My account"), Profile("Profile"), Settings("Settings"),
}

/** The sign-in screen: an address, then the code sent to it; or a passkey. */
data class SignInState(
    val asked: AskedCode? = null,
    val busy: Busy? = null,
    val problem: SignInProblem? = null,
) {
    /** `Passkey` while the phone's own window waits for the person. */
    enum class Busy { Sending, Checking, Passkey }
}

/** A view the API prints, and the call that answers it. */
sealed class Ask<T : Any>(internal val read: (Person) -> T) {
    data object Readiness : Ask<ReadinessView>({ it.readiness() })
    data class Muscle(val name: String) : Ask<MuscleView>({ it.muscle(name) })
    data class MuscleLifts(val name: String) : Ask<MuscleLiftsView>({ it.muscleLifts(name) })
    data class Quality(val quality: QualityView.Quality) : Ask<QualityView>({ it.quality(quality) })
    data object Lifts : Ask<LiftNames>({ LiftNames(it.lifts()) })
    data object Weights : Ask<WeightsView>({ it.weights() })
    data class Lift(val exercise: String, val entry: String? = null) : Ask<LiftView>({ it.lift(exercise, entry) })
    data class Max(val sets: List<LiftSet>) : Ask<MaxAnswer>({ MaxAnswer(it.oneRepMax(sets)) })
    data class Week(val start: String) : Ask<WeekView>({ it.week(start) })
    data object Cardio : Ask<CardioView>({ it.cardio() })
    data class CardioProgress(val lens: CardioProgressView.Lens, val filter: String) : Ask<CardioProgressView>({ it.cardioProgress(lens, filter) })
    data object Adaptations : Ask<AdaptationsView>({ it.adaptations() })
    data object Profile : Ask<ProfileView>({ it.profile() })
    data object Mobility : Ask<MobilityView>({ it.mobility() })
    data class Finish(val lifts: List<FinishLift>) : Ask<FinishView>({ it.finish(lifts) })
    data object Account : Ask<fyi.tekio.client.models.Account>({ it.account() })
}

/** A one-rep max, or that these sets support none. */
data class MaxAnswer(val max: OneRepMax?)

/** A sheet over a screen: what a tap there reveals. */
sealed interface Sheet {
    data object Readiness : Sheet
    data class Muscle(val name: String) : Sheet
    data class Quality(val quality: QualityView.Quality, val name: String) : Sheet

    /** How a quality is trained, and every muscle it is trained in. */
    data class HowTo(val quality: Adaptation) : Sheet
    data class Muscles(val quality: Adaptation) : Sheet

    /** Body weight or blood, logged behind its tile. */
    data class Fold(val kind: FoldTile.Kind) : Sheet

    /** The logs, copied out of the app and taken in; and the Terms of Service (RFC 0111). */
    data object Export : Sheet
    data object Import : Sheet
    data object Terms : Sheet

    /** The yes to keeping health data, read again or taken back (RFC 0120). */
    class HealthConsent(val form: ConsentForm) : Sheet

    /** What changes the account (RFC 0119). A closed one is forgotten: it holds
     *  codes that were asked for. */
    sealed class OfAccount(val form: AccountForm) : Sheet
    class ChangeEmail(form: AccountForm) : OfAccount(form)
    class AddPasskey(form: AccountForm) : OfAccount(form)
    class RenamePasskey(form: AccountForm, val passkey: Passkey) : OfAccount(form)
    class RemovePasskey(form: AccountForm, val passkey: Passkey) : OfAccount(form)
    class DeleteAccount(form: AccountForm) : OfAccount(form)

    /** The week of plans of every kind (RFC 0114). */
    data object Week : Sheet

    /** A planned lift, to write or rewrite; a new one may start on `day`. */
    data class Lift(val was: PlannedExercise? = null, val day: String? = null) : Sheet

    /** A planned session, the same. `kind` is what a new one starts as. */
    data class Session(val kind: PlanKind, val was: PlannedSession? = null, val day: String? = null) : Sheet
}

/** A view as last read; `failed` only when there is none to show, and `fresh`
 *  when no newer answer is on its way. */
data class Viewed<out T : Any>(val view: T? = null, val failed: Boolean = false, val fresh: Boolean = false)

/** The line that says when Garmin last reached Tekiō (RFC 0110). */
data class SyncState(val last: String? = null, val syncing: Boolean = false, val failed: String? = null)

/**
 * What the app shows, and the calls behind it.
 *
 * @param sample a test build's sample data, to look around without an account.
 */
class AppModel(
    private val tekio: Tekio,
    private val passkeys: Passkeys,
    private val sample: Person? = null,
    private val store: DeviceStore? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** Whose rows are shown; null shows the sign-in screen. */
    private var person: Person? by mutableStateOf(if (tekio.signedIn) tekio else null)
    val signedIn: Boolean get() = person != null
    val hasSample: Boolean get() = sample != null

    var tab by mutableStateOf(Tab.Home)
        private set
    var signIn by mutableStateOf(SignInState(tekio.asked))
        private set

    /** Home as last read. Yesterday's is never shown as today's. */
    var home by mutableStateOf<HomeView?>(null)
        private set
    var homeFailed by mutableStateOf(false)
        private set
    var homeReading by mutableStateOf(false)
        private set
    var sync by mutableStateOf(SyncState())
        private set
    var signingOut by mutableStateOf(false)
        private set

    /** One sentence at the top of the screen, for a write that failed. */
    var toast by mutableStateOf<String?>(null)
        private set

    /** The sheet open over the screen. */
    var sheet by mutableStateOf<Sheet?>(null)
        private set
    private val views = mutableStateMapOf<Ask<*>, Viewed<*>>()

    /** The Weights log form. */
    val log = LogForm(this, viewModelScope, store).apply { if (tekio.signedIn) open(tekio.email) }

    /** The Cardio screen's lens and log form. */
    var sessions by mutableStateOf(SessionForm(this))
        private set

    /** The Mobility screen's log form. */
    var stretching by mutableStateOf(MobilityForm(this))
        private set

    /** The account was just deleted, which is said before anything else is shown. */
    var deleted by mutableStateOf(false)
        private set

    /** The cards folded on this phone. */
    var folded by mutableStateOf(store?.read(FOLDED).orEmpty().split(' ').filter { it.isNotEmpty() }.toSet())
        private set

    fun fold(card: String, on: Boolean) {
        folded = if (on) folded + card else folded - card
        store?.write(FOLDED, folded.joinToString(" "))
    }

    /** Profile was opened for its readiness card. */
    var forReadiness by mutableStateOf(false)
        private set

    fun go(to: Tab, forReadiness: Boolean = false) {
        tab = to
        this.forReadiness = forReadiness
        sheet = null
        editing = emptyList()
        if (to == Tab.Home) readHome()
    }

    fun toastSeen() {
        toast = null
    }

    fun say(words: String) {
        toast = words
    }

    // ── Signing in ────────────────────────────────────────────────────────

    fun sendCode(email: String) = signInCall(SignInState.Busy.Sending) {
        val asked = withContext(io) { tekio.sendCode(email) }
        signIn = SignInState(asked)
    }

    fun answerCode(code: String) = signInCall(SignInState.Busy.Checking) {
        withContext(io) { tekio.answerCode(code) }
        signIn = SignInState()
        enter(tekio)
        offerPasskey()
    }

    /** Signs in with a passkey of this phone. Closing its window leaves the screen as it was. */
    fun usePasskey() = signInCall(SignInState.Busy.Passkey) {
        val said = passkeys.use(withContext(io) { tekio.askSignInPasskey() })
        if (said == null) signIn = signIn.copy(busy = null)
        else {
            withContext(io) { tekio.answerPasskey(said) }
            signIn = SignInState()
            enter(tekio)
        }
    }

    /** Signed in with a code, and asked about a passkey for the next time: once
     *  on each phone, and only where it can make one. */
    var offer by mutableStateOf<AccountForm?>(null)
        private set

    private fun offerPasskey() {
        if (!passkeys.ready || store == null || store.read(OFFERED) != null) return
        store.write(OFFERED, "yes")
        offer = AccountForm(this)
    }

    fun offerSeen() {
        offer = null
    }

    fun startOver() {
        tekio.forgetCode()
        signIn = SignInState()
    }

    /** A test build's way in with no account, onto invented rows. */
    fun lookAround() {
        sample?.let(::enter)
    }

    private fun signInCall(busy: SignInState.Busy, call: suspend () -> Unit) {
        if (signIn.busy != null) return
        signIn = signIn.copy(busy = busy, problem = null)
        viewModelScope.launch {
            try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                signIn = signIn.copy(busy = null, problem = signInProblem(e, TAKEN_SIGNING_IN))
            }
        }
    }

    private fun enter(to: Person) {
        person = to
        tab = Tab.Home
        // The sample is nobody's, so nothing typed into it is kept.
        log.open(if (to === tekio) tekio.email else null)
        sessions = SessionForm(this)
        stretching = MobilityForm(this)
        opened()
    }

    fun signOut() {
        if (signingOut) return
        signingOut = true
        viewModelScope.launch {
            try {
                if (person === tekio) withContext(io) { tekio.signOut() }
                leave(forget = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast = "Could not sign out. Check your connection and try again."
            } finally {
                signingOut = false
            }
        }
    }

    // ── The yes to keeping health data ────────────────────────────────────

    /** The question, over whatever was being saved (RFC 0120). */
    var asking by mutableStateOf<ConsentForm?>(null)
        private set
    private var question: CompletableDeferred<Boolean>? = null
    private var agreed = false

    /**
     * Runs a call off the main thread. One that waits for the person's yes asks
     * for it and goes out again, so no form knows about any of it; after a "Not
     * now" it is refused in the API's own words.
     */
    private suspend fun <T> sent(call: () -> T): T {
        var again = false
        while (true) {
            val no = try {
                return withContext(io) { call() }
            } catch (e: Refused) {
                if (e.code != CONSENT_NEEDED) throw e
                e
            }
            // Refused after a yes: it was taken back somewhere else.
            if (again) agreed = false
            again = true
            if (!agreed && !agrees()) throw no
        }
    }

    /** Calls that wait at the same time share one question. */
    private suspend fun agrees(): Boolean {
        val of = question ?: CompletableDeferred<Boolean>().also { question = it }
        if (asking == null) asking = ConsentForm(this) { answered(true) }
        return of.await()
    }

    internal fun agreed(yes: Boolean) {
        agreed = yes
    }

    /** The question got its answer: what waited goes out, or says it did not. */
    fun answered(yes: Boolean) {
        val of = question
        question = null
        asking = null
        of?.complete(yes)
    }

    /** Nearly everything on every screen held some of it. */
    internal fun healthDataDeleted() {
        agreed = false
        closeSheet()
        say("Health data deleted.")
        home = null
        views.clear()
        readHome()
        readLogged()
    }

    // ── The account ───────────────────────────────────────────────────────

    /** The device being signed out, by its id; every other one is [OTHERS]. */
    var ending by mutableStateOf<String?>(null)
        private set

    fun endDevice(id: String) = end(id, "Signed out there.", { it.endDevice(id) }) { it.id != id }
    fun endOtherDevices() = end(OTHERS, "Signed out everywhere else.", { it.endOtherDevices() }) { it.thisOne }

    private fun end(which: String, said: String, call: (Person) -> Unit, left: (Device) -> Boolean) {
        val of = person ?: return
        if (ending != null) return
        ending = which
        work("devices", { call(of) }, failed = { say("Could not sign it out. Check your connection and try again.") }, done = { ending = null }) {
            viewed(Ask.Account).view?.let { a -> views[Ask.Account] = Viewed(a.copy(devices = a.devices.filter(left)), fresh = true) }
            say(said)
            read(Ask.Account)
        }
    }

    /** The address the account's own codes go to. */
    val address: String get() = viewed(Ask.Account).view?.email ?: tekio.email.orEmpty()

    /** Whether this phone can use and make passkeys. */
    val passkeysWork: Boolean get() = passkeys.work

    /** Whether "Is it you?" can be answered with one of the account's own. */
    val passkeyProves: Boolean get() = passkeysWork && !viewed(Ask.Account).view?.passkeys.isNullOrEmpty()

    /** One step of a form that says itself how it went. */
    internal fun <T> step(form: Any, call: (Person) -> T, failed: (Exception) -> Unit, then: (T) -> Unit) {
        val of = person ?: return
        work(form, { call(of) }, failed) { then(it) }
    }

    /** A step that the person answers at the phone's own passkey window; whether they did. */
    internal fun passkey(
        form: Any,
        ask: (Person) -> String,
        phone: suspend Passkeys.(String) -> String?,
        answer: (Person, String) -> Unit,
        failed: (Exception) -> Unit,
        then: (Boolean) -> Unit,
    ) {
        val of = person ?: return
        doing(form, {
            val said = passkeys.phone(sent { ask(of) })
            if (said != null) sent { answer(of, said) }
            said != null
        }, failed) { then(it) }
    }

    /** A change of the account is done: its form goes, unless another is open by now. */
    internal fun accountChanged(form: AccountForm, said: String) {
        // Right after the sign-in the app itself is the answer.
        if (offer === form) return offerSeen()
        if ((sheet as? Sheet.OfAccount)?.form === form) closeSheet()
        say(said)
        read(Ask.Account)
    }

    internal fun emailChanged(form: AccountForm) {
        log.moved(tekio.email)
        accountChanged(form, "Email changed. Your other devices were signed out.")
    }

    /** What this phone kept for the person goes with the account. */
    internal fun accountDeleted() {
        deleted = true
        leave(forget = true)
        folded = emptySet()
        store?.write(FOLDED, null)
    }

    fun deletedSeen() {
        deleted = false
    }

    /** Nobody is signed in any more: none of their rows stay in memory.
     *
     *  @param forget they signed out themselves, so a half-typed form goes too. */
    private fun leave(forget: Boolean = false) {
        log.close(forget && person === tekio)
        sessions = SessionForm(this)
        stretching = MobilityForm(this)
        working.values.forEach { it.cancel() }
        working.clear()
        person = null
        home = null
        rows = null
        rowsFailed = false
        sheet = null
        offer = null
        editing = emptyList()
        writing = false
        ending = null
        views.clear()
        homeFailed = false
        homeReading = false
        sync = SyncState()
        agreed = false
        answered(false)
    }

    // ── Reading ───────────────────────────────────────────────────────────

    /** The call under way of each kind: a newer one takes an older one's place,
     *  so an old answer never lands on top of a new one. */
    private val working = mutableMapOf<Any, Job>()
    private var checkedAt = 0L

    /** The app came to the front: the day may have turned, or something was
     *  logged elsewhere meanwhile. */
    fun opened() {
        val from = person ?: return
        log.opened()
        if (home?.date != Days.today() && from === tekio) {
            home = null
            views.clear()
        }
        readHome()
        readRows()
        onScreen.toSet().forEach { read(it) }
        work("last sync", { from.lastSync() }) { run -> run?.finishedAt?.let { sync = sync.copy(last = it) } }
        if (from === tekio && System.currentTimeMillis() - checkedAt > CHECK_EVERY_MS) {
            checkedAt = System.currentTimeMillis()
            work("renewal", { tekio.renewIfDue() }) {}
        }
    }

    fun readHome() {
        val from = person ?: return
        homeReading = true
        work("home", { from.home() }, failed = { homeFailed = true }, done = { homeReading = false }) {
            home = it
            homeFailed = false
            // Asked for while Home shows, so that its sheet opens on it.
            if (viewed(Ask.Readiness).view == null) read(Ask.Readiness)
        }
    }

    /** The logs' own rows: what a form starts from and what can be corrected.
     *  Nothing is computed from them here. */
    var rows by mutableStateOf<StartRows?>(null)
        private set
    var rowsFailed by mutableStateOf(false)
        private set

    fun readRows() {
        val from = person ?: return
        work("rows", { from.rows() }, failed = { rowsFailed = rows == null }) {
            val today = Days.today()
            val kept = it.withoutMissed(today)
            rows = kept
            rowsFailed = false
            log.settle(kept)
            // Last week's missed plans go for good. No answer costs nothing:
            // they are left out above, and asked about again next time.
            if (kept != it) work("missed", { from.forgetMissed(kept.weekOf(today)) }) {}
        }
    }

    /** What there is to show: the last answer stays while a new one is on its
     *  way. */
    @Suppress("UNCHECKED_CAST") // An ask's own answer is all that is kept under it.
    fun <T : Any> viewed(ask: Ask<T>): Viewed<T> = (views[ask] ?: Viewed<T>()) as Viewed<T>

    /** The views on screen, one mention for each place that shows one. */
    private val onScreen = mutableListOf<Ask<*>>()

    /** A view came on screen: it is read now, and again after every write
     *  until it [leaves]. */
    fun shows(ask: Ask<*>) {
        onScreen += ask
        read(ask)
    }

    fun leaves(ask: Ask<*>) {
        onScreen -= ask
    }

    fun open(to: Sheet) {
        sheet = to
        if (rows == null) readRows()
    }

    fun closeSheet() {
        sheet = null
    }

    fun <T : Any> read(ask: Ask<T>) {
        val from = person ?: return
        views[ask] = Viewed(viewed(ask).view)
        work(ask, { ask.read(from) }, failed = { if (viewed(ask).view == null) views[ask] = Viewed<T>(failed = true) }) {
            views[ask] = Viewed(it, fresh = true)
        }
    }

    // ── Writing ───────────────────────────────────────────────────────────

    /** A write on its way: its button waits, and no second one starts. */
    var writing by mutableStateOf(false)
        private set

    /** The entry being corrected, over whatever is open. Several are a
     *  superset's lifts, corrected together. */
    var editing by mutableStateOf<List<Logged<*>>>(emptyList())
        private set

    fun edit(logged: Logged<*>) = edit(listOf(logged))

    fun edit(together: List<Logged<*>>) {
        editing = together
    }

    fun closeEdit() {
        editing = emptyList()
    }

    /**
     * Sends a write, then reads again what it may have changed.
     *
     * @param said the toast for a write that has no words of its own on screen.
     * @param then runs only once it is saved, so a refused write never closes a
     *   form full of typed numbers.
     */
    fun <T> write(call: (Person) -> T, said: String? = null, failed: String = "Failed to save.", then: (T) -> Unit = {}) {
        val to = person ?: return
        if (writing) return
        writing = true
        work("write", { call(to) }, failed = { toast = (it as? Refused)?.reason ?: failed }, done = { writing = false }) {
            said?.let(::say)
            then(it)
            readHome()
            readLogged(Ask.Readiness)
        }
    }

    /**
     * Sends one of a form's own writes, which follow each other and never hold
     * a button. Home is read again when it is next opened.
     *
     * @param again reads again what it may have changed.
     * @return whether it went in; a refused one has said why.
     */
    internal suspend fun send(said: String?, again: Boolean = true, call: (Person) -> Unit): Boolean {
        val to = person ?: return false
        try {
            sent { call(to) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SignedOut) {
            if (person === to) leave()
            return false
        } catch (e: Exception) {
            if (person === to) say((e as? Refused)?.reason ?: "Failed to save.")
            return false
        }
        if (person === to) {
            said?.let(::say)
            if (again) readLogged()
        }
        return true
    }

    // Settings go out one after another, in the order they were touched.
    private val settings = Mutex()
    private var unsaved = 0

    /**
     * Changes a setting: at once on the screen, then at the API. Nothing waits
     * for it, and what is on screen is read again after the last of several.
     */
    private fun change(now: (StartRows) -> StartRows, call: (Person) -> Unit) {
        // An answer on its way was written before this.
        working.remove("rows")?.cancel()
        rows = rows?.let(now)
        unsaved++
        viewModelScope.launch {
            try {
                settings.withLock { send(null, again = false, call) }
            } finally {
                unsaved--
            }
            if (unsaved == 0 && person != null) readLogged()
        }
    }

    fun set(setting: Setting) = change({ it.with(setting) }) { it.set(setting) }

    /** Shows a section in the menu, or hides it. */
    fun show(section: String, on: Boolean) = change({ it.shown(section, on) }) { it.show(section, on) }

    /** The menu's sections, in a new order. */
    fun arrange(sections: List<Section>) = change({ it.copy(sections = sections) }) { it.arrange(sections) }

    /** Reads again what a write may have changed: the rows, and what is on screen. */
    private fun readLogged(vararg also: Ask<*>) {
        readRows()
        for (ask in onScreen.toSet() + also) read(ask)
    }

    fun syncGarmin() {
        val from = person ?: return
        if (sync.syncing) return
        sync = sync.copy(syncing = true, failed = null)
        work(
            "sync", { from.askSync() },
            failed = { e -> sync = sync.copy(syncing = false, failed = (e as? Refused)?.reason ?: "Couldn't ask Garmin · tap to retry") },
        ) { follow(from, it) }
    }

    /** Looks at a running sync until it ends or the app stops waiting. */
    private suspend fun follow(from: Person, asked: SyncRun) {
        val until = System.currentTimeMillis() + GIVE_UP_MS
        while (true) {
            delay(POLL_MS)
            // A look that got no answer is a dropped connection, not a failed
            // sync: the next one asks again.
            val run = try {
                withContext(io) { from.syncRun(asked.id) }
            } catch (e: SignedOut) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            when {
                run?.status == SyncRun.Status.OK -> {
                    sync = SyncState(last = run.finishedAt ?: java.time.Instant.now().toString())
                    readHome()
                    return
                }
                run?.status == SyncRun.Status.FAILED -> {
                    sync = sync.copy(syncing = false, failed = "Garmin sync failed · tap to retry")
                    return
                }
                System.currentTimeMillis() > until -> {
                    sync = sync.copy(syncing = false, failed = "Garmin didn't answer · tap to retry")
                    return
                }
            }
        }
    }

    /** A call off the main thread and what to do with its answer back on it.
     *  Only a session that is over leaves; any other failure is `failed`'s. */
    private fun <T> work(
        kind: Any,
        call: () -> T,
        failed: (Exception) -> Unit = {},
        done: () -> Unit = {},
        then: suspend (T) -> Unit,
    ) = doing(kind, { sent(call) }, failed, done, then)

    private fun <T> doing(
        kind: Any,
        call: suspend () -> T,
        failed: (Exception) -> Unit = {},
        done: () -> Unit = {},
        then: suspend (T) -> Unit,
    ) {
        working[kind]?.cancel()
        working[kind] = viewModelScope.launch {
            try {
                val answer = call()
                done()
                then(answer)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SignedOut) {
                leave()
            } catch (e: Exception) {
                done()
                failed(e)
            }
        }
    }

    companion object {
        const val OTHERS = "others"
        private const val FOLDED = "folded"
        private const val OFFERED = "passkey offered"
        private const val CHECK_EVERY_MS = 5 * 60_000L
        private const val POLL_MS = 4_000L
        private const val GIVE_UP_MS = 3 * 60_000L
    }
}
