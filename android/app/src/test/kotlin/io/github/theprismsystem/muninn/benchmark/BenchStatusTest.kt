package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import org.junit.Test
import kotlin.test.assertEquals

class BenchStatusTest {
    private fun report(version: Int = CONTRACT_VERSION) =
        BenchReport(version, "0.0.0", busy = false, packages = emptyList())

    @Test
    fun aReportIsConnected() {
        assertEquals(BenchStatus.Connected(report()), statusOf(BenchJson.encode(report())))
    }

    @Test
    fun aContractMismatchSaysSo() {
        assertEquals(
            BenchStatus.Failed("Muninn Bench is newer than this Muninn: update Muninn"),
            statusOf(BenchJson.encode(report(CONTRACT_VERSION + 1))),
        )
        assertEquals(
            BenchStatus.Failed("Muninn Bench is older than this Muninn: update Muninn Bench"),
            statusOf(BenchJson.encode(report(CONTRACT_VERSION - 1))),
        )
    }

    @Test
    fun aNewerReportWithANewShapeStillSaysWhichIsOlder() {
        assertEquals(
            BenchStatus.Failed("Muninn Bench is newer than this Muninn: update Muninn"),
            statusOf("""{"contractVersion":${CONTRACT_VERSION + 1},"drivers":{}}"""),
        )
    }

    @Test
    fun anUnreadableReportFails() {
        val unreadable = BenchStatus.Failed("Muninn Bench sent a report this Muninn can't read")
        assertEquals(unreadable, statusOf("{ not json"))
        assertEquals(unreadable, statusOf("""{"contractVersion":$CONTRACT_VERSION}"""))
        assertEquals(unreadable, statusOf("[]"))
    }
}
