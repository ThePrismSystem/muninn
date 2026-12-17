package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.FetchResult
import io.github.theprismsystem.muninn.data.Fetcher
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.fixture
import io.github.theprismsystem.muninn.device.ClusterTuneAccess
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.SettingsReader
import io.github.theprismsystem.muninn.session.ClockCaps
import io.github.theprismsystem.muninn.session.CpuCap
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.FAN_SETTINGS
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.NumbersIssue
import io.github.theprismsystem.muninn.session.PERFORMANCE_MODES
import io.github.theprismsystem.muninn.session.RecordedSubmission
import io.github.theprismsystem.muninn.session.SessionStore
import io.github.theprismsystem.muninn.session.Setting
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.Tuner
import io.github.theprismsystem.muninn.session.UNREAD_STOCK
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.session.sampleCatalog
import io.github.theprismsystem.muninn.submit.ApiResult
import io.github.theprismsystem.muninn.submit.FailingSigner
import io.github.theprismsystem.muninn.submit.FakeApi
import io.github.theprismsystem.muninn.submit.Identity
import io.github.theprismsystem.muninn.submit.MovableClock
import io.github.theprismsystem.muninn.submit.Outbox
import io.github.theprismsystem.muninn.submit.Received
import io.github.theprismsystem.muninn.submit.SentState
import io.github.theprismsystem.muninn.submit.Signer
import io.github.theprismsystem.muninn.submit.SoftwareSigner
import io.github.theprismsystem.muninn.submit.WaitReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val clock = MovableClock()
    private val facts = FakeDeviceFacts()
    private val api = FakeApi()
    private var online = true
    private var publishedCatalog: (String) -> String = { it }
    private var signer: Signer = SoftwareSigner()
    private var net: CoroutineDispatcher = dispatcher
    private val fetcher =
        Fetcher { url, _ ->
            val name = url.substringAfterLast('/')
            val text = fixture("sample/$name").let { if (name == "catalog.json") publishedCatalog(it) else it }
            if (online) FetchResult.Fetched(text, null) else FetchResult.Failed("offline")
        }
    private val runs = FakeRunControl()
    private var thor = DeviceSettings()
    private val asks = mutableListOf<Boolean>()
    private val reader =
        SettingsReader { ask ->
            asks += ask
            Reading(thor, ClusterTuneAccess.NOT_INSTALLED)
        }
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val ready =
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

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    private fun dir(name: String) = File(folder.root, name)

    private fun store() = SessionStore(dir("session"))

    private fun model(): SessionViewModel {
        val live = LiveSource(fetcher, dir("results"), "https://data.test/data/", clock, dispatcher)
        val outbox = Outbox(dir("submit"), api, signer, Identity(dir("submit")), facts::androidId, clock)
        val env =
            SessionEnv(
                Random(1),
                { "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10" },
                clock,
                dispatcher,
                net,
                settings = reader,
                library = { emptyList() },
            )
        return SessionViewModel(live, facts, store(), outbox, env, runs).also { settle() }
    }

    private fun SessionViewModel.run(vararg actions: SessionAction) =
        apply {
            actions.forEach {
                act(it)
                settle()
            }
        }

    private fun started() = model().run(SessionAction.Edit { ready }, SessionAction.Start)

    @Test
    fun opensWithTheLiveCatalogAndTheDetectedThor() {
        val state = model().state.value
        assertEquals("thor-pro", state.model?.id)
        assertNotNull(state.data)
        assertEquals(33.8, state.tempC)
    }

    @Test
    fun saysWhenTheCatalogCantBeFetchedAndTriesAgain() {
        online = false
        val offline = model()
        assertEquals(Failure.UNREACHABLE, offline.state.value.catalogFailure)
        assertEquals(listOf(SetupIssue.NoCatalog), offline.state.value.issues)
        online = true
        offline.run(SessionAction.RetryCatalog)
        assertNull(offline.state.value.catalogFailure)
        assertNotNull(offline.state.value.data)
    }

    @Test
    fun picksUpANewerCatalogWhenOneIsCached() {
        model()
        publishedCatalog = { it.replace("\"Eden Duo\"", "\"Eden Duo Plus\"") }
        val later = model()
        assertEquals(
            "Eden Duo Plus",
            later.state.value.data
                ?.catalog
                ?.players
                ?.single { it.id == "eden-duo" }
                ?.name,
        )
    }

    @Test
    fun keepsTheCachedCatalogWhenTheCheckFails() {
        model()
        online = false
        val offline = model()
        assertNotNull(offline.state.value.data)
        assertNull(offline.state.value.catalogFailure)
        assertEquals(false, offline.state.value.loading)
    }

    @Test
    fun knowsWhenThisIsntAThorOrThePlayerIsntInstalled() {
        facts.soc = "ranchu"
        facts.installed = emptyMap()
        val issues =
            model()
                .run(SessionAction.Edit { ready })
                .state.value.issues
        assertTrue(SetupIssue.NotAThor in issues)
        assertTrue(SetupIssue.NotInstalled("Eden Duo") in issues)
    }

    @Test
    fun startsOnlyWithoutIssues() {
        val blocked = model().run(SessionAction.Edit { ready.copy(targetFps = null) }, SessionAction.Start)
        assertNull(blocked.state.value.session)
        assertNull(store().load())
    }

    @Test
    fun startsASessionWithWhatTheDeviceSays() {
        val session = assertNotNull(started().state.value.session)
        assertEquals(Step.Switch(0), session.step)
        assertEquals(33.8, session.startTempC)
        assertEquals("thor-pro", session.info.thorModel)
        assertEquals("Adreno 740", session.info.gpu)
        assertEquals("1.4.1", session.info.playerVersion)
        assertEquals("AYN-Thor-13-20240101", session.info.androidBuild)
        assertEquals(setOf(StockDriver("V@0762.10"), k11), session.order.toSet())
        assertEquals(session, store().load())
    }

    @Test
    fun readsTheStockVersionOnlyWhenStockIsInTheSession() {
        val custom = ready.copy(drivers = listOf(k11, CustomDriver("purple-turnip", "T22")))
        model().run(SessionAction.Edit { custom }, SessionAction.Start)
        assertEquals(0, facts.glReads)
    }

    @Test
    fun comesBackToTheSameStepAfterARestart() {
        val first = started()
        facts.temperature = 34.0
        first.run(SessionAction.Ready)
        val saved = assertNotNull(first.state.value.session)
        assertEquals(Step.Playing(0, 34.0), saved.step)
        assertEquals(saved, model().state.value.session)
    }

    @Test
    fun keepsTheStepAndNamesTheIssueWhenTheNumbersAreWrong() {
        val model = started().run(SessionAction.SkipWait, SessionAction.Save("0", "", Glitches.MINOR))
        assertEquals(listOf(NumbersIssue.ZeroNotCrashed), model.state.value.numbersIssues)
        assertEquals(
            Step.Playing(0, 33.8),
            model.state.value.session
                ?.step,
        )
        model.run(SessionAction.Save("27.8", "20.1", Glitches.NONE))
        assertEquals(emptyList(), model.state.value.numbersIssues)
        assertEquals(
            Step.Switch(1),
            model.state.value.session
                ?.step,
        )
        assertEquals(model.state.value.session, store().load())
    }

    private fun done() =
        started().run(
            SessionAction.SkipWait,
            SessionAction.Save("27.8", "20.1", Glitches.NONE),
            SessionAction.SkipWait,
            SessionAction.Save("24.3", "", Glitches.MINOR),
        )

    @Test
    fun submitsADraftAndSendsIt() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        api.uploads += ApiResult.Ok(Received("pending"))
        val model = done()
        assertEquals(
            Step.Done,
            model.state.value.session
                ?.step,
        )
        model.run(SessionAction.Submit)
        assertNull(model.state.value.session)
        assertNull(store().load())
        val sent =
            model.state.value.sent
                .single()
        assertEquals("3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10", sent.submission.id)
        assertEquals(SentState.Received("pending"), sent.state)
    }

    @Test
    fun discardsWithoutSending() {
        val model = done().run(SessionAction.Discard)
        assertNull(model.state.value.session)
        assertNull(store().load())
        assertEquals(emptyList(), model.state.value.sent)
        assertTrue(api.uploaded.isEmpty())
    }

    @Test
    fun sendsWhatWaitedAndChecksStatusesOnOpen() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        val first = done().run(SessionAction.Submit)
        assertEquals(
            SentState.Waiting(WaitReason.OFFLINE),
            first.state.value.sent
                .single()
                .state,
        )
        api.uploads += ApiResult.Ok(Received("pending"))
        api.statuses += ApiResult.Ok(Received("accepted"))
        val reopened = model()
        assertEquals(
            SentState.Received("accepted"),
            reopened.state.value.sent
                .single()
                .state,
        )
    }

    @Test
    fun submitKeepsASessionThatLeftDone() {
        val model = done().run(SessionAction.ChangeAnswer(0), SessionAction.Submit)
        assertNotNull(model.state.value.session)
        assertNotNull(store().load())
        assertEquals(emptyList(), model.state.value.sent)
    }

    private val underclock =
        ClockCaps(Tuner("clustertune", "Medium Underclock"), listOf(CpuCap(7, 2_592_000, 3_187_200)), null)

    @Test
    fun readSettingsNeedNoPick() {
        thor = DeviceSettings("Standard", "Smart")
        val model = model().run(SessionAction.Edit { ready.copy(performanceMode = null, fanSetting = null) })
        assertEquals(emptyList(), model.state.value.issues)
        assertEquals(
            thor,
            model.state.value.thor
                ?.settings,
        )
    }

    @Test
    fun startsWithWhatItReadAtStart() {
        thor = DeviceSettings("Standard", "Smart")
        val model = model().run(SessionAction.Edit { ready })
        thor = DeviceSettings("High performance", "Custom", 55, underclock)
        val info =
            assertNotNull(
                model
                    .run(SessionAction.Start)
                    .state.value.session,
            ).info
        assertEquals("High performance", info.performanceMode)
        assertEquals("Custom", info.fanSetting)
        assertEquals(thor, info.read)
        assertEquals(info, store().load()?.info)
    }

    @Test
    fun keepsPicksOutOfWhatWasRead() {
        thor = DeviceSettings(performanceMode = "Standard")
        val info = assertNotNull(started().state.value.session).info
        assertEquals("Standard", info.performanceMode)
        assertEquals(ready.fanSetting, info.fanSetting)
        assertEquals(DeviceSettings(performanceMode = "Standard"), info.read)
    }

    @Test
    fun startsNothingWhenAReadSettingIsGoneAtStart() {
        thor = DeviceSettings("Standard", "Smart")
        val model = model().run(SessionAction.Edit { ready.copy(performanceMode = null) })
        thor = DeviceSettings(fanSetting = "Smart")
        model.run(SessionAction.Start)
        assertNull(model.state.value.session)
        assertEquals(listOf<SetupIssue>(SetupIssue.PickPerformance), model.state.value.issues)
    }

    @Test
    fun holdsTheRunWhileASettingChanged() {
        thor = DeviceSettings("High performance", "Custom", 55, underclock)
        val model = started()
        thor = thor.copy(performanceMode = "Standard", clocks = underclock.copy(tuner = Tuner("clustertune", "Stock")))
        model.run(SessionAction.Ready)
        assertIs<Step.Switch>(
            model.state.value.session
                ?.step,
        )
        assertEquals(
            listOf(
                SettingChange(Setting.PERFORMANCE, "High performance", "Standard"),
                SettingChange(Setting.CPU, "Medium Underclock", "Stock"),
            ),
            model.state.value.changes,
        )
        model.run(SessionAction.SkipWait)
        assertIs<Step.Switch>(
            model.state.value.session
                ?.step,
        )
        thor = DeviceSettings("High performance", "Custom", 55, underclock)
        model.run(SessionAction.Ready)
        assertIs<Step.Playing>(
            model.state.value.session
                ?.step,
        )
        assertEquals(emptyList(), model.state.value.changes)
    }

    @Test
    fun showsAChangeWhileWaitingToCool() {
        thor = DeviceSettings("High performance", "Smart")
        val model = started()
        thor = thor.copy(fanSetting = "Sport")
        model.run(SessionAction.ReadDevice)
        assertEquals(listOf(SettingChange(Setting.FAN, "Smart", "Sport")), model.state.value.changes)
    }

    @Test
    fun neverHoldsAPickedSetting() {
        val model = started()
        thor = DeviceSettings("Standard", "Sport")
        model.run(SessionAction.Ready)
        assertIs<Step.Playing>(
            model.state.value.session
                ?.step,
        )
    }

    @Test
    fun asksClusterTuneOnlyWhenTheOwnerDoes() {
        val model = started().run(SessionAction.ReadDevice, SessionAction.Ready)
        assertTrue(asks.isNotEmpty())
        assertTrue(asks.none { it })
        model.run(SessionAction.AskClusterTune)
        assertEquals(true, asks.last())
    }

    @Test
    fun keepsEveryEditMadeBeforeTheLastOneLanded() {
        val model = model()
        model.act(SessionAction.Edit { it.copy(fanSetting = FAN_SETTINGS.last()) })
        model.act(SessionAction.Edit { it.copy(performanceMode = PERFORMANCE_MODES.first()) })
        settle()
        assertEquals(FAN_SETTINGS.last(), model.state.value.setup.fanSetting)
        assertEquals(PERFORMANCE_MODES.first(), model.state.value.setup.performanceMode)
    }

    @Test
    fun editsWhileTheOutboxIsSending() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        done().run(SessionAction.Submit)
        // Requests wait on their own dispatcher until the test lets them through.
        val network = StandardTestDispatcher(TestCoroutineScheduler())
        net = network
        api.uploads += ApiResult.Ok(Received("pending"))
        val reopened = model()
        assertTrue(reopened.state.value.sending)
        reopened.run(SessionAction.Edit { ready })
        assertEquals(ready, reopened.state.value.setup)
        network.scheduler.advanceUntilIdle()
        settle()
        assertEquals(
            SentState.Received("pending"),
            reopened.state.value.sent
                .single()
                .state,
        )
        assertFalse(reopened.state.value.sending)
    }

    @Test
    fun keepsRunningWhenTheKeystoreFails() {
        signer = FailingSigner()
        val model = done().run(SessionAction.Submit)
        assertEquals(
            SentState.Waiting(WaitReason.SIGNING),
            model.state.value.sent
                .single()
                .state,
        )
        assertFalse(model.state.value.sending)
    }

    @Test
    fun asksOnceThenDiscardsASessionInProgress() {
        val model = started().run(SessionAction.AskDiscard)
        assertTrue(model.state.value.confirmingDiscard)
        model.run(SessionAction.SkipWait)
        assertFalse(model.state.value.confirmingDiscard)
        model.run(SessionAction.AskDiscard, SessionAction.Discard)
        assertNull(model.state.value.session)
        assertNull(store().load())
        assertFalse(model.state.value.confirmingDiscard)
    }

    @Test
    fun discardsASessionTheApiRefused() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        api.uploads += ApiResult.Refused(400, "invalid_body", "The body isn't a session.")
        val model = done().run(SessionAction.Submit)
        val refused =
            model.state.value.sent
                .single()
        assertEquals(SentState.Failed("invalid_body"), refused.state)
        model.run(SessionAction.DiscardSent(refused.submission.id))
        assertEquals(emptyList(), model.state.value.sent)
    }

    @Test
    fun sendsAgainWhenAsked() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        val model = done().run(SessionAction.Submit)
        api.uploads += ApiResult.Ok(Received("pending"))
        model.run(SessionAction.SendNow)
        assertEquals(
            SentState.Received("pending"),
            model.state.value.sent
                .single()
                .state,
        )
    }

    @Test
    fun readsTheDeviceAgainWhenAsked() {
        val model = model()
        facts.temperature = 36.1
        model.run(SessionAction.ReadDevice)
        assertEquals(36.1, model.state.value.tempC)
    }

    @Test
    fun ignoresSessionActionsWithoutASession() {
        val model = model()
        model.run(SessionAction.AskDiscard, SessionAction.Ready, SessionAction.Discard, SessionAction.Submit)
        assertFalse(model.state.value.confirmingDiscard)
        assertNull(model.state.value.session)
        assertEquals(emptyList(), model.state.value.sent)
    }

    @Test
    fun startsOnlyOneSessionAtATime() {
        val model = started()
        val first = model.state.value.session
        model.run(SessionAction.Start)
        assertEquals(first, model.state.value.session)
    }

    @Test
    fun stepsBackAndEndsEarlyThroughTheFlow() {
        val model = started().run(SessionAction.SkipWait, SessionAction.Back)
        assertEquals(
            Step.Switch(0),
            model.state.value.session
                ?.step,
        )
        model.run(
            SessionAction.SkipWait,
            SessionAction.Save("27.8", "", Glitches.NONE),
            SessionAction.SkipWait,
            SessionAction.Save("24.3", "", Glitches.NONE),
            SessionAction.ChangeAnswer(1),
            SessionAction.Back,
            SessionAction.EndEarly,
        )
        assertEquals(
            Step.Done,
            model.state.value.session
                ?.step,
        )
    }

    @Test
    fun opensAndClosesSetup() {
        val model = model().run(SessionAction.OpenSetup(Entry.RECORDED))
        assertTrue(model.state.value.setupOpen)
        assertEquals(Entry.RECORDED, model.state.value.setupEntry)
        model.run(SessionAction.CloseSetup)
        assertTrue(!model.state.value.setupOpen)
    }

    private val minute = (1L..3_600L).map { it * 16_666_667L }
    private val complete = RunCapture(34.0, 36.5, minute, gaps = 0)

    private fun recorded() =
        model().run(SessionAction.OpenSetup(Entry.RECORDED), SessionAction.Edit { ready }, SessionAction.Start)

    private fun SessionViewModel.captured(capture: RunCapture = complete) =
        apply {
            runs.phases.value = RunPhase.Finished(capture)
            settle()
        }

    private fun SessionViewModel.step() = state.value.session?.step

    @Test
    fun readsReadinessWithTheDevice() {
        runs.ready = RecordReadiness.NO_OVERLAY
        val model = model()
        assertEquals(RecordReadiness.NO_OVERLAY, model.state.value.readiness)
        runs.ready = RecordReadiness.READY
        assertEquals(
            RecordReadiness.READY,
            model
                .run(SessionAction.ReadDevice)
                .state.value.readiness,
        )
    }

    @Test
    fun aRecordedSetupNeedsReadiness() {
        runs.ready = RecordReadiness.NO_OVERLAY
        val model = model().run(SessionAction.OpenSetup(Entry.RECORDED), SessionAction.Edit { ready })
        assertTrue(SetupIssue.CaptureNotReady in model.state.value.issues)
        assertNull(
            model
                .run(SessionAction.Start)
                .state.value.session,
        )
        model.run(SessionAction.OpenSetup(Entry.TYPED))
        assertFalse(SetupIssue.CaptureNotReady in model.state.value.issues)
    }

    @Test
    fun startsARecordedSession() {
        assertEquals(
            Entry.RECORDED,
            recorded()
                .state.value.session
                ?.entry,
        )
    }

    @Test
    fun readyArmsTheRunAndOpensThePlayer() {
        val model = recorded().run(SessionAction.Ready)
        val session = assertNotNull(model.state.value.session)
        val (request, view) = runs.armed.single()
        assertEquals(sampleCatalog().player("eden-duo").packages, request.packages)
        assertEquals(30.0, request.targetFps)
        assertEquals(session.driverLabel(0, sampleCatalog()), view.driver)
        assertEquals("Eden Duo", view.player)
        assertEquals(RunPhase.Armed, model.state.value.run)
    }

    @Test
    fun opensThePlayerAgainAfterMuninnWasClosed() {
        recorded().run(SessionAction.Ready)
        runs.armed.clear()
        runs.phases.value = RunPhase.Idle
        val reopened = model()
        assertIs<Step.Playing>(reopened.step())
        reopened.run(SessionAction.OpenPlayer)
        assertEquals(1, runs.armed.size)
    }

    @Test
    fun appliesAFinishedCaptureAndDisarms() {
        val model = recorded().run(SessionAction.Ready).captured()
        assertEquals(Step.Captured(0, complete), model.step())
        assertEquals(model.state.value.session, store().load())
        assertEquals(1, runs.disarms)
        assertEquals(RunPhase.Idle, model.state.value.run)
        assertEquals(Step.Captured(0, complete), model.run(SessionAction.Stay).step())
    }

    @Test
    fun ignoresAFinishedCaptureWhenNotPlaying() {
        val model = recorded().captured()
        assertEquals(Step.Switch(0), model.step())
        assertEquals(1, runs.disarms)
    }

    @Test
    fun answerAndAgainFollowTheFlow() {
        val model = recorded().run(SessionAction.Ready).captured().run(SessionAction.Answer(Glitches.NONE))
        assertEquals(Step.Switch(1), model.step())
        model.run(SessionAction.SkipWait).captured(complete.copy(gaps = 1)).run(SessionAction.Again)
        assertEquals(Step.Switch(1, again = true), model.step())
        assertEquals(2, runs.armed.size)
    }

    @Test
    fun backAndDiscardDisarm() {
        val model = recorded().run(SessionAction.Ready, SessionAction.Back)
        assertEquals(1, runs.disarms)
        model.run(SessionAction.Ready, SessionAction.AskDiscard, SessionAction.Discard)
        assertNull(model.state.value.session)
        assertEquals(2, runs.disarms)
    }

    @Test
    fun submitsARecordedSession() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        api.uploads += ApiResult.Ok(Received("pending"))
        val model =
            recorded()
                .run(SessionAction.Ready)
                .captured()
                .run(SessionAction.Answer(Glitches.NONE), SessionAction.SkipWait)
                .captured()
                .run(SessionAction.Answer(Glitches.MINOR), SessionAction.Submit)
        assertIs<RecordedSubmission>(
            model.state.value.sent
                .single()
                .submission,
        )
    }

    @Test
    fun typedSessionsNeverArm() {
        started().run(SessionAction.Ready, SessionAction.Back, SessionAction.AskDiscard, SessionAction.Discard)
        assertEquals(emptyList(), runs.armed)
        assertEquals(0, runs.disarms)
    }
}
