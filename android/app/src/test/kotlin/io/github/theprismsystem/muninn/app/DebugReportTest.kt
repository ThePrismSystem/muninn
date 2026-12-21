package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.benchmark.BenchStatus
import io.github.theprismsystem.muninn.benchmark.BenchmarkPlan
import io.github.theprismsystem.muninn.benchmark.BenchmarkState
import io.github.theprismsystem.muninn.benchmark.GpuWatch
import io.github.theprismsystem.muninn.benchmark.PassCapture
import io.github.theprismsystem.muninn.benchmark.PassResult
import io.github.theprismsystem.muninn.benchmark.VisitLine
import io.github.theprismsystem.muninn.benchmark.VisitOutcome
import io.github.theprismsystem.muninn.benchmark.VisitStage
import io.github.theprismsystem.muninn.capture.RecordedMetrics
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.ShizukuStatus
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.device.AppReport
import io.github.theprismsystem.muninn.device.BuildReport
import io.github.theprismsystem.muninn.device.DeviceReport
import io.github.theprismsystem.muninn.device.DisplayReport
import io.github.theprismsystem.muninn.profile.PeanutsProfile
import io.github.theprismsystem.muninn.profile.thorStock
import io.github.theprismsystem.muninn.results.sample
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.TypedRun
import io.github.theprismsystem.muninn.session.VITA_NEXT
import io.github.theprismsystem.muninn.session.fixtureSubmission
import io.github.theprismsystem.muninn.submit.Sent
import io.github.theprismsystem.muninn.submit.SentState
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DebugReportTest {
    private val build =
        BuildReport(
            packageName = "io.github.theprismsystem.muninn.debug",
            version = "0.0.0",
            buildType = "debug",
            apiUrl = "https://api.test",
            dataUrl = "https://data.test/data/",
        )
    private val thor =
        DeviceReport(
            manufacturer = "AYN",
            model = "AYN Thor",
            device = "kalama",
            hardware = "qcom",
            board = "kalama",
            socManufacturer = "QTI",
            socModel = "SM8550-AB",
            socOverride = null,
            android = "13",
            sdk = 33,
            build = "AYN-Thor-13-20240101",
            memBytes = 11_500_000_000,
            glRenderer = "Adreno (TM) 740",
            glVersion = "OpenGL ES 3.2 V@0762.10",
            batteryPercent = 80,
            batteryTempC = 33.8,
            displays =
                listOf(
                    DisplayReport(0, "Built-in screen", 1920, 1080, 369, presentation = false),
                    DisplayReport(4, "Secondary screen", 1240, 1080, 369, presentation = true),
                ),
            ownDisplay = 0,
            bottomDisplay = 4,
            apps =
                listOf(
                    AppReport("Eden Duo", "org.example.edenduo", "1.4.1"),
                    AppReport("Cemu", "info.cemu.cemu", "2.6"),
                ),
        )
    private val thorPro = sample.catalog.thorModels.first { it.id == "thor-pro" }
    private val app =
        AppState(
            data = DataState.Ready(sample, sample = false, lastChecked = null, failure = null),
            group = GpuGroup.ADRENO_740,
            stack = listOf(Screen.Data, Screen.Debug),
            focusedDriver = null,
            picking = null,
            bottomScreen = true,
            useSample = false,
            canUseSample = true,
        )
    private val sessions = SessionState(data = sample, model = thorPro)
    private val stock = StockDriver("V@0762.10")
    private val info =
        SessionInfo("switch", "eden-duo", "alpha-quest", 30.0, "Standard", "Smart", "thor-pro", "Adreno 740", "b", "1")
    private val run = TypedRun(stock, 0, 33.8, 36.0, Glitches.NONE, 30.0, null)

    private fun session(
        step: Step,
        order: List<StockDriver> = listOf(stock),
    ) = Session("3f0c9a52", info, order, 33.8, listOf(run), step)

    private fun sections(
        device: DeviceReport = thor,
        record: SessionState = sessions,
        capture: CaptureProbe? = null,
        bench: BenchStatus? = null,
    ) = withDriverPackages(debugSections(build, device, app, record, capture), bench)

    private fun value(
        sections: List<DebugSection>,
        section: String,
        label: String,
    ): String =
        sections
            .single { it.title == section }
            .lines
            .single { it.label == label }
            .value

    private val layer = "SurfaceView[dev.igawa6.edenduo/x](BLAST)#12"

    private fun capture(probe: CaptureProbe?) = sections(capture = probe).single { it.title == "Frame capture" }.lines

    @Test
    fun saysItIsCheckingUntilTheProbeEnds() {
        assertEquals(
            listOf(DebugLine("Shizuku", "Checking, 2 seconds for each player that's drawing", mono = false)),
            capture(null),
        )
    }

    @Test
    fun wordsEachShizukuStatus() {
        val words =
            mapOf(
                ShizukuStatus.NOT_INSTALLED to "Not installed",
                ShizukuStatus.NOT_RUNNING to "Installed, not running",
                ShizukuStatus.OUTDATED to "Too old for Muninn, update it",
                ShizukuStatus.NO_PERMISSION to "Running, Muninn isn't allowed yet",
                ShizukuStatus.READY to "Ready",
            )
        for ((status, text) in words) {
            assertEquals(text, capture(CaptureProbe(status, emptyList())).first { it.label == "Shizuku" }.value)
        }
    }

    @Test
    fun listsEachProbedPlayer() {
        val lines = capture(CaptureProbe(ShizukuStatus.READY, listOf(PlayerProbe("Eden Duo", layer, 59.94))))
        assertEquals(DebugLine("Eden Duo", "$layer, 59.9 fps over 2 s"), lines.single { it.label == "Eden Duo" })
    }

    @Test
    fun wordsEachPlayerProbe() {
        fun line(probe: PlayerProbe) =
            capture(CaptureProbe(ShizukuStatus.READY, listOf(probe))).single {
                it.label ==
                    "P"
            }
        assertEquals(
            "$layer, 30.0 fps over 2 s, some frames missed",
            line(PlayerProbe("P", layer, 30.0, gaps = 2)).value,
        )
        assertEquals("$layer, too few frames to measure", line(PlayerProbe("P", layer, null)).value)
        assertEquals(DebugLine("P", "No layer drawing now", mono = false), line(PlayerProbe("P", null, null)))
    }

    @Test
    fun saysWhenNoPlayerIsInstalled() {
        val lines = capture(CaptureProbe(ShizukuStatus.READY, emptyList()))
        assertEquals(DebugLine("Players", "None of the catalog's players is installed", mono = false), lines.last())
    }

    @Test
    fun saysWhenShizukuStopped() {
        val lines =
            capture(CaptureProbe(ShizukuStatus.READY, listOf(PlayerProbe("Eden Duo", layer, 60.0)), lost = true))
        assertEquals(listOf("Shizuku", "Eden Duo", "Probe"), lines.map { it.label })
        assertEquals(DebugLine("Probe", "Shizuku stopped answering", mono = false), lines.last())
    }

    @Test
    fun listsTheSectionsInOrder() {
        assertEquals(
            listOf(
                "Detection",
                "Frame capture",
                "Thor settings",
                "Your games",
                "Device",
                "Players",
                "Launchable apps",
                "Catalog",
                "Displays",
                "Sessions",
                "App",
            ),
            sections().map { it.title },
        )
    }

    @Test
    fun showsWhatMuninnMadeOfTheChip() {
        val report = sections()
        assertEquals("SM8550-AB", value(report, "Detection", "Chip"))
        assertEquals("adreno-740", value(report, "Detection", "GPU group"))
        assertEquals("Thor Pro", value(report, "Detection", "Thor model"))
        assertEquals("3 releases from 2 sources", value(report, "Detection", "Drivers for this Thor"))
        assertEquals("adreno-740", value(report, "Detection", "Results GPU group"))
    }

    @Test
    fun saysWhyThereAreNoDrivers() {
        val report = sections(thor.copy(socModel = "SM8475"), sessions.copy(model = null))
        assertEquals("None. SM8475 isn't a chip Muninn knows.", value(report, "Detection", "GPU group"))
        assertEquals("None", value(report, "Detection", "Thor model"))
        assertEquals("None, because Muninn found no Thor model", value(report, "Detection", "Drivers for this Thor"))
    }

    @Test
    fun saysWhenTheCatalogHasntLoaded() {
        val report = sections(record = SessionState(model = null))
        assertEquals("None, because the catalog hasn't loaded", value(report, "Detection", "Drivers for this Thor"))
        assertEquals("Not loaded", value(report, "Catalog", "Generated"))
        assertEquals(listOf("None"), report.single { it.title == "Players" }.lines.map { it.label })
    }

    @Test
    fun marksAChipSetForDebugging() {
        val report = sections(thor.copy(socOverride = "SM8550"))
        assertEquals("SM8550, from debug.muninn.soc (the device says SM8550-AB)", value(report, "Detection", "Chip"))
    }

    @Test
    fun describesTheDevice() {
        val report = sections()
        assertEquals("AYN", value(report, "Device", "Manufacturer"))
        assertEquals("AYN Thor", value(report, "Device", "Model"))
        assertEquals("QTI SM8550-AB", value(report, "Device", "Chip"))
        assertEquals("Android 13, SDK 33", value(report, "Device", "Android"))
        assertEquals("11.5 GB", value(report, "Device", "Memory"))
        assertEquals("Adreno (TM) 740", value(report, "Device", "GL renderer"))
        assertEquals("80%, 33.8 °C", value(report, "Device", "Battery"))
    }

    @Test
    fun listsEachPlayerWithItsPackagesAndWhetherItIsInstalled() {
        val report = sections()
        assertEquals("org.example.edenduo, 1.4.1 installed", value(report, "Players", "Eden Duo"))
        assertEquals("org.example.azahar, not installed", value(report, "Players", "Azahar"))
        assertEquals(6, report.single { it.title == "Players" }.lines.size)
    }

    @Test
    fun listsTheLaunchableAppsByName() {
        val lines = sections().single { it.title == "Launchable apps" }.lines
        assertEquals(listOf("Cemu", "Eden Duo"), lines.map { it.label })
        assertEquals("info.cemu.cemu, 2.6", lines.first().value)
        assertTrue(lines.all { it.mono })
    }

    @Test
    fun countsTheCatalog() {
        val report = sections()
        assertEquals("2026-12-11T03:00:00.000Z", value(report, "Catalog", "Generated"))
        assertEquals("4: switch, 3ds, gamecube, wii", value(report, "Catalog", "Consoles"))
        assertEquals("6", value(report, "Catalog", "Players"))
        assertEquals("2 releases", value(report, "Catalog", "Mr. Purple Turnip"))
        assertEquals("0 releases", value(report, "Catalog", "Weab-chan Turnip CI"))
    }

    @Test
    fun namesTheDisplayForEachScreen() {
        val report = sections()
        assertEquals("1920 x 1080, 369 dpi, top screen", value(report, "Displays", "Display 0"))
        assertEquals("1240 x 1080, 369 dpi, presentation, bottom screen", value(report, "Displays", "Display 4"))
        val one = sections(thor.copy(displays = thor.displays.take(1), bottomDisplay = null))
        assertEquals("None", value(one, "Displays", "Bottom screen"))
    }

    @Test
    fun listsTheSessionInProgressAndTheOutbox() {
        assertEquals("None", value(sections(), "Sessions", "In progress"))
        val playing = session(Step.Switch(1), listOf(stock, stock))
        val sent = Sent(fixtureSubmission(), SentState.Received("pending"), 0, 0)
        val report = sections(record = sessions.copy(session = playing, sent = listOf(sent)))
        assertEquals("Driver 2 of 2, switching", value(report, "Sessions", "In progress"))
        assertEquals("Sent. Checked within the hour. (${fixtureSubmission().id})", value(report, "Sessions", "Sent"))
    }

    @Test
    fun saysWhatAHeldRequestWaitsFor() {
        val request = fixtureSubmission().copy(app = VITA_NEXT)
        val held = Sent(request, SentState.Received("held"), 0, 0)
        val report = sections(record = sessions.copy(sent = listOf(held)))

        assertEquals("Held until Vita Next is in the catalog. (${request.id})", value(report, "Sessions", "Sent"))
    }

    @Test
    fun describesEachStepOfASession() {
        fun at(step: Step) =
            value(
                sections(record = sessions.copy(session = session(step))),
                "Sessions",
                "In progress",
            )
        assertEquals("Driver 1 of 1, playing", at(Step.Playing(0, 33.8)))
        assertEquals("Changing the answers for driver 1 of 1", at(Step.Edit(0)))
        assertEquals("Done, 1 run typed in", at(Step.Done))
        val capture = RunCapture(33.8, 35.0, emptyList(), gaps = 0)
        assertEquals("Driver 1 of 1, captured, waiting for an answer", at(Step.Captured(0, capture)))
    }

    @Test
    fun saysWhenNoAppIsVisible() {
        val report = sections(thor.copy(apps = emptyList()))
        assertEquals("No app has a launcher entry Muninn can see", value(report, "Launchable apps", "None"))
        assertEquals("org.example.edenduo, not installed", value(report, "Players", "Eden Duo"))
    }

    @Test
    fun leavesARoleOffADisplayThatShowsNeitherScreen() {
        val third = DisplayReport(7, "Overlay", 640, 480, 160, presentation = false)
        val report = sections(thor.copy(displays = thor.displays + third))
        assertEquals("640 x 480, 160 dpi", value(report, "Displays", "Display 7"))
        assertEquals("Display 4", value(report, "Displays", "Bottom screen"))
    }

    @Test
    fun namesTheBuildAndWhereItSends() {
        val report = sections()
        assertEquals("io.github.theprismsystem.muninn.debug", value(report, "App", "Package"))
        assertEquals("0.0.0, debug", value(report, "App", "Version"))
        assertEquals("https://api.test", value(report, "App", "API"))
        assertEquals("Live", value(report, "App", "Results"))
    }

    @Test
    fun writesThePlainTextReport() {
        val text = reportText(sections())
        assertTrue(text.startsWith("Muninn debug report\n\n## Detection\nChip: SM8550-AB\n"), text)
        assertTrue("\n## Launchable apps\nCemu: info.cemu.cemu, 2.6\n" in text, text)
    }

    private val turnip =
        PackageRef("k11mch1", "v26.0.0_R8", "Turnip_v26.0.0_R8.zip", "https://example/t.zip", 41_943_040, null)

    private fun connected(vararg states: PackageState) =
        BenchStatus.Connected(BenchReport(1, "0.0.0", busy = false, packages = states.toList()))

    private fun packageLine(state: PackageState) = benchLines(connected(state)).last()

    @Test
    fun benchLinesSayWhenMuninnBenchIsMissingConnectingOrFailing() {
        assertEquals(
            listOf(DebugLine("Muninn Bench", "not installed", mono = false)),
            benchLines(BenchStatus.NotInstalled),
        )
        assertEquals(listOf(DebugLine("Muninn Bench", "connecting", mono = false)), benchLines(BenchStatus.Connecting))
        assertEquals(listOf(DebugLine("Muninn Bench", "x", mono = false)), benchLines(BenchStatus.Failed("x")))
    }

    @Test
    fun benchLinesBeforeAnyCheck() {
        assertEquals(
            listOf(
                DebugLine("Muninn Bench", "version 0.0.0"),
                DebugLine("Driver packages", "none checked yet", mono = false),
            ),
            benchLines(connected()),
        )
    }

    @Test
    fun benchLinesShowWhatALoadedDriverSays() {
        val qualcomm =
            DriverProperties(
                driverId = 8,
                driverVersion = (512L shl 22) or (676L shl 12) or 53,
                driverName = "Qualcomm Technologies Inc. Adreno Vulkan Driver",
                driverInfo = "",
                apiVersion = (1L shl 22) or (3L shl 12) or 128,
                vendorId = 0x5143,
                deviceId = 0x43050a01,
                deviceName = "Adreno (TM) 740",
                extensions = List(113) { "VK_EXT_$it" },
                features = emptyMap(),
                limits = emptyMap(),
            )
        assertEquals(
            DebugLine(
                "stock",
                "loads: Qualcomm Technologies Inc. Adreno Vulkan Driver, " +
                    "Vulkan 1.3.128, driver 512.676.53, 113\u00A0extensions",
            ),
            packageLine(PackageState(STOCK_ID, null, Phase.DONE, outcome = CheckOutcome.Loads(qualcomm))),
        )
    }

    @Test
    fun benchLinesFollowEachPackageThroughItsCheck() {
        val label = "k11mch1 v26.0.0_R8 Turnip_v26.0.0_R8.zip"
        assertEquals(
            DebugLine(label, "downloading, 12.0 of 40.0\u00A0MB"),
            packageLine(PackageState(turnip.id, turnip, Phase.DOWNLOADING, downloadedBytes = 12_582_912)),
        )
        assertEquals(
            DebugLine(label, "waiting", mono = false),
            packageLine(PackageState(turnip.id, turnip, Phase.WAITING)),
        )
        assertEquals(
            DebugLine(label, "checking", mono = false),
            packageLine(PackageState(turnip.id, turnip, Phase.CHECKING)),
        )
        assertEquals(
            DebugLine(label, "fails: the zip has no meta.json", mono = false),
            packageLine(
                PackageState(turnip.id, turnip, Phase.DONE, outcome = CheckOutcome.Fails("the zip has no meta.json")),
            ),
        )
    }

    @Test
    fun driverPackagesFollowFrameCaptureWhenMuninnBenchIsThere() {
        val titles = sections(bench = BenchStatus.Connecting).map { it.title }
        assertEquals("Driver packages", titles[titles.indexOf("Frame capture") + 1])
        assertTrue("Driver packages" !in sections().map { it.title })
    }

    private fun pass(
        metrics: RecordedMetrics,
        gpuNs: Long?,
        pipelines: Int,
        clocks: Pair<Long, Long>,
    ) = PassResult(
        PassCapture(metrics, complete = true),
        SceneEvent.PassDone(PassKind.FIRST, 2_400, gpuNs, pipelines),
        GpuWatch(clocks.first, clocks.second, 0, 48.0),
        36.5,
    )

    private val measured =
        VisitOutcome.Measured(
            DriverProperties(8, 1, "Qualcomm", "", 1, 1, 1, "Adreno (TM) 740", emptyList(), emptyMap(), emptyMap()),
            first = pass(RecordedMetrics(57.0, 30.0, 2, 40.0), 10_400_000, 96, 615_000_000L to 680_000_000L),
            steady = pass(RecordedMetrics(58.94, 41.21, 0, 40.0), 9_812_345, 0, 550_000_000L to 680_000_000L),
        )

    private fun visitLine(
        line: VisitLine,
        running: Boolean = true,
    ) = benchmarkLines(BenchmarkState(running, listOf(line)), canDrawOverApps = true).last()

    @Test
    fun theBenchmarkSectionFollowsDriverPackages() {
        val lines = benchmarkLines(BenchmarkState(false, emptyList()), canDrawOverApps = true)
        val titles = withSceneBenchmark(sections(bench = BenchStatus.Connecting), lines).map { it.title }
        assertEquals("Scene benchmark", titles[titles.indexOf("Driver packages") + 1])
        assertTrue("Scene benchmark" !in withSceneBenchmark(sections(), null).map { it.title })
        assertEquals(
            listOf(
                DebugLine("Scene", "Sponza, CC BY 3.0", mono = false),
                DebugLine("Profile", "No player picked in Record, so it draws the plain frame", mono = false),
                DebugLine("Visits", "none run yet", mono = false),
            ),
            lines,
        )
    }

    @Test
    fun aMeasuredVisitShowsItsNumbers() {
        assertEquals(
            DebugLine(
                "stock",
                "58.9\u00A0fps, 1% low 41.2, 3.0\u00A0stutters a minute, GPU 9.8\u00A0ms, " +
                    "96\u00A0pipelines, 550 to 680\u00A0MHz",
            ),
            visitLine(VisitLine("stock", null, measured), running = false),
        )
    }

    @Test
    fun aThrottledPassIsMarked() {
        val hot = measured.steady.gpu.copy(thermalLevelMax = 2)
        val throttled = measured.copy(steady = measured.steady.copy(gpu = hot))
        assertTrue(visitLine(VisitLine("stock", null, throttled)).value.endsWith(", throttled"))
        val incomplete =
            measured.copy(first = measured.first.copy(capture = measured.first.capture.copy(complete = false)))
        assertTrue(visitLine(VisitLine("stock", null, incomplete)).value.endsWith(", capture incomplete"))
    }

    @Test
    fun aVisitWithoutFramesClocksOrGpuTimeSaysSo() {
        fun blank(pass: PassKind) =
            PassResult(
                PassCapture(null, complete = false),
                SceneEvent.PassDone(pass, 0, null, 12),
                GpuWatch(null, null, null, null),
                36.5,
            )
        assertEquals(
            DebugLine("stock", "no frames captured, 12\u00A0pipelines, capture incomplete"),
            visitLine(
                VisitLine("stock", null, measured.copy(first = blank(PassKind.FIRST), steady = blank(PassKind.STEADY))),
            ),
        )
    }

    @Test
    fun aSteadyClockShowsOneFrequency() {
        val held = GpuWatch(680_000_000L, 680_000_000L, 0, 48.0)
        val steadyClock =
            measured.copy(
                first = measured.first.copy(gpu = held),
                steady = measured.steady.copy(gpu = held),
            )
        assertTrue(visitLine(VisitLine("stock", null, steadyClock)).value.endsWith(", 96\u00A0pipelines, 680\u00A0MHz"))
    }

    @Test
    fun aFailedVisitSaysWhy() {
        assertEquals(
            DebugLine("a.zip", "fails: the driver crashed the visit", mono = false),
            visitLine(VisitLine("a.zip", null, VisitOutcome.Failed("the driver crashed the visit"))),
        )
    }

    @Test
    fun aVisitThatLostTheScreenSaysTheRunStopped() {
        assertEquals(
            DebugLine("a.zip", "lost the screen, so the run stopped", mono = false),
            visitLine(VisitLine("a.zip", null, VisitOutcome.Interrupted), running = false),
        )
    }

    @Test
    fun eachStageIsWorded() {
        fun stage(
            stage: VisitStage?,
            running: Boolean = true,
        ) = visitLine(VisitLine("stock", stage, null), running)
        assertEquals(DebugLine("stock", "waiting", mono = false), stage(null))
        assertEquals(DebugLine("stock", "not run", mono = false), stage(null, running = false))
        assertEquals(DebugLine("stock", "stopped", mono = false), stage(VisitStage.Loading, running = false))
        assertEquals(
            DebugLine("stock", "downloading the scene, 5.0 of 20.8\u00A0MB"),
            stage(VisitStage.Preparing(PrepareState.Downloading("the scene", 5_242_880, 21_799_822))),
        )
        assertEquals(DebugLine("stock", "loading", mono = false), stage(VisitStage.Loading))
        assertEquals(
            DebugLine("stock", "first pass, warming up", mono = false),
            stage(VisitStage.Warming(PassKind.FIRST)),
        )
        assertEquals(
            DebugLine("stock", "first pass, measuring", mono = false),
            stage(VisitStage.Measuring(PassKind.FIRST)),
        )
        assertEquals(
            DebugLine("stock", "steady pass, warming up", mono = false),
            stage(VisitStage.Warming(PassKind.STEADY)),
        )
        assertEquals(
            DebugLine("stock", "steady pass, measuring", mono = false),
            stage(VisitStage.Measuring(PassKind.STEADY)),
        )
    }

    @Test
    fun withoutTheOverlayPermissionTheSectionSaysSo() {
        val lines = benchmarkLines(BenchmarkState(false, emptyList()), canDrawOverApps = false)
        assertTrue(
            DebugLine("Visits", "Muninn needs permission to draw over other apps to start each visit", mono = false) in
                lines,
        )
    }

    @Test
    fun theProfileAndGameShowAboveTheVisits() {
        val plan =
            BenchmarkPlan(
                PeanutsProfile,
                "Peanuts Native",
                "sonic-x-shadow-generations",
                "SONIC X SHADOW GENERATIONS",
                60,
            )
        val lines = benchmarkLines(BenchmarkState(false, emptyList()), canDrawOverApps = true, plan)
        assertEquals(
            listOf(
                DebugLine("Scene", "Sponza, CC BY 3.0", mono = false),
                DebugLine("Profile", "Peanuts Native 0.2.0, written from f96bf82, not checked yet", mono = false),
                DebugLine("Game", "SONIC X SHADOW GENERATIONS", mono = false),
                DebugLine("Visits", "none run yet", mono = false),
            ),
            lines,
        )
        val noGame = benchmarkLines(null, canDrawOverApps = true, plan.copy(game = null, gameTitle = null))
        assertTrue(DebugLine("Game", "None picked", mono = false) in noGame)
    }

    @Test
    fun aPlayerWithoutAProfileSaysSo() {
        val plan = BenchmarkPlan(null, "Eden Duo", "sonic-x-shadow-generations", "SONIC X SHADOW GENERATIONS", 60)
        val lines = benchmarkLines(null, canDrawOverApps = true, plan)
        assertTrue(DebugLine("Profile", "None for Eden Duo, so it draws the plain frame", mono = false) in lines)
        assertTrue(lines.none { it.label == "Game" })
    }

    @Test
    fun aGamesNotesShow() {
        val plan =
            BenchmarkPlan(PeanutsProfile, "Peanuts Native", "metroid-prime-remastered", "Metroid Prime Remastered", 60)
        val note = PeanutsProfile.notes("metroid-prime-remastered", thorStock).single()
        val state =
            BenchmarkState(
                false,
                listOf(VisitLine("stock", null, null, listOf(note)), VisitLine("turnip.zip", null, null)),
            )
        val lines = benchmarkLines(state, canDrawOverApps = true, plan)
        assertEquals(
            listOf(
                DebugLine("stock", "not run", mono = false),
                DebugLine("Note", note, mono = false),
                DebugLine("turnip.zip", "not run", mono = false),
            ),
            lines.takeLast(3),
        )
    }

    @Test
    fun anOverrideIsNamed() {
        val lines = benchmarkLines(BenchmarkState(false, emptyList(), workOverride = true), canDrawOverApps = true)
        assertTrue(DebugLine("Work override", "bench-work.json") in lines)
        assertTrue(
            benchmarkLines(BenchmarkState(false, emptyList()), canDrawOverApps = true).none {
                it.label ==
                    "Work override"
            },
        )
    }
}
