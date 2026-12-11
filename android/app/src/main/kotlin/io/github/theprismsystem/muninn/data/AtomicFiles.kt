package io.github.theprismsystem.muninn.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Text files in one folder. Each write goes beside its file and is renamed into place, so a
 *  reader never sees half a file. */
internal class AtomicFiles(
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

    fun replace(
        name: String,
        text: String,
    ) {
        dir.mkdirs()
        val temporary = file("$name.tmp")
        try {
            temporary.writeText(text)
            Files.move(
                temporary.toPath(),
                file(name).toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (error: IOException) {
            temporary.delete()
            throw error
        }
    }
}
