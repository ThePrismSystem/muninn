package io.github.theprismsystem.muninn.data

import org.junit.Test
import kotlin.test.assertEquals

class SampleSourceTest {
    @Test
    fun loadsTheSitesSample() {
        val read = mutableListOf<String>()
        val data =
            SampleSource { name ->
                read += name
                fixture(name)
            }.load()
        assertEquals(listOf("sample/dataset.json", "sample/catalog.json"), read)
        assertEquals(7, data.dataset.results.size)
        assertEquals(4, data.catalog.consoles.size)
    }
}
