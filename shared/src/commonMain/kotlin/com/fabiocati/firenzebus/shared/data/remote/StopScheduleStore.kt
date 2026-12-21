package com.fabiocati.firenzebus.shared.data.remote

import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class RemoteStopSchedulePayload(
    val s: String = "",
    val g: String = "",
    val w: Map<String, List<Int>> = emptyMap(),
    val a: Map<String, List<Int>> = emptyMap(),
    val u: Map<String, List<Int>> = emptyMap(),
) {
    fun departuresFor(serviceDay: ServiceDay): Map<String, List<Int>> = when (serviceDay) {
        ServiceDay.WEEKDAY -> w
        ServiceDay.SATURDAY -> a
        ServiceDay.SUNDAY -> u
    }

    fun allLineIds(): List<String> = (w.keys + a.keys + u.keys).distinct()
}

data class StopScheduleStoreState(
    val revision: Int = 0,
    val loadingStopIds: Set<String> = emptySet(),
)

/**
 * On-demand per-stop full-day schedule fetcher and two-level cache (in-memory + bounded LRU disk).
 *
 * Fetches compact JSON files from GitHub Pages (`{baseUrl}/{stopId}.json`) only when a stop is
 * selected, keeping bandwidth tiny (~1–3 KB per stop) while giving every Florence stop its full
 * weekday/Saturday/Sunday departure timetable.
 */
class StopScheduleStore(
    private val httpClient: BinaryHttpClient,
    private val storage: KeyValueStorage? = null,
    private val baseUrl: String = DEFAULT_SCHEDULES_BASE_URL,
    private val epochSecondsProvider: () -> Long = ::currentEpochSeconds,
) {
    companion object {
        const val DEFAULT_SCHEDULES_BASE_URL = "https://fabiocati.github.io/FirenzeBus/schedules"
        private const val DISK_CACHE_KEY = "stop_schedule_lru_cache_v1"
        private const val MAX_DISK_ENTRIES = 24
        private const val CACHE_TTL_SECONDS = 12L * 3600L
        private const val FAILURE_COOLDOWN_SECONDS = 60L
    }

    @Serializable
    private data class DiskCachedEntry(
        val stopId: String,
        val fetchedAtEpochSeconds: Long,
        val lastAccessEpochSeconds: Long,
        val payload: RemoteStopSchedulePayload,
    )

    @Serializable
    private data class DiskCacheEnvelope(
        val entries: List<DiskCachedEntry> = emptyList(),
    )

    private data class MemoryEntry(
        val payload: RemoteStopSchedulePayload,
        val fetchedAtEpochSeconds: Long,
        val lastAccessEpochSeconds: Long,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val mutex = Mutex()
    private var diskHydrated = false
    private val inFlight = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private val lastFailureEpochByStop = mutableMapOf<String, Long>()

    private val _entries = MutableStateFlow<Map<String, MemoryEntry>>(emptyMap())
    private val _state = MutableStateFlow(StopScheduleStoreState())
    private val _revision = MutableStateFlow(0)

    val state: StateFlow<StopScheduleStoreState> = _state.asStateFlow()
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun getCached(stopId: String): RemoteStopSchedulePayload? = _entries.value[stopId]?.payload

    fun isLoading(stopId: String): Boolean = stopId in _state.value.loadingStopIds

    /**
     * Ensures the schedule for [stopId] is loaded from memory, disk LRU cache, or remote GitHub Pages.
     * Deduplicates concurrent callers for the same [stopId] and throttles retries on failure.
     */
    suspend fun ensureLoaded(stopId: String): Boolean {
        if (stopId.isBlank() || baseUrl.isBlank()) return false

        hydrateDiskCacheIfNeeded()

        val now = epochSecondsProvider()
        var existingDeferred: CompletableDeferred<Boolean>? = null
        var ownedDeferred: CompletableDeferred<Boolean>? = null

        mutex.withLock {
            val cached = _entries.value[stopId]
            if (cached != null && (now - cached.fetchedAtEpochSeconds) < CACHE_TTL_SECONDS) {
                touchMemoryEntry(stopId, cached, now)
                return true
            }

            val lastFail = lastFailureEpochByStop[stopId]
            if (lastFail != null && (now - lastFail) < FAILURE_COOLDOWN_SECONDS) {
                return cached != null
            }

            val active = inFlight[stopId]
            if (active != null) {
                existingDeferred = active
            } else {
                val deferred = CompletableDeferred<Boolean>()
                inFlight[stopId] = deferred
                ownedDeferred = deferred
                val nextRev = _state.value.revision + 1
                _state.update {
                    it.copy(
                        revision = nextRev,
                        loadingStopIds = it.loadingStopIds + stopId,
                    )
                }
                _revision.value = nextRev
            }
        }

        existingDeferred?.let { return it.await() }

        val deferred = ownedDeferred ?: return false
        val url = "${baseUrl.trimEnd('/')}/$stopId.json"
        val fetchedPayload: RemoteStopSchedulePayload? = runCatching {
            val bytes = httpClient.getBytes(url)
            if (bytes.isEmpty()) {
                null
            } else {
                json.decodeFromString<RemoteStopSchedulePayload>(bytes.decodeToString())
            }
        }.getOrNull()

        val completedAt = epochSecondsProvider()
        var success = false
        var snapshotToPersist: List<DiskCachedEntry>? = null

        mutex.withLock {
            inFlight.remove(stopId)
            if (fetchedPayload != null &&
                (fetchedPayload.w.isNotEmpty() || fetchedPayload.a.isNotEmpty() || fetchedPayload.u.isNotEmpty())
            ) {
                lastFailureEpochByStop.remove(stopId)
                val normalized = if (fetchedPayload.s.isBlank()) {
                    fetchedPayload.copy(s = stopId)
                } else {
                    fetchedPayload
                }
                val updatedMap = _entries.value + (
                    stopId to MemoryEntry(
                        payload = normalized,
                        fetchedAtEpochSeconds = completedAt,
                        lastAccessEpochSeconds = completedAt,
                    )
                )
                _entries.value = updatedMap
                snapshotToPersist = buildBoundedDiskSnapshot(updatedMap)
                val nextRev = _state.value.revision + 1
                _state.update {
                    it.copy(
                        revision = nextRev,
                        loadingStopIds = it.loadingStopIds - stopId,
                    )
                }
                _revision.value = nextRev
                success = true
            } else {
                lastFailureEpochByStop[stopId] = completedAt
                val nextRev = _state.value.revision + 1
                _state.update {
                    it.copy(
                        revision = nextRev,
                        loadingStopIds = it.loadingStopIds - stopId,
                    )
                }
                _revision.value = nextRev
                success = _entries.value.containsKey(stopId)
            }
        }

        val kv = storage
        val toPersist = snapshotToPersist
        if (toPersist != null && kv != null) {
            runCatching {
                val serialized = json.encodeToString(DiskCacheEnvelope.serializer(), DiskCacheEnvelope(entries = toPersist))
                kv.putString(DISK_CACHE_KEY, serialized)
            }
        }

        deferred.complete(success)
        return success
    }

    private suspend fun hydrateDiskCacheIfNeeded() {
        val kv = storage ?: return
        if (diskHydrated) return
        val raw = runCatching { kv.getString(DISK_CACHE_KEY) }.getOrNull()
        mutex.withLock {
            if (diskHydrated) return
            diskHydrated = true
            if (raw.isNullOrBlank()) return
            val envelope = runCatching { json.decodeFromString<DiskCacheEnvelope>(raw) }.getOrNull()
                ?: return
            if (envelope.entries.isEmpty()) return

            val merged = _entries.value.toMutableMap()
            var changed = false
            for (entry in envelope.entries) {
                if (entry.stopId !in merged) {
                    merged[entry.stopId] = MemoryEntry(
                        payload = entry.payload,
                        fetchedAtEpochSeconds = entry.fetchedAtEpochSeconds,
                        lastAccessEpochSeconds = entry.lastAccessEpochSeconds,
                    )
                    changed = true
                }
            }
            if (changed) {
                _entries.value = merged
                val nextRev = _state.value.revision + 1
                _state.update { it.copy(revision = nextRev) }
                _revision.value = nextRev
            }
        }
    }

    private fun touchMemoryEntry(stopId: String, current: MemoryEntry, now: Long) {
        if (now - current.lastAccessEpochSeconds < 60L) return
        _entries.value = _entries.value + (stopId to current.copy(lastAccessEpochSeconds = now))
    }

    private fun buildBoundedDiskSnapshot(entries: Map<String, MemoryEntry>): List<DiskCachedEntry> =
        entries.entries
            .sortedByDescending { it.value.lastAccessEpochSeconds }
            .take(MAX_DISK_ENTRIES)
            .map { (id, entry) ->
                DiskCachedEntry(
                    stopId = id,
                    fetchedAtEpochSeconds = entry.fetchedAtEpochSeconds,
                    lastAccessEpochSeconds = entry.lastAccessEpochSeconds,
                    payload = entry.payload,
                )
            }
}
