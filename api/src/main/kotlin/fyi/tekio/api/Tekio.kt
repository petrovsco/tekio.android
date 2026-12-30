package fyi.tekio.api

import fyi.tekio.client.apis.DefaultApi
import fyi.tekio.client.apis.DefaultApi.QualityGetQualityView
import fyi.tekio.client.apis.SignInApi
import fyi.tekio.client.models.ApiAuthV1CodesIdPostRequest
import fyi.tekio.client.models.ApiAuthV1CodesPostRequest
import fyi.tekio.client.models.ApiBodyweightPostRequest
import fyi.tekio.client.models.ApiDonationsPostRequest
import fyi.tekio.client.models.ApiPlansLiftsIdLoggedPutRequest
import fyi.tekio.client.models.ApiReadinessDateMorningHrvPutRequest
import fyi.tekio.client.models.ApiSaunaPostRequest
import fyi.tekio.client.models.ApiSleepPostRequest
import fyi.tekio.client.models.ApiWeightsIdPatchRequest
import fyi.tekio.client.models.ApiWeightsPostRequest
import fyi.tekio.client.models.AskFinishViewRequest
import fyi.tekio.client.models.AskOneRepMaxRequest
import fyi.tekio.client.models.CheckInAnswers
import fyi.tekio.client.models.FinishView
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.LiftView
import fyi.tekio.client.models.LiftsView
import fyi.tekio.client.models.MuscleLiftsView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.models.OneRepMax
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.SyncRun
import fyi.tekio.client.models.WeightsView
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.builtins.nullable
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The app's one door to the API (RFC 0096). Every read the app draws comes
 * from here as the API computed it: nothing is worked out on the phone.
 * Calls block, so the app makes them off the main thread, and each fails as
 * [SignedOut], [Refused] or [NoAnswer] and nothing else.
 *
 * @param baseUrl the API's address, such as `https://stg-api.tekio.fyi/`.
 * @param deviceName what the list of signed-in devices calls this phone.
 */
class Tekio(
    baseUrl: String,
    private val keys: KeyStore,
    private val deviceName: String,
    client: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build(),
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : Person {
    private val http = client.newBuilder().addInterceptor(Interceptor { chain ->
        val request = chain.request().newBuilder()
        keys.sessionKey?.let { request.header("Authorization", "Bearer $it") }
        if (chain.request().url.encodedPath.startsWith("/api/auth/")) {
            keys.deviceKey?.let { request.header("X-Device-Key", it) }
            request.header("X-Device-Name", asHeader(deviceName))
        }
        chain.proceed(request.build())
    }).build()
    init { Wire.json }
    private val base = baseUrl.trimEnd('/')
    private val api = DefaultApi(base, http)
    private val signIn = SignInApi(base, http)

    val signedIn: Boolean get() = keys.sessionKey != null
    override val email: String? get() = keys.email

    /** The code still waiting for an answer, or null once it is too old. */
    val asked: AskedCode? get() = keys.asked?.takeIf { clock() - it.at < AskedCode.LIVES }

    /** Emails an 8-digit code. The answer is the same whether or not the
     *  address has an account. */
    fun sendCode(email: String): AskedCode {
        val address = email.trim()
        val sent = answered { signIn.apiAuthV1CodesPost(ApiAuthV1CodesPostRequest(address)) }
        sent.deviceKey?.let { keys.deviceKey = it }
        return AskedCode(sent.id, address, clock()).also { keys.asked = it }
    }

    /** Signs this phone in with the code, and opens the account the first time. */
    fun answerCode(code: String) {
        val question = keys.asked ?: throw Refused("That code no longer works.", "CODE_ENDED")
        val answer = answered { signIn.apiAuthV1CodesIdPost(UUID.fromString(question.id), ApiAuthV1CodesIdPostRequest(code)) }
        keys.sessionKey = answer.sessionKey ?: throw NoAnswer(IllegalStateException("Signed in with no key."))
        keys.email = question.email
        keys.asked = null
    }

    /** Forgets the code that was asked for, to start from another address. */
    fun forgetCode() {
        keys.asked = null
    }

    /**
     * Ends the session, on the server first: a key that is only forgotten here
     * would go on working. With no answer the person stays signed in and is told.
     */
    fun signOut() {
        try {
            answered { signIn.apiAuthV1SessionDelete() }
        } catch (_: SignedOut) {
            // Ended already, which is what was asked for.
        }
        forgetSession()
    }

    private val renewing = Any()

    /**
     * Takes a new key when one is due, which the API says, once a day. The new
     * key is kept before its first use: the old one works until then, so a phone
     * that loses power in between is not signed out.
     */
    fun renewIfDue() = synchronized(renewing) {
        authed {
            if (signIn.apiAuthV1SessionGet().renewalDue) {
                signIn.apiAuthV1SessionRenewPost().sessionKey?.let { keys.sessionKey = it }
            }
        }
    }

    override fun home(date: String, lastNight: String): HomeView = authed { api.getHomeView(date, lastNight) }

    override fun readiness(date: String): ReadinessView = authed { api.getReadinessView(date) }

    override fun muscle(name: String, date: String): MuscleView = authed { api.getMuscleView(date, name) }

    override fun quality(quality: QualityView.Quality, date: String): QualityView =
        authed { api.getQualityView(date, QualityGetQualityView.entries.first { it.value == quality.value }) }

    override fun lifts(date: String): LiftsView = authed { api.getLiftsView(date) }
    override fun muscleLifts(name: String, date: String): MuscleLiftsView = authed { api.getMuscleLiftsView(date, name) }

    override fun weights(date: String): WeightsView = authed { api.getWeightsView(date) }
    override fun lift(exercise: String, entry: String?, date: String): LiftView = authed { api.getLiftView(date, exercise, entry) }
    override fun oneRepMax(sets: List<LiftSet>): OneRepMax? = authed { api.askOneRepMax(AskOneRepMaxRequest(sets)).oneRepMax }
    override fun finish(lifts: List<FinishLift>, date: String): FinishView = authed { api.askFinishView(AskFinishViewRequest(date, lifts)) }

    override fun rows(): StartRows = authed { api.apiStartGet() }

    override fun add(entry: Entry): String = authed {
        when (entry) {
            is Entry.Lift -> api.apiWeightsPost(entry.sent()).entry.id
            is Entry.Bout -> if (entry.kind == Entry.Bout.Kind.Sauna) api.apiSaunaPost(entry.sent()).id else api.apiColdPost(entry.sent()).id
            is Entry.Sleep -> api.apiSleepPost(entry.sent()).id
            is Entry.Weight -> api.apiBodyweightPost(entry.sent()).id
            is Entry.Donation -> api.apiDonationsPost(entry.sent()).id
        }
    }

    override fun edit(id: String, entry: Entry): Unit = authed {
        when (entry) {
            // A logged lift keeps its exercise: only its sets and its day change.
            is Entry.Lift -> api.apiWeightsIdPatch(id, ApiWeightsIdPatchRequest(entry.sets, entry.date))
            is Entry.Bout -> if (entry.kind == Entry.Bout.Kind.Sauna) api.apiSaunaIdPut(id, entry.sent()) else api.apiColdIdPut(id, entry.sent())
            is Entry.Sleep -> api.apiSleepIdPut(id, entry.sent())
            is Entry.Weight -> api.apiBodyweightIdPut(id, entry.sent())
            is Entry.Donation -> api.apiDonationsIdPut(id, entry.sent())
        }
    }

    override fun remove(logged: Logged<*>): Unit = authed {
        val id = logged.id
        when (val entry = logged.entry) {
            is Entry.Lift -> api.apiWeightsIdDelete(id)
            is Entry.Bout -> if (entry.kind == Entry.Bout.Kind.Sauna) api.apiSaunaIdDelete(id) else api.apiColdIdDelete(id)
            is Entry.Sleep -> api.apiSleepIdDelete(id)
            is Entry.Weight -> api.apiBodyweightIdDelete(id)
            is Entry.Donation -> api.apiDonationsIdDelete(id)
        }
    }

    override fun planLogged(plan: String, entry: String) = authed { api.apiPlansLiftsIdLoggedPut(plan, ApiPlansLiftsIdLoggedPutRequest(entry)) }

    override fun morningHrv(ms: Double, date: String) {
        authed { api.apiReadinessDateMorningHrvPut(date, ApiReadinessDateMorningHrvPutRequest(ms)) }
    }

    override fun checkIn(answers: CheckInAnswers, date: String) {
        authed { api.apiReadinessDateCheckInPut(date, answers) }
    }

    // Asked by hand: the answer may be `null`, which the generated client cannot
    // say of a whole answer.
    override fun lastSync(): SyncRun? = authed {
        val request = Request.Builder().url("$base/api/sync/garmin").header("Accept", "application/json").build()
        http.newCall(request).execute().use {
            val body = it.body.string()
            if (!it.isSuccessful) throw said(body, it.code, IllegalStateException("/api/sync/garmin answered ${it.code}"))
            Wire.json.decodeFromString(SyncRun.serializer().nullable, body)
        }
    }

    override fun askSync(): SyncRun = authed { api.apiSyncGarminPost() }

    override fun syncRun(id: Int): SyncRun = authed { api.apiSyncRunsIdGet(id) }

    /** Runs a call as the signed-in person. */
    private fun <T> authed(call: () -> T): T {
        val with = keys.sessionKey ?: throw SignedOut()
        return try {
            answered(call)
        } catch (over: SignedOut) {
            // The key was renewed while this call was on its way: the old one
            // stopped working, the session did not.
            if (keys.sessionKey != null && keys.sessionKey != with) answered(call)
            else throw over.also { forgetSession() }
        }
    }

    private fun forgetSession() {
        keys.sessionKey = null
        keys.email = null
    }
}

private fun Entry.Lift.sent() = ApiWeightsPostRequest(
    date, exercise, sets, supersetId?.let(UUID::fromString),
    pattern?.let { p -> ApiWeightsPostRequest.Pattern.entries.first { it.value == p.value } },
)
private fun Entry.Bout.sent() = ApiSaunaPostRequest(date, minutes, tempC, notes)
private fun Entry.Sleep.sent() = ApiSleepPostRequest(date, hours, quality, notes)
private fun Entry.Weight.sent() = ApiBodyweightPostRequest(date, kg)
private fun Entry.Donation.sent() =
    ApiDonationsPostRequest(date, ApiDonationsPostRequest.Type.entries.first { it.value == type.value }, notes)

/** A header holds plain ASCII; a phone's name may not. */
private fun asHeader(name: String): String =
    name.filter { it in ' '..'~' }.trim().take(60).ifEmpty { "A phone" }
