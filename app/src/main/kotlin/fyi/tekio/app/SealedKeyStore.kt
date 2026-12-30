package fyi.tekio.app

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import fyi.tekio.api.AskedCode
import fyi.tekio.api.KeyStore
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The sign-in's keys in the app's private storage, each sealed with a key that
 * never leaves the phone's Keystore: a copy of the files opens nothing.
 *
 * Every write is on disk before the call returns (`commit`, not `apply`),
 * because a renewed key has to be kept before it is first used.
 */
class SealedKeyStore(context: Context) : KeyStore {
    private val prefs: SharedPreferences = context.getSharedPreferences("sign-in", Context.MODE_PRIVATE)
    private val seal = Seal()

    override var sessionKey: String? by Sealed("session")
    override var deviceKey: String? by Sealed("device")
    override var email: String? by Sealed("email")
    private var askedFor: String? by Sealed("asked")

    override var asked: AskedCode?
        get() = askedFor?.split('\n', limit = 3)?.takeIf { it.size == 3 }?.let { (id, at, email) -> AskedCode(id, email, at.toLong()) }
        set(value) {
            askedFor = value?.let { "${it.id}\n${it.at}\n${it.email}" }
        }

    private inner class Sealed(private val name: String) {
        // Read once: the Keystore is slow, and every call to the API asks.
        private var known: String? = null
        private var read = false

        @Synchronized operator fun getValue(owner: Any?, property: Any?): String? {
            if (!read) {
                known = prefs.getString(name, null)?.let(seal::open)
                read = true
            }
            return known
        }

        @Synchronized operator fun setValue(owner: Any?, property: Any?, value: String?) {
            prefs.edit().apply { if (value == null) remove(name) else putString(name, seal.close(value)) }.commit()
            known = value
            read = true
        }
    }
}

private class Seal {
    private val key: SecretKey by lazy {
        val store = java.security.KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    fun close(text: String): String {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** Null for what this phone can no longer open: the person signs in again. */
    fun open(sealed: String): String? = try {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV_BYTES)) }
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "sign-in"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
