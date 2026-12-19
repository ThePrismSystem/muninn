package io.github.theprismsystem.muninn.bench

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A zip built from hand-written bytes: never a real driver. */
fun zipOf(vararg files: Pair<String, ByteArray>): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        for ((name, body) in files) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(body)
            zip.closeEntry()
        }
    }
    return bytes.toByteArray()
}

fun meta(library: String?): ByteArray =
    (
        """{"schemaVersion":1,"name":"Made-up Turnip","vendor":"Mesa","driverVersion":"26.0.0","minApi":35""" +
            (library?.let { ""","libraryName":"$it"""" } ?: "") +
            "}"
    ).toByteArray()

val fakeLibrary = "not a real driver".toByteArray()

/** A package zip with meta.json and the library it names. */
fun packageZip(library: String = "vulkan.fake.so"): ByteArray =
    zipOf(
        "meta.json" to meta(library),
        library to fakeLibrary,
    )
