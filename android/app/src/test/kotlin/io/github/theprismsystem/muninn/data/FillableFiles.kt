package io.github.theprismsystem.muninn.data

import java.io.File
import java.io.IOException

/** A folder whose disk refuses every write while [full], as a full disk does, even for root. */
internal class FillableFiles(
    dir: File,
) : AtomicFiles(dir) {
    var full = false

    override fun replaceAll(texts: Map<String, String>) {
        if (full) throw IOException("No space left on device")
        super.replaceAll(texts)
    }
}
