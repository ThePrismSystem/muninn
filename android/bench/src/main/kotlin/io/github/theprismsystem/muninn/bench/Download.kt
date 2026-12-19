package io.github.theprismsystem.muninn.bench

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

sealed interface DownloadResult {
    data class Downloaded(
        val sha256: String,
    ) : DownloadResult

    data class Failed(
        val reason: String,
    ) : DownloadResult
}

/** Why a package can't be used, in words the owner sees. */
internal class Refused(
    val reason: String,
) : Exception(reason)

private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 60_000
private const val BUFFER_BYTES = 64 * 1024

/**
 * Downloads url into a file, following redirects (GitHub sends release assets from its object
 * store), and checks the bytes against GitHub's SHA-256 when there is one. Leaves no file
 * behind when it fails.
 */
fun download(
    url: String,
    into: File,
    maxBytes: Long,
    expectedSha256: String?,
    progress: (Long) -> Unit,
): DownloadResult {
    val result =
        try {
            val sha256 = fetch(url, into, maxBytes, progress)
            if (expectedSha256 != null &&
                sha256 != expectedSha256
            ) {
                throw Refused("the download didn't match GitHub's SHA-256")
            }
            DownloadResult.Downloaded(sha256)
        } catch (refused: Refused) {
            DownloadResult.Failed(refused.reason)
        } catch (error: IOException) {
            DownloadResult.Failed(error.message ?: error.javaClass.simpleName)
        }
    if (result is DownloadResult.Failed) into.delete()
    return result
}

/** The SHA-256 of what it saved. */
private fun fetch(
    url: String,
    into: File,
    maxBytes: Long,
    progress: (Long) -> Unit,
): String {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        val status = connection.responseCode
        if (status != HttpURLConnection.HTTP_OK) throw Refused("HTTP $status")
        into.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        connection.inputStream.use { input ->
            into.outputStream().use { output ->
                copyLimited(
                    input,
                    output,
                    maxBytes,
                    "the download is over ${limitText(maxBytes)}",
                ) { buffer, read, total ->
                    digest.update(buffer, 0, read)
                    progress(total)
                }
            }
        }
        return digest.digest().hex()
    } finally {
        connection.disconnect()
    }
}

/** Copies until the input ends, refusing with tooLarge past maxBytes. Returns the bytes copied. */
internal fun copyLimited(
    input: InputStream,
    output: OutputStream,
    maxBytes: Long,
    tooLarge: String,
    onChunk: (buffer: ByteArray, read: Int, total: Long) -> Unit = { _, _, _ -> },
): Long {
    val buffer = ByteArray(BUFFER_BYTES)
    var total = 0L
    var read = input.read(buffer)
    while (read >= 0) {
        total += read
        if (total > maxBytes) throw Refused(tooLarge)
        output.write(buffer, 0, read)
        onChunk(buffer, read, total)
        read = input.read(buffer)
    }
    return total
}
