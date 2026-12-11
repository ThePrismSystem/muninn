package io.github.theprismsystem.muninn.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

sealed interface FetchResult {
    data class Fetched(
        val text: String,
        val etag: String?,
    ) : FetchResult

    /** The server's copy matches the ETag sent, so the cached copy stands. */
    data object NotModified : FetchResult

    data class Failed(
        val reason: String,
    ) : FetchResult
}

/** Gets one published file, sending the ETag of the copy already cached. */
fun interface Fetcher {
    fun get(
        url: String,
        etag: String?,
    ): FetchResult
}

private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000

/** A dataset this size is far past anything scoring writes; stop reading rather than run out of memory. */
private const val MAX_BYTES = 32 shl 20

class UrlConnectionFetcher(
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS,
    private val maxBytes: Int = MAX_BYTES,
) : Fetcher {
    override fun get(
        url: String,
        etag: String?,
    ): FetchResult {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            etag?.let { connection.setRequestProperty("If-None-Match", it) }
            when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> read(connection)
                HttpURLConnection.HTTP_NOT_MODIFIED -> FetchResult.NotModified
                else -> FetchResult.Failed("HTTP $status from $url")
            }
        } catch (error: IOException) {
            FetchResult.Failed(error.message ?: error.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
    }

    private fun read(connection: HttpURLConnection): FetchResult {
        val bytes = connection.inputStream.use { it.readNBytes(maxBytes + 1) }
        return if (bytes.size > maxBytes) {
            FetchResult.Failed("${connection.url} is over $maxBytes bytes")
        } else {
            FetchResult.Fetched(bytes.decodeToString(), connection.getHeaderField("ETag"))
        }
    }
}
