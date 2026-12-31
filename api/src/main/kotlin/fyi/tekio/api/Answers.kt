package fyi.tekio.api

import fyi.tekio.client.infrastructure.ClientError
import fyi.tekio.client.infrastructure.ClientException
import fyi.tekio.client.infrastructure.ServerError
import fyi.tekio.client.infrastructure.ServerException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/** The session is over, or never began: the app shows the sign-in screen. */
class SignedOut : Exception("Signed out.")

/** The API refused a call for what it held, and said why. */
class Refused(
    /** The reason in the API's own words, ready to print for a refused entry. */
    val reason: String,
    /** What the app does something about: the sign-in's reasons, which it puts
     *  in its own words, and [CONSENT_NEEDED]. */
    val code: String? = null,
    val triesLeft: Int? = null,
    val waitSeconds: Int? = null,
) : Exception(reason)

/** The [Refused.code] of a write that holds health data nobody agreed to keep yet. */
const val CONSENT_NEEDED = "CONSENT_NEEDED"

/** Nothing came back that says yes or no: no connection, a timeout, or a server
 *  in trouble. It says nothing about the session, which stands. */
class NoAnswer(
    cause: Throwable,
    /** The server was there, so the person's connection is not what to check. */
    val reached: Boolean = false,
) : Exception("No answer from the server.", cause)

/** Runs a call and turns every way it can fail into one of the three above. */
internal fun <T> answered(call: () -> T): T = try {
    call()
} catch (e: ClientException) {
    throw said((e.response as? ClientError<*>)?.body, e.statusCode, e)
} catch (e: ServerException) {
    throw said((e.response as? ServerError<*>)?.body, e.statusCode, e)
} catch (e: IOException) {
    throw NoAnswer(e)
} catch (e: SerializationException) {
    // An answer this version cannot read is no answer either.
    throw NoAnswer(e, reached = true)
}

/** What an answer that is no success means. */
internal fun said(body: Any?, status: Int, e: Exception): Exception {
    val json = (body as? String)?.let {
        runCatching { Wire.json.parseToJsonElement(it) as? JsonObject }.getOrNull()
    }
    val code = json?.get("code")?.jsonPrimitive?.contentOrNull
    return when {
        // The one answer that ends a session. Any other 401 is a fault, and a
        // fault must never sign anybody out.
        code == "SIGNED_OUT" -> SignedOut()
        code == "UNAVAILABLE" || (status >= 500 && code == null) -> NoAnswer(e, reached = true)
        else -> Refused(
            json?.get("error")?.jsonPrimitive?.contentOrNull ?: "Something went wrong.",
            code,
            json?.get("triesLeft")?.jsonPrimitive?.intOrNull,
            json?.get("waitSeconds")?.jsonPrimitive?.intOrNull,
        )
    }
}
