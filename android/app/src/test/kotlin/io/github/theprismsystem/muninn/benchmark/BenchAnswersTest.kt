package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class BenchAnswersTest {
    @Test
    fun aReadableStateDecodes() = assertEquals(PrepareState.Ready, decodedState(BenchJson.encode(PrepareState.Ready)))

    @Test
    fun anUnreadableStateIsAFailure() =
        assertEquals(PrepareState.Failed("Muninn Bench answered with something unreadable"), decodedState("{\"type\":"))

    @Test
    fun aReadableEventDecodes() = assertEquals(SceneEvent.Done, decodedEvent(BenchJson.encode(SceneEvent.Done)))

    @Test
    fun anUnreadableEventIsAFailure() =
        assertEquals(SceneEvent.Failed("Muninn Bench answered with something unreadable"), decodedEvent("not json"))
}
