package fyi.tekio.app

import android.app.Application
import android.os.Build
import fyi.tekio.api.Tekio

/** Holds the one door to the API for the whole app. */
class TekioApplication : Application() {
    val tekio: Tekio by lazy { Tekio(BuildConfig.API_URL, SealedKeyStore(this), deviceName()) }

    val passkeys: PhonePasskeys by lazy { PhonePasskeys(this) }

    /** The log form's draft and what is folded, in the app's own private storage. */
    val store: DeviceStore by lazy {
        object : DeviceStore {
            private val kept = getSharedPreferences("kept", MODE_PRIVATE)
            override fun read(name: String): String? = kept.getString(name, null)
            override fun write(name: String, value: String?) = kept.edit().putString(name, value).apply()
        }
    }

    /** "Google Pixel 9", as the list of signed-in devices prints it. */
    private fun deviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
    }
}
