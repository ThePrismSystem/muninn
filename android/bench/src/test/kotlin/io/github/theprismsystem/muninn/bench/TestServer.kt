package io.github.theprismsystem.muninn.bench

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** What the test server answers for one path: bytes, an HTTP error, or a redirect. */
sealed interface Route {
    data class Bytes(
        val body: ByteArray,
    ) : Route

    data class Status(
        val code: Int,
    ) : Route

    data class Redirect(
        val to: String,
    ) : Route
}

/** A real HTTP server on a free local port, so downloads are tested over a socket. */
class TestServer : AutoCloseable {
    val routes = mutableMapOf<String, Route>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { exchange ->
            when (val route = routes[exchange.requestURI.path] ?: Route.Status(NOT_FOUND)) {
                is Route.Bytes -> {
                    exchange.sendResponseHeaders(OK, route.body.size.toLong())
                    exchange.responseBody.use { it.write(route.body) }
                }
                is Route.Status -> exchange.sendResponseHeaders(route.code, -1)
                is Route.Redirect -> {
                    exchange.responseHeaders.add("Location", url(route.to))
                    exchange.sendResponseHeaders(FOUND, -1)
                }
            }
            exchange.close()
        }
        server.start()
    }

    fun url(path: String): String = "http://127.0.0.1:${server.address.port}$path"

    override fun close() = server.stop(0)

    companion object {
        const val OK = 200
        const val FOUND = 302
        const val NOT_FOUND = 404
    }
}
