package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.capture.CEMU_TITLES
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.listFolderCommand
import io.github.theprismsystem.muninn.capture.playerFilesFolder
import io.github.theprismsystem.muninn.capture.readFileCommand
import io.github.theprismsystem.muninn.data.fixture
import io.github.theprismsystem.muninn.session.PlayedTitle
import io.github.theprismsystem.muninn.session.sampleCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

private class FolderShell(
    private val answers: Map<List<String>, String>,
    private val failure: Exception? = null,
) : Shell {
    val calls = mutableListOf<List<String>>()

    override suspend fun run(args: List<String>): String {
        calls += args
        failure?.let { throw it }
        return answers[args] ?: error("unexpected $args")
    }
}

class GameLibraryTest {
    private val template = sampleCatalog().players.first()
    private val peanuts = template.copy(id = "peanuts-native", packages = listOf("dev.nxnative.android.peanuts"))
    private val cemu = template.copy(id = "cemu", packages = listOf("info.cemu.cemu"))
    private val eden = template.copy(id = "eden-duo", packages = listOf("dev.igawa6.edenduo"))
    private val folder = playerFilesFolder("dev.nxnative.android.peanuts")
    private val listing = "readiness-0400A3A01EE4C000.txt\nlogs\nctl.txt\nreadiness-0100152000022000.txt\n"

    private fun library(shell: Shell) = ShellGameLibrary(shell, Dispatchers.Unconfined)

    @Test
    fun readsEachReadinessReport() =
        runTest {
            val shell =
                FolderShell(
                    mapOf(
                        listFolderCommand(folder) to listing,
                        readFileCommand("$folder/readiness-0400A3A01EE4C000.txt") to
                            fixture("played/readiness-switch-2.txt"),
                        readFileCommand("$folder/readiness-0100152000022000.txt") to
                            fixture("played/readiness-switch.txt"),
                    ),
                )
            assertEquals(
                listOf(
                    PlayedTitle("Pokemon Pokopia", "0400A3A01EE4C000"),
                    PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000"),
                ),
                library(shell).titles(peanuts),
            )
            assertEquals(3, shell.calls.size)
        }

    @Test
    fun readsOnlyNewReportsAgain() =
        runTest {
            val mario = "$folder/readiness-0100152000022000.txt"
            val pokopia = "$folder/readiness-0400A3A01EE4C000.txt"
            val answers =
                mutableMapOf(
                    listFolderCommand(folder) to "readiness-0100152000022000.txt\n",
                    readFileCommand(mario) to fixture("played/readiness-switch.txt"),
                )
            val shell = FolderShell(answers)
            val library = library(shell)
            library.titles(peanuts)
            answers[listFolderCommand(folder)] = "readiness-0400A3A01EE4C000.txt\nreadiness-0100152000022000.txt\n"
            answers[readFileCommand(pokopia)] = fixture("played/readiness-switch-2.txt")
            assertEquals(
                listOf(
                    PlayedTitle("Pokemon Pokopia", "0400A3A01EE4C000"),
                    PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000"),
                ),
                library.titles(peanuts),
            )
            assertEquals(listOf(listFolderCommand(folder), readFileCommand(pokopia)), shell.calls.drop(2))
        }

    @Test
    fun readsCemusCache() =
        runTest {
            val cache = readFileCommand("${playerFilesFolder("info.cemu.cemu")}/$CEMU_TITLES")
            val shell = FolderShell(mapOf(cache to fixture("played/title_list_cache.xml")))
            assertEquals(2, library(shell).titles(cemu).size)
            assertEquals(listOf(cache), shell.calls)
        }

    @Test
    fun readsNothingForOtherPlayers() =
        runTest {
            val shell = FolderShell(emptyMap())
            assertEquals(emptyList(), library(shell).titles(eden))
            assertEquals(emptyList(), shell.calls)
        }

    @Test
    fun readsNothingWithoutShizuku() =
        runTest {
            for (failure in listOf(ShellUnavailable(), SecurityException("refused"))) {
                val shell = FolderShell(emptyMap(), failure)
                assertEquals(emptyList(), library(shell).titles(peanuts), "$failure")
                assertEquals(1, shell.calls.size, "$failure")
            }
        }

    @Test
    fun skipsAnUnreadableReport() =
        runTest {
            val denied = "cat: $folder/readiness-0400A3A01EE4C000.txt: Permission denied"
            val shell =
                FolderShell(
                    mapOf(
                        listFolderCommand(folder) to listing,
                        readFileCommand("$folder/readiness-0400A3A01EE4C000.txt") to denied,
                        readFileCommand("$folder/readiness-0100152000022000.txt") to
                            fixture("played/readiness-switch.txt"),
                    ),
                )
            assertEquals(listOf("0100152000022000"), library(shell).titles(peanuts).map { it.titleId })
        }

    @Test
    fun readsNothingFromAMissingFolder() =
        runTest {
            val missing = "ls: $folder: No such file or directory"
            val shell = FolderShell(mapOf(listFolderCommand(folder) to missing))
            assertEquals(emptyList(), library(shell).titles(peanuts))
            assertEquals(1, shell.calls.size)
        }
}
