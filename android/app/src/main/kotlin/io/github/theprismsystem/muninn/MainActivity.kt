package io.github.theprismsystem.muninn

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.theprismsystem.muninn.app.MuninnViewModel
import io.github.theprismsystem.muninn.app.SampleSources
import io.github.theprismsystem.muninn.app.SharedPrefsSettings
import io.github.theprismsystem.muninn.app.detectGroup
import io.github.theprismsystem.muninn.data.DATA_URL
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.UrlConnectionFetcher
import io.github.theprismsystem.muninn.ui.screens.MuninnApp
import io.github.theprismsystem.muninn.ui.theme.MuninnTheme
import java.io.File
import java.time.Clock
import java.time.ZoneId

/** Builds the app's parts and shows the top screen full screen, as a handheld game would. */
@DeviceOnly
class MainActivity : ComponentActivity() {
    private val model: MuninnViewModel by viewModels {
        viewModelFactory {
            initializer {
                MuninnViewModel(
                    live =
                        LiveSource(
                            UrlConnectionFetcher(),
                            File(noBackupFilesDir, "results"),
                            DATA_URL,
                            Clock.systemUTC(),
                        ),
                    sample = SampleSources.of(applicationContext),
                    settings = SharedPrefsSettings(applicationContext),
                    detected = detectGroup(Build.SOC_MODEL),
                    zone = ZoneId.systemDefault(),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MuninnTheme {
                val state by model.state.collectAsStateWithLifecycle()
                MuninnApp(state, model::act, ZoneId.systemDefault())
            }
        }
    }
}
