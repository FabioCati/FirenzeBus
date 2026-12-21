package com.fabiocati.firenzebus.shared.data.remote

import com.fabiocati.firenzebus.shared.data.mock.FlorenceMockTransitRepository
import com.fabiocati.firenzebus.shared.data.mock.FlorenceSeedData
import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.BusMotionTrack
import com.fabiocati.firenzebus.shared.domain.model.DayPeriod
import com.fabiocati.firenzebus.shared.domain.model.DaySchedule
import com.fabiocati.firenzebus.shared.domain.model.FeedFreshness
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.MotionWaypoint
import com.fabiocati.firenzebus.shared.domain.model.PunctualityFormatter
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.ScheduleHourGroup
import com.fabiocati.firenzebus.shared.domain.model.ScheduleSlot
import com.fabiocati.firenzebus.shared.domain.model.SearchResults
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import com.fabiocati.firenzebus.shared.domain.model.TripStop
import com.fabiocati.firenzebus.shared.domain.model.TripStopState
import com.fabiocati.firenzebus.shared.domain.repository.TransitRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * Live GTFS-RT repository backed by Regione Toscana Open Data (Autolinee Toscane):
 * https://dati.toscana.it/dataset/rt-oraritr
 *
 * Uses bandwidth-aware differentiated polling (VehiclePositions every 15s, TripUpdates/Alerts every 30s),
 * skips protobuf decoding when server bytes are unchanged, exposes real feed freshness from
 * `FeedHeader.timestamp`, and interpolates bus positions between stops using TripUpdates between snapshots.
 */
class ToscanaGtfsRtTransitRepository(
    private val httpClient: BinaryHttpClient,
    private val fallback: FlorenceMockTransitRepository = FlorenceMockTransitRepository(enableLiveSimulation = false),
    private val epochSecondsProvider: () -> Long = ::currentEpochSeconds,
    private val minutesOfDayProvider: (Long) -> Int = ::epochSecondsToFlorenceMinutesOfDay,
    autoPoll: Boolean = true,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    storage: KeyValueStorage? = null,
    schedulesBaseUrl: String = StopScheduleStore.DEFAULT_SCHEDULES_BASE_URL,
) : TransitRepository {

    companion object {
        const val VEHICLE_POSITIONS_URL =
            "https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/vehicle-positions"
        const val TRIP_UPDATES_URL =
            "https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/trip-updates"
        const val ALERTS_URL =
            "https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/alerts"

        private val VEHICLE_POLL_INTERVAL = 15.seconds
        private const val TRIP_UPDATES_MIN_INTERVAL_SEC = 15L
        private const val ALERTS_MIN_INTERVAL_SEC = 30L
        private val FRESHNESS_TICK_INTERVAL = 15.seconds
        private const val ESTIMATION_START_LAG_SEC = 10L
        private const val ESTIMATION_MAX_HORIZON_SEC = 660L // 5m full speed + 6m damped taper from snapshot receipt
        private const val MAX_GPS_STALE_ACCEPT_SEC = 900L // Accept server artifacts arriving up to 15m behind wall-clock
        private const val MAX_TRACK_HOPS = 16
        private const val STOP_DWELL_SNAP_METERS = 30.0
        private const val MAX_CONSECUTIVE_HOP_SKIPS = 2
        private const val MAX_HOP_SPEED_MPS = 15.0 // 54 km/h urban cap: skips/clamps corrupted 2–12s stop ETAs
        private const val ETA_CORRECTION_MIN_AGE_SEC = 60L
        private const val ETA_BRACKET_MIN_GAP_METERS = 25.0
        private const val ETA_BRACKET_MAX_SPAN_SEC = 900L
        private const val ETA_BRACKET_MAX_PREV_AGE_SEC = 600L
        private const val MIN_RUBBER_BAND_METERS = 20.0
        private const val MAX_RUBBER_BAND_METERS = 900.0
        private const val MAX_RUBBER_BAND_SPEED_MPS = 14.5 // ~52 km/h natural catch-up (no 90 km/h lunges)
        private const val RUBBER_BAND_START_SNAP_METERS = 30.0
        private val RUBBER_BAND_WINDOWS_SEC = doubleArrayOf(12.0, 18.0, 26.0, 36.0, 48.0, 65.0, 90.0, 120.0)
        private const val OVERSHOOT_HOLD_MAX_SEC = 240.0
        private const val OVERSHOOT_HOLD_STEP_SEC = 15.0
        private const val OVERSHOOT_HOLD_MATCH_METERS = 35.0
        private const val GPS_GLIDE_SPEED_MPS = 11.0 // ~40 km/h smooth arrival glide when TU track is unavailable
        private const val GPS_GLIDE_MIN_DURATION_SEC = 12.0
        private const val METERS_PER_DEG_LAT = 111_320.0
        private const val COS_FLORENCE_LAT = 0.722
    }

    private fun currentExactEpochSeconds(): Double {
        val sec = epochSecondsProvider()
        val realExact = currentEpochSecondsDouble()
        // Use real sub-second precision when running on the system clock; preserve exact fake clocks in tests.
        return if (abs(realExact - sec.toDouble()) < 2.0) realExact else sec.toDouble()
    }

    private data class RealtimeCache(
        val vehicles: List<GtfsVehiclePosition> = emptyList(),
        val tripUpdates: List<GtfsTripUpdate> = emptyList(),
        val alerts: List<GtfsAlert> = emptyList(),
        val linesByStopId: Map<String, List<String>> = emptyMap(),
        val scheduledStopIds: Set<String> = emptySet(),
        val activeStops: List<Stop> = emptyList(),
        val feedTimestampSeconds: Long = 0L,
        val lastSuccessEpochSeconds: Long = 0L,
    ) {
        val hasLiveData: Boolean
            get() = lastSuccessEpochSeconds > 0L && (vehicles.isNotEmpty() || tripUpdates.isNotEmpty())
    }

    private val seedStopsById: Map<String, Stop> = FlorenceSeedData.stops.associateBy { it.id }
    private val seedLinesById: Map<String, TransitLine> = FlorenceSeedData.lines.associateBy { it.id }
    private val _dynamicLines = MutableStateFlow<Map<String, TransitLine>>(emptyMap())

    private val _cache = MutableStateFlow(RealtimeCache())
    private val _liveBuses = MutableStateFlow(FlorenceSeedData.initialBuses())
    private val _feedFreshness = MutableStateFlow(FeedFreshness(isLive = false))
    private val scheduleStore = StopScheduleStore(
        httpClient = httpClient,
        storage = storage,
        baseUrl = schedulesBaseUrl,
        epochSecondsProvider = epochSecondsProvider,
    )

    // CPU optimization: byte-equality deduplication skips redundant protobuf decoding
    private var lastVpBytes: ByteArray? = null
    private var lastTuBytes: ByteArray? = null
    private var lastAlertsBytes: ByteArray? = null
    private var lastTuFetchEpoch: Long = 0L
    private var lastAlertsFetchEpoch: Long = 0L
    internal var decodedPayloadsCount: Int = 0
        private set

    private val catalogStopsById: Map<String, Stop> by lazy {
        FlorenceGtfsCatalog.stopsByGtfsId.values
            .sortedBy { it.name }
            .associate { meta ->
                val hub = meta.hubStopId?.let { seedStopsById[it] }
                meta.gtfsStopId to Stop(
                    id = meta.gtfsStopId,
                    name = meta.name,
                    shortName = meta.name,
                    area = hub?.name ?: "Firenze · Cod. ${meta.gtfsStopId}",
                    location = FlorenceGtfsCatalog.toGeoPoint(meta.latitude, meta.longitude),
                    lineIds = emptyList(),
                )
            }
    }

    private val allStopsById: Map<String, Stop> by lazy {
        seedStopsById + catalogStopsById
    }

    /**
     * Exposes only stops that have actual timetable/live departures:
     * - When live GTFS-RT data is loaded: canonical hubs + every Florence GTFS stop with upcoming trip updates.
     * - When offline (fallback): the 10 canonical hubs that have offline schedules.
     */
    override val stops: List<Stop>
        get() = _cache.value.activeStops.ifEmpty { FlorenceSeedData.stops }

    override val lines: List<TransitLine>
        get() = FlorenceSeedData.lines + _dynamicLines.value.values

    override val referenceHour: Int
        get() = if (_cache.value.hasLiveData) {
            (minutesOfDayProvider(epochSecondsProvider()) / 60) % 24
        } else {
            fallback.referenceHour
        }

    override val referenceMinute: Int
        get() = if (_cache.value.hasLiveData) {
            minutesOfDayProvider(epochSecondsProvider()) % 60
        } else {
            fallback.referenceMinute
        }

    init {
        if (autoPoll) {
            // Network polling loop: VehiclePositions every 15s, TripUpdates/Alerts every 30s
            scope.launch {
                while (isActive) {
                    refreshNow()
                    delay(VEHICLE_POLL_INTERVAL)
                }
            }
            // Lightweight freshness ticker: updates displayed feed age without interrupting bus tracks
            scope.launch {
                while (isActive) {
                    delay(FRESHNESS_TICK_INTERVAL)
                    tickFeedFreshness()
                }
            }
        }
    }

    override fun observeLiveBuses(): StateFlow<List<LiveBus>> = _liveBuses.asStateFlow()

    override fun observeFeedFreshness(): StateFlow<FeedFreshness> = _feedFreshness.asStateFlow()

    override fun observeScheduleRevision(): StateFlow<Int> = scheduleStore.revision

    override fun isScheduleLoading(stopId: String): Boolean = scheduleStore.isLoading(stopId)

    override suspend fun ensureStopScheduleLoaded(stopId: String) {
        scheduleStore.ensureLoaded(stopId)
    }

    override fun observeArrivalsForStop(stopId: String, filter: BusFilter): Flow<List<Arrival>> =
        combine(_liveBuses, _cache) { _, _ -> getArrivalsForStop(stopId, filter) }

    override fun getStop(stopId: String): Stop? {
        val base = allStopsById[stopId] ?: return null
        val liveLines = _cache.value.linesByStopId[stopId].orEmpty()
        val remoteLines = scheduleStore.getCached(stopId)?.allLineIds().orEmpty()
        return if (liveLines.isNotEmpty() || remoteLines.isNotEmpty()) {
            val merged = (base.lineIds + liveLines + remoteLines).distinct()
            base.copy(lineIds = sortLineIds(merged))
        } else {
            base
        }
    }

    override fun getLine(lineId: String): TransitLine? =
        seedLinesById[lineId] ?: _dynamicLines.value[lineId] ?: buildDynamicLine(lineId)

    override fun search(query: String): SearchResults {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return SearchResults()

        val liveLinesMap = _cache.value.linesByStopId
        val matchedStops = stops
            .asSequence()
            .filter {
                it.name.lowercase().contains(q) ||
                    it.area.lowercase().contains(q) ||
                    it.shortName.lowercase().contains(q) ||
                    it.id.lowercase() == q
            }
            .sortedWith(
                compareBy<Stop>(
                    { !it.name.lowercase().startsWith(q) },
                    { it.id !in seedStopsById },
                    { it.name.length },
                    { it.name },
                )
            )
            .take(15)
            .map { stop ->
                val liveLines = liveLinesMap[stop.id]
                if (!liveLines.isNullOrEmpty()) {
                    stop.copy(lineIds = (stop.lineIds + liveLines).distinct())
                } else {
                    stop
                }
            }
            .toList()

        val matchedLines = lines
            .asSequence()
            .filter {
                it.id.lowercase().contains(q) || it.destination.lowercase().contains(q)
            }
            .sortedWith(
                compareBy<TransitLine>(
                    { !it.id.lowercase().startsWith(q) },
                    { it.id.length },
                    { it.id },
                )
            )
            .take(10)
            .toList()

        return SearchResults(stops = matchedStops, lines = matchedLines)
    }

    /**
     * Fetches Regione Toscana GTFS-RT Protocol Buffers feeds:
     * - VehiclePositions (~120 KB) & TripUpdates (~975 KB) every 15s
     * - Alerts (~290 KB) every 30s
     *
     * Skips protobuf decoding whenever response bytes are unchanged.
     *
     * @return true if live Florence entities are available after the refresh.
     */
    suspend fun refreshNow(forceAll: Boolean = false): Boolean = try {
        val fetchStartEpoch = epochSecondsProvider()
        val prevCache = _cache.value
        val shouldFetchTu = forceAll ||
            lastTuFetchEpoch == 0L ||
            (fetchStartEpoch - lastTuFetchEpoch) >= TRIP_UPDATES_MIN_INTERVAL_SEC
        val shouldFetchAlerts = forceAll ||
            lastAlertsFetchEpoch == 0L ||
            (fetchStartEpoch - lastAlertsFetchEpoch) >= ALERTS_MIN_INTERVAL_SEC

        val triple = coroutineScope {
            val vp = async {
                runCatching { httpClient.getBytes(VEHICLE_POSITIONS_URL) }.getOrNull()
            }
            val tu = if (shouldFetchTu) {
                async {
                    runCatching { httpClient.getBytes(TRIP_UPDATES_URL) }.getOrNull()
                }
            } else {
                null
            }
            val al = if (shouldFetchAlerts) {
                async {
                    runCatching { httpClient.getBytes(ALERTS_URL) }.getOrNull()
                }
            } else {
                null
            }
            Triple(vp.await(), tu?.await(), al?.await())
        }
        val vpBytes = triple.first
        val tuBytes = triple.second
        val alBytes = triple.third

        var latestFeedTs = prevCache.feedTimestampSeconds
        var vpChanged = false
        val fiVehicles = when {
            vpBytes == null || vpBytes.isEmpty() -> prevCache.vehicles
            lastVpBytes != null && vpBytes.contentEquals(lastVpBytes) -> prevCache.vehicles
            else -> {
                lastVpBytes = vpBytes
                vpChanged = true
                decodedPayloadsCount++
                val decoded = GtfsRtDecoder.decodeFeedMessage(vpBytes)
                if (decoded.timestampSeconds > 0L) {
                    latestFeedTs = maxOf(latestFeedTs, decoded.timestampSeconds)
                }
                decoded.entities
                    .mapNotNull { it.vehicle }
                    .filter { vp ->
                        val route = FlorenceGtfsCatalog.routesByGtfsId[vp.trip.routeId]
                        val pos = vp.position
                        route != null && pos != null &&
                            FlorenceGtfsCatalog.isInGreaterFlorence(pos.latitude, pos.longitude)
                    }
            }
        }

        val postFetchEpoch = epochSecondsProvider()
        var tuChanged = false
        val fiTripUpdates = when {
            tuBytes == null -> prevCache.tripUpdates
            tuBytes.isEmpty() -> {
                lastTuFetchEpoch = postFetchEpoch
                prevCache.tripUpdates
            }
            lastTuBytes != null && tuBytes.contentEquals(lastTuBytes) -> {
                lastTuFetchEpoch = postFetchEpoch
                prevCache.tripUpdates
            }
            else -> {
                lastTuBytes = tuBytes
                lastTuFetchEpoch = postFetchEpoch
                tuChanged = true
                decodedPayloadsCount++
                val decoded = GtfsRtDecoder.decodeFeedMessage(tuBytes)
                if (decoded.timestampSeconds > 0L) {
                    latestFeedTs = maxOf(latestFeedTs, decoded.timestampSeconds)
                }
                decoded.entities
                    .mapNotNull { it.tripUpdate }
                    .filter { tu -> FlorenceGtfsCatalog.routesByGtfsId.containsKey(tu.trip.routeId) }
            }
        }

        val fiAlerts = when {
            alBytes == null -> prevCache.alerts
            alBytes.isEmpty() -> {
                lastAlertsFetchEpoch = postFetchEpoch
                prevCache.alerts
            }
            lastAlertsBytes != null && alBytes.contentEquals(lastAlertsBytes) -> {
                lastAlertsFetchEpoch = postFetchEpoch
                prevCache.alerts
            }
            else -> {
                lastAlertsBytes = alBytes
                lastAlertsFetchEpoch = postFetchEpoch
                decodedPayloadsCount++
                GtfsRtDecoder.decodeFeedMessage(alBytes)
                    .entities
                    .mapNotNull { it.alert }
                    .filter { alert ->
                        alert.routeIds.any { FlorenceGtfsCatalog.routesByGtfsId.containsKey(it) } ||
                            alert.stopIds.any { FlorenceGtfsCatalog.stopsByGtfsId.containsKey(it) }
                    }
            }
        }

        if (fiVehicles.isNotEmpty() || fiTripUpdates.isNotEmpty()) {
            // Capture exact wall-clock AFTER network I/O & protobuf decode so rubber-band bridges
            // anchor to where each bus is rendered right now instead of 2–10 seconds in the past.
            val nowSec = currentExactEpochSeconds()
            val now = nowSec.toLong()
            val effectiveFeedTs = if (latestFeedTs > 0L) latestFeedTs else now
            val discoveredLinesByStop = if (vpChanged || tuChanged || prevCache.linesByStopId.isEmpty()) {
                buildLinesByStopIndex(fiVehicles, fiTripUpdates)
            } else {
                prevCache.linesByStopId
            }
            val scheduledStopIds = if (tuChanged || prevCache.scheduledStopIds.isEmpty()) {
                buildScheduledStopIds(fiTripUpdates, now)
            } else {
                prevCache.scheduledStopIds
            }
            val activeStops = if (
                scheduledStopIds == prevCache.scheduledStopIds &&
                prevCache.activeStops.isNotEmpty()
            ) {
                prevCache.activeStops
            } else {
                buildActiveStops(scheduledStopIds, discoveredLinesByStop)
            }
            val newCache = RealtimeCache(
                vehicles = fiVehicles,
                tripUpdates = fiTripUpdates,
                alerts = fiAlerts,
                linesByStopId = discoveredLinesByStop,
                scheduledStopIds = scheduledStopIds,
                activeStops = activeStops,
                feedTimestampSeconds = effectiveFeedTs,
                lastSuccessEpochSeconds = now,
            )
            _cache.value = newCache
            updateFeedFreshness(newCache, now)
            if (vpChanged || tuChanged || !prevCache.hasLiveData) {
                val prevBusesById = if (prevCache.hasLiveData) {
                    _liveBuses.value.associateBy { it.id }
                } else {
                    emptyMap()
                }
                val mappedBuses = buildLiveBuses(
                    vehicles = fiVehicles,
                    tripUpdates = fiTripUpdates,
                    nowEpoch = now,
                    nowSec = nowSec,
                    feedTimestampSeconds = effectiveFeedTs,
                    prevBusesById = prevBusesById,
                    vpChanged = vpChanged || !prevCache.hasLiveData,
                )
                if (mappedBuses.isNotEmpty()) {
                    _liveBuses.value = mappedBuses
                }
            }
            true
        } else {
            false
        }
    } catch (_: Throwable) {
        false
    }

    /**
     * Lightweight local freshness update (no network, no protobuf decode, no map jitter).
     */
    internal fun tickFeedFreshness() {
        val cache = _cache.value
        if (!cache.hasLiveData) return
        updateFeedFreshness(cache, epochSecondsProvider())
    }

    private fun updateFeedFreshness(cache: RealtimeCache, nowEpoch: Long) {
        if (!cache.hasLiveData) {
            _feedFreshness.value = FeedFreshness(isLive = false)
            return
        }
        val ts = if (cache.feedTimestampSeconds > 0L) cache.feedTimestampSeconds else cache.lastSuccessEpochSeconds
        _feedFreshness.value = FeedFreshness(
            isLive = true,
            feedTimestampSeconds = ts,
            ageSeconds = (nowEpoch - ts).coerceAtLeast(0L),
        )
    }

    private fun buildScheduledStopIds(
        tripUpdates: List<GtfsTripUpdate>,
        nowEpoch: Long,
    ): Set<String> = buildSet {
        for (tu in tripUpdates) {
            for (stu in tu.stopTimeUpdates) {
                if (stu.scheduleRelationship == 1) continue // SKIPPED
                val estEpoch = stu.effectiveTimeSeconds ?: continue
                if (stu.stopId.isNotBlank() && estEpoch >= nowEpoch - 60L) {
                    add(stu.stopId)
                }
            }
        }
    }

    private fun buildActiveStops(
        scheduledStopIds: Set<String>,
        linesByStopId: Map<String, List<String>>,
    ): List<Stop> {
        val scheduledCatalogStops = catalogStopsById.values.mapNotNull { base ->
            if (base.id !in scheduledStopIds) return@mapNotNull null
            val liveLines = linesByStopId[base.id]
            if (!liveLines.isNullOrEmpty()) base.copy(lineIds = liveLines) else base
        }
        return FlorenceSeedData.stops + scheduledCatalogStops
    }

    private fun buildLinesByStopIndex(
        vehicles: List<GtfsVehiclePosition>,
        tripUpdates: List<GtfsTripUpdate>,
    ): Map<String, List<String>> {
        val acc = mutableMapOf<String, MutableSet<String>>()
        for (tu in tripUpdates) {
            val shortName = FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId]?.shortName ?: continue
            for (stu in tu.stopTimeUpdates) {
                if (stu.stopId.isBlank()) continue
                acc.getOrPut(stu.stopId) { linkedSetOf() }.add(shortName)
                val hubId = FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId]?.hubStopId
                if (hubId != null) {
                    acc.getOrPut(hubId) { linkedSetOf() }.add(shortName)
                }
            }
        }
        for (vp in vehicles) {
            if (vp.stopId.isBlank()) continue
            val shortName = FlorenceGtfsCatalog.routesByGtfsId[vp.trip.routeId]?.shortName ?: continue
            acc.getOrPut(vp.stopId) { linkedSetOf() }.add(shortName)
        }
        return acc.mapValues { (_, set) -> set.toList() }
    }

    private data class TimedStop(
        val stopSequence: Int,
        val name: String,
        val lat: Double,
        val lon: Double,
        val timeSec: Long,
    )

    private data class ResolvedRoadMotion(
        val latitude: Double,
        val longitude: Double,
        val isEstimated: Boolean,
        val nextStopName: String?,
        val motionTrack: BusMotionTrack?,
    )

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dy = (lat2 - lat1) * METERS_PER_DEG_LAT
        val dx = (lon2 - lon1) * COS_FLORENCE_LAT * METERS_PER_DEG_LAT
        return hypot(dx, dy)
    }

    private fun extractTimedStops(matchingTu: GtfsTripUpdate): List<TimedStop> =
        matchingTu.stopTimeUpdates.mapNotNull { stu ->
            if (stu.scheduleRelationship == 1) return@mapNotNull null
            val t = stu.effectiveTimeSeconds ?: return@mapNotNull null
            val meta = FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId] ?: return@mapNotNull null
            TimedStop(stu.stopSequence, meta.name, meta.latitude, meta.longitude, t)
        }

    /**
     * Builds road-aligned [MotionWaypoint]s starting at `(startLat, startLon)` with eval time `startEvalTime`
     * (corresponding to wall-clock `startWallTime`), stepping along official GTFS road shapes through up to
     * [MAX_TRACK_HOPS] upcoming stops.
     */
    private fun buildRoadWaypoints(
        routeId: String,
        directionId: Int,
        startLat: Double,
        startLon: Double,
        startWallTime: Double,
        startEvalTime: Double,
        maxEndWallTime: Double,
        timedStops: List<TimedStop>,
        firstStopIdx: Int,
        firstHopMaxStartSnapMeters: Double = 120.0,
    ): List<MotionWaypoint> {
        val waypoints = mutableListOf<MotionWaypoint>()
        var curLat = startLat
        var curLon = startLon
        var curWallTime = startWallTime
        var curEvalTime = startEvalTime
        var hopsAdded = 0
        var consecutiveSkips = 0

        for (idx in firstStopIdx..timedStops.lastIndex) {
            if (hopsAdded >= MAX_TRACK_HOPS || curWallTime >= maxEndWallTime) break
            val target = timedStops[idx]
            val targetWallTime = target.timeSec.toDouble()
            val hopDuration = targetWallTime - curWallTime
            if (hopDuration <= 1.0) continue

            val targetEvalTime = curEvalTime + hopDuration

            // If the bus is already sitting at this stop (e.g., terminus waiting for scheduled departure),
            // hold cleanly at the stop until departure time and then continue to the next stop instead of
            // failing snap (<5m) or crawling at <1 km/h.
            if (distanceMeters(curLat, curLon, target.lat, target.lon) < STOP_DWELL_SNAP_METERS) {
                if (waypoints.isEmpty()) {
                    waypoints.add(MotionWaypoint(curLat, curLon, curEvalTime))
                }
                waypoints.add(MotionWaypoint(curLat, curLon, targetEvalTime))
                curWallTime = targetWallTime
                curEvalTime = targetEvalTime
                continue
            }

            val roadSubPath = FlorenceRouteShapes.extractRoadSubPath(
                gtfsRouteId = routeId,
                preferredDirectionId = directionId,
                fromLat = curLat,
                fromLon = curLon,
                toLat = target.lat,
                toLon = target.lon,
                maxStartSnapMeters = if (hopsAdded == 0) firstHopMaxStartSnapMeters else 120.0,
            )

            if (roadSubPath == null || roadSubPath.size < 2) {
                consecutiveSkips++
                if (consecutiveSkips > MAX_CONSECUTIVE_HOP_SKIPS) break
                continue
            }

            val cumDist = DoubleArray(roadSubPath.size)
            for (i in 1 until roadSubPath.size) {
                val a = roadSubPath[i - 1]
                val b = roadSubPath[i]
                cumDist[i] = cumDist[i - 1] + distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            }
            val hopMeters = cumDist.last()
            if (hopMeters < 2.0) continue

            // Guard against corrupted Regione Toscana stop ETAs (e.g. 300m in 2s = 540 km/h):
            // skip the bogus intermediate stop so the bus smoothly spans the street to the next valid stop,
            // or cap the final hop at realistic urban speed (54 km/h).
            var effectiveHopDuration = hopDuration
            var effectiveTargetWallTime = targetWallTime
            if ((hopMeters / hopDuration) > MAX_HOP_SPEED_MPS) {
                if (idx < timedStops.lastIndex && consecutiveSkips < MAX_CONSECUTIVE_HOP_SKIPS) {
                    consecutiveSkips++
                    continue
                }
                effectiveHopDuration = hopMeters / MAX_HOP_SPEED_MPS
                effectiveTargetWallTime = curWallTime + effectiveHopDuration
            }
            consecutiveSkips = 0
            val effectiveTargetEvalTime = curEvalTime + effectiveHopDuration

            val startVertex = if (waypoints.isEmpty()) 0 else 1
            for (i in startVertex until roadSubPath.size) {
                val pt = roadSubPath[i]
                val fraction = (cumDist[i] / hopMeters).coerceIn(0.0, 1.0)
                val tSec = curEvalTime + (effectiveTargetEvalTime - curEvalTime) * fraction
                waypoints.add(MotionWaypoint(pt.latitude, pt.longitude, tSec))
            }

            val endPt = roadSubPath.last()
            curLat = endPt.latitude
            curLon = endPt.longitude
            curWallTime = effectiveTargetWallTime
            curEvalTime = effectiveTargetEvalTime
            hopsAdded++
        }
        return if (hopsAdded > 0) waypoints else emptyList()
    }

    private data class EtaBracketResult(
        val latitude: Double,
        val longitude: Double,
        val nextStopName: String,
        val motionTrack: BusMotionTrack?,
    )

    /**
     * Estimates a bus's live road coordinate by bracketing `nowEpoch` between the last passed
     * stop (`timeSec <= nowEpoch`) and the next upcoming stop (`timeSec > nowEpoch`) in `trip-updates`,
     * projecting strictly onto official Autolinee Toscane road polylines ([FlorenceRouteShapes]).
     */
    private fun buildEtaBracketedTrack(
        routeId: String,
        directionId: Int,
        timedStops: List<TimedStop>,
        nowEpoch: Long,
        nowSec: Double,
        gpsAnchorEpochSeconds: Double,
    ): EtaBracketResult? {
        if (timedStops.size < 2) return null
        val prevIdx = timedStops.indexOfLast { it.timeSec <= nowEpoch }
        if (prevIdx < 0 || prevIdx >= timedStops.lastIndex) return null
        val nextIdx = (prevIdx + 1..timedStops.lastIndex).firstOrNull { timedStops[it].timeSec > nowEpoch }
            ?: return null

        val prevStop = timedStops[prevIdx]
        val nextStop = timedStops[nextIdx]
        val spanSec = nextStop.timeSec - prevStop.timeSec
        if (spanSec !in 15L..ETA_BRACKET_MAX_SPAN_SEC) return null
        if ((nowEpoch - prevStop.timeSec) > ETA_BRACKET_MAX_PREV_AGE_SEC) return null

        val bracketRoad = FlorenceRouteShapes.extractRoadSubPath(
            gtfsRouteId = routeId,
            preferredDirectionId = directionId,
            fromLat = prevStop.lat,
            fromLon = prevStop.lon,
            toLat = nextStop.lat,
            toLon = nextStop.lon,
        ) ?: return null
        if (bracketRoad.size < 2) return null

        val cumDist = DoubleArray(bracketRoad.size)
        for (i in 1 until bracketRoad.size) {
            val a = bracketRoad[i - 1]
            val b = bracketRoad[i]
            cumDist[i] = cumDist[i - 1] + distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        val totalMeters = cumDist.last()
        if (totalMeters < 5.0) return null

        val fraction = ((nowSec - prevStop.timeSec.toDouble()) / spanSec.toDouble()).coerceIn(0.0, 1.0)
        val targetMeters = totalMeters * fraction
        var segIdx = 0
        while (segIdx < cumDist.lastIndex - 1 && cumDist[segIdx + 1] < targetMeters) {
            segIdx++
        }
        val segLen = cumDist[segIdx + 1] - cumDist[segIdx]
        val segT = if (segLen > 0.0) ((targetMeters - cumDist[segIdx]) / segLen).coerceIn(0.0, 1.0) else 0.0
        val a = bracketRoad[segIdx]
        val b = bracketRoad[segIdx + 1]
        val estLat = a.latitude + (b.latitude - a.latitude) * segT
        val estLon = a.longitude + (b.longitude - a.longitude) * segT

        if (!FlorenceGtfsCatalog.isInGreaterFlorence(estLat, estLon)) return null

        val waypoints = buildRoadWaypoints(
            routeId = routeId,
            directionId = directionId,
            startLat = estLat,
            startLon = estLon,
            startWallTime = nowSec,
            startEvalTime = nowSec,
            maxEndWallTime = nowSec + ESTIMATION_MAX_HORIZON_SEC.toDouble(),
            timedStops = timedStops,
            firstStopIdx = nextIdx,
            firstHopMaxStartSnapMeters = 30.0,
        )
        val track = if (waypoints.size >= 2) {
            BusMotionTrack(
                waypoints = waypoints,
                gpsAnchorEpochSeconds = gpsAnchorEpochSeconds,
                dampingAnchorEpochSeconds = nowSec,
            )
        } else {
            null
        }
        return EtaBracketResult(
            latitude = estLat,
            longitude = estLon,
            nextStopName = nextStop.name,
            motionTrack = track,
        )
    }

    /**
     * Attempts to stitch a forward-only road-aligned catch-up bridge (5s..22s) from [prevPt]
     * onto [freshTrack]. Returns `null` if no valid forward road bridge exists within speed/distance bounds.
     */
    private fun tryStitchRubberBandTrack(
        prevPt: MotionWaypoint,
        freshTrack: BusMotionTrack,
        routeId: String,
        directionId: Int,
        nowSec: Double,
        minGapMeters: Double = MIN_RUBBER_BAND_METERS,
    ): BusMotionTrack? {
        val freshNowPt = freshTrack.positionAt(nowSec) ?: return null
        val gapMeters = distanceMeters(prevPt.latitude, prevPt.longitude, freshNowPt.latitude, freshNowPt.longitude)
        if (gapMeters <= minGapMeters || gapMeters > MAX_RUBBER_BAND_METERS) {
            return null
        }

        for (window in RUBBER_BAND_WINDOWS_SEC) {
            val joinWallTime = nowSec + window
            val joinPt = freshTrack.positionAt(joinWallTime) ?: continue
            val bridgePath = FlorenceRouteShapes.extractRoadSubPath(
                gtfsRouteId = routeId,
                preferredDirectionId = directionId,
                fromLat = prevPt.latitude,
                fromLon = prevPt.longitude,
                toLat = joinPt.latitude,
                toLon = joinPt.longitude,
                maxStartSnapMeters = RUBBER_BAND_START_SNAP_METERS,
            ) ?: continue
            if (bridgePath.size < 2) continue

            val cumDist = DoubleArray(bridgePath.size)
            for (i in 1 until bridgePath.size) {
                val a = bridgePath[i - 1]
                val b = bridgePath[i]
                cumDist[i] = cumDist[i - 1] + distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            }
            val bridgeMeters = cumDist.last()
            if (bridgeMeters < 2.0 || (bridgeMeters / window) > MAX_RUBBER_BAND_SPEED_MPS) continue

            val stitched = ArrayList<MotionWaypoint>(bridgePath.size + freshTrack.waypoints.size)
            for (i in bridgePath.indices) {
                val pt = bridgePath[i]
                val fraction = (cumDist[i] / bridgeMeters).coerceIn(0.0, 1.0)
                stitched.add(MotionWaypoint(pt.latitude, pt.longitude, nowSec + window * fraction))
            }

            // Append remaining road waypoints from freshTrack strictly after the join point
            val tailCutoffEval = freshTrack.effectiveEpoch(joinWallTime)
            val evalShift = joinWallTime - tailCutoffEval
            for (wp in freshTrack.waypoints) {
                if (wp.epochSeconds > tailCutoffEval + 0.5) {
                    stitched.add(
                        MotionWaypoint(
                            latitude = wp.latitude,
                            longitude = wp.longitude,
                            epochSeconds = wp.epochSeconds + evalShift,
                        ),
                    )
                }
            }

            return BusMotionTrack(
                waypoints = stitched,
                gpsAnchorEpochSeconds = freshTrack.gpsAnchorEpochSeconds,
                dampingAnchorEpochSeconds = nowSec,
            )
        }

        // Smooth overshoot hold: if dead-reckoning got slightly ahead of real traffic (e.g. red light),
        // hold calmly at prevPt until freshTrack catches up instead of jumping backwards.
        var waitSec = OVERSHOOT_HOLD_STEP_SEC
        while (waitSec <= OVERSHOOT_HOLD_MAX_SEC) {
            val joinWallTime = nowSec + waitSec
            val joinPt = freshTrack.positionAt(joinWallTime) ?: break
            val distToJoin = distanceMeters(prevPt.latitude, prevPt.longitude, joinPt.latitude, joinPt.longitude)
            if (distToJoin <= OVERSHOOT_HOLD_MATCH_METERS) {
                val stitched = ArrayList<MotionWaypoint>(freshTrack.waypoints.size + 2)
                stitched.add(MotionWaypoint(prevPt.latitude, prevPt.longitude, nowSec))
                stitched.add(MotionWaypoint(joinPt.latitude, joinPt.longitude, joinWallTime))
                val tailCutoffEval = freshTrack.effectiveEpoch(joinWallTime)
                val evalShift = joinWallTime - tailCutoffEval
                for (wp in freshTrack.waypoints) {
                    if (wp.epochSeconds > tailCutoffEval + 0.5) {
                        stitched.add(
                            MotionWaypoint(
                                latitude = wp.latitude,
                                longitude = wp.longitude,
                                epochSeconds = wp.epochSeconds + evalShift,
                            ),
                        )
                    }
                }
                return BusMotionTrack(
                    waypoints = stitched,
                    gpsAnchorEpochSeconds = freshTrack.gpsAnchorEpochSeconds,
                    dampingAnchorEpochSeconds = nowSec,
                )
            }
            val lateBridge = FlorenceRouteShapes.extractRoadSubPath(
                gtfsRouteId = routeId,
                preferredDirectionId = directionId,
                fromLat = prevPt.latitude,
                fromLon = prevPt.longitude,
                toLat = joinPt.latitude,
                toLon = joinPt.longitude,
                maxStartSnapMeters = RUBBER_BAND_START_SNAP_METERS,
            )
            if (lateBridge != null && lateBridge.size >= 2) {
                val cumDist = DoubleArray(lateBridge.size)
                for (i in 1 until lateBridge.size) {
                    val a = lateBridge[i - 1]
                    val b = lateBridge[i]
                    cumDist[i] = cumDist[i - 1] + distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
                }
                val bridgeMeters = cumDist.last()
                if (bridgeMeters >= 2.0 && (bridgeMeters / waitSec) <= MAX_RUBBER_BAND_SPEED_MPS) {
                    val stitched = ArrayList<MotionWaypoint>(lateBridge.size + freshTrack.waypoints.size)
                    for (i in lateBridge.indices) {
                        val pt = lateBridge[i]
                        val fraction = (cumDist[i] / bridgeMeters).coerceIn(0.0, 1.0)
                        stitched.add(MotionWaypoint(pt.latitude, pt.longitude, nowSec + waitSec * fraction))
                    }
                    val tailCutoffEval = freshTrack.effectiveEpoch(joinWallTime)
                    val evalShift = joinWallTime - tailCutoffEval
                    for (wp in freshTrack.waypoints) {
                        if (wp.epochSeconds > tailCutoffEval + 0.5) {
                            stitched.add(
                                MotionWaypoint(
                                    latitude = wp.latitude,
                                    longitude = wp.longitude,
                                    epochSeconds = wp.epochSeconds + evalShift,
                                ),
                            )
                        }
                    }
                    return BusMotionTrack(
                        waypoints = stitched,
                        gpsAnchorEpochSeconds = freshTrack.gpsAnchorEpochSeconds,
                        dampingAnchorEpochSeconds = nowSec,
                    )
                }
            }
            waitSec += OVERSHOOT_HOLD_STEP_SEC
        }

        return null
    }

    /**
     * When a fresh GPS fix arrives for a bus that currently has no usable TripUpdates track
     * (e.g. approaching terminus or missing TU), smoothly glides along the official road shape
     * from [prevPt] to `(targetLat, targetLon)` instead of teleporting.
     */
    private fun buildGpsArrivalGlideTrack(
        prevPt: MotionWaypoint,
        targetLat: Double,
        targetLon: Double,
        routeId: String,
        directionId: Int,
        nowSec: Double,
        gpsAnchorEpochSeconds: Double,
    ): BusMotionTrack? {
        val gapMeters = distanceMeters(prevPt.latitude, prevPt.longitude, targetLat, targetLon)
        if (gapMeters <= MIN_RUBBER_BAND_METERS || gapMeters > MAX_RUBBER_BAND_METERS) return null
        val path = FlorenceRouteShapes.extractRoadSubPath(
            gtfsRouteId = routeId,
            preferredDirectionId = directionId,
            fromLat = prevPt.latitude,
            fromLon = prevPt.longitude,
            toLat = targetLat,
            toLon = targetLon,
            maxStartSnapMeters = RUBBER_BAND_START_SNAP_METERS,
        ) ?: return null
        if (path.size < 2) return null

        val cumDist = DoubleArray(path.size)
        for (i in 1 until path.size) {
            val a = path[i - 1]
            val b = path[i]
            cumDist[i] = cumDist[i - 1] + distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        val roadMeters = cumDist.last()
        if (roadMeters < 2.0 || roadMeters > MAX_RUBBER_BAND_METERS * 1.4) return null

        val durationSec = maxOf(GPS_GLIDE_MIN_DURATION_SEC, roadMeters / GPS_GLIDE_SPEED_MPS)
        val waypoints = ArrayList<MotionWaypoint>(path.size)
        for (i in path.indices) {
            val pt = path[i]
            val fraction = (cumDist[i] / roadMeters).coerceIn(0.0, 1.0)
            waypoints.add(MotionWaypoint(pt.latitude, pt.longitude, nowSec + durationSec * fraction))
        }
        return BusMotionTrack(
            waypoints = waypoints,
            gpsAnchorEpochSeconds = gpsAnchorEpochSeconds,
            dampingAnchorEpochSeconds = nowSec,
        )
    }

    /**
     * When a fresh snapshot differs by 20m..900m from the bus's currently rendered coordinate,
     * stitches a gentle road-aligned catch-up bridge (or smooth overshoot hold) so the bus stays
     * on the real street without jumping or lunging.
     */
    private fun stitchRubberBandTrack(
        prevPt: MotionWaypoint,
        freshTrack: BusMotionTrack,
        routeId: String,
        directionId: Int,
        nowSec: Double,
    ): BusMotionTrack = tryStitchRubberBandTrack(
        prevPt = prevPt,
        freshTrack = freshTrack,
        routeId = routeId,
        directionId = directionId,
        nowSec = nowSec,
    ) ?: freshTrack

    /**
     * Builds a multi-stop road-aligned [BusMotionTrack] using official Autolinee Toscane GTFS
     * road shapes ([FlorenceRouteShapes]) + upcoming [GtfsTripUpdate] stop arrival times.
     *
     * - When `vpChanged == false` (`trip-updates`-only refresh):
     *   - If the GPS ping is ageing (`>= 60s`), estimates the ETA-bracketed road position between
     *     the passed and next stops and smoothly rubber-bands along the street when aligned forward.
     *   - Otherwise re-anchors continuously from the bus's current road position (`prevBus.waypointAt(now)`)
     *     with zero jump while preserving drift damping.
     * - When `vpChanged == true` (fresh GPS snapshot): builds from the new GPS fix and applies
     *   forward-only road rubber-banding for 20m..320m corrections.
     * - Never falls back to straight Cartesian lines across buildings.
     */
    private fun resolveRoadMotion(
        vp: GtfsVehiclePosition,
        matchingTu: GtfsTripUpdate?,
        nowEpoch: Long,
        nowSec: Double,
        feedTimestampSeconds: Long,
        prevBus: LiveBus?,
        vpChanged: Boolean,
    ): ResolvedRoadMotion {
        val rawPos = vp.position!!
        val anchorTs = if (vp.timestampSeconds > 0L) vp.timestampSeconds else feedTimestampSeconds

        fun gpsFallbackMotion(nextStopName: String?): ResolvedRoadMotion {
            if (vpChanged && prevBus != null) {
                val glide = buildGpsArrivalGlideTrack(
                    prevPt = prevBus.waypointAt(nowSec),
                    targetLat = rawPos.latitude,
                    targetLon = rawPos.longitude,
                    routeId = vp.trip.routeId,
                    directionId = vp.trip.directionId,
                    nowSec = nowSec,
                    gpsAnchorEpochSeconds = anchorTs.toDouble(),
                )
                if (glide != null) {
                    val pt = glide.positionAt(nowSec)
                    return ResolvedRoadMotion(
                        latitude = pt?.latitude ?: rawPos.latitude,
                        longitude = pt?.longitude ?: rawPos.longitude,
                        isEstimated = false,
                        nextStopName = nextStopName,
                        motionTrack = glide,
                    )
                }
            }
            return ResolvedRoadMotion(rawPos.latitude, rawPos.longitude, false, nextStopName, null)
        }

        if (matchingTu == null) {
            if (!vpChanged && prevBus != null) {
                val prevPt = prevBus.waypointAt(nowSec)
                return ResolvedRoadMotion(
                    latitude = prevPt.latitude,
                    longitude = prevPt.longitude,
                    isEstimated = prevBus.isEstimatedAt(nowSec),
                    nextStopName = prevBus.nextStopName,
                    motionTrack = prevBus.motionTrack,
                )
            }
            return gpsFallbackMotion(null)
        }

        val timedStops = extractTimedStops(matchingTu)
        if (timedStops.isEmpty()) {
            return gpsFallbackMotion(null)
        }

        val nextUpcomingStopName = timedStops.firstOrNull { it.timeSec >= nowEpoch }?.name
            ?: timedStops.last().name

        // 1) TripUpdates-only refresh: ETA stop-bracketing correction (when snapshot >= 60s old) or continuous re-anchor
        if (!vpChanged && prevBus != null) {
            val prevTrack = prevBus.motionTrack
            val prevPt = prevBus.waypointAt(nowSec)
            val gpsAnchor = prevTrack?.gpsAnchorEpochSeconds ?: anchorTs.toDouble()
            val dampingAnchor = prevTrack?.dampingAnchorEpochSeconds ?: maxOf(gpsAnchor, nowSec)
            val gpsAge = nowSec - gpsAnchor
            val feedAge = nowSec - dampingAnchor

            // When no new GPS snapshot has arrived for >= 60s, smoothly rubber-band along the street
            // toward the ETA-bracketed position (never hard-teleporting on TU-only refreshes).
            if (feedAge >= ETA_CORRECTION_MIN_AGE_SEC.toDouble()) {
                val etaBracket = buildEtaBracketedTrack(
                    routeId = vp.trip.routeId,
                    directionId = vp.trip.directionId,
                    timedStops = timedStops,
                    nowEpoch = nowEpoch,
                    nowSec = nowSec,
                    gpsAnchorEpochSeconds = gpsAnchor,
                )
                val etaTrack = etaBracket?.motionTrack
                if (etaTrack != null) {
                    val gapMeters = distanceMeters(
                        prevPt.latitude,
                        prevPt.longitude,
                        etaBracket.latitude,
                        etaBracket.longitude,
                    )
                    if (gapMeters in ETA_BRACKET_MIN_GAP_METERS..MAX_RUBBER_BAND_METERS) {
                        val bridged = tryStitchRubberBandTrack(
                            prevPt = prevPt,
                            freshTrack = etaTrack,
                            routeId = vp.trip.routeId,
                            directionId = vp.trip.directionId,
                            nowSec = nowSec,
                            minGapMeters = ETA_BRACKET_MIN_GAP_METERS,
                        )
                        if (bridged != null) {
                            val pt = bridged.positionAt(nowSec) ?: prevPt
                            return ResolvedRoadMotion(
                                latitude = pt.latitude,
                                longitude = pt.longitude,
                                isEstimated = true,
                                nextStopName = etaBracket.nextStopName,
                                motionTrack = bridged,
                            )
                        }
                    }
                }
            }

            if (feedAge > ESTIMATION_MAX_HORIZON_SEC.toDouble()) {
                return ResolvedRoadMotion(
                    latitude = prevPt.latitude,
                    longitude = prevPt.longitude,
                    isEstimated = prevBus.isEstimatedAt(nowSec),
                    nextStopName = nextUpcomingStopName,
                    motionTrack = prevTrack,
                )
            }

            val firstUpcomingIdx = timedStops.indexOfFirst { it.timeSec > nowEpoch + 2L }
            if (firstUpcomingIdx >= 0) {
                val effectiveStart = prevTrack?.effectiveEpoch(nowSec) ?: nowSec
                val maxEndWall = dampingAnchor + ESTIMATION_MAX_HORIZON_SEC.toDouble()
                // Skip any stop already behind prevPt (e.g., if a delay update pushed a passed stop's time into the future)
                val maxCandidate = minOf(firstUpcomingIdx + 2, timedStops.lastIndex)
                for (candidateIdx in firstUpcomingIdx..maxCandidate) {
                    val continuationWaypoints = buildRoadWaypoints(
                        routeId = vp.trip.routeId,
                        directionId = vp.trip.directionId,
                        startLat = prevPt.latitude,
                        startLon = prevPt.longitude,
                        startWallTime = nowSec,
                        startEvalTime = effectiveStart,
                        maxEndWallTime = maxEndWall,
                        timedStops = timedStops,
                        firstStopIdx = candidateIdx,
                        firstHopMaxStartSnapMeters = RUBBER_BAND_START_SNAP_METERS,
                    )
                    if (continuationWaypoints.size >= 2) {
                        val continuedTrack = BusMotionTrack(
                            waypoints = continuationWaypoints,
                            gpsAnchorEpochSeconds = gpsAnchor,
                            dampingAnchorEpochSeconds = dampingAnchor,
                        )
                        val pt = continuedTrack.positionAt(nowSec) ?: prevPt
                        return ResolvedRoadMotion(
                            latitude = pt.latitude,
                            longitude = pt.longitude,
                            isEstimated = gpsAge > ESTIMATION_START_LAG_SEC.toDouble(),
                            nextStopName = nextUpcomingStopName,
                            motionTrack = continuedTrack,
                        )
                    }
                }
            }

            // If no future hop snapped cleanly, preserve the existing track untouched (zero jump)
            return ResolvedRoadMotion(
                latitude = prevPt.latitude,
                longitude = prevPt.longitude,
                isEstimated = prevBus.isEstimatedAt(nowSec),
                nextStopName = nextUpcomingStopName,
                motionTrack = prevTrack,
            )
        }

        // 2) Fresh VehiclePositions snapshot (or first load): build from GPS anchor
        if (anchorTs <= 0L || (nowEpoch - anchorTs) > MAX_GPS_STALE_ACCEPT_SEC) {
            return gpsFallbackMotion(nextUpcomingStopName)
        }

        val firstUpcomingIdx = timedStops.indexOfFirst { stop ->
            stop.timeSec > anchorTs &&
                (vp.currentStopSequence <= 0 || stop.stopSequence <= 0 || stop.stopSequence >= vp.currentStopSequence)
        }
        if (firstUpcomingIdx < 0) {
            return gpsFallbackMotion(nextUpcomingStopName)
        }

        val anchorSec = anchorTs.toDouble()
        // Regione Toscana server artifacts regularly arrive 3–5 minutes behind wall-clock;
        // anchor the 5-minute full-speed damping window to receipt time so buses move at real
        // scheduled speed instead of starting pre-damped at walking pace.
        val dampingAnchorSec = maxOf(anchorSec, nowSec)
        val waypoints = buildRoadWaypoints(
            routeId = vp.trip.routeId,
            directionId = vp.trip.directionId,
            startLat = rawPos.latitude,
            startLon = rawPos.longitude,
            startWallTime = anchorSec,
            startEvalTime = anchorSec,
            maxEndWallTime = nowSec + ESTIMATION_MAX_HORIZON_SEC.toDouble(),
            timedStops = timedStops,
            firstStopIdx = firstUpcomingIdx,
        )

        if (waypoints.size < 2) {
            return gpsFallbackMotion(nextUpcomingStopName)
        }

        val freshTrack = BusMotionTrack(
            waypoints = waypoints,
            gpsAnchorEpochSeconds = anchorSec,
            dampingAnchorEpochSeconds = dampingAnchorSec,
        )
        val finalTrack = if (prevBus != null) {
            stitchRubberBandTrack(
                prevPt = prevBus.waypointAt(nowSec),
                freshTrack = freshTrack,
                routeId = vp.trip.routeId,
                directionId = vp.trip.directionId,
                nowSec = nowSec,
            )
        } else {
            freshTrack
        }

        val nowPt = finalTrack.positionAt(nowSec)
        val resolvedLat = nowPt?.latitude ?: rawPos.latitude
        val resolvedLon = nowPt?.longitude ?: rawPos.longitude
        val movedFromGps = abs(resolvedLat - rawPos.latitude) > 0.00008 ||
            abs(resolvedLon - rawPos.longitude) > 0.00010
        val estimatedNow = (nowEpoch - anchorTs) > ESTIMATION_START_LAG_SEC && movedFromGps

        return ResolvedRoadMotion(
            latitude = resolvedLat,
            longitude = resolvedLon,
            isEstimated = estimatedNow,
            nextStopName = nextUpcomingStopName,
            motionTrack = finalTrack,
        )
    }

    private fun buildLiveBuses(
        vehicles: List<GtfsVehiclePosition>,
        tripUpdates: List<GtfsTripUpdate>,
        nowEpoch: Long,
        nowSec: Double,
        feedTimestampSeconds: Long,
        prevBusesById: Map<String, LiveBus> = emptyMap(),
        vpChanged: Boolean = true,
    ): List<LiveBus> {
        val tuByTripId = tripUpdates.associateBy { it.trip.tripId }
        val delayByRouteId: Map<String, Int> = tripUpdates
            .groupBy { it.trip.routeId }
            .mapValues { (_, list) ->
                val delays = list.mapNotNull { tu ->
                    tu.delaySeconds ?: tu.stopTimeUpdates.firstNotNullOfOrNull { it.effectiveDelaySeconds }
                }
                if (delays.isEmpty()) 0 else (delays.average() / 60.0).roundToInt()
            }

        val coveredTripIds = HashSet<String>(vehicles.size)
        val result = ArrayList<LiveBus>(vehicles.size + 16)

        for (vp in vehicles) {
            val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[vp.trip.routeId] ?: continue
            val pos = vp.position ?: continue
            if (vp.trip.tripId.isNotBlank()) {
                coveredTripIds.add(vp.trip.tripId)
            }

            if (!seedLinesById.containsKey(routeMeta.shortName)) {
                ensureDynamicLine(routeMeta)
            }

            // Regione Toscana re-numbers vehicle-positions `entityId` sequentially ("1", "2", "3"...)
            // on every feed refresh, so key bus identity on the stable `tripId` (shared with trip-updates)
            // instead of `entityId` to avoid scrambling markers and breaking road rubber-banding.
            val busId = when {
                vp.trip.tripId.isNotBlank() -> "at-trip-${vp.trip.tripId}"
                vp.entityId.isNotBlank() -> "at-${vp.entityId}"
                else -> "at-${routeMeta.shortName}"
            }
            val prevBus = prevBusesById[busId]

            val matchingTu = tuByTripId[vp.trip.tripId]
            val rawDelaySeconds = matchingTu?.delaySeconds
                ?: matchingTu?.stopTimeUpdates?.firstOrNull { it.stopId == vp.stopId }?.effectiveDelaySeconds
                ?: matchingTu?.stopTimeUpdates?.firstNotNullOfOrNull { it.effectiveDelaySeconds }
            val delayMinutes = rawDelaySeconds?.let { (it / 60.0).roundToInt() }
                ?: delayByRouteId[vp.trip.routeId]
                ?: 0

            val resolved = resolveRoadMotion(
                vp = vp,
                matchingTu = matchingTu,
                nowEpoch = nowEpoch,
                nowSec = nowSec,
                feedTimestampSeconds = feedTimestampSeconds,
                prevBus = prevBus,
                vpChanged = vpChanged,
            )

            val nextStopName = resolved.nextStopName
                ?: FlorenceGtfsCatalog.stopsByGtfsId[vp.stopId]?.name
                ?: matchingTu?.stopTimeUpdates
                    ?.firstOrNull { it.stopSequence >= vp.currentStopSequence }
                    ?.let { FlorenceGtfsCatalog.stopsByGtfsId[it.stopId]?.name }
                ?: routeMeta.longName.substringAfter(" - ", routeMeta.longName)

            result += LiveBus(
                id = busId,
                lineId = routeMeta.shortName,
                progress = 0.5,
                direction = if (vp.trip.directionId == 0) 1 else -1,
                speed = pos.speed.toDouble(),
                delayMinutes = delayMinutes,
                nextStopName = nextStopName,
                position = FlorenceGtfsCatalog.toGeoPoint(resolved.latitude, resolved.longitude),
                isEstimatedPosition = resolved.isEstimated,
                motionTrack = resolved.motionTrack,
            )
        }

        // Also surface active in-service trips present ONLY in trip-updates (no GPS ping yet),
        // positioned by stop-bracketing along official road shapes and clearly marked as estimated.
        val syntheticGpsAnchor = nowSec - ESTIMATION_START_LAG_SEC.toDouble() - 1.0
        for (tu in tripUpdates) {
            val tripId = tu.trip.tripId
            if (tripId.isBlank() || tripId in coveredTripIds) continue
            val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId] ?: continue
            val timedStops = extractTimedStops(tu)
            val etaBracket = buildEtaBracketedTrack(
                routeId = tu.trip.routeId,
                directionId = tu.trip.directionId,
                timedStops = timedStops,
                nowEpoch = nowEpoch,
                nowSec = nowSec,
                gpsAnchorEpochSeconds = syntheticGpsAnchor,
            ) ?: continue

            coveredTripIds.add(tripId)
            if (!seedLinesById.containsKey(routeMeta.shortName)) {
                ensureDynamicLine(routeMeta)
            }

            val busId = "at-trip-$tripId"
            val prevBus = prevBusesById[busId]
            val finalTrack = if (etaBracket.motionTrack != null && prevBus != null) {
                stitchRubberBandTrack(
                    prevPt = prevBus.waypointAt(nowSec),
                    freshTrack = etaBracket.motionTrack,
                    routeId = tu.trip.routeId,
                    directionId = tu.trip.directionId,
                    nowSec = nowSec,
                )
            } else {
                etaBracket.motionTrack
            }

            val nowPt = finalTrack?.positionAt(nowSec)
            val lat = nowPt?.latitude ?: etaBracket.latitude
            val lon = nowPt?.longitude ?: etaBracket.longitude

            val rawDelaySeconds = tu.delaySeconds
                ?: tu.stopTimeUpdates.firstNotNullOfOrNull { it.effectiveDelaySeconds }
            val delayMinutes = rawDelaySeconds?.let { (it / 60.0).roundToInt() }
                ?: delayByRouteId[tu.trip.routeId]
                ?: 0

            result += LiveBus(
                id = busId,
                lineId = routeMeta.shortName,
                progress = 0.5,
                direction = if (tu.trip.directionId == 0) 1 else -1,
                speed = 0.0,
                delayMinutes = delayMinutes,
                nextStopName = etaBracket.nextStopName,
                position = FlorenceGtfsCatalog.toGeoPoint(lat, lon),
                isEstimatedPosition = true,
                motionTrack = finalTrack,
            )
        }

        return result
    }

    override fun getArrivalsForStop(stopId: String, filter: BusFilter): List<Arrival> {
        val cache = _cache.value
        val isHubStop = stopId in seedStopsById
        if (!cache.hasLiveData) {
            return if (isHubStop) fallback.getArrivalsForStop(stopId, filter) else emptyList()
        }

        val now = epochSecondsProvider()
        val liveArrivals = mutableListOf<Arrival>()

        for (tu in cache.tripUpdates) {
            val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId] ?: continue
            val seedLine = seedLinesById[routeMeta.shortName]

            for (stu in tu.stopTimeUpdates) {
                if (stu.scheduleRelationship == 1) continue // SKIPPED
                val stopMeta = FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId]
                val matchesStop = if (isHubStop) {
                    stopMeta?.hubStopId == stopId || stu.stopId == stopId
                } else {
                    stu.stopId == stopId
                }
                if (!matchesStop) continue

                val estimatedEpoch = stu.effectiveTimeSeconds ?: continue
                val deltaFromNowSec = estimatedEpoch - now
                if (deltaFromNowSec < -60L || deltaFromNowSec > 7_200L) continue

                val delaySec = stu.effectiveDelaySeconds ?: tu.delaySeconds ?: 0
                val delayMinutes = (delaySec / 60.0).roundToInt()
                val scheduledEpoch = estimatedEpoch - delaySec

                val etaMinutes = ((deltaFromNowSec + 30L) / 60L).toInt().coerceAtLeast(0)
                val scheduledMinOfDay = minutesOfDayProvider(scheduledEpoch)
                val estimatedMinOfDay = minutesOfDayProvider(estimatedEpoch)

                val terminusStopName = tu.stopTimeUpdates.lastOrNull()
                    ?.let { FlorenceGtfsCatalog.stopsByGtfsId[it.stopId]?.name }
                val destination = terminusStopName
                    ?: seedLine?.destination
                    ?: routeMeta.longName.substringAfter(" - ", routeMeta.longName)

                if (seedLine == null) {
                    ensureDynamicLine(routeMeta)
                }

                liveArrivals += Arrival(
                    lineId = routeMeta.shortName,
                    colorHex = seedLine?.colorHex ?: routeMeta.colorHex,
                    destination = destination,
                    isCenterLine = routeMeta.isCenterLine,
                    isHighFrequency = seedLine?.isHighFrequency ?: (routeMeta.shortName in HIGH_FREQ_LINES),
                    delayMinutes = delayMinutes,
                    status = PunctualityStatus.fromDelayMinutes(delayMinutes),
                    etaMinutes = etaMinutes,
                    scheduledTimeText = PunctualityFormatter.formatMinutesOfDay(scheduledMinOfDay),
                    estimatedTimeText = PunctualityFormatter.formatMinutesOfDay(estimatedMinOfDay),
                    etaShortText = if (etaMinutes == 0) "Ora" else "$etaMinutes min",
                )
            }
        }

        val deduplicated = liveArrivals
            .sortedBy { it.etaMinutes }
            .distinctBy { "${it.lineId}|${it.estimatedTimeText}" }
            .filter { arr ->
                when (filter) {
                    BusFilter.ALL -> true
                    BusFilter.DELAYED -> arr.delayMinutes >= 3
                    BusFilter.HIGH_FREQUENCY -> arr.isHighFrequency
                    BusFilter.LINE_C -> arr.isCenterLine
                }
            }
            .take(16)

        return if (liveArrivals.isNotEmpty() || !isHubStop) {
            deduplicated
        } else {
            fallback.getArrivalsForStop(stopId, filter)
        }
    }

    override fun getDaySchedule(stopId: String, lineFilter: String?, serviceDay: ServiceDay): DaySchedule {
        val cache = _cache.value
        val remotePayload = scheduleStore.getCached(stopId)
        if (remotePayload != null) {
            return buildDayScheduleFromRemotePayload(
                stopId = stopId,
                payload = remotePayload,
                lineFilter = lineFilter,
                serviceDay = serviceDay,
                cache = cache,
            )
        }

        val isHubStop = stopId in seedStopsById

        // For individual GTFS stops without a downloaded static schedule yet, fall back to live GTFS-RT trip updates
        if (!isHubStop) {
            return buildLiveScheduleForGtfsStop(stopId, lineFilter, cache)
        }

        val base = fallback.getDaySchedule(stopId, lineFilter, serviceDay)
        if (!cache.hasLiveData) return base

        val now = epochSecondsProvider()
        val nowMin = minutesOfDayProvider(now)
        val nowHour = (nowMin / 60) % 24
        val liveDelayByLine = _liveBuses.value
            .groupBy { it.lineId }
            .mapValues { (_, list) -> list.map { it.delayMinutes }.average().roundToInt() }

        var nextFound = false
        val updatedHours = base.hours.map { group ->
            val updatedSlots = group.slots.map { slot ->
                val isPast = slot.totalMinutes < nowMin
                val isNext = !isPast && !nextFound
                if (isNext) nextFound = true
                val isLiveWindow = slot.totalMinutes in nowMin..(nowMin + 35)
                val liveDelay = if (isLiveWindow) {
                    liveDelayByLine[slot.lineId] ?: slot.delayMinutes
                } else {
                    0
                }
                slot.copy(
                    isPast = isPast,
                    isNext = isNext,
                    isLiveWindow = isLiveWindow,
                    delayMinutes = liveDelay,
                )
            }
            group.copy(
                isCurrentHour = group.hour == nowHour,
                isPastHour = group.hour < nowHour,
                slots = updatedSlots,
            )
        }

        return base.copy(
            hours = updatedHours,
            currentClockText = PunctualityFormatter.formatMinutesOfDay(nowMin),
            currentHour = nowHour,
        )
    }

    private fun buildDayScheduleFromRemotePayload(
        stopId: String,
        payload: RemoteStopSchedulePayload,
        lineFilter: String?,
        serviceDay: ServiceDay,
        cache: RealtimeCache,
    ): DaySchedule {
        val now = epochSecondsProvider()
        val nowMin = minutesOfDayProvider(now)
        val nowHour = (nowMin / 60) % 24
        val isHubStop = stopId in seedStopsById

        // Build per-stop exact live delay matches (lineId -> list of (scheduledMin, delayMin))
        val liveStopDelaysByLine = mutableMapOf<String, MutableList<Pair<Int, Int>>>()
        if (cache.hasLiveData) {
            for (tu in cache.tripUpdates) {
                val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId] ?: continue
                for (stu in tu.stopTimeUpdates) {
                    if (stu.scheduleRelationship == 1) continue
                    val matchesStop = if (isHubStop) {
                        stu.stopId == stopId || FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId]?.hubStopId == stopId
                    } else {
                        stu.stopId == stopId
                    }
                    if (!matchesStop) continue
                    val estEpoch = stu.effectiveTimeSeconds ?: continue
                    val delaySec = stu.effectiveDelaySeconds ?: tu.delaySeconds ?: 0
                    val delayMin = (delaySec / 60.0).roundToInt()
                    val schedMin = minutesOfDayProvider(estEpoch - delaySec)
                    liveStopDelaysByLine.getOrPut(routeMeta.shortName) { mutableListOf() }
                        .add(schedMin to delayMin)
                }
            }
        }

        val liveDelayByLine = if (cache.hasLiveData) {
            _liveBuses.value
                .groupBy { it.lineId }
                .mapValues { (_, list) -> list.map { it.delayMinutes }.average().roundToInt() }
        } else {
            emptyMap()
        }

        fun resolveLiveDelay(lineId: String, schedMin: Int): Int {
            val stopCandidates = liveStopDelaysByLine[lineId]
            if (!stopCandidates.isNullOrEmpty()) {
                val exact = stopCandidates.minByOrNull { (tuSchedMin, _) -> abs(tuSchedMin - schedMin) }
                if (exact != null && abs(exact.first - schedMin) <= 3) {
                    return exact.second
                }
            }
            return liveDelayByLine[lineId] ?: 0
        }

        val departuresByLine = payload.departuresFor(serviceDay)
        val rawSlots = ArrayList<ScheduleSlot>(256)

        for ((lineId, minutes) in departuresByLine) {
            if (!lineFilter.isNullOrBlank() && lineFilter != "all" && lineId != lineFilter) continue
            val seedLine = seedLinesById[lineId]
            val routeMeta = FlorenceGtfsCatalog.routesByShortName[lineId]
            if (seedLine == null && routeMeta != null) {
                ensureDynamicLine(routeMeta)
            }
            val colorHex = seedLine?.colorHex
                ?: routeMeta?.colorHex
                ?: getLine(lineId)?.colorHex
                ?: "#0A58CA"

            for (schedMin in minutes) {
                if (schedMin !in 0..1439) continue
                val hour = (schedMin / 60) % 24
                val minute = schedMin % 60
                val isPast = schedMin < nowMin
                val isLiveWindow = cache.hasLiveData && schedMin in nowMin..(nowMin + 35)
                val liveDelay = if (isLiveWindow) resolveLiveDelay(lineId, schedMin) else 0
                rawSlots += ScheduleSlot(
                    totalMinutes = schedMin,
                    hour = hour,
                    minute = minute,
                    timeText = PunctualityFormatter.formatMinutesOfDay(schedMin),
                    minuteText = minute.toString().padStart(2, '0'),
                    lineId = lineId,
                    colorHex = colorHex,
                    isPast = isPast,
                    isNext = false,
                    isLiveWindow = isLiveWindow,
                    delayMinutes = liveDelay,
                )
            }
        }

        val sorted = rawSlots
            .sortedWith(compareBy<ScheduleSlot>({ it.totalMinutes }, { it.lineId }))
            .distinctBy { "${it.lineId}|${it.totalMinutes}" }

        var nextMarked = false
        val marked = sorted.map { slot ->
            val isNext = !slot.isPast && !nextMarked
            if (isNext) nextMarked = true
            slot.copy(isNext = isNext)
        }

        val groups = marked
            .groupBy { it.hour }
            .entries
            .sortedBy { it.key }
            .map { (hour, slots) ->
                val period = when {
                    hour < 12 -> DayPeriod.MORNING
                    hour < 18 -> DayPeriod.AFTERNOON
                    else -> DayPeriod.EVENING
                }
                ScheduleHourGroup(
                    hour = hour,
                    hourText = "${hour.toString().padStart(2, '0')}:00",
                    isCurrentHour = hour == nowHour,
                    isPastHour = hour < nowHour,
                    period = period,
                    slots = slots,
                )
            }

        return DaySchedule(
            stopId = stopId,
            filteredLineIds = sortLineIds(marked.map { it.lineId }.distinct()),
            hours = groups,
            totalTrips = marked.size,
            firstTime = marked.firstOrNull()?.timeText ?: "--:--",
            lastTime = marked.lastOrNull()?.timeText ?: "--:--",
            currentClockText = PunctualityFormatter.formatMinutesOfDay(nowMin),
            currentHour = nowHour,
        )
    }

    private fun sortLineIds(lineIds: List<String>): List<String> =
        lineIds.sortedWith(
            compareBy<String>(
                { it.firstOrNull()?.isDigit() != true },
                { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
                { it },
            )
        )

    private fun buildLiveScheduleForGtfsStop(
        stopId: String,
        lineFilter: String?,
        cache: RealtimeCache,
    ): DaySchedule {
        val now = epochSecondsProvider()
        val nowMin = minutesOfDayProvider(now)
        val nowHour = (nowMin / 60) % 24
        val rawSlots = mutableListOf<ScheduleSlot>()

        for (tu in cache.tripUpdates) {
            val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId] ?: continue
            if (!lineFilter.isNullOrBlank() && lineFilter != "all" && routeMeta.shortName != lineFilter) continue
            val seedLine = seedLinesById[routeMeta.shortName]
            val colorHex = seedLine?.colorHex ?: routeMeta.colorHex

            for (stu in tu.stopTimeUpdates) {
                if (stu.scheduleRelationship == 1 || stu.stopId != stopId) continue
                val estEpoch = stu.effectiveTimeSeconds ?: continue
                val delaySec = stu.effectiveDelaySeconds ?: tu.delaySeconds ?: 0
                val delayMin = (delaySec / 60.0).roundToInt()
                val schedEpoch = estEpoch - delaySec
                val schedMin = minutesOfDayProvider(schedEpoch)
                val hour = (schedMin / 60) % 24
                val minute = schedMin % 60
                rawSlots += ScheduleSlot(
                    totalMinutes = schedMin,
                    hour = hour,
                    minute = minute,
                    timeText = PunctualityFormatter.formatMinutesOfDay(schedMin),
                    minuteText = minute.toString().padStart(2, '0'),
                    lineId = routeMeta.shortName,
                    colorHex = colorHex,
                    isPast = schedMin < nowMin,
                    isNext = false,
                    isLiveWindow = schedMin in nowMin..(nowMin + 35),
                    delayMinutes = delayMin,
                )
            }
        }

        val sorted = rawSlots
            .sortedBy { it.totalMinutes }
            .distinctBy { "${it.lineId}|${it.totalMinutes}" }

        var nextMarked = false
        val marked = sorted.map { slot ->
            val isNext = !slot.isPast && !nextMarked
            if (isNext) nextMarked = true
            slot.copy(isNext = isNext)
        }

        val groups = marked
            .groupBy { it.hour }
            .entries
            .sortedBy { it.key }
            .map { (hour, slots) ->
                val period = when {
                    hour < 12 -> DayPeriod.MORNING
                    hour < 18 -> DayPeriod.AFTERNOON
                    else -> DayPeriod.EVENING
                }
                ScheduleHourGroup(
                    hour = hour,
                    hourText = "${hour.toString().padStart(2, '0')}:00",
                    isCurrentHour = hour == nowHour,
                    isPastHour = hour < nowHour,
                    period = period,
                    slots = slots,
                )
            }

        return DaySchedule(
            stopId = stopId,
            filteredLineIds = marked.map { it.lineId }.distinct(),
            hours = groups,
            totalTrips = marked.size,
            firstTime = marked.firstOrNull()?.timeText ?: "--:--",
            lastTime = marked.lastOrNull()?.timeText ?: "--:--",
            currentClockText = PunctualityFormatter.formatMinutesOfDay(nowMin),
            currentHour = nowHour,
        )
    }

    override fun getTripDetail(lineId: String, originStopId: String): TripDetail {
        val cache = _cache.value
        if (!cache.hasLiveData) {
            return fallback.getTripDetail(lineId, originStopId)
        }

        val now = epochSecondsProvider()
        val matchingUpdates = cache.tripUpdates.filter { tu ->
            FlorenceGtfsCatalog.routesByGtfsId[tu.trip.routeId]?.shortName == lineId &&
                tu.stopTimeUpdates.size >= 2
        }

        if (matchingUpdates.isEmpty()) {
            return fallback.getTripDetail(lineId, originStopId)
        }

        val preferredTu = matchingUpdates.firstOrNull { tu ->
            tu.stopTimeUpdates.any { stu ->
                val meta = FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId]
                (meta?.hubStopId == originStopId || stu.stopId == originStopId) &&
                    (stu.effectiveTimeSeconds ?: 0L) >= now - 60L
            }
        } ?: matchingUpdates.first()

        val routeMeta = FlorenceGtfsCatalog.routesByGtfsId[preferredTu.trip.routeId]
            ?: return fallback.getTripDetail(lineId, originStopId)
        val seedLine = seedLinesById[lineId]
        val vehicle = cache.vehicles.firstOrNull { it.trip.tripId == preferredTu.trip.tripId }

        val tripDelaySec = preferredTu.delaySeconds
            ?: preferredTu.stopTimeUpdates.firstNotNullOfOrNull { it.effectiveDelaySeconds }
            ?: 0
        val tripDelayMin = (tripDelaySec / 60.0).roundToInt()

        val validStus = preferredTu.stopTimeUpdates.filter { it.scheduleRelationship != 1 }
        val currentSeq = vehicle?.currentStopSequence ?: 0

        val seqBasedIndex = if (currentSeq > 0) {
            validStus.indexOfFirst { it.stopSequence >= currentSeq }.takeIf { it >= 0 }
        } else {
            null
        }
        val timeBasedIndex = validStus
            .indexOfFirst { (it.effectiveTimeSeconds ?: Long.MAX_VALUE) >= now - 30L }
            .takeIf { it >= 0 }
        val currentIndex = when {
            seqBasedIndex != null && timeBasedIndex != null -> {
                val seqEta = validStus[seqBasedIndex].effectiveTimeSeconds
                // If GPS currentStopSequence is stale (pointing to a stop >60s in the past), follow live ETAs.
                if (seqEta != null && seqEta < now - 60L) {
                    timeBasedIndex
                } else {
                    maxOf(seqBasedIndex, timeBasedIndex)
                }
            }
            timeBasedIndex != null -> timeBasedIndex
            seqBasedIndex != null -> seqBasedIndex
            else -> validStus.lastIndex.coerceAtLeast(0)
        }

        val mappedStops = validStus.mapIndexed { index, stu ->
            val stopMeta = FlorenceGtfsCatalog.stopsByGtfsId[stu.stopId]
            val stopDelaySec = stu.effectiveDelaySeconds ?: tripDelaySec
            val stopDelayMin = (stopDelaySec / 60.0).roundToInt()
            val estEpoch = stu.effectiveTimeSeconds ?: (now + (index - currentIndex) * 150L)
            val schedEpoch = estEpoch - stopDelaySec

            val etaMin = ((estEpoch - now + 30L) / 60L).toInt()
            val state = when {
                index < currentIndex -> TripStopState.PASSED
                index == currentIndex -> TripStopState.CURRENT
                else -> TripStopState.UPCOMING
            }
            val etaLabel = when {
                state == TripStopState.PASSED -> "Passato"
                etaMin <= 0 -> "In arrivo"
                else -> "tra $etaMin min"
            }
            val resolvedStopId = stu.stopId.takeIf { it in allStopsById } ?: stopMeta?.hubStopId ?: stu.stopId
            val isOrigin = stopMeta?.hubStopId == originStopId || stu.stopId == originStopId

            TripStop(
                stopId = resolvedStopId,
                name = stopMeta?.name ?: "Fermata ${stu.stopId}",
                area = if (stopMeta?.hubStopId != null) {
                    getStop(stopMeta.hubStopId)?.area ?: "Firenze"
                } else {
                    "Firenze · Cod. ${stu.stopId}"
                },
                scheduledTimeText = PunctualityFormatter.formatMinutesOfDay(minutesOfDayProvider(schedEpoch)),
                estimatedTimeText = PunctualityFormatter.formatMinutesOfDay(minutesOfDayProvider(estEpoch)),
                etaLabel = etaLabel,
                delayMinutes = stopDelayMin,
                status = PunctualityStatus.fromDelayMinutes(stopDelayMin),
                state = state,
                isOrigin = isOrigin,
                isTerminus = index == validStus.lastIndex,
            )
        }

        val firstKnownStopName = validStus.firstOrNull()?.let { FlorenceGtfsCatalog.stopsByGtfsId[it.stopId]?.name }
        val lastKnownStopName = validStus.lastOrNull()?.let { FlorenceGtfsCatalog.stopsByGtfsId[it.stopId]?.name }
        val routeTerminusFallback = if (preferredTu.trip.directionId == 1) {
            routeMeta.longName.substringBefore(" - ", routeMeta.longName)
        } else {
            routeMeta.longName.substringAfter(" - ", routeMeta.longName)
        }
        val startName = firstKnownStopName
            ?: routeMeta.longName.substringBefore(" - ", "Firenze")
        val destination = lastKnownStopName
            ?: seedLine?.destination
            ?: routeTerminusFallback

        val vehicleLabel = vehicle?.vehicle?.label?.ifBlank { null }
            ?: vehicle?.vehicle?.id?.ifBlank { null }
            ?: preferredTu.vehicle.label.ifBlank { null }
            ?: preferredTu.vehicle.id.ifBlank { null }
            ?: "#AT-${preferredTu.trip.tripId.takeLast(4)}"

        val crowding = when (vehicle?.occupancyStatus) {
            0, 1 -> "Bassa"
            2, 3 -> "Media"
            4, 5, 6 -> "Alta"
            else -> if (routeMeta.isCenterLine) "Media" else "Regolare"
        }

        val powerType = if (routeMeta.isCenterLine) "Elettrico (AT)" else "Autolinee Toscane"

        return TripDetail(
            lineId = lineId,
            colorHex = seedLine?.colorHex ?: routeMeta.colorHex,
            frequencyLabel = seedLine?.frequencyLabel ?: "Live GTFS-RT",
            tripCode = preferredTu.trip.tripId.ifBlank { "AT-$lineId" },
            vehicleNumber = vehicleLabel,
            powerType = powerType,
            crowding = crowding,
            startName = startName,
            destination = destination,
            delayMinutes = tripDelayMin,
            status = PunctualityStatus.fromDelayMinutes(tripDelayMin),
            stops = mappedStops,
        )
    }

    private fun ensureDynamicLine(meta: GtfsRouteMeta): TransitLine {
        _dynamicLines.value[meta.shortName]?.let { return it }
        val created = TransitLine(
            id = meta.shortName,
            colorHex = meta.colorHex,
            frequencyMinutes = 12,
            frequencyLabel = "Urbano FI",
            destination = meta.longName.substringAfter(" - ", meta.longName),
            isCenterLine = meta.isCenterLine,
            isHighFrequency = meta.shortName in HIGH_FREQ_LINES,
            routePoints = emptyList(),
            orderedStopIds = emptyList(),
        )
        _dynamicLines.value = _dynamicLines.value + (meta.shortName to created)
        return created
    }

    private fun buildDynamicLine(lineId: String): TransitLine? {
        val meta = FlorenceGtfsCatalog.routesByShortName[lineId] ?: return null
        return ensureDynamicLine(meta)
    }

    private val HIGH_FREQ_LINES = setOf("1", "2", "6", "14", "17", "23", "C1", "C2", "C3")
}
