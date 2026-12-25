package io.github.theprismsystem.muninn.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Text files in one folder. Each write goes beside its file, reaches the disk and is renamed
 *  into place, so a reader never sees half a file, even after a power cut. Open so tests can
 *  stand in a disk that refuses writes. */
internal open class AtomicFiles(
    private val dir: File,
) {
    private fun file(name: String) = File(dir, name)

    fun read(name: String): String? = file(name).takeIf { it.isFile }?.readText()

    /** The names of the files written whole, leaving out any write a crash cut short. */
    fun names(): List<String> =
        dir
            .listFiles()
            .orEmpty()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .map { it.name }

    fun delete(name: String) {
        file(name).delete()
    }

    /** Renames [from] to [to], replacing whatever [to] held. */
    fun move(
        from: String,
        to: String,
    ) {
        Files.move(file(from).toPath(), file(to).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun replace(
        name: String,
        text: String,
    ) = replaceAll(mapOf(name to text))

    /**
     * Writes every file beside its place before any replaces the old one, so a write that fails
     * leaves all of them as they were. Only a rename failing midway could split the set.
     */
    open fun replaceAll(texts: Map<String, String>) {
        dir.mkdirs()
        val temporaries = texts.keys.associateWith { file("$it.tmp") }
        try {
            texts.forEach { (name, text) ->
                FileOutputStream(temporaries.getValue(name)).use { out ->
                    out.write(text.toByteArray())
                    // Without this the rename can reach the disk before the text, leaving an empty file.
                    out.fd.sync()
                }
            }
            temporaries.forEach { (name, temporary) ->
                Files.move(
                    temporary.toPath(),
                    file(name).toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            }
        } catch (error: IOException) {
            temporaries.values.forEach { if (it.isFile) it.delete() }
            throw error
        }
    }
}
