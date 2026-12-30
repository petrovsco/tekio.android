package fyi.tekio.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fyi.tekio.api.AskedCode
import fyi.tekio.api.Days
import fyi.tekio.api.Reads
import fyi.tekio.api.Refused
import fyi.tekio.api.SignInProblem
import fyi.tekio.api.SignedOut
import fyi.tekio.api.Tekio
import fyi.tekio.api.signInProblem
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.SyncRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's screens. The first four are the bottom bar's, in its order; the
 *  rest are behind More. */
enum class Tab(val title: String) {
    Home("Home"), Weights("Weights"), Cardio("Cardio"), Mobility("Mobility"),
    Adaptations("Adaptations"), Profile("Profile"), Settings("Settings"),
}

/** The sign-in screen: an address, then the code sent to it. */
data class SignInState(
    val asked: AskedCode? = null,
    val busy: Busy? = null,
    val problem: SignInProblem? = null,
) {
    enum class Busy { Sending, Checking }
}

/** A sheet over Home: what a tap there reveals, and the read that prints it. */
sealed class Sheet<T : Any>(internal val read: (Reads) -> T) {
    data object Readiness : Sheet<ReadinessView>({ it.readiness() })
    data class Muscle(val name: String) : Sheet<MuscleView>({ it.muscle(name) })
    data class Quality(val quality: QualityView.Quality, val name: String) : Sheet<QualityView>({ it.quality(quality) })
}

/** A sheet's view as last read; `failed` only when there is none to show. */
data class Viewed<out T : Any>(val view: T? = null, val failed: Boolean = false)

/** The line that says when Garmin last reached Tekiō (RFC 0110). */
data class SyncState(val last: String? = null, val syncing: Boolean = false, val failed: String? = null)

/**
 * What the app shows, and the calls behind it.
 *
 * @param sample a test build's sample data, to look around without an account.
 */
class AppModel(
    private val tekio: Tekio,
    private val sample: Reads? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** Where the reads come from; null shows the sign-in screen. */
    private var reads: Reads? by mutableStateOf(if (tekio.signedIn) tekio else null)
    val signedIn: Boolean get() = reads != null
    val hasSample: Boolean get() = sample != null
    val email: String? get() = reads?.email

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
    var sheet by mutableStateOf<Sheet<*>?>(null)
        private set
    private val views = mutableStateMapOf<Sheet<*>, Viewed<*>>()

    fun go(to: Tab) {
        tab = to
        sheet = null
        if (to == Tab.Home) readHome()
    }

    fun toastSeen() {
        toast = null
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
                signIn = signIn.copy(busy = null, problem = signInProblem(e))
            }
        }
    }

    private fun enter(to: Reads) {
        reads = to
        tab = Tab.Home
        opened()
    }

    fun signOut() {
        if (signingOut) return
        signingOut = true
        viewModelScope.launch {
            try {
                if (reads === tekio) withContext(io) { tekio.signOut() }
                leave()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast = "Could not sign out. Check your connection and try again."
            } finally {
                signingOut = false
            }
        }
    }

    /** Nobody is signed in any more: none of their rows stay in memory. */
    private fun leave() {
        working.forEach { it.cancel() }
        working.clear()
        reads = null
        home = null
        sheet = null
        views.clear()
        homeFailed = false
        homeReading = false
        sync = SyncState()
    }

    // ── Reading ───────────────────────────────────────────────────────────

    private val working = mutableListOf<Job>()
    private var checkedAt = 0L

    /** The app came to the front: the day may have turned, or something was
     *  logged elsewhere meanwhile. */
    fun opened() {
        val from = reads ?: return
        if (home?.date != Days.today() && from === tekio) {
            home = null
            views.clear()
        }
        readHome()
        work({ from.lastSync() }) { run -> run?.finishedAt?.let { sync = sync.copy(last = it) } }
        if (from === tekio && System.currentTimeMillis() - checkedAt > CHECK_EVERY_MS) {
            checkedAt = System.currentTimeMillis()
            work({ tekio.renewIfDue() }) {}
        }
    }

    fun readHome() {
        val from = reads ?: return
        if (homeReading) return
        homeReading = true
        work({ from.home() }, failed = { homeFailed = true }, done = { homeReading = false }) {
            home = it
            homeFailed = false
            // Asked for while Home shows, so that its sheet opens on it.
            if (viewed(Sheet.Readiness).view == null) read(Sheet.Readiness)
        }
    }

    /** What a sheet has to show: the last answer stays while a new one is on
     *  its way. */
    @Suppress("UNCHECKED_CAST") // A sheet's own read is all that is kept under it.
    fun <T : Any> viewed(sheet: Sheet<T>): Viewed<T> = (views[sheet] ?: Viewed<T>()) as Viewed<T>

    fun open(to: Sheet<*>) {
        sheet = to
        read(to)
    }

    fun closeSheet() {
        sheet = null
    }

    fun <T : Any> read(sheet: Sheet<T>) {
        val from = reads ?: return
        if (viewed(sheet).failed) views[sheet] = Viewed<T>()
        work({ sheet.read(from) }, failed = { if (viewed(sheet).view == null) views[sheet] = Viewed<T>(failed = true) }) {
            views[sheet] = Viewed(it)
        }
    }

    fun syncGarmin() {
        val from = reads ?: return
        if (sync.syncing) return
        sync = sync.copy(syncing = true, failed = null)
        work(
            { from.askSync() },
            failed = { e -> sync = sync.copy(syncing = false, failed = (e as? Refused)?.reason ?: "Couldn't ask Garmin · tap to retry") },
        ) { follow(from, it) }
    }

    /** Looks at a running sync until it ends or the app stops waiting. */
    private suspend fun follow(from: Reads, asked: SyncRun) {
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
        call: () -> T,
        failed: (Exception) -> Unit = {},
        done: () -> Unit = {},
        then: suspend (T) -> Unit,
    ) {
        working.removeAll { it.isCompleted }
        working += viewModelScope.launch {
            try {
                val answer = withContext(io) { call() }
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

    private companion object {
        const val CHECK_EVERY_MS = 5 * 60_000L
        const val POLL_MS = 4_000L
        const val GIVE_UP_MS = 3 * 60_000L
    }
}
