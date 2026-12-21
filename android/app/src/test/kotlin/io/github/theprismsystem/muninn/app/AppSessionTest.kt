package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.InstalledApp
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.VITA_NEXT
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.session.withApp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Sessions in an app the catalog lacks, from picking it to opening it. */
internal class AppSessionTest : SessionHarness() {
    @Test
    fun looksForAppsOnlyWhenAsked() {
        installedApps = listOf(InstalledApp("org.example.notes", "Notes", emptyList()))
        val model = model()
        assertNull(model.state.value.apps)
        assertEquals(
            emptyList(),
            model
                .run(SessionAction.FindApps)
                .state.value.apps,
        )
    }

    @Test
    fun readsTheVersionOfTheAppPickedLast() {
        val fork = VITA_NEXT.copy(packageName = "org.example.vita.fork", name = "Vita Fork")
        facts.installed = mapOf(fork.packageName to "2.0")
        val model = model().run(SessionAction.Edit { ready.withApp(VITA_NEXT, "switch") })
        assertEquals(listOf(SetupIssue.NotInstalled("Vita Next")), model.state.value.issues)
        model.run(SessionAction.Edit { it.withApp(fork, "switch") })
        assertEquals("2.0", model.state.value.installedVersion)
        assertEquals(emptyList(), model.state.value.issues)
        model.run(SessionAction.Edit { ready })
        assertEquals(listOf(SetupIssue.NotInstalled("Eden Duo")), model.state.value.issues)
    }

    @Test
    fun recordsAnAppTheCatalogLacks() {
        facts.installed = mapOf(VITA_NEXT.packageName to "0.9.2")
        runs.ready = RecordReadiness.READY
        val model =
            model().run(
                SessionAction.OpenSetup(Entry.RECORDED),
                SessionAction.Edit { ready.withApp(VITA_NEXT, "switch") },
                SessionAction.Start,
            )
        val session = assertNotNull(model.state.value.session)
        assertEquals("other", session.info.player)
        assertEquals(VITA_NEXT, session.info.app)
        assertEquals("0.9.2", session.info.playerVersion)
        model.run(SessionAction.SkipWait)
        assertEquals(
            listOf(VITA_NEXT.packageName),
            runs.armed
                .single()
                .first.packages,
        )
        assertEquals(
            "Vita Next",
            runs.armed
                .single()
                .second.player,
        )
    }
}
