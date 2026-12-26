package io.github.theprismsystem.muninn.capture

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.RemoteException
import io.github.theprismsystem.muninn.BuildConfig
import io.github.theprismsystem.muninn.DeviceOnly
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

private const val BIND_TIMEOUT_MS = 5_000L

/** Runs commands through [ShellService] in Shizuku's process, binding it on first use. */
@DeviceOnly
class ShizukuShell(
    context: Context,
) : Shell {
    private val userService =
        Shizuku
            .UserServiceArgs(ComponentName(context.applicationContext, ShellService::class.java))
            .daemon(false)
            .processNameSuffix("capture")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    private val binding = Mutex()

    @Volatile private var service: IShellService? = null

    override suspend fun run(args: List<String>): String {
        val shell = binding.withLock { service?.takeIf { it.asBinder().pingBinder() } ?: bind().also { service = it } }
        return withContext(Dispatchers.IO) {
            try {
                shell.run(args.toTypedArray())
            } catch (e: RemoteException) {
                service = null
                throw ShellUnavailable(e)
            } catch (e: IllegalStateException) {
                // ShellService ended a command that ran past its time.
                throw ShellUnavailable(e)
            }
        }
    }

    private suspend fun bind(): IShellService {
        val connected = CompletableDeferred<IBinder>()
        val requested = withContext(Dispatchers.Main) { requestService(connection(connected)) }
        val binder = if (requested) withTimeoutOrNull(BIND_TIMEOUT_MS) { connected.await() } else null
        return IShellService.Stub.asInterface(binder ?: throw ShellUnavailable())
    }

    /** Asks Shizuku to start the service: false when Shizuku isn't running or Muninn isn't allowed. */
    private fun requestService(connection: ServiceConnection): Boolean =
        try {
            val ready = Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            if (ready) Shizuku.bindUserService(userService, connection)
            ready
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private fun connection(connected: CompletableDeferred<IBinder>): ServiceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName,
                binder: IBinder?,
            ) {
                if (binder?.pingBinder() == true) connected.complete(binder)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
            }
        }
}
