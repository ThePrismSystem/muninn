package io.github.theprismsystem.muninn.bench

import org.junit.Test
import kotlin.test.assertEquals

class SizesTest {
    @Test
    fun aLimitReadsInWholeGigabytesOrElseMegabytes() {
        assertEquals("1 GB", limitText(1L shl 30))
        assertEquals("256 MB", limitText(256L shl 20))
        assertEquals("1025 MB", limitText((1L shl 30) + (1L shl 20)))
    }
}
