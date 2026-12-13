package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GpuGroupDetectorTest {
    @Test
    fun knowsTheThorsTwoChips() {
        assertEquals(GpuGroup.ADRENO_740, detectGroup("SM8550"))
        assertEquals(GpuGroup.ADRENO_650, detectGroup("SM8250"))
        assertEquals(GpuGroup.ADRENO_650, detectGroup("SM8250-AB"))
    }

    @Test
    fun knowsTheChipsByTheirEmbeddedNames() {
        assertEquals(GpuGroup.ADRENO_740, detectGroup("QCS8550"))
        assertEquals(GpuGroup.ADRENO_650, detectGroup("QCS8250"))
    }

    @Test
    fun knowsNoOtherChip() {
        assertNull(detectGroup("SM8650"))
        assertNull(detectGroup(""))
    }
}
