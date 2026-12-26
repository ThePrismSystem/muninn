package io.github.theprismsystem.muninn.session

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val session =
        Session(
            id = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10",
            info =
                SessionInfo(
                    "switch",
                    "eden-duo",
                    "alpha-quest",
                    30.0,
                    "High performance",
                    "Smart",
                    "thor-pro",
                    "Adreno 740",
                    "AYN-Thor-13-20240101",
                    "1.4.1",
                ),
            order = listOf(CustomDriver("k11mch1", "v26.1.0"), StockDriver("V@0762.10")),
            startTempC = 33.8,
            runs = fixtureRuns().take(1),
            step = Step.Playing(1, 34.6),
        )

    @Test
    fun keepsASessionAcrossARestart() {
        SessionStore(folder.root).save(session)
        assertEquals(session, SessionStore(folder.root).load())
    }

    @Test
    fun keepsTheAppOfASessionOutsideTheCatalog() {
        val request = session.copy(info = session.info.copy(player = OTHER_PLAYER, app = VITA_NEXT))
        SessionStore(folder.root).save(request)
        assertEquals(request, SessionStore(folder.root).load())
    }

    @Test
    fun setsAsideAFileItCantRead() {
        val store = SessionStore(folder.root)
        store.save(session)
        val file = File(folder.root, "session.json")
        val text = file.readText().take(40)
        file.writeText(text)
        assertEquals(SavedSession(null, setAside = true), store.read())
        assertFalse(store.saved())
        assertEquals(text, File(folder.root, "session-unreadable.json").readText())
        assertEquals(SavedSession(null, setAside = false), store.read())
    }

    @Test
    fun readsAFieldItDoesntKnow() {
        SessionStore(folder.root).save(session)
        val file = File(folder.root, "session.json")
        file.writeText(file.readText().replaceFirst("{", """{"note":"from a later version","""))
        assertEquals(session, SessionStore(folder.root).load())
    }

    @Test
    fun readsATypedSessionSavedBeforeRecordedRuns() {
        File(folder.root, "session.json").writeText(
            """
            {"id":"3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10",
            "info":{"console":"switch","player":"eden-duo","game":"alpha-quest","targetFps":30.0,
            "performanceMode":"High performance","fanSetting":"Smart","thorModel":"thor-pro",
            "gpu":"Adreno 740","androidBuild":"AYN-Thor-13-20240101","playerVersion":"1.4.1"},
            "order":[{"kind":"custom","source":"k11mch1","release":"v26.1.0"},{"kind":"stock","version":"V@0762.10"}],
            "startTempC":33.8,
            "runs":[{"driver":{"kind":"custom","source":"k11mch1","release":"v26.1.0"},"order":0,
            "startTempC":33.8,"endTempC":36.2,"glitches":"none","averageFps":27.8,"onePercentLowFps":20.1}],
            "step":{"type":"done"}}
            """.trimIndent(),
        )
        val loaded = SessionStore(folder.root).load()
        assertEquals(Entry.TYPED, loaded?.entry)
        // Saved before Muninn read the Thor's settings: the owner picked them all.
        assertEquals(DeviceSettings(), loaded?.info?.read)
        assertEquals(fixtureRuns().take(1), loaded?.runs)
    }

    @Test
    fun keepsARecordedSession() {
        val run =
            RecordedRun(CustomDriver("k11mch1", "v26.1.0"), 0, 33.8, 36.2, Glitches.MINOR, listOf(0L, 16_666_667L))
        val recorded = session.copy(runs = listOf(run), entry = Entry.RECORDED, incompleteRuns = setOf(0))
        SessionStore(folder.root).save(recorded)
        assertEquals(recorded, SessionStore(folder.root).load())
    }

    @Test
    fun refusesRunsOfTheOtherEntry() {
        val recorded =
            RecordedRun(CustomDriver("k11mch1", "v26.1.0"), 0, 33.8, 36.2, Glitches.MINOR, listOf(0L, 16_666_667L))
        assertFailsWith<IllegalArgumentException> { session.copy(entry = Entry.RECORDED) }
        assertFailsWith<IllegalArgumentException> { session.copy(runs = listOf(recorded)) }
        // A file that mixes them is set aside like any other it can't read.
        val store = SessionStore(folder.root)
        store.save(session)
        val file = File(folder.root, "session.json")
        file.writeText(file.readText().replace("\"step\":", "\"entry\":\"recorded\",\"step\":"))
        assertEquals(SavedSession(null, setAside = true), store.read())
    }

    @Test
    fun saysWhetherASessionIsSavedWithoutReadingIt() {
        val store = SessionStore(folder.root)
        assertFalse(store.saved())
        store.save(session)
        assertTrue(store.saved())
        store.clear()
        assertFalse(store.saved())
    }

    @Test
    fun clearsTheSession() {
        val store = SessionStore(folder.root)
        store.save(session)
        store.clear()
        assertNull(store.load())
        assertNull(SessionStore(folder.root).load())
    }
}
