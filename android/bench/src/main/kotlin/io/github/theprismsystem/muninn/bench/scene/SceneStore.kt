package io.github.theprismsystem.muninn.bench.scene

import io.github.theprismsystem.muninn.bench.DownloadResult
import io.github.theprismsystem.muninn.bench.Fetch
import io.github.theprismsystem.muninn.bench.download
import io.github.theprismsystem.muninn.bench.hex
import java.io.File
import java.security.MessageDigest

sealed interface ScenePrepared {
    data class Ready(
        val dir: File,
    ) : ScenePrepared

    data class Failed(
        val reason: String,
    ) : ScenePrepared
}

private const val BUFFER_BYTES = 64 * 1024

/**
 * Keeps the scene's files in one folder. A file with the right size and SHA-256 is kept; any
 * other is downloaded again with its SHA-256 checked.
 */
class SceneStore(
    private val root: File,
    private val files: List<SceneFile> = SPONZA,
    private val base: String = SCENE_BASE,
    private val fetch: Fetch = ::download,
) {
    fun prepare(progress: (bytes: Long, totalBytes: Long) -> Unit): ScenePrepared {
        val total = files.sumOf { it.sizeBytes }
        var done = 0L
        for (file in files) {
            val target = root.resolve(file.name)
            if (!intact(target, file)) {
                val part = root.resolve("${file.name}.part")
                val result =
                    fetch(sceneUrl(base, file.name), part, file.sizeBytes, file.sha256) { bytes ->
                        progress(done + bytes, total)
                    }
                if (result is DownloadResult.Failed) {
                    part.delete()
                    return ScenePrepared.Failed("${file.name} didn't download: ${result.reason}")
                }
                part.renameTo(target)
            }
            done += file.sizeBytes
            progress(done, total)
        }
        return ScenePrepared.Ready(root)
    }

    private fun intact(
        target: File,
        file: SceneFile,
    ): Boolean = target.isFile && target.length() == file.sizeBytes && sha256(target) == file.sha256

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().hex()
    }
}
