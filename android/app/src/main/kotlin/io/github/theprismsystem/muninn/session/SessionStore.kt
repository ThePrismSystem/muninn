package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.AtomicFiles
import kotlinx.serialization.json.Json
import java.io.File

private const val FILE = "session.json"

/** The session in progress, on disk, so the owner can leave Muninn to play and come back. */
class SessionStore internal constructor(
    private val files: AtomicFiles,
) {
    constructor(dir: File) : this(AtomicFiles(dir))

    private val format = Json

    /** The saved session, or null; a file that can't be read (a SerializationException is an
     *  IllegalArgumentException) is deleted. */
    fun load(): Session? {
        val text = files.read(FILE) ?: return null
        return try {
            format.decodeFromString(Session.serializer(), text)
        } catch (_: IllegalArgumentException) {
            files.delete(FILE)
            null
        }
    }

    /** Whether a session is saved, without decoding it: cheap enough for the main thread at launch. */
    fun saved(): Boolean = FILE in files.names()

    fun save(session: Session) = files.replace(FILE, format.encodeToString(Session.serializer(), session))

    fun clear() = files.delete(FILE)
}
