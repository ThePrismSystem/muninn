package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.SettingsReader
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.settingChanges

/** The actions that start a run, each held while a setting read at Start has moved. */
internal val RUN_STARTS = setOf(SessionAction.Ready, SessionAction.SkipWait, SessionAction.OpenPlayer)

/** Reads the Thor's settings for Record and says what has moved since a session's Start. */
internal class ThorWatch(
    private val reader: SettingsReader,
) {
    suspend fun read(ask: Boolean = false): Reading = reader.read(ask)

    /**
     * Compares only what Start read, so the owner's own picks never hold a run. With
     * [allowUnread], a setting that can't be read now doesn't hold it.
     */
    fun changes(
        session: Session?,
        reading: Reading,
        allowUnread: Boolean = false,
    ): List<SettingChange> =
        session
            ?.let { settingChanges(it.info.read, reading.settings) }
            .orEmpty()
            .filterNot { allowUnread && it.now == null }
}

/** Run anyway is offered only when nothing that holds the run could be set back: each can't be read now. */
fun canRunAnyway(changes: List<SettingChange>): Boolean = changes.isNotEmpty() && changes.all { it.now == null }
