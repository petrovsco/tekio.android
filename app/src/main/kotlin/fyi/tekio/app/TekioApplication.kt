package fyi.tekio.app

import android.app.Application
import android.os.Build
import fyi.tekio.api.Tekio

/** Holds the one door to the API for the whole app. */
class TekioApplication : Application() {
    val tekio: Tekio by lazy { Tekio(BuildConfig.API_URL, SealedKeyStore(this), deviceName()) }

    /** The log form's draft, in the app's own private storage. */
    val drafts: DraftStore by lazy {
        object : DraftStore {
            private val kept = getSharedPreferences("log-form", MODE_PRIVATE)
            override fun read(): String? = kept.getString("draft", null)
            override fun write(draft: String?) = kept.edit().putString("draft", draft).apply()
        }
    }

    /** "Google Pixel 9", as the list of signed-in devices prints it. */
    private fun deviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
    }
}
