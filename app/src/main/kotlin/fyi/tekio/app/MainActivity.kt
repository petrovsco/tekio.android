package fyi.tekio.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import fyi.tekio.app.ui.App

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels {
        viewModelFactory { initializer { (application as TekioApplication).run { AppModel(tekio, passkeys, samplePerson(this), store) } } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as TekioApplication).passkeys.window = this
        // Paper in light and dark alike (SIGNAL has no dark theme yet), so the
        // bars keep dark icons whatever the system theme.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { App(model) }
    }

    override fun onResume() {
        super.onResume()
        model.opened()
    }

    override fun onDestroy() {
        (application as TekioApplication).passkeys.run { if (window === this@MainActivity) window = null }
        super.onDestroy()
    }
}
