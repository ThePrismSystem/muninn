package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.capture.CEMU_TITLES
import io.github.theprismsystem.muninn.capture.GAME_LIST_PACKAGES
import io.github.theprismsystem.muninn.capture.GameFiles
import io.github.theprismsystem.muninn.capture.READINESS_FILE
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellSession
import io.github.theprismsystem.muninn.capture.listFolderCommand
import io.github.theprismsystem.muninn.capture.playerFilesFolder
import io.github.theprismsystem.muninn.capture.readFileCommand
import io.github.theprismsystem.muninn.data.PlayerEntry
import io.github.theprismsystem.muninn.session.PlayedTitle
import io.github.theprismsystem.muninn.session.cemuTitles
import io.github.theprismsystem.muninn.session.readinessTitle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** The games a player says the owner has run in it; empty for a player that keeps no list Muninn reads. */
fun interface GameLibrary {
    suspend fun titles(player: PlayerEntry): List<PlayedTitle>
}

/** Reads the players' game lists through the Shizuku shell; without Shizuku there are none. */
class ShellGameLibrary(
    private val shell: Shell,
    private val io: CoroutineDispatcher,
) : GameLibrary {
    /** Each report read, by path: its name holds the title ID, so a report once read names the same game. */
    private val reports = ConcurrentHashMap<String, PlayedTitle>()

    override suspend fun titles(player: PlayerEntry): List<PlayedTitle> {
        val pkg = player.packages.firstOrNull { it in GAME_LIST_PACKAGES } ?: return emptyList()
        val folder = playerFilesFolder(pkg)
        val session = ShellSession(shell)
        return withContext(io) {
            when (GAME_LIST_PACKAGES.getValue(pkg)) {
                GameFiles.READINESS ->
                    session
                        .run(listFolderCommand(folder))
                        .orEmpty()
                        .lines()
                        .map { it.trim() }
                        .filter { READINESS_FILE.matches(it) }
                        .mapNotNull { name -> report(session, "$folder/$name") }
                GameFiles.CEMU -> session.run(readFileCommand("$folder/$CEMU_TITLES"))?.let(::cemuTitles).orEmpty()
            }
        }
    }

    private suspend fun report(
        session: ShellSession,
        path: String,
    ): PlayedTitle? =
        reports[path] ?: session.run(readFileCommand(path))?.let(::readinessTitle)?.also { reports[path] = it }
}
