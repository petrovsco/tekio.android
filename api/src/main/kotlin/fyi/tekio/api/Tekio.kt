package fyi.tekio.api

import fyi.tekio.client.apis.ConsentApi
import fyi.tekio.client.apis.DefaultApi
import fyi.tekio.client.apis.DefaultApi.LensGetCardioProgress
import fyi.tekio.client.apis.DefaultApi.QualityGetQualityView
import fyi.tekio.client.apis.SignInApi
import fyi.tekio.client.models.Account
import fyi.tekio.client.models.AdaptationsView
import fyi.tekio.client.models.ApiAuthV1AccountPasskeysIdPatchRequest
import fyi.tekio.client.models.ApiAuthV1CodesIdPostRequest
import fyi.tekio.client.models.ApiAuthV1CodesPostRequest
import fyi.tekio.client.models.ApiBodyweightPostRequest
import fyi.tekio.client.models.ApiCardioPostRequest
import fyi.tekio.client.models.ApiConsentHealthPutRequest
import fyi.tekio.client.models.ApiDonationsPostRequest
import fyi.tekio.client.models.ApiMobilityPostRequest
import fyi.tekio.client.models.ApiMobilityPostRequestExercisesInner
import fyi.tekio.client.models.ApiPlansLiftsIdLoggedPutRequest
import fyi.tekio.client.models.ApiPlansLiftsPatchRequest
import fyi.tekio.client.models.ApiPlansLiftsPostRequest
import fyi.tekio.client.models.ApiPlansSessionsPostRequest
import fyi.tekio.client.models.ApiReadinessDateMorningHrvPutRequest
import fyi.tekio.client.models.ApiSaunaPostRequest
import fyi.tekio.client.models.ApiSectionsKeyPatchRequest
import fyi.tekio.client.models.ApiSleepPostRequest
import fyi.tekio.client.models.ApiSportPostRequest
import fyi.tekio.client.models.ApiSportPostRequestNewSport
import fyi.tekio.client.models.ApiWeightsIdPatchRequest
import fyi.tekio.client.models.ApiWeightsPostRequest
import fyi.tekio.client.models.AskFinishViewRequest
import fyi.tekio.client.models.AskOneRepMaxRequest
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
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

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
    private val consent = ConsentApi(base, http)

    val signedIn: Boolean get() = keys.sessionKey != null

    /** The address signed in with, or null when nobody is. */
    val email: String? get() = keys.email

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
        keys.sessionKey = answer.sessionKey ?: throw NoAnswer(IllegalStateException("Signed in with no key."), reached = true)
        keys.email = question.email
        keys.asked = null
    }

    /** What to ask the phone for a passkey with. It names nobody: the passkey
     *  the person picks says who they are. */
    fun askSignInPasskey(): String {
        val asked = answered { Wire.json.parseToJsonElement(byHand("/api/auth/v1/passkey/start") { post(NOTHING) }).jsonObject }
        asked["deviceKey"]?.let { keys.deviceKey = it.jsonPrimitive.content }
        return asked.getValue("options").toString()
    }

    /** Signs this phone in with what the passkey answered. */
    fun answerPasskey(said: String) {
        val answer = answered { Wire.json.parseToJsonElement(byHand("/api/auth/v1/passkey") { post(toSend(said)) }).jsonObject }
        keys.sessionKey = answer["sessionKey"]?.jsonPrimitive?.content ?: throw NoAnswer(IllegalStateException("Signed in with no key."), reached = true)
        // Whose passkey it was is asked before anything else: what the phone
        // keeps for a person is kept under their address.
        try {
            keys.email = account().email
        } catch (e: Exception) {
            forgetSession()
            throw e
        }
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
    override fun cardio(date: String): CardioView = authed { api.getCardioView(date) }
    override fun adaptations(date: String): AdaptationsView = authed { api.getAdaptationsView(date) }
    override fun profile(date: String): ProfileView = authed { api.getProfileView(date) }
    override fun mobility(date: String): MobilityView = authed { api.getMobilityView(date) }
    override fun cardioProgress(lens: CardioProgressView.Lens, filter: String, date: String): CardioProgressView =
        authed { api.getCardioProgress(date, LensGetCardioProgress.entries.first { it.value == lens.value }, filter) }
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
            is Entry.Cardio -> api.apiCardioPost(entry.sent()).id
            is Entry.Sport -> api.apiSportPost(entry.sent()).id
            is Entry.Mobility -> api.apiMobilityPost(entry.sent()).id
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
            is Entry.Cardio -> api.apiCardioIdPut(id, entry.sent())
            is Entry.Sport -> api.apiSportIdPut(id, entry.sent())
            is Entry.Mobility -> api.apiMobilityIdPut(id, entry.sent())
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
            is Entry.Cardio -> api.apiCardioIdDelete(id)
            is Entry.Sport -> api.apiSportIdDelete(id)
            is Entry.Mobility -> api.apiMobilityIdDelete(id)
        }
    }

    override fun week(start: String, date: String): WeekView = authed { api.getWeekView(date, start) }

    override fun addPlan(plan: LiftPlan, superset: String?) {
        authed { api.apiPlansLiftsPost(plan.sent(superset)) }
    }

    override fun editPlan(id: String, plan: LiftPlan, superset: String?, alone: Boolean): Unit = authed {
        // Leaving a superset is said with a null, which the generated client
        // leaves out, so this one body is written by hand.
        if (alone) {
            val body = Wire.json.encodeToJsonElement(plan.sent(null)).jsonObject + ("supersetId" to JsonNull)
            byHand("/api/plans/lifts/$id") { put(JsonObject(body).toBody()) }
        } else api.apiPlansLiftsIdPut(id, plan.sent(superset))
    }

    override fun addPlan(session: PlannedSession) {
        authed { api.apiPlansSessionsPost(session.sent()) }
    }
    override fun editPlan(id: String, session: PlannedSession): Unit = authed { api.apiPlansSessionsIdPut(id, session.sent()) }
    override fun groupPlans(ids: List<String>, superset: String) =
        authed { api.apiPlansLiftsPatch(ApiPlansLiftsPatchRequest(ids, supersetId = UUID.fromString(superset))) }
    override fun movePlans(ids: List<String>, date: String) = authed { api.apiPlansLiftsPatch(ApiPlansLiftsPatchRequest(ids, date = date)) }
    override fun removePlan(plan: Plan) =
        authed { if (plan.kind == PlanKind.Lifts) api.apiPlansLiftsIdDelete(plan.id) else api.apiPlansSessionsIdDelete(plan.id) }
    override fun forgetMissed(day: String) = authed { api.apiPlansMissedDelete(day) }

    override fun planLogged(plan: String, entry: String) = authed { api.apiPlansLiftsIdLoggedPut(plan, ApiPlansLiftsIdLoggedPutRequest(entry)) }

    override fun sessionLogged(plan: String, entry: String) = authed { api.apiPlansSessionsIdLoggedPut(plan, ApiPlansLiftsIdLoggedPutRequest(entry)) }

    // By hand: the generated client leaves a null out, and here it means "take it back".
    override fun set(setting: Setting) {
        authed { byHand("/api/profile") { patch(setting.sent().toBody()) } }
    }

    override fun arrange(sections: List<Section>) = authed { api.apiSectionsPut(sections) }
    override fun show(section: String, on: Boolean) = authed { api.apiSectionsKeyPatch(section, ApiSectionsKeyPatchRequest(on)) }

    override fun morningHrv(ms: Double, date: String) {
        authed { api.apiReadinessDateMorningHrvPut(date, ApiReadinessDateMorningHrvPutRequest(ms)) }
    }

    override fun checkIn(answers: CheckInAnswers, date: String) {
        authed { api.apiReadinessDateCheckInPut(date, answers) }
    }

    // Asked by hand: the answer may be `null`, which the generated client cannot
    // say of a whole answer.
    override fun lastSync(): SyncRun? = authed { Wire.json.decodeFromString(SyncRun.serializer().nullable, byHand("/api/sync/garmin")) }

    /** A call the generated client cannot make; answers its body. */
    private fun byHand(path: String, how: Request.Builder.() -> Unit = {}): String {
        val request = Request.Builder().url(base + path).header("Accept", "application/json").apply(how).build()
        return http.newCall(request).execute().use {
            val body = it.body.string()
            if (!it.isSuccessful) throw said(body, it.code, IllegalStateException("$path answered ${it.code}"))
            body
        }
    }

    override fun askSync(): SyncRun = authed { api.apiSyncGarminPost() }

    override fun syncRun(id: Int): SyncRun = authed { api.apiSyncRunsIdGet(id) }

    override fun healthConsent(): HealthConsent = authed { consent.apiConsentHealthGet() }
    override fun agreeToHealthData(version: String): HealthConsent = authed { consent.apiConsentHealthPut(ApiConsentHealthPutRequest(version)) }
    override fun withdrawHealthConsent() = authed { consent.apiConsentHealthDelete() }

    override fun account(): Account = authed { signIn.apiAuthV1AccountGet() }
    override fun endDevice(id: String) = authed { signIn.apiAuthV1AccountSessionsIdDelete(UUID.fromString(id)) }
    override fun endOtherDevices() = authed { signIn.apiAuthV1AccountSessionsDelete() }

    override fun sendConfirmCode(): String = authed { signIn.apiAuthV1AccountConfirmPost().id }
    override fun confirm(id: String, code: String) =
        authed { signIn.apiAuthV1AccountConfirmIdPost(UUID.fromString(id), ApiAuthV1CodesIdPostRequest(code)) }

    override fun askPasskey(): String = authed { byHand("$PASSKEYS/confirm/start") { post(NOTHING) } }
    override fun confirmWithPasskey(said: String) {
        authed { byHand("$PASSKEYS/confirm") { post(toSend(said)) } }
    }

    override fun askNewPasskey(): String = authed { byHand("$PASSKEYS/start") { post(NOTHING) } }
    override fun addPasskey(made: String) {
        authed { byHand(PASSKEYS) { post(toSend(made)) } }
    }
    override fun renamePasskey(id: String, name: String) =
        authed { signIn.apiAuthV1AccountPasskeysIdPatch(UUID.fromString(id), ApiAuthV1AccountPasskeysIdPatchRequest(name)) }
    override fun removePasskey(id: String) = authed { signIn.apiAuthV1AccountPasskeysIdDelete(UUID.fromString(id)) }

    override fun sendChangeCode(email: String): String =
        authed { signIn.apiAuthV1AccountEmailPost(ApiAuthV1CodesPostRequest(email.trim())).id }
    override fun changeEmail(id: String, code: String, email: String) {
        authed { signIn.apiAuthV1AccountEmailIdPost(UUID.fromString(id), ApiAuthV1CodesIdPostRequest(code)) }
        keys.email = email.trim()
    }

    override fun deleteAccount() {
        authed { signIn.apiAuthV1AccountDelete() }
        forgetSession()
    }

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

private fun JsonObject.toBody() = toString().toRequestBody("application/json".toMediaType())

private const val PASSKEYS = "/api/auth/v1/account/passkeys"
private val NOTHING = ByteArray(0).toRequestBody()

/** What the phone answered for a passkey, as the API takes it: it reads no
 *  extensions, and a field that holds nothing is left out. */
private fun toSend(said: String) =
    JsonObject(Wire.json.parseToJsonElement(said).jsonObject.filled() + ("clientExtensionResults" to JsonObject(emptyMap()))).toBody()

private fun JsonObject.filled(): JsonObject =
    JsonObject(filterValues { it !is JsonNull }.mapValues { (_, v) -> if (v is JsonObject) v.filled() else v })
private fun Entry.Lift.sent() = ApiWeightsPostRequest(
    date, exercise, sets, supersetId?.let(UUID::fromString),
    pattern?.let { p -> ApiWeightsPostRequest.Pattern.entries.first { it.value == p.value } },
)
private fun LiftPlan.sent(superset: String?) = ApiPlansLiftsPostRequest(date, exercise, targets, superset?.let(UUID::fromString))
private fun PlannedSession.sent() = ApiPlansSessionsPostRequest(
    date, ApiPlansSessionsPostRequest.Kind.entries.first { it.value == kind.value }, name, duration, distance,
    format?.let { f -> ApiPlansSessionsPostRequest.Format.entries.first { it.value == f.value } }, boutSeconds, stretches, notes,
)
private fun Entry.Bout.sent() = ApiSaunaPostRequest(date, minutes, tempC, notes)
private fun Entry.Sleep.sent() = ApiSleepPostRequest(date, hours, quality, notes)
private fun Entry.Weight.sent() = ApiBodyweightPostRequest(date, kg)
private fun Entry.Cardio.sent() = ApiCardioPostRequest(
    date, ApiCardioPostRequest.Type.entries.first { it.value == type.value }, minutes, km, avgHr, notes,
    format?.let { f -> ApiCardioPostRequest.Format.entries.first { it.value == f.value } }, boutSeconds,
)
private fun Entry.Sport.sent() = ApiSportPostRequest(
    date, sport, withTrainer, quality, notes, minutes, avgHr, competitors,
    result?.let { r -> ApiSportPostRequest.Result.entries.first { it.value == r.value } }, teammates,
    newSport?.let { ApiSportPostRequestNewSport(it.hasCompetitor, it.hasTeammate) },
)
private fun Entry.Mobility.sent() = ApiMobilityPostRequest(
    date, stretches.map { ApiMobilityPostRequestExercisesInner(it.name, it.minutes, it.notes, it.muscles.ifEmpty { null }) },
)
private fun Entry.Donation.sent() =
    ApiDonationsPostRequest(date, ApiDonationsPostRequest.Type.entries.first { it.value == type.value }, notes)

/** A header holds plain ASCII; a phone's name may not. */
private fun asHeader(name: String): String =
    name.filter { it in ' '..'~' }.trim().take(60).ifEmpty { "A phone" }
