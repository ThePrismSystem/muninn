package io.github.theprismsystem.muninn.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant

/** Where the nightly job publishes the dataset and catalog. */
const val DATA_URL = "https://muninn-thor.theprismsystem965.workers.dev/data/"

enum class Failure { UNREACHABLE, NEWER_FORMAT, BAD_DATA }

sealed interface RefreshResult {
    data class Updated(
        val data: ResultsData,
    ) : RefreshResult

    /** The server's copies match the cache, which [data] holds. */
    data class Unchanged(
        val data: ResultsData,
    ) : RefreshResult

    data class Failed(
        val failure: Failure,
    ) : RefreshResult
}

private const val DATASET = "dataset.json"
private const val CATALOG = "catalog.json"
private const val CHECKED = "checked"

/**
 * The published dataset and catalog, cached in [cacheDir] for offline use. A refresh
 * replaces the cache only when both files parse; anything less leaves it as it was. Every
 * screen shares one source, so [data] holds the newest results whoever read or fetched them.
 */
class LiveSource internal constructor(
    private val fetcher: Fetcher,
    private val files: AtomicFiles,
    private val baseUrl: String,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(
        fetcher: Fetcher,
        cacheDir: File,
        baseUrl: String,
        clock: Clock,
        io: CoroutineDispatcher = Dispatchers.IO,
    ) : this(fetcher, AtomicFiles(cacheDir), baseUrl, clock, io)

    private val refreshing = Mutex()
    private val reading = Mutex()
    private val latest = MutableStateFlow<ResultsData?>(null)

    /** The newest results read from the cache or fetched; null until one of those succeeds. */
    val data: StateFlow<ResultsData?> = latest.asStateFlow()

    /** The cached data, or null when there is none or it no longer parses. */
    fun cached(): ResultsData? {
        val dataset = files.read(DATASET)
        val catalog = files.read(CATALOG)
        return if (dataset == null || catalog == null) null else parsed(dataset, catalog).getOrNull()
    }

    /** [data], reading the cache the first time a caller needs it. */
    suspend fun current(): ResultsData? =
        latest.value ?: reading.withLock {
            latest.value ?: withContext(io) { cached() }?.also { latest.compareAndSet(null, it) }
        }

    /** When a refresh last reached the server and came back with usable data. */
    fun lastChecked(): Instant? =
        files
            .read(CHECKED)
            ?.trim()
            ?.toLongOrNull()
            ?.let(Instant::ofEpochMilli)

    /** One at a time: a refresh started while another runs waits for it, so two never write the cache at once. */
    suspend fun refresh(): RefreshResult =
        refreshing.withLock {
            withContext(io) {
                // Send ETags only while the cache still parses, so a 304 always has usable data behind it.
                val usable = latest.value ?: cached()?.also { latest.compareAndSet(null, it) }
                val dataset = fetch(DATASET, usable != null)
                val catalog = fetch(CATALOG, usable != null)
                when {
                    dataset is FetchResult.Failed || catalog is FetchResult.Failed ->
                        RefreshResult.Failed(
                            Failure.UNREACHABLE,
                        )
                    usable != null && dataset is FetchResult.NotModified && catalog is FetchResult.NotModified -> {
                        recordCheck()
                        RefreshResult.Unchanged(usable)
                    }
                    else -> store(dataset, catalog)
                }
            }
        }

    private fun fetch(
        name: String,
        usable: Boolean,
    ): FetchResult = fetcher.get(baseUrl + name, if (usable) files.read("$name.etag") else null)

    private fun textOf(
        name: String,
        result: FetchResult,
    ): String? = if (result is FetchResult.Fetched) result.text else files.read(name)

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
                recordCheck { write(DATASET to dataset, CATALOG to catalog) }
                latest.value = it
                RefreshResult.Updated(it)
            },
            onFailure = {
                RefreshResult.Failed(
                    if (it is NewerFormatException) Failure.NEWER_FORMAT else Failure.BAD_DATA,
                )
            },
        )
    }

    /** Writes the files that came back, with their ETags, together or not at all. */
    private fun write(vararg results: Pair<String, FetchResult>) {
        val fetched = results.mapNotNull { (name, result) -> (result as? FetchResult.Fetched)?.let { name to it } }
        files.replaceAll(
            fetched.associate { (name, result) -> name to result.text } +
                fetched.mapNotNull { (name, result) -> result.etag?.let { "$name.etag" to it } },
        )
        fetched.filter { (_, result) -> result.etag == null }.forEach { (name, _) -> files.delete("$name.etag") }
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
