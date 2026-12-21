package io.github.theprismsystem.muninn.bench.visit

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import android.system.ErrnoException
import android.system.Os
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import io.github.theprismsystem.muninn.bench.DeviceOnly
import io.github.theprismsystem.muninn.bench.PackageStore
import io.github.theprismsystem.muninn.bench.Prepared
import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import io.github.theprismsystem.muninn.bench.contract.KEY_MESSENGER
import io.github.theprismsystem.muninn.bench.contract.MSG_SCENE_EVENT
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.bench.scene.SCENE_GLTF
import io.github.theprismsystem.muninn.bench.scene.SceneData
import io.github.theprismsystem.muninn.bench.scene.SceneError
import io.github.theprismsystem.muninn.bench.scene.readScene
import io.github.theprismsystem.muninn.bench.scene.splitDraws
import java.io.File
import java.io.IOException
import java.util.concurrent.locks.LockSupport

private const val JOIN_MS = 5_000L

/** What a visit needs before the driver loads, or why it can't go ahead. */
internal sealed interface Gathered {
    class Ready(
        val scene: SceneData,
        val driver: Prepared.Ready?,
    ) : Gathered

    class Problem(
        val reason: String,
    ) : Gathered
}

/**
 * One visit: the scene drawn full screen on one driver, in this process alone. Muninn starts it
 * with a SceneVisit and a Messenger for its SceneEvents; the process ends with the activity, so
 * the next visit gets a fresh one.
 */
@DeviceOnly
class VisitActivity :
    Activity(),
    SurfaceHolder.Callback {
    // Muninn watches this Messenger's binder to learn when the process dies.
    private val own = Messenger(Handler(Looper.getMainLooper()) { true })
    private var muninn: Messenger? = null
    private var visit: SceneVisit? = null
    private var thread: Thread? = null

    @Volatile private var interrupted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        muninn = intent.getParcelableExtra(KEY_MESSENGER, Messenger::class.java)
        val json = intent.getStringExtra(KEY_JSON)
        if (muninn == null || json == null) {
            finish()
            return
        }
        send(SceneEvent.Started)
        visit =
            try {
                BenchJson.decodeVisit(json)
            } catch (_: IllegalArgumentException) {
                null
            }
        if (visit == null) {
            send(SceneEvent.Failed("Muninn Bench couldn't read the visit"))
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(SurfaceView(this).also { it.holder.addCallback(this) })
        // The window has its decor, and so an insets controller, once it has content.
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (thread != null) return
        thread =
            Thread({
                try {
                    draw(holder.surface)
                } finally {
                    runOnUiThread { finish() }
                }
            }, "visit").also { it.start() }
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // The renderer must stop before the surface goes, so the visit ends as interrupted.
        interrupted = true
        thread?.join(JOIN_MS)
    }

    override fun onStop() {
        interrupted = true
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }

    private fun draw(surface: Surface) {
        val visit = visit ?: return
        when (val gathered = gather(visit)) {
            is Gathered.Problem -> send(SceneEvent.Failed(gathered.reason))
            is Gathered.Ready -> open(surface, visit, gathered)
        }
    }

    private fun gather(visit: SceneVisit): Gathered {
        val problem =
            if (visit.contractVersion != CONTRACT_VERSION) {
                "Muninn and Muninn Bench were built from different contract versions"
            } else {
                visit.work.problem()
            }
        val driver = visit.driver?.let { PackageStore(noBackupFilesDir.resolve("drivers")).kept(it) }
        return when {
            problem != null -> Gathered.Problem(problem)
            visit.driver != null && driver == null -> Gathered.Problem("the package isn't downloaded")
            else -> sceneWith(noBackupFilesDir, driver)
        }
    }

    private fun open(
        surface: Surface,
        visit: SceneVisit,
        gathered: Gathered.Ready,
    ) {
        emptyDriverCache(cacheDir)
        // Before the driver loads, which reads its switches once. The work's problem() allows only Turnip's.
        val unset = environmentFor(visit.work).firstOrNull { (key, value) -> !setEnvironment(key, value) }
        if (unset != null) return send(failureOrInterruption("couldn't set ${unset.first}", interrupted))
        val draws = splitDraws(gathered.scene.meshes, visit.work.trianglesPerDraw)
        val packed = packScene(gathered.scene, draws, visit.work)
        val tmp = cacheDir.resolve("adrenotools").apply { mkdirs() }
        val driver = gathered.driver
        val paths =
            arrayOf(applicationInfo.nativeLibraryDir, tmp.path, driver?.dir?.path ?: "", driver?.libraryName ?: "")
        val answer = NativeRenderer.create(surface, paths, packed.buffers, packed.ints, packed.floats)
        when (val opened = parseOpened(answer)) {
            is Opened.Failed -> send(failureOrInterruption(opened.reason, interrupted))
            is Opened.Ready ->
                NativeSceneRenderer(opened.handle).use { renderer ->
                    send(SceneEvent.Loaded(opened.properties))
                    VisitLoop(visit, renderer, System::nanoTime, ::sleepUntil, { interrupted }, ::send).run()
                }
        }
    }

    private fun send(event: SceneEvent) {
        val message =
            Message.obtain(null, MSG_SCENE_EVENT).apply {
                data = Bundle().apply { putString(KEY_JSON, BenchJson.encode(event)) }
                replyTo = own
            }
        try {
            muninn?.send(message)
        } catch (_: RemoteException) {
            // Muninn is gone, so nothing is measuring this visit.
            interrupted = true
        }
    }
}

internal fun sceneWith(
    noBackup: File,
    driver: Prepared.Ready?,
): Gathered =
    try {
        Gathered.Ready(readScene(noBackup.resolve("scene").resolve(SCENE_GLTF)), driver)
    } catch (error: SceneError) {
        Gathered.Problem(error.message ?: "the scene didn't read")
    } catch (error: IOException) {
        Gathered.Problem("the scene didn't read: ${error.message}")
    }

/** What the visit sets in its process's environment, by name. */
internal fun environmentFor(work: WorkDescription): List<Pair<String, String>> =
    work.environment.toList().sortedBy { it.first }

/** Each visit starts with an empty driver disk cache, so the first pass compiles everything. */
private fun emptyDriverCache(cacheDir: File) {
    val cache = cacheDir.resolve("driver-cache")
    cache.deleteRecursively()
    cache.mkdirs()
    try {
        Os.setenv("MESA_SHADER_CACHE_DIR", cache.path, true)
    } catch (_: ErrnoException) {
        // Without it Mesa's cache stays where it was; the stock driver doesn't read it.
    }
}

private fun setEnvironment(
    key: String,
    value: String,
): Boolean =
    try {
        Os.setenv(key, value, true)
        true
    } catch (_: ErrnoException) {
        false
    }

private fun sleepUntil(deadlineNs: Long) {
    while (true) {
        val left = deadlineNs - System.nanoTime()
        if (left <= 0) return
        LockSupport.parkNanos(left)
    }
}
