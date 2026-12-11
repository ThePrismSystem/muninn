package io.github.theprismsystem.muninn.data

import org.junit.After
import org.junit.Test
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertIs

class UrlConnectionFetcherTest {
    private val server = TestServer().serveSample()
    private val fetcher = UrlConnectionFetcher()

    @After
    fun stop() = server.close()

    @Test
    fun fetchesTheFileWithItsEtag() {
        val result = assertIs<FetchResult.Fetched>(fetcher.get(server.baseUrl + "dataset.json", null))
        assertEquals(fixture("sample/dataset.json"), result.text)
        assertEquals("\"dataset-v1\"", result.etag)
    }

    @Test
    fun answersNotModifiedForTheSameEtag() {
        assertEquals(FetchResult.NotModified, fetcher.get(server.baseUrl + "dataset.json", "\"dataset-v1\""))
        assertIs<FetchResult.Fetched>(fetcher.get(server.baseUrl + "dataset.json", "\"dataset-v0\""))
    }

    @Test
    fun failsOnAServerError() {
        server.routes["/data/dataset.json"] = Served(TestServer.SERVER_ERROR, "down")
        assertIs<FetchResult.Failed>(fetcher.get(server.baseUrl + "dataset.json", null))
    }

    @Test
    fun failsOnABodyPastTheLimit() {
        val small = UrlConnectionFetcher(maxBytes = 1024)
        assertIs<FetchResult.Failed>(small.get(server.baseUrl + "dataset.json", null))
        server.routes["/data/small.json"] = Served(TestServer.OK, "{}")
        assertEquals(FetchResult.Fetched("{}", null), small.get(server.baseUrl + "small.json", null))
    }

    @Test
    fun failsWhenNothingListens() {
        val port = ServerSocket(0).use { it.localPort }
        assertIs<FetchResult.Failed>(fetcher.get("http://127.0.0.1:$port/data/dataset.json", null))
    }
}
