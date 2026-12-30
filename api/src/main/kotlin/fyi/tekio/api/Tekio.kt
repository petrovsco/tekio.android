package fyi.tekio.api

import fyi.tekio.client.apis.DefaultApi
import fyi.tekio.client.apis.SignInApi
import fyi.tekio.client.models.ApiAuthV1CodesIdPostRequest
import fyi.tekio.client.models.ApiAuthV1CodesPostRequest
import fyi.tekio.client.infrastructure.Serializer
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.MuscleView
import fyi.tekio.client.apis.DefaultApi.QualityGetQualityView
import fyi.tekio.client.models.QualityView
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.SyncRun
import kotlinx.serialization.builtins.nullable
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID
import java.util.concurrent.TimeUnit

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
) : Reads {
    private val http = client.newBuilder().addInterceptor(Interceptor { chain ->
        val request = chain.request().newBuilder()
        keys.sessionKey?.let { request.header("Authorization", "Bearer $it") }
        if (chain.request().url.encodedPath.startsWith("/api/auth/")) {
            keys.deviceKey?.let { request.header("X-Device-Key", it) }
            request.header("X-Device-Name", asHeader(deviceName))
        }
        chain.proceed(request.build())
    }).build()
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

    // Asked by hand: the answer may be `null`, which the generated client cannot
    // say of a whole answer.
    override fun lastSync(): SyncRun? = authed {
        val request = Request.Builder().url("$base/api/sync/garmin").header("Accept", "application/json").build()
        http.newCall(request).execute().use {
            val body = it.body.string()
            if (!it.isSuccessful) throw said(body, it.code, IllegalStateException("/api/sync/garmin answered ${it.code}"))
            Serializer.kotlinxSerializationJson.decodeFromString(SyncRun.serializer().nullable, body)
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

/** A header holds plain ASCII; a phone's name may not. */
private fun asHeader(name: String): String =
    name.filter { it in ' '..'~' }.trim().take(60).ifEmpty { "A phone" }
