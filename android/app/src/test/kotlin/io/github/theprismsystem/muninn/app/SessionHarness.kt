package io.github.theprismsystem.muninn.app

import androidx.lifecycle.SavedStateHandle
import io.github.theprismsystem.muninn.data.FetchResult
import io.github.theprismsystem.muninn.data.Fetcher
import io.github.theprismsystem.muninn.data.FillableFiles
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.fixture
import io.github.theprismsystem.muninn.device.ClusterTuneAccess
import io.github.theprismsystem.muninn.device.InstalledApp
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.SettingsReader
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.FAN_SETTINGS
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.PERFORMANCE_MODES
import io.github.theprismsystem.muninn.session.SessionStore
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.UNREAD_STOCK
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.submit.FakeApi
import io.github.theprismsystem.muninn.submit.Identity
import io.github.theprismsystem.muninn.submit.MovableClock
import io.github.theprismsystem.muninn.submit.Outbox
import io.github.theprismsystem.muninn.submit.Signer
import io.github.theprismsystem.muninn.submit.SoftwareSigner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** A session view model over fakes, which tests move themselves. */
@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class SessionHarness {
    @get:Rule
    val folder = TemporaryFolder()

    protected val dispatcher = StandardTestDispatcher()
    protected val clock = MovableClock()
    protected val facts = FakeDeviceFacts()
    protected val api = FakeApi()
    protected var online = true
    protected var publishedCatalog: (String) -> String = { it }
    protected var signer: Signer = SoftwareSigner()
    protected var net: CoroutineDispatcher = dispatcher

    /** Answers like the site: an ETag per file's text, and 304 when the app sends the current one. */
    protected val fetcher =
        Fetcher { url, etag ->
            val name = url.substringAfterLast('/')
            val text = fixture("sample/$name").let { if (name == "catalog.json") publishedCatalog(it) else it }
            val current = "\"${text.hashCode()}\""
            when {
                !online -> FetchResult.Failed("offline")
                etag == current -> FetchResult.NotModified
                else -> FetchResult.Fetched(text, current)
            }
        }
    protected val runs = FakeRunControl()
    protected var thor = DeviceSettings()
    protected val asks = mutableListOf<Boolean>()
    protected val reader =
        SettingsReader { ask ->
            asks += ask
            Reading(thor, ClusterTuneAccess.NOT_INSTALLED)
        }
    protected var installedApps = emptyList<InstalledApp>()
    protected val k11 = CustomDriver("k11mch1", "v26.1.0")
    protected val ready =
        Setup(
            console = "switch",
            player = "eden-duo",
            game = "tears-of-the-kingdom",
            drivers = listOf(UNREAD_STOCK, k11),
            targetFps = 30.0,
            performanceMode = PERFORMANCE_MODES.last(),
            fanSetting = FAN_SETTINGS.first(),
        )

    @Before
    fun main() = Dispatchers.setMain(dispatcher)

    @After
    fun reset() = Dispatchers.resetMain()

    protected fun settle() = dispatcher.scheduler.advanceUntilIdle()

    protected fun dir(name: String) = File(folder.root, name)

    /** The disks the session in progress and the outbox write to; set [FillableFiles.full] to fill one. */
    protected val sessionDisk by lazy { FillableFiles(dir("session")) }
    protected val outboxDisk by lazy { FillableFiles(File(dir("submit"), "outbox")) }

    protected fun store() = SessionStore(sessionDisk)

    /** The id the next session, or the next one sent again, takes. */
    protected var nextId = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10"

    protected fun live() = LiveSource(fetcher, dir("results"), "https://data.test/data/", clock, dispatcher)

    protected fun model(
        live: LiveSource = live(),
        saved: SavedStateHandle = SavedStateHandle(),
    ): SessionViewModel {
        val outbox = Outbox(outboxDisk, api, signer, Identity(dir("submit")), facts::androidId, clock)
        val env =
            SessionEnv(
                Random(1),
                { nextId },
                clock,
                dispatcher,
                net,
                settings = reader,
                library = { emptyList() },
                installed = { installedApps },
                saved = saved,
            )
        return SessionViewModel(live, facts, store(), outbox, env, runs).also { settle() }
    }

    protected fun SessionViewModel.run(vararg actions: SessionAction) =
        apply {
            actions.forEach {
                act(it)
                settle()
            }
        }

    protected fun started() = model().run(SessionAction.Edit { ready }, SessionAction.Start)

    /** A typed session with both runs saved, at Done. */
    protected fun done() =
        started().run(
            SessionAction.SkipWait,
            SessionAction.Save("27.8", "20.1", Glitches.NONE),
            SessionAction.SkipWait,
            SessionAction.Save("24.3", "", Glitches.MINOR),
        )
}
