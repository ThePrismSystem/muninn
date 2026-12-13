package io.github.theprismsystem.muninn.submit

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** One request as the server saw it. */
class SeenRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String?>,
    val body: ByteArray,
)

/** A canned answer. */
data class Answer(
    val status: Int,
    val body: String,
)

/**
 * A real HTTP server on a free local port that answers each request from a queue, so the
 * client is tested over a socket. An empty queue answers 500 with no JSON.
 */
class ApiServer : AutoCloseable {
    val seen = mutableListOf<SeenRequest>()
    private val answers = ArrayDeque<Answer>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { exchange ->
            val headers = listOf("Muninn-Signature", "Muninn-Device", "Content-Encoding", "Content-Type")
            val request =
                SeenRequest(
                    exchange.requestMethod,
                    exchange.requestURI.path,
                    headers.associateWith { exchange.requestHeaders.getFirst(it) },
                    exchange.requestBody.readBytes(),
                )
            val answer =
                synchronized(this) {
                    seen += request
                    answers.removeFirstOrNull()
                } ?: Answer(500, "down")
            val bytes = answer.body.toByteArray()
            exchange.sendResponseHeaders(answer.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        server.start()
    }

    val baseUrl: String = "http://127.0.0.1:${server.address.port}"

    fun answer(vararg queued: Answer): ApiServer = apply { synchronized(this) { answers.addAll(queued) } }

    override fun close() = server.stop(0)
}
