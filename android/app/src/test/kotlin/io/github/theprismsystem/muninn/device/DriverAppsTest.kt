package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.session.RequestedApp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals

private const val HOOK = "lib/arm64-v8a/libhook_impl.so"

class DriverAppsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var count = 0

    private fun apk(vararg entries: String): File =
        folder.newFile("app${count++}.apk").also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                (listOf("classes.dex") + entries).forEach {
                    zip.putNextEntry(ZipEntry(it))
                    zip.closeEntry()
                }
            }
        }

    @Test
    fun findsTheLibrariesThatLoadADriver() {
        val base = apk(HOOK, "lib/arm64-v8a/libmain_hook.so", "lib/arm64-v8a/libgame.so")
        assertEquals(listOf("libhook_impl.so", "libmain_hook.so"), driverLibraries(listOf(base)))
        assertEquals(listOf("libmain_hook.so"), driverLibraries(listOf(apk("lib/x86_64/libmain_hook.so"))))
    }

    @Test
    fun looksInSplitApksToo() {
        val split = apk("lib/arm64-v8a/libgsl_alloc_hook.so", HOOK)
        assertEquals(listOf("libhook_impl.so", "libgsl_alloc_hook.so"), driverLibraries(listOf(apk(), split)))
    }

    @Test
    fun takesNothingElseForOne() {
        val others =
            listOf(
                "lib/arm64-v8a/libadrenotools.so",
                "lib/arm64-v8a/libgsl_alloc_hook.so",
                "assets/libhook_impl.so",
                "lib/arm64-v8a/libhook_impl.so.bak",
            )
        assertEquals(emptyList(), driverLibraries(listOf(apk(*others.toTypedArray()))))
        val broken = folder.newFile("broken.apk").apply { writeText("not a zip") }
        val missing = File(folder.root, "missing.apk")
        assertEquals(listOf("libhook_impl.so"), driverLibraries(listOf(broken, missing, apk(HOOK))))
    }

    @Test
    fun listsTheAppsThatCanLoadOneByName() {
        val apks = listOf(apk(HOOK))
        val installed =
            listOf(
                InstalledApp("org.example.zeta", "Zeta", apks),
                InstalledApp("org.example.vita.fork", "vita next", apks),
                InstalledApp("org.example.vita.next", "Vita Next", apks),
                InstalledApp("org.example.notes", "Notes", listOf(apk())),
                InstalledApp("io.github.theprismsystem.muninn.bench.debug", "Muninn Bench", apks),
            )
        val hook = listOf("libhook_impl.so")
        assertEquals(
            listOf(
                RequestedApp("org.example.vita.fork", "vita next", hook),
                RequestedApp("org.example.vita.next", "Vita Next", hook),
                RequestedApp("org.example.zeta", "Zeta", hook),
            ),
            driverApps(installed),
        )
    }

    @Test
    fun namesAnAppSafely() {
        val apks = listOf(apk(HOOK))
        val name = { label: String -> driverApps(listOf(InstalledApp("org.example.vita", label, apks))).single().name }
        assertEquals("Vita Next", name(" Vita\u200B Next\n"))
        assertEquals(100, name("V".repeat(300)).length)
        listOf("", "  ", "\u200B").forEach { assertEquals("org.example.vita", name(it)) }
    }
}
