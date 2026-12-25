package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.AtomicFiles
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

private const val FILE = "session.json"

/** Where a session this version can't read goes, so a later version can still try it. */
private const val UNREADABLE = "session-unreadable.json"

/** The saved session, or null; [setAside] when this read found a file it couldn't decode and moved it aside. */
data class SavedSession(
    val session: Session?,
    val setAside: Boolean = false,
)

/** The session in progress, on disk, so the owner can leave Muninn to play and come back. */
class SessionStore internal constructor(
    private val files: AtomicFiles,
) {
    constructor(dir: File) : this(AtomicFiles(dir))

    /** The file outlives the version that wrote it, so a field this version lacks is skipped. */
    private val format = Json { ignoreUnknownKeys = true }

    /** The saved session. A file that can't be decoded (a SerializationException is an
     *  IllegalArgumentException) is moved aside, so a later version can still try it. */
    fun read(): SavedSession {
        val text = files.read(FILE) ?: return SavedSession(null)
        return try {
            SavedSession(format.decodeFromString(Session.serializer(), text))
        } catch (_: IllegalArgumentException) {
            try {
                files.move(FILE, UNREADABLE)
            } catch (_: IOException) {
                files.delete(FILE)
            }
            SavedSession(null, setAside = true)
        }
    }

    fun load(): Session? = read().session

    /** Whether a session is saved, without decoding it: cheap enough for the main thread at launch. */
    fun saved(): Boolean = FILE in files.names()

    fun save(session: Session) = files.replace(FILE, format.encodeToString(Session.serializer(), session))

    fun clear() = files.delete(FILE)
}
