package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Setting
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.Step
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A run held for a setting Muninn read at Start and can't read now. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class RunHoldTest : SessionHarness() {
    private val unread = SettingChange(Setting.PERFORMANCE, "High performance", null)

    @Test
    fun letsTheOwnerRunAnywayForThatRunOnly() {
        thor = DeviceSettings("High performance", "Smart")
        val model = started()
        thor = DeviceSettings(fanSetting = "Smart")
        model.run(SessionAction.Ready)
        assertIs<Step.Switch>(
            model.state.value.session
                ?.step,
        )
        assertEquals(listOf(unread), model.state.value.changes)
        model.run(SessionAction.RunAnyway, SessionAction.ReadDevice)
        assertEquals(emptyList(), model.state.value.changes)
        model.run(SessionAction.Ready)
        assertIs<Step.Playing>(
            model.state.value.session
                ?.step,
        )
        model.run(SessionAction.Save("27.8", "20.1", Glitches.NONE), SessionAction.SkipWait)
        assertIs<Step.Switch>(
            model.state.value.session
                ?.step,
        )
        assertEquals(listOf(unread), model.state.value.changes)
    }

    @Test
    fun offersNoWayPastASettingThatMoved() {
        thor = DeviceSettings("High performance", "Smart")
        val model = started()
        thor = DeviceSettings(fanSetting = "Sport")
        model.run(SessionAction.Ready)
        assertFalse(canRunAnyway(model.state.value.changes))
        model.run(SessionAction.RunAnyway, SessionAction.Ready)
        assertIs<Step.Switch>(
            model.state.value.session
                ?.step,
        )
        assertEquals(listOf(SettingChange(Setting.FAN, "Smart", "Sport")), model.state.value.changes)
    }

    @Test
    fun offersToRunAnywayOnlyWhenNothingCanBeSetBack() {
        assertTrue(canRunAnyway(listOf(unread)))
        assertFalse(canRunAnyway(emptyList()))
        assertFalse(canRunAnyway(listOf(unread, SettingChange(Setting.FAN, "Smart", "Sport"))))
    }
}
