package io.github.theprismsystem.muninn.ui.screens

import io.github.theprismsystem.muninn.app.DriverGroup
import io.github.theprismsystem.muninn.session.RequestedApp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PickerTokenTest {
    @Test
    fun bringsBackTheSamePickerAfterTheProcessIsKilled() {
        listOf(Picker.Player, Picker.Apps, Picker.Game, Picker.Sources).forEach {
            assertEquals(it, pickerOf(it.token()))
        }
    }

    @Test
    fun bringsBackTheListAboveAPickerBuiltFromLiveData() {
        val app = RequestedApp("org.vita3k.next", "Vita Next", listOf("libhook_impl.so"))
        assertEquals(Picker.Apps, pickerOf(Picker.AppConsole(app).token()))
        assertEquals(Picker.Sources, pickerOf(Picker.Releases(DriverGroup("K11MCH1", emptyList())).token()))
    }

    @Test
    fun bringsBackTheFormForAnythingElse() {
        assertNull(pickerOf("a picker from a later version"))
    }
}
