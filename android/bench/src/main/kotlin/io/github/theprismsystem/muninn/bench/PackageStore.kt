package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

const val MAX_PACKAGE_BYTES = 256L shl 20
const val MAX_UNPACKED_BYTES = 1L shl 30

sealed interface Prepared {
    data class Ready(
        val dir: File,
        val libraryName: String,
        val sha256: String,
    ) : Prepared

    data class Failed(
        val reason: String,
    ) : Prepared
}

/** Where driver packages are kept, and what their load checks found. */
interface Packages {
    /** Downloads and unpacks the package unless the same zip already is. */
    fun prepare(
        ref: PackageRef,
        progress: (Long) -> Unit,
    ): Prepared

    /** The load check's outcome for this package's zip, or null when it hasn't run on it. */
    fun outcome(ref: PackageRef): CheckOutcome?

    fun record(
        ref: PackageRef,
        outcome: CheckOutcome,
    )
}

typealias Fetch = (url: String, into: File, maxBytes: Long, sha256: String?, progress: (Long) -> Unit) -> DownloadResult

@Serializable
private data class Entry(
    val sha256: String,
    val libraryName: String,
    val outcome: CheckOutcome? = null,
)

private val indexJson =
    Json {
        ignoreUnknownKeys = true
        classDiscriminator = "kind"
    }

/**
 * Keeps each package unpacked in a folder named by its zip's SHA-256, and an index from package
 * id to that digest, its library and its load-check outcome. An outcome belongs to one zip: a
 * package whose GitHub digest no longer matches is downloaded and checked again.
 */
class PackageStore(
    private val root: File,
    private val fetch: Fetch = ::download,
) : Packages {
    private val indexFile = root.resolve("index.json")
    private val index: MutableMap<String, Entry> = load()

    override fun prepare(
        ref: PackageRef,
        progress: (Long) -> Unit,
    ): Prepared = kept(ref) ?: fetchAndUnpack(ref, index[ref.id], progress)

    /** The package unpacked from this zip, without downloading it, or null when it isn't. */
    fun kept(ref: PackageRef): Prepared.Ready? =
        index[ref.id]
            ?.takeIf { matches(ref, it) && root.resolve(it.sha256).resolve(it.libraryName).isFile }
            ?.let { Prepared.Ready(root.resolve(it.sha256), it.libraryName, it.sha256) }

    private fun fetchAndUnpack(
        ref: PackageRef,
        known: Entry?,
        progress: (Long) -> Unit,
    ): Prepared {
        val partial = root.resolve(".partial").resolve("${UUID.randomUUID()}.zip")
        return try {
            when (val downloaded = fetch(ref.url, partial, MAX_PACKAGE_BYTES, ref.sha256, progress)) {
                is DownloadResult.Failed -> Prepared.Failed(downloaded.reason)
                is DownloadResult.Downloaded -> unpackInto(ref, known, partial, downloaded.sha256)
            }
        } finally {
            partial.delete()
        }
    }

    private fun unpackInto(
        ref: PackageRef,
        known: Entry?,
        zip: File,
        sha256: String,
    ): Prepared {
        val dir = root.resolve(sha256)
        return when (val unpacked = unpack(zip, dir, MAX_UNPACKED_BYTES)) {
            is UnpackResult.Failed -> Prepared.Failed(unpacked.reason)
            is UnpackResult.Unpacked -> {
                // The same zip keeps its outcome; another zip under the same name is checked again.
                val kept = known?.outcome?.takeIf { known.sha256 == sha256 }
                index[ref.id] = Entry(sha256, unpacked.meta.libraryName, kept)
                save()
                Prepared.Ready(dir, unpacked.meta.libraryName, sha256)
            }
        }
    }

    override fun outcome(ref: PackageRef): CheckOutcome? = index[ref.id]?.takeIf { matches(ref, it) }?.outcome

    override fun record(
        ref: PackageRef,
        outcome: CheckOutcome,
    ) {
        val entry = index[ref.id] ?: return
        index[ref.id] = entry.copy(outcome = outcome)
        save()
    }

    /** Without a GitHub digest, a kept zip is taken to be the same one. */
    private fun matches(
        ref: PackageRef,
        entry: Entry,
    ) = ref.sha256 == null || ref.sha256 == entry.sha256

    private fun load(): MutableMap<String, Entry> =
        try {
            if (indexFile.isFile) {
                indexJson
                    .decodeFromString<Map<String, Entry>>(
                        indexFile.readText(),
                    ).toMutableMap()
            } else {
                mutableMapOf()
            }
        } catch (_: IllegalArgumentException) {
            // SerializationException is one of these.
            mutableMapOf()
        }

    private fun save() {
        root.mkdirs()
        val temporary = root.resolve("index.json.tmp")
        temporary.writeText(indexJson.encodeToString(index.toMap()))
        if (!temporary.renameTo(indexFile)) error("couldn't replace ${indexFile.path}")
    }
}
