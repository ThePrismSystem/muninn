package io.github.theprismsystem.muninn.data

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** What the test server answers for one path. */
data class Served(
    val status: Int,
    val body: String,
    val etag: String? = null,
)

/**
 * A real HTTP server on a free local port, so the fetcher and the cache are tested over a
 * socket rather than against a fake. A request whose If-None-Match matches the ETag gets 304.
 */
class TestServer : AutoCloseable {
    val routes = mutableMapOf<String, Served>()
    val requests = mutableListOf<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            synchronized(requests) { requests += path }
            val served = routes[path] ?: Served(NOT_FOUND, "missing")
            val matched = served.etag != null && exchange.requestHeaders.getFirst("If-None-Match") == served.etag
            served.etag?.let { exchange.responseHeaders.add("ETag", it) }
            if (matched) {
                exchange.sendResponseHeaders(NOT_MODIFIED, -1)
            } else {
                val bytes = served.body.toByteArray()
                exchange.sendResponseHeaders(served.status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        server.start()
    }

    val baseUrl: String = "http://127.0.0.1:${server.address.port}/data/"

    /** Serves the site's sample as the published files, each with its own ETag. */
    fun serveSample(tag: String = "v1"): TestServer =
        apply {
            routes["/data/dataset.json"] = Served(OK, fixture("sample/dataset.json"), "\"dataset-$tag\"")
            routes["/data/catalog.json"] = Served(OK, fixture("sample/catalog.json"), "\"catalog-$tag\"")
        }

    override fun close() = server.stop(0)

    companion object {
        const val OK = 200
        const val NOT_MODIFIED = 304
        const val NOT_FOUND = 404
        const val SERVER_ERROR = 500
    }
}
