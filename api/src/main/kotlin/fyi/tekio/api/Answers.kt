package fyi.tekio.api

import fyi.tekio.client.infrastructure.ClientError
import fyi.tekio.client.infrastructure.ClientException
import fyi.tekio.client.infrastructure.Serializer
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
    /** The sign-in's reason, which the app puts in its own words. */
    val code: String? = null,
    val triesLeft: Int? = null,
    val waitSeconds: Int? = null,
) : Exception(reason)

/** Nothing came back that says yes or no: no connection, a timeout, or a server
 *  in trouble. It says nothing about the session, which stands. */
class NoAnswer(cause: Throwable) : Exception("No answer from the server.", cause)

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
    throw NoAnswer(e)
}

/** What an answer that is no success means. */
internal fun said(body: Any?, status: Int, e: Exception): Exception {
    val json = (body as? String)?.let {
        runCatching { Serializer.kotlinxSerializationJson.parseToJsonElement(it) as? JsonObject }.getOrNull()
    }
    val code = json?.get("code")?.jsonPrimitive?.contentOrNull
    return when {
        // The one answer that ends a session. Any other 401 is a fault, and a
        // fault must never sign anybody out.
        code == "SIGNED_OUT" -> SignedOut()
        code == "UNAVAILABLE" || (status >= 500 && code == null) -> NoAnswer(e)
        else -> Refused(
            json?.get("error")?.jsonPrimitive?.contentOrNull ?: "Something went wrong.",
            code,
            json?.get("triesLeft")?.jsonPrimitive?.intOrNull,
            json?.get("waitSeconds")?.jsonPrimitive?.intOrNull,
        )
    }
}
