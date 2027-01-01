package fyi.tekio.app

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.os.Build
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.DomError
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import fyi.tekio.api.PasskeyFault
import fyi.tekio.api.PasskeyFault.Why

/**
 * The phone's own window for passkeys (RFC 0119): a finger, a face or the screen
 * lock in place of a code. It takes the API's question and gives the answer, both
 * as they are. Closing it is no fault and answers null; anything else that goes
 * wrong is a [PasskeyFault].
 */
interface Passkeys {
    /** Whether this build of the app can use one on this phone. */
    val work: Boolean

    /** Whether this phone can make one right now, which takes a screen lock. */
    val ready: Boolean
    suspend fun use(question: String): String?
    suspend fun make(question: String): String?
}

/** Android's Credential Manager, which asks over the screen in `window`. */
class PhonePasskeys(private val app: Application) : Passkeys {
    var window: Activity? = null
    private val manager by lazy { CredentialManager.create(app) }

    // A passkey is tekio.fyi's, and Android hands it only to an app whose key
    // that address names. Passkeys came with Android 9.
    override val work get() = BuildConfig.PASSKEYS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    override val ready get() = work && app.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override suspend fun use(question: String): String? = try {
        val asked = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(question)))
        (manager.getCredential(over(), asked).credential as PublicKeyCredential).authenticationResponseJson
    } catch (_: GetCredentialCancellationException) {
        null
    } catch (e: GetCredentialException) {
        throw PasskeyFault(if (e is NoCredentialException) Why.HasNone else why((e as? GetPublicKeyCredentialDomException)?.domError), e)
    }

    override suspend fun make(question: String): String? = try {
        (manager.createCredential(over(), CreatePublicKeyCredentialRequest(question)) as CreatePublicKeyCredentialResponse).registrationResponseJson
    } catch (_: CreateCredentialCancellationException) {
        null
    } catch (e: CreateCredentialException) {
        throw PasskeyFault(why((e as? CreatePublicKeyCredentialDomException)?.domError), e)
    }

    private fun over() = window ?: throw PasskeyFault(Why.Other)

    private fun why(error: DomError?) = when (error) {
        is InvalidStateError -> Why.HasOne
        is SecurityError -> Why.NotThisApp
        else -> Why.Other
    }
}
