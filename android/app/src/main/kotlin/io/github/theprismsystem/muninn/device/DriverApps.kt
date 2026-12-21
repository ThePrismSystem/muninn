package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.session.RequestedApp
import io.github.theprismsystem.muninn.session.publishable
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** libadrenotools' libraries that load a custom driver; an app that can load one ships either. */
private val LOADERS = listOf("libhook_impl.so", "libmain_hook.so")

/** Its other two hooks, which help the loaders and prove nothing alone. */
private val HELPERS = listOf("libfile_redirect_hook.so", "libgsl_alloc_hook.so")

private const val MUNINN = "io.github.theprismsystem.muninn"

/** An app with a launcher icon, and the files of its base and split APKs. */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val apks: List<File>,
)

/** Lists the apps on the Thor that have a launcher icon. It blocks, so callers run it off the main thread. */
fun interface InstalledApps {
    fun launchable(): List<InstalledApp>
}

private fun nativeLibraries(apk: File): List<String> =
    try {
        ZipFile(apk).use { zip ->
            zip
                .entries()
                .asSequence()
                .map { it.name }
                .filter { it.startsWith("lib/") }
                .map { it.substringAfterLast('/') }
                .toList()
        }
    } catch (_: IOException) {
        emptyList()
    }

/** The driver libraries in [apks], whatever the ABI. Empty unless one of them loads a driver. */
fun driverLibraries(apks: List<File>): List<String> {
    val found = apks.flatMap(::nativeLibraries).toSet()
    return if (LOADERS.none { it in found }) emptyList() else (LOADERS + HELPERS).filter { it in found }
}

private fun safeName(app: InstalledApp): String =
    publishable(app.label).takeUnless { it == publishable("") } ?: app.packageName

/** The apps in [installed] that can load a custom driver, by name then package, less Muninn's own. */
fun driverApps(installed: List<InstalledApp>): List<RequestedApp> =
    installed
        .filterNot { it.packageName.startsWith(MUNINN) }
        .map { RequestedApp(it.packageName, safeName(it), driverLibraries(it.apks)) }
        .filter { it.libraries.isNotEmpty() }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, RequestedApp::name).thenBy { it.packageName })
