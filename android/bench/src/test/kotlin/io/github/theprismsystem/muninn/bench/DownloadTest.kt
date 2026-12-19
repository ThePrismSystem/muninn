package io.github.theprismsystem.muninn.bench

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class DownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val body = "made-up driver package".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }

    private fun into() = folder.root.resolve("package.zip")

    @Test
    fun savesTheBytesAndTheirSha256() {
        TestServer().use { server ->
            server.routes["/p.zip"] = Route.Bytes(body)
            val seen = mutableListOf<Long>()
            val result = download(server.url("/p.zip"), into(), 1_000, digest) { seen += it }
            assertEquals(DownloadResult.Downloaded(digest), result)
            assertEquals(body.toList(), into().readBytes().toList())
            assertEquals(body.size.toLong(), seen.last())
        }
    }

    @Test
    fun followsARedirect() {
        TestServer().use { server ->
            server.routes["/releases/download/p.zip"] = Route.Redirect("/objects/p.zip")
            server.routes["/objects/p.zip"] = Route.Bytes(body)
            assertEquals(
                DownloadResult.Downloaded(
                    digest,
                ),
                download(server.url("/releases/download/p.zip"), into(), 1_000, digest) {
                },
            )
        }
    }

    @Test
    fun refusesBytesThatDontMatchTheDigest() {
        TestServer().use { server ->
            server.routes["/p.zip"] = Route.Bytes(body)
            val result = download(server.url("/p.zip"), into(), 1_000, "00".repeat(32)) {}
            assertEquals(DownloadResult.Failed("the download didn't match GitHub's SHA-256"), result)
            assertFalse(into().exists())
        }
    }

    @Test
    fun acceptsAPackageWithoutADigest() {
        TestServer().use { server ->
            server.routes["/p.zip"] = Route.Bytes(body)
            assertEquals(DownloadResult.Downloaded(digest), download(server.url("/p.zip"), into(), 1_000, null) {})
        }
    }

    @Test
    fun stopsPastTheSizeLimit() {
        TestServer().use { server ->
            server.routes["/p.zip"] = Route.Bytes(ByteArray(3 shl 20))
            val result = download(server.url("/p.zip"), into(), 2L shl 20, null) {}
            assertEquals(DownloadResult.Failed("the download is over 2 MB"), result)
            assertFalse(into().exists())
        }
    }

    @Test
    fun reportsAnHttpError() {
        TestServer().use { server ->
            assertEquals(
                DownloadResult.Failed("HTTP 404"),
                download(server.url("/missing.zip"), into(), 1_000, null) {},
            )
        }
    }

    @Test
    fun aServerThatIsGoneFails() {
        val url = TestServer().use { it.url("/p.zip") }
        assertIs<DownloadResult.Failed>(download(url, into(), 1_000, null) {})
        assertFalse(into().exists())
    }
}
