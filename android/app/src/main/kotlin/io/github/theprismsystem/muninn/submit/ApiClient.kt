package io.github.theprismsystem.muninn.submit

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** What the API answered. Any answer that isn't the API's own JSON counts as unreachable. */
sealed interface ApiResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : ApiResult<T>

    /** The API's own error, by its code (see api/README.md). */
    data class Refused(
        val status: Int,
        val code: String,
        val message: String,
    ) : ApiResult<Nothing> {
        val error: ErrorCode get() = ErrorCode.of(code)
    }

    data class Unreachable(
        val reason: String,
    ) : ApiResult<Nothing>
}

@Serializable
data class Issue(
    val path: String,
    val message: String,
)

/** A session's status on the server, with the issues of a refused one. */
@Serializable
data class Received(
    val status: String,
    val issues: List<Issue> = emptyList(),
)

@Serializable
private data class Registered(
    val deviceKey: String,
)

@Serializable
private data class ApiError(
    val error: String,
    val message: String,
)

/** The endpoints the app calls. */
interface Api {
    fun register(body: SignedBody): ApiResult<String>

    fun upload(
        id: String,
        deviceKey: String,
        body: SignedBody,
    ): ApiResult<Received>

    fun status(id: String): ApiResult<Received>

    /** How far the server's clock was ahead of this phone's at its last answer; null before any. */
    fun clockOffset(): Duration?
}

private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000
private val SUCCESS = 200..299

/** The Muninn API over HttpURLConnection. It never logs a body or a header. */
class ApiClient(
    private val baseUrl: String,
    private val clock: Clock = Clock.systemUTC(),
) : Api {
    private val format = Json { ignoreUnknownKeys = true }

    @Volatile
    private var offset: Duration? = null

    override fun clockOffset(): Duration? = offset

    override fun register(body: SignedBody): ApiResult<String> =
        when (val result = call("POST", "/v1/devices", body, "application/json", null, Registered.serializer())) {
            is ApiResult.Ok -> ApiResult.Ok(result.value.deviceKey)
            is ApiResult.Refused -> result
            is ApiResult.Unreachable -> result
        }

    override fun upload(
        id: String,
        deviceKey: String,
        body: SignedBody,
    ): ApiResult<Received> = call("PUT", "/v1/sessions/$id", body, "application/gzip", deviceKey, Received.serializer())

    override fun status(id: String): ApiResult<Received> =
        call("GET", "/v1/sessions/$id", null, null, null, Received.serializer())

    @Suppress("LongParameterList")
    private fun <T> call(
        method: String,
        path: String,
        body: SignedBody?,
        contentType: String?,
        deviceKey: String?,
        answer: KSerializer<T>,
    ): ApiResult<T> {
        val connection = URI(baseUrl + path).toURL().openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            deviceKey?.let { connection.setRequestProperty("Muninn-Device", it) }
            if (body != null) {
                connection.setRequestProperty("Muninn-Signature", body.signature)
                contentType?.let { connection.setRequestProperty("Content-Type", it) }
                // Buffered rather than streamed: in streaming mode the JDK drops a 401's body,
                // which carries the API's error code. Bodies are at most about a megabyte.
                connection.doOutput = true
                connection.outputStream.use { it.write(body.bytes) }
            }
            read(connection, answer)
        } catch (error: IOException) {
            ApiResult.Unreachable(error.message ?: error.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> read(
        connection: HttpURLConnection,
        answer: KSerializer<T>,
    ): ApiResult<T> {
        val status = connection.responseCode
        // Every answer carries the server's time, in whole seconds.
        connection.getHeaderFieldDate("Date", 0L).takeIf { it > 0L }?.let {
            offset = Duration.between(clock.instant(), Instant.ofEpochMilli(it))
        }
        val stream = if (status in SUCCESS) connection.inputStream else connection.errorStream
        val text = stream?.use { it.readBytes().decodeToString() }.orEmpty()
        return try {
            if (status in SUCCESS) {
                ApiResult.Ok(format.decodeFromString(answer, text))
            } else {
                val error = format.decodeFromString(ApiError.serializer(), text)
                ApiResult.Refused(status, error.error, error.message)
            }
        } catch (_: IllegalArgumentException) {
            ApiResult.Unreachable("HTTP $status with an answer that isn't the API's")
        }
    }
}
