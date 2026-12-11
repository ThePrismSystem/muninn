package io.github.theprismsystem.muninn.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant

/** Where the nightly job publishes the dataset and catalog. */
const val DATA_URL = "https://muninn-thor.theprismsystem965.workers.dev/data/"

enum class Failure { UNREACHABLE, NEWER_FORMAT, BAD_DATA }

sealed interface RefreshResult {
    data class Updated(
        val data: ResultsData,
    ) : RefreshResult

    data object Unchanged : RefreshResult

    data class Failed(
        val failure: Failure,
    ) : RefreshResult
}

private const val DATASET = "dataset.json"
private const val CATALOG = "catalog.json"
private const val CHECKED = "checked"

/**
 * The published dataset and catalog, cached in [cacheDir] for offline use. A refresh
 * replaces the cache only when both files parse; anything less leaves it as it was.
 */
class LiveSource(
    private val fetcher: Fetcher,
    cacheDir: File,
    private val baseUrl: String,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val files = CacheFiles(cacheDir)
    private val refreshing = Mutex()

    private fun read(name: String): String? = files.read(name)

    /** The cached data, or null when there is none or it no longer parses. */
    fun cached(): ResultsData? {
        val dataset = read(DATASET)
        val catalog = read(CATALOG)
        return if (dataset == null || catalog == null) null else parsed(dataset, catalog).getOrNull()
    }

    /** When a refresh last reached the server and came back with usable data. */
    fun lastChecked(): Instant? = read(CHECKED)?.trim()?.toLongOrNull()?.let(Instant::ofEpochMilli)

    /** One at a time: a refresh started while another runs waits for it, so two never write the cache at once. */
    suspend fun refresh(): RefreshResult =
        refreshing.withLock {
            withContext(io) {
                // Send ETags only while the cache still parses, so a 304 always has usable data behind it.
                val usable = cached() != null
                val dataset = fetch(DATASET, usable)
                val catalog = fetch(CATALOG, usable)
                when {
                    dataset is FetchResult.Failed || catalog is FetchResult.Failed ->
                        RefreshResult.Failed(
                            Failure.UNREACHABLE,
                        )
                    dataset is FetchResult.NotModified && catalog is FetchResult.NotModified -> {
                        recordCheck()
                        RefreshResult.Unchanged
                    }
                    else -> store(dataset, catalog)
                }
            }
        }

    private fun fetch(
        name: String,
        usable: Boolean,
    ): FetchResult = fetcher.get(baseUrl + name, if (usable) read("$name.etag") else null)

    private fun textOf(
        name: String,
        result: FetchResult,
    ): String? = if (result is FetchResult.Fetched) result.text else read(name)

    private fun store(
        dataset: FetchResult,
        catalog: FetchResult,
    ): RefreshResult {
        val datasetText = textOf(DATASET, dataset)
        val catalogText = textOf(CATALOG, catalog)
        val data =
            if (datasetText == null || catalogText == null) {
                Result.failure(BadDataException(IOException("a cached file went missing")))
            } else {
                parsed(datasetText, catalogText)
            }
        return data.fold(
            onSuccess = {
                recordCheck {
                    write(DATASET, dataset)
                    write(CATALOG, catalog)
                }
                RefreshResult.Updated(it)
            },
            onFailure = {
                RefreshResult.Failed(
                    if (it is NewerFormatException) Failure.NEWER_FORMAT else Failure.BAD_DATA,
                )
            },
        )
    }

    private fun write(
        name: String,
        result: FetchResult,
    ) {
        if (result !is FetchResult.Fetched) return
        files.replace(name, result.text)
        if (result.etag == null) files.delete("$name.etag") else files.replace("$name.etag", result.etag)
    }

    /**
     * Writes what a check brought back, then when it happened. A disk that refuses the writes,
     * full for one, leaves the cache as it was; the results in hand still show, and the next
     * refresh tries again.
     */
    private fun recordCheck(writes: () -> Unit = {}) {
        try {
            writes()
            files.replace(CHECKED, clock.millis().toString())
        } catch (_: IOException) {
            // The cache stays as it was.
        }
    }

    private fun parsed(
        dataset: String,
        catalog: String,
    ): Result<ResultsData> =
        try {
            Result.success(ResultsData(DataFormat.parseDataset(dataset), DataFormat.parseCatalog(catalog)))
        } catch (error: NewerFormatException) {
            Result.failure(error)
        } catch (error: BadDataException) {
            Result.failure(error)
        }
}

/** The cache's files. Each write goes beside its file and is renamed into place, so a reader
 *  never sees half a file. */
private class CacheFiles(
    private val dir: File,
) {
    private fun file(name: String) = File(dir, name)

    fun read(name: String): String? = file(name).takeIf { it.isFile }?.readText()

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
