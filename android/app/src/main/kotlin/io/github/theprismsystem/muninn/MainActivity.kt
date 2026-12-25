package io.github.theprismsystem.muninn

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.KeyGate
import io.github.theprismsystem.muninn.app.MuninnViewModel
import io.github.theprismsystem.muninn.app.ResultsEnv
import io.github.theprismsystem.muninn.app.SampleSources
import io.github.theprismsystem.muninn.app.Screen
import io.github.theprismsystem.muninn.app.SessionEnv
import io.github.theprismsystem.muninn.app.SessionViewModel
import io.github.theprismsystem.muninn.app.SharedPrefsSettings
import io.github.theprismsystem.muninn.app.bottomDisplay
import io.github.theprismsystem.muninn.app.canHoldPresentation
import io.github.theprismsystem.muninn.app.detectGroup
import io.github.theprismsystem.muninn.app.probeCapture
import io.github.theprismsystem.muninn.app.routeSessionKey
import io.github.theprismsystem.muninn.app.top
import io.github.theprismsystem.muninn.benchmark.BenchConnection
import io.github.theprismsystem.muninn.benchmark.BenchStatus
import io.github.theprismsystem.muninn.benchmark.WORK_OVERRIDE_FILE
import io.github.theprismsystem.muninn.benchmark.benchmarkVisits
import io.github.theprismsystem.muninn.capture.AndroidShizuku
import io.github.theprismsystem.muninn.capture.ShizukuStatus
import io.github.theprismsystem.muninn.data.DATA_URL
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.UrlConnectionFetcher
import io.github.theprismsystem.muninn.device.AndroidClusterTune
import io.github.theprismsystem.muninn.device.AndroidDeviceFacts
import io.github.theprismsystem.muninn.device.AndroidDeviceReader
import io.github.theprismsystem.muninn.device.AndroidInstalledApps
import io.github.theprismsystem.muninn.device.AndroidSystemSettings
import io.github.theprismsystem.muninn.device.BuildReport
import io.github.theprismsystem.muninn.device.DebugProperty
import io.github.theprismsystem.muninn.device.DeviceSettingsReader
import io.github.theprismsystem.muninn.device.ShellGameLibrary
import io.github.theprismsystem.muninn.recording.AndroidRunControl
import io.github.theprismsystem.muninn.recording.BenchmarkService
import io.github.theprismsystem.muninn.recording.Recorders
import io.github.theprismsystem.muninn.session.SessionStore
import io.github.theprismsystem.muninn.submit.ApiClient
import io.github.theprismsystem.muninn.submit.Identity
import io.github.theprismsystem.muninn.submit.KeystoreSigner
import io.github.theprismsystem.muninn.submit.Outbox
import io.github.theprismsystem.muninn.ui.screens.BenchTools
import io.github.theprismsystem.muninn.ui.screens.BottomScreen
import io.github.theprismsystem.muninn.ui.screens.CaptureTools
import io.github.theprismsystem.muninn.ui.screens.DebugTools
import io.github.theprismsystem.muninn.ui.screens.MuninnApp
import io.github.theprismsystem.muninn.ui.theme.MuninnTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

/** Shizuku's own app, which "Open Shizuku" starts. */
private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** Builds the app's parts and shows the top screen full screen, as a handheld game would. */
@DeviceOnly
class MainActivity : ComponentActivity() {
    /** One cache for both view models, so its refresh lock covers them both. */
    private val live by lazy {
        LiveSource(UrlConnectionFetcher(), File(noBackupFilesDir, "results"), DATA_URL, Clock.systemUTC())
    }
    private val sessionStore by lazy { SessionStore(File(noBackupFilesDir, "session")) }
    private val facts by lazy { AndroidDeviceFacts(applicationContext, readDebugSoc = BuildConfig.DEBUG) }

    private val model: MuninnViewModel by viewModels {
        viewModelFactory {
            initializer {
                MuninnViewModel(
                    live = live,
                    sample = SampleSources.of(applicationContext),
                    settings = SharedPrefsSettings(applicationContext),
                    detected = detectGroup(Build.SOC_MODEL),
                    env = ResultsEnv(zone, saved = createSavedStateHandle()),
                ).apply { if (sessionStore.saved()) act(Action.ResumeSession) }
            }
        }
    }

    private val sessions: SessionViewModel by viewModels {
        viewModelFactory {
            initializer {
                val submit = File(noBackupFilesDir, "submit")
                val clock = Clock.systemUTC()
                SessionViewModel(
                    live = live,
                    facts = facts,
                    store = sessionStore,
                    outbox =
                        Outbox(
                            submit,
                            ApiClient(BuildConfig.API_URL),
                            KeystoreSigner(),
                            Identity(submit),
                            facts::androidId,
                            clock,
                        ),
                    env =
                        SessionEnv(
                            Random.Default,
                            { UUID.randomUUID().toString() },
                            clock,
                            Dispatchers.IO,
                            settings =
                                DeviceSettingsReader(
                                    facts,
                                    AndroidSystemSettings(applicationContext),
                                    Recorders.get(applicationContext).shell,
                                    AndroidClusterTune(applicationContext),
                                    SharedPrefsSettings(applicationContext),
                                ),
                            library = ShellGameLibrary(Recorders.get(applicationContext).shell, Dispatchers.IO),
                            installed = AndroidInstalledApps(applicationContext),
                            saved = createSavedStateHandle(),
                        ),
                    // `adb shell setprop debug.muninn.player <package>` records any app in debug builds.
                    runs =
                        AndroidRunControl(
                            applicationContext,
                            if (BuildConfig.DEBUG) DebugProperty.read("debug.muninn.player") else null,
                        ),
                )
            }
        }
    }

    private val zone: ZoneId = ZoneId.systemDefault()
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private var bottom: BottomScreenPresentation? = null

    /** Debug builds' binding to Muninn Bench, kept for the activity's life so a check runs on. */
    private var bench: BenchConnection? = null
    private val keys = KeyGate()

    /** Shows the bottom screen on the second display, or takes it down when that display goes. */
    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = attachBottomScreen()

            override fun onDisplayRemoved(displayId: Int) = attachBottomScreen()

            override fun onDisplayChanged(displayId: Int) = Unit
        }

    /** Recording goes on whatever the owner answers, so the answer isn't read. */
    private val askForNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Both view models are made here, together, so they share this activity's cache.
        model.state
        sessions.state
        // The controller's keys reach the app here, ahead of Compose, so they work whether or not
        // anything on screen has focus: Y on an empty results screen changes device, not Back.
        val activity = window.callback
        window.callback =
            object : Window.Callback by activity {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                    routeSessionKey(
                        event.keyCode,
                        press = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0,
                        onRecord = model.state.value.top == Screen.Record,
                        state = sessions.state.value,
                        act = sessions::act,
                    ) ||
                        keys.onKey(
                            event.keyCode,
                            event.action == KeyEvent.ACTION_DOWN,
                            model.state.value,
                            model::act,
                            repeat = event.repeatCount > 0,
                        ) ||
                        activity.dispatchKeyEvent(event)
            }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val debug = debugTools()
        val tools = captureTools()
        setContent {
            MuninnTheme {
                val state by model.state.collectAsStateWithLifecycle()
                val sessionState by sessions.state.collectAsStateWithLifecycle()
                MuninnApp(state, model::act, zone, sessionState, sessions::act, tools, debug = debug)
            }
        }
    }

    /** Shizuku's app, its permission prompt and Android's overlay setting, for Record's readiness buttons. */
    private fun captureTools(): CaptureTools {
        val shizuku = AndroidShizuku(applicationContext)
        return CaptureTools(
            openShizuku = {
                packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let(::startActivity)
            },
            allowShizuku = shizuku::requestPermission,
            openOverlaySetting = {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri()))
            },
            askForNotifications = {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }

    /** Debug info's reader, clipboard and share sheet, in debug builds only. */
    private fun debugTools(): DebugTools? {
        if (!BuildConfig.DEBUG) return null
        val shizuku = AndroidShizuku(applicationContext)
        val capture = Recorders.get(applicationContext).capture
        val connection = BenchConnection(this, BuildConfig.BENCH_PACKAGE).also { bench = it }
        return DebugTools(
            build =
                BuildReport(
                    packageName,
                    BuildConfig.VERSION_NAME,
                    BuildConfig.BUILD_TYPE,
                    BuildConfig.API_URL,
                    DATA_URL,
                ),
            readDevice = AndroidDeviceReader(this, facts)::read,
            probeCapture = { catalog, apps ->
                val status = shizuku.status()
                if (status == ShizukuStatus.NO_PERMISSION) shizuku.requestPermission()
                // `adb shell setprop debug.muninn.probe <package>` adds any app to the probe.
                probeCapture(status, capture, catalog, apps, DebugProperty.read("debug.muninn.probe"))
            },
            copy = { text ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.debug_info), text))
            },
            share = { text ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(send, null))
            },
            bench =
                BenchTools(
                    connection.status,
                    connection::check,
                    BenchmarkService.state,
                    startBenchmark = { plan ->
                        val report = (connection.status.value as? BenchStatus.Connected)?.report
                        lifecycleScope.launch(Dispatchers.IO) {
                            // Debug builds only: `adb push` a bench-work.json here to change every visit's work.
                            val override =
                                File(getExternalFilesDir(null), WORK_OVERRIDE_FILE)
                                    .takeIf { BuildConfig.DEBUG && it.isFile }
                                    ?.readText()
                            val visits = benchmarkVisits(report, plan, override)
                            BenchmarkService.start(this@MainActivity, visits, workOverride = !override.isNullOrBlank())
                        }
                    },
                    stopBenchmark = { BenchmarkService.stop(this) },
                    canDrawOverApps = { Settings.canDrawOverlays(this) },
                ),
        )
    }

    override fun onDestroy() {
        bench?.close()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        Recorders.muninnDisplay.started(this, display?.displayId ?: Display.DEFAULT_DISPLAY)
        displays.registerDisplayListener(displayListener, null)
        attachBottomScreen()
    }

    override fun onStop() {
        Recorders.muninnDisplay.stopped(this)
        displays.unregisterDisplayListener(displayListener)
        detachBottomScreen()
        super.onStop()
    }

    /** The first presentation display, else any other that can show a Presentation. */
    private fun secondDisplay(): Display? =
        bottomDisplay(
            presentation = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.displayId },
            all = displays.displays.filter { canHoldPresentation(it.flags) }.map { it.displayId },
            own = display?.displayId ?: Display.DEFAULT_DISPLAY,
        )?.let(displays::getDisplay)

    private fun attachBottomScreen() {
        val display = secondDisplay()
        if (bottom?.display?.displayId == display?.displayId && bottom != null) return
        detachBottomScreen()
        bottom =
            display?.let {
                BottomScreenPresentation(this, it) {
                    MuninnTheme {
                        val state by model.state.collectAsStateWithLifecycle()
                        val sessionState by sessions.state.collectAsStateWithLifecycle()
                        BottomScreen(state, model::act, zone, sessionState)
                    }
                }.apply { show() }
            }
        model.act(Action.BottomScreen(bottom != null))
    }

    private fun detachBottomScreen() {
        bottom?.dismiss()
        bottom = null
        model.act(Action.BottomScreen(false))
    }
}
