package com.fabiocati.firenzebus.shared

import com.fabiocati.firenzebus.shared.data.remote.BinaryHttpClient
import com.fabiocati.firenzebus.shared.data.remote.FlorenceGtfsCatalog
import com.fabiocati.firenzebus.shared.data.remote.GtfsRtDecoder
import com.fabiocati.firenzebus.shared.data.remote.ToscanaGtfsRtTransitRepository
import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ToscanaGtfsRtTest {

    @Test
    fun florenceCatalogMapsOfficialAutolineeToscaneIds() {
        val line17 = FlorenceGtfsCatalog.routesByGtfsId["470"]
        assertNotNull(line17)
        assertEquals("17", line17.shortName)

        val lineC2 = FlorenceGtfsCatalog.routesByGtfsId["500"]
        assertNotNull(lineC2)
        assertEquals("C2", lineC2.shortName)
        assertTrue(lineC2.isCenterLine)

        val smnStop = FlorenceGtfsCatalog.stopsByGtfsId["139816"]
        assertNotNull(smnStop)
        assertEquals("SMN", smnStop.hubStopId)
    }

    @Test
    fun decoderParsesVehiclePositionTripUpdateWithNegativeDelayAndAlert() {
        val nowEpoch = 1_797_788_400L // fixed epoch
        val vpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "veh-1",
                    tripId = "trip-17-a",
                    routeId = "470", // Linea 17
                    lat = 43.7755f,
                    lon = 11.2481f,
                    stopId = "139816", // Stazione Scalette (SMN hub)
                    currentStopSeq = 1,
                )
            )
        )

        val vpFeed = GtfsRtDecoder.decodeFeedMessage(vpBytes)
        assertEquals(nowEpoch, vpFeed.timestampSeconds)
        assertEquals(1, vpFeed.entities.size)
        val vehicle = assertNotNull(vpFeed.entities.first().vehicle)
        assertEquals("470", vehicle.trip.routeId)
        assertEquals("139816", vehicle.stopId)
        assertNotNull(vehicle.position)
        assertTrue(vehicle.position.latitude in 43.77..43.78)

        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-1",
                    tripId = "trip-17-a",
                    routeId = "470",
                    delaySeconds = 180, // +3 min ritardo
                    stops = listOf(
                        Triple(1, "139816", Pair(180, nowEpoch + 300)),  // SMN hub, +3m
                        Triple(2, "139521", Pair(-120, nowEpoch + 660)), // SMA hub, -2m anticipo
                    )
                )
            )
        )
        val tuFeed = GtfsRtDecoder.decodeFeedMessage(tuBytes)
        val tu = assertNotNull(tuFeed.entities.first().tripUpdate)
        assertEquals(180, tu.delaySeconds)
        assertEquals(2, tu.stopTimeUpdates.size)
        assertEquals(180, tu.stopTimeUpdates[0].effectiveDelaySeconds)
        assertEquals(-120, tu.stopTimeUpdates[1].effectiveDelaySeconds)

        val alertBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildAlertEntity(
                    id = "al-1",
                    routeId = "470",
                    header = "Deviazione linea 17",
                )
            )
        )
        val alertFeed = GtfsRtDecoder.decodeFeedMessage(alertBytes)
        val alert = assertNotNull(alertFeed.entities.first().alert)
        assertEquals("Deviazione linea 17", alert.headerText)
        assertTrue("470" in alert.routeIds)
    }

    @Test
    fun repositoryComputesLiveArrivalsAndTripDetailFromGtfsRtFeeds() = runBlocking {
        val nowEpoch = 1_797_788_400L
        val vpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "bus-470",
                    tripId = "17-live-01",
                    routeId = "470", // Linea 17
                    lat = 43.7755f,
                    lon = 11.2481f,
                    stopId = "139816",
                    currentStopSeq = 1,
                )
            )
        )
        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-470",
                    tripId = "17-live-01",
                    routeId = "470",
                    delaySeconds = 240, // +4 min -> HEAVY_DELAY
                    stops = listOf(
                        Triple(1, "139816", Pair(240, nowEpoch + 300)), // SMN hub in 5 min
                        Triple(2, "139521", Pair(240, nowEpoch + 720)), // SMA hub in 12 min
                    )
                )
            )
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { epoch -> ((epoch - nowEpoch) / 60L).toInt() + 1052 }, // 17:32 base
            autoPoll = false,
        )

        assertTrue(repo.refreshNow())

        val liveBuses = repo.observeLiveBuses().value
        assertEquals(1, liveBuses.size)
        assertEquals("17", liveBuses.first().lineId)
        assertEquals(4, liveBuses.first().delayMinutes)

        val smnArrivals = repo.getArrivalsForStop("SMN", BusFilter.ALL)
        assertEquals(1, smnArrivals.size)
        val arr = smnArrivals.first()
        assertEquals("17", arr.lineId)
        assertEquals(5, arr.etaMinutes)
        assertEquals(4, arr.delayMinutes)
        assertEquals(PunctualityStatus.HEAVY_DELAY, arr.status)
        assertEquals("17:33", arr.scheduledTimeText)
        assertEquals("17:37", arr.estimatedTimeText)

        val trip = repo.getTripDetail("17", "SMN")
        assertEquals("17-live-01", trip.tripCode)
        assertEquals(2, trip.stops.size)
        assertTrue(trip.stops.first().isOrigin)
    }

    @Test
    fun repositoryFallsBackGracefullyWhenOffline() = runBlocking {
        val failingHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray {
                throw RuntimeException("Offline")
            }
        }
        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = failingHttp,
            autoPoll = false,
        )
        assertFalse(repo.refreshNow())
        assertTrue(repo.observeLiveBuses().value.isNotEmpty())
        assertTrue(repo.getArrivalsForStop("SMN", BusFilter.ALL).isNotEmpty())
    }

    @Test
    fun repositoryExposesAllFlorenceStopsAndAllLiveBusesWithoutCap() = runBlocking {
        val nowEpoch = 1_797_788_400L
        val fiftyVehicles = (1..50).map { i ->
            buildVehicleEntity(
                id = "veh-$i",
                tripId = "trip-17-$i",
                routeId = "470",
                lat = 43.770f + (i * 0.0005f),
                lon = 11.245f + (i * 0.0004f),
                stopId = "134512", // Pecori Vecchietti (non-hub GTFS stop)
                currentStopSeq = 1,
            )
        }
        val vpBytes = buildFeedMessage(timestamp = nowEpoch, entities = fiftyVehicles)
        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-non-hub",
                    tripId = "trip-17-1",
                    routeId = "470",
                    delaySeconds = 60,
                    stops = listOf(
                        Triple(1, "134512", Pair(60, nowEpoch + 240)),
                    ),
                )
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { epoch -> ((epoch - nowEpoch) / 60L).toInt() + 600 },
            autoPoll = false,
        )

        // Before live feed loads, only canonical hubs with offline schedules are exposed
        assertEquals(10, repo.stops.size)
        assertTrue(repo.search("Basili").stops.isEmpty())

        assertTrue(repo.refreshNow())

        // Stop 134512 has a live scheduled departure -> visible on map & searchable
        assertTrue(repo.stops.any { it.id == "134512" })
        val nonHubStop = repo.getStop("134512")
        assertNotNull(nonHubStop)
        assertEquals("Pecori Vecchietti", nonHubStop.name)
        assertTrue(repo.search("Pecori").stops.any { it.id == "134512" })

        // Stop 134551 (Basili Pratese) has NO schedule in trip-updates -> hidden from map & not searchable
        assertFalse(repo.stops.any { it.id == "134551" })
        assertTrue(repo.search("Basili").stops.isEmpty())

        // All 50 buses returned (no 36-bus cap)
        assertEquals(50, repo.observeLiveBuses().value.size)

        // Direct arrivals and live schedule work for non-hub GTFS stops
        val arrivals = repo.getArrivalsForStop("134512", BusFilter.ALL)
        assertEquals(1, arrivals.size)
        assertEquals("17", arrivals.first().lineId)

        val schedule = repo.getDaySchedule("134512", null, com.fabiocati.firenzebus.shared.domain.model.ServiceDay.WEEKDAY)
        assertEquals(1, schedule.totalTrips)
    }

    @Test
    fun repositoryTracksFeedFreshnessDeduplicatesBytesAndBuildsRoadAlignedMotionTrack() = runBlocking {
        val feedEpoch = 1_797_788_400L
        var nowEpoch = feedEpoch + 15L // 15s fresh

        // Two stops in real travel order on Linea 17 (routeId = "470", dir 0: San Marco -> Stazione Scalette)
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!! // San Marco Basilica
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!! // Stazione Scalette (SMN)

        // Sanity check: reversed one-way direction must NOT fabricate a Cartesian straight line
        assertEquals(
            null,
            com.fabiocati.firenzebus.shared.data.remote.FlorenceRouteShapes.extractRoadSubPath(
                gtfsRouteId = "470",
                preferredDirectionId = 0,
                fromLat = stop2.latitude,
                fromLon = stop2.longitude,
                toLat = stop1.latitude,
                toLon = stop1.longitude,
            ),
        )

        val vpBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "bus-interp",
                    tripId = "trip-interp-1",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            )
        )
        val tuBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-interp",
                    tripId = "trip-interp-1",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(0, feedEpoch)),
                        Triple(2, stop2.gtfsStopId, Pair(0, feedEpoch + 240L)), // 4 min later
                    )
                )
            )
        )

        var tuFetchCount = 0
        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> {
                    tuFetchCount++
                    tuBytes
                }
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        // 1st refresh decodes VP + TU
        assertTrue(repo.refreshNow())
        assertEquals(1, tuFetchCount)
        val firstDecodeCount = repo.decodedPayloadsCount
        assertEquals(2, firstDecodeCount)
        assertEquals("LIVE · ora", repo.observeFeedFreshness().value.shortLabel)
        assertFalse(repo.observeFeedFreshness().value.isStale)

        // 2nd refresh 10s later with identical bytes: skips TU network call & skips VP protobuf decode
        nowEpoch = feedEpoch + 25L
        assertTrue(repo.refreshNow())
        assertEquals(1, tuFetchCount)
        assertEquals(firstDecodeCount, repo.decodedPayloadsCount)

        // Verify the bus has a real multi-vertex road motion track (not a 2-point Cartesian straight line)
        val bus = repo.observeLiveBuses().value.first()
        val track = assertNotNull(bus.motionTrack)
        assertTrue(track.waypoints.size > 3, "Expected road polyline with >3 vertices, got ${track.waypoints.size}")

        // Continuous sub-second evaluation along the real road shape progresses monotonically
        val ptEarly = bus.waypointAt(feedEpoch + 40.5)
        val ptMid = bus.waypointAt(feedEpoch + 120.25)
        val ptLate = bus.waypointAt(feedEpoch + 200.75)
        assertTrue(ptEarly != ptMid && ptMid != ptLate)
        assertTrue(bus.isEstimatedAt(feedEpoch + 120.25))
        assertFalse(bus.isEstimatedAt(feedEpoch + 5.0))

        // Freshness ticker updates age without rebuilding/interrupting bus tracks
        nowEpoch = feedEpoch + 120L
        repo.tickFeedFreshness()
        assertEquals("LIVE · 2m fa", repo.observeFeedFreshness().value.shortLabel)

        nowEpoch = feedEpoch + 200L
        repo.tickFeedFreshness()
        assertTrue(repo.observeFeedFreshness().value.isStale)
        assertEquals("LIVE · 3m fa", repo.observeFeedFreshness().value.shortLabel)
    }

    @Test
    fun repositoryReAnchorsWithoutJumpOnTripUpdatesAndRubberBandsOnVehiclePositionUpdates() = runBlocking {
        val feedEpoch = 1_797_788_400L
        var nowEpoch = feedEpoch + 10L
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!! // San Marco Basilica
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!! // Stazione Scalette (SMN)

        fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dy = (lat2 - lat1) * 111_320.0
            val dx = (lon2 - lon1) * 0.722 * 111_320.0
            return kotlin.math.hypot(dx, dy)
        }

        var currentVpBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "bus-smooth",
                    tripId = "trip-smooth-1",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            )
        )
        var currentTuBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-smooth",
                    tripId = "trip-smooth-1",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(0, feedEpoch)),
                        Triple(2, stop2.gtfsStopId, Pair(0, feedEpoch + 240L)),
                    )
                )
            )
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> currentVpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> currentTuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        // 1. Initial load & drift damping verification (1:1 for first 5 min / 300s from receipt, then C¹ damped)
        assertTrue(repo.refreshNow())
        val initialBus = repo.observeLiveBuses().value.first()
        val initialTrack = assertNotNull(initialBus.motionTrack)
        assertEquals(nowEpoch + 290.0, initialTrack.effectiveEpoch(nowEpoch + 290.0))
        assertEquals(nowEpoch + 300.0, initialTrack.effectiveEpoch(nowEpoch + 300.0))
        assertTrue(initialTrack.effectiveEpoch(nowEpoch + 420.0) < nowEpoch + 390.0)
        assertEquals(nowEpoch + 420.0, initialTrack.effectiveEpoch(nowEpoch + 720.0))
        assertFalse(initialTrack.isMovingAt(nowEpoch + 670.0))

        // 2. TripUpdates-only refresh (tuChanged && !vpChanged) with +120s delay shift:
        //    must re-anchor at current road coordinate with ~0m jump
        nowEpoch = feedEpoch + 90L
        val posBeforeTu = initialBus.waypointAt(nowEpoch.toDouble())
        currentTuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-smooth",
                    tripId = "trip-smooth-1",
                    routeId = "470",
                    delaySeconds = 120,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(120, feedEpoch + 120L)),
                        Triple(2, stop2.gtfsStopId, Pair(120, feedEpoch + 360L)),
                    )
                )
            )
        )
        assertTrue(repo.refreshNow())
        val busAfterTu = repo.observeLiveBuses().value.first()
        val posAfterTu = busAfterTu.waypointAt(nowEpoch.toDouble())
        val tuJumpMeters = metersBetween(
            posBeforeTu.latitude,
            posBeforeTu.longitude,
            posAfterTu.latitude,
            posAfterTu.longitude,
        )
        assertTrue(tuJumpMeters < 10.0, "Expected continuous re-anchor (<10m), got ${tuJumpMeters}m")
        val posAfterTuPlus30 = busAfterTu.waypointAt(nowEpoch + 30.0)
        assertTrue(
            metersBetween(posAfterTu.latitude, posAfterTu.longitude, posAfterTuPlus30.latitude, posAfterTuPlus30.longitude) > 5.0,
            "Expected bus to keep gliding smoothly forward after TU re-anchor",
        )

        // 3. Fresh VehiclePositions snapshot ~120m ahead on the road (vpChanged = true):
        //    must stitch a forward road rubber-band bridge starting near prevPt with no instant teleport
        nowEpoch = feedEpoch + 120L
        val posBeforeVp = busAfterTu.waypointAt(nowEpoch.toDouble())
        val freshGpsAhead = initialBus.waypointAt(feedEpoch + 150.0)
        val rawGapMeters = metersBetween(
            posBeforeVp.latitude,
            posBeforeVp.longitude,
            freshGpsAhead.latitude,
            freshGpsAhead.longitude,
        )
        assertTrue(rawGapMeters in 25.0..300.0, "Test setup expected 25..300m gap, got ${rawGapMeters}m")

        currentVpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "bus-smooth",
                    tripId = "trip-smooth-1",
                    routeId = "470",
                    lat = freshGpsAhead.latitude.toFloat(),
                    lon = freshGpsAhead.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            )
        )
        assertTrue(repo.refreshNow())
        val busAfterVp = repo.observeLiveBuses().value.first()
        val posAtVpNow = busAfterVp.waypointAt(nowEpoch.toDouble())
        val initialVpJumpMeters = metersBetween(
            posBeforeVp.latitude,
            posBeforeVp.longitude,
            posAtVpNow.latitude,
            posAtVpNow.longitude,
        )
        assertTrue(
            initialVpJumpMeters < 12.0,
            "Expected road rubber-band bridge to start near prevPt (<12m), got ${initialVpJumpMeters}m",
        )
        val posAfterBridge = busAfterVp.waypointAt(nowEpoch + 15.0)
        val progressAlongBridge = metersBetween(
            posAtVpNow.latitude,
            posAtVpNow.longitude,
            posAfterBridge.latitude,
            posAfterBridge.longitude,
        )
        assertTrue(
            progressAlongBridge > rawGapMeters * 0.5,
            "Expected bus to smoothly catch up along road bridge, moved ${progressAlongBridge}m vs gap ${rawGapMeters}m",
        )
    }

    @Test
    fun repositoryDeduplicatesUnchangedBytesUsesEtaBracketingAndSurfacesTripUpdateOnlyBuses() = runBlocking {
        val feedEpoch = 1_797_788_400L
        var nowEpoch = feedEpoch + 10L
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!! // San Marco Basilica
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!! // Stazione Scalette (SMN)

        fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dy = (lat2 - lat1) * 111_320.0
            val dx = (lon2 - lon1) * 0.722 * 111_320.0
            return kotlin.math.hypot(dx, dy)
        }

        val vpBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "bus-eta",
                    tripId = "trip-with-gps",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            )
        )

        var tuBytes = buildFeedMessage(
            timestamp = feedEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-with-gps",
                    tripId = "trip-with-gps",
                    routeId = "470",
                    delaySeconds = 60,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(60, feedEpoch)),
                        Triple(2, stop2.gtfsStopId, Pair(60, feedEpoch + 300L)),
                    ),
                ),
                // Active TU-only trip (no GPS ping): passed stop1 60s ago, arrives stop2 in 180s
                buildTripUpdateEntity(
                    id = "tu-only-active",
                    tripId = "trip-no-gps-active",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(0, feedEpoch - 50L)),
                        Triple(2, stop2.gtfsStopId, Pair(0, feedEpoch + 190L)),
                    ),
                ),
                // Unstarted future TU-only trip: must NOT appear as a ghost bus on map
                buildTripUpdateEntity(
                    id = "tu-only-future",
                    tripId = "trip-no-gps-future",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(0, feedEpoch + 600L)),
                        Triple(2, stop2.gtfsStopId, Pair(0, feedEpoch + 900L)),
                    ),
                ),
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        // 1. Initial load: GPS bus + active TU-only bus (2 total; future TU-only trip excluded)
        assertTrue(repo.refreshNow())
        val firstBuses = repo.observeLiveBuses().value
        assertEquals(2, firstBuses.size)
        val tuOnlyBus = firstBuses.firstOrNull { it.id == "at-trip-trip-no-gps-active" }
        assertNotNull(tuOnlyBus)
        assertTrue(tuOnlyBus.isEstimatedPosition)
        assertTrue(tuOnlyBus.isEstimatedAt(nowEpoch.toDouble()))
        assertNotNull(tuOnlyBus.motionTrack)
        assertTrue(tuOnlyBus.motionTrack.waypoints.size >= 3)
        // Must be positioned on the road strictly between stop1 and stop2
        val distFromStop1 = metersBetween(tuOnlyBus.position.latitude, tuOnlyBus.position.longitude, stop1.latitude, stop1.longitude)
        val distFromStop2 = metersBetween(tuOnlyBus.position.latitude, tuOnlyBus.position.longitude, stop2.latitude, stop2.longitude)
        assertTrue(distFromStop1 > 30.0 && distFromStop2 > 30.0)

        // 2. Identical response bytes after 20s: skips protobuf decoding (0 extra payloads decoded)
        val decodedAfterFirst = repo.decodedPayloadsCount
        nowEpoch = feedEpoch + 30L
        assertTrue(repo.refreshNow())
        assertEquals(decodedAfterFirst, repo.decodedPayloadsCount)

        // 3. After 90s without a new GPS ping (VP bytes unchanged), TripUpdates refreshes showing bus is ahead of schedule:
        //    ETA stop-bracketing smoothly rubber-bands the GPS bus forward along the road with no jump
        nowEpoch = feedEpoch + 90L
        val gpsBusBefore = repo.observeLiveBuses().value.first { it.id == "at-trip-trip-with-gps" }
        val posBefore = gpsBusBefore.waypointAt(nowEpoch.toDouble())

        tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-with-gps",
                    tripId = "trip-with-gps",
                    routeId = "470",
                    delaySeconds = -60, // bus recovered 2 minutes -> further ahead along the road
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(-60, feedEpoch - 20L)),
                        Triple(2, stop2.gtfsStopId, Pair(-60, feedEpoch + 180L)),
                    ),
                ),
                buildTripUpdateEntity(
                    id = "tu-only-active",
                    tripId = "trip-no-gps-active",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(1, stop1.gtfsStopId, Pair(0, feedEpoch - 50L)),
                        Triple(2, stop2.gtfsStopId, Pair(0, feedEpoch + 190L)),
                    ),
                ),
            ),
        )
        assertTrue(repo.refreshNow())
        val gpsBusAfter = repo.observeLiveBuses().value.first { it.id == "at-trip-trip-with-gps" }
        val posAtRefresh = gpsBusAfter.waypointAt(nowEpoch.toDouble())
        val jumpAtRefresh = metersBetween(posBefore.latitude, posBefore.longitude, posAtRefresh.latitude, posAtRefresh.longitude)
        assertTrue(jumpAtRefresh < 12.0, "Expected smooth ETA rubber-band start (<12m), got ${jumpAtRefresh}m")

        // 15s later the bus should have accelerated smoothly along the road past where the old slower track would have been
        val posOldPlus15 = gpsBusBefore.waypointAt(nowEpoch + 15.0)
        val posNewPlus15 = gpsBusAfter.waypointAt(nowEpoch + 15.0)
        val distOldToStop2 = metersBetween(posOldPlus15.latitude, posOldPlus15.longitude, stop2.latitude, stop2.longitude)
        val distNewToStop2 = metersBetween(posNewPlus15.latitude, posNewPlus15.longitude, stop2.latitude, stop2.longitude)
        assertTrue(
            distNewToStop2 < distOldToStop2 - 30.0,
            "Expected ETA-corrected track to be >30m closer to stop2 after 15s (old=${distOldToStop2}m, new=${distNewToStop2}m)",
        )
    }

    @Test
    fun repositoryPreservesFullSpeedOnDelayedArtifactsHandlesTerminusDwellAndKeepsStableTripIdAcrossEntityReshuffle() =
        runBlocking {
            val vpTimestamp = 1_797_788_400L
            // Simulate Regione Toscana's real ~4.5-minute artifact latency on receipt
            var nowEpoch = vpTimestamp + 260L
            val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!! // San Marco Basilica
            val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!! // Stazione Scalette (SMN)

            fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
                val dy = (lat2 - lat1) * 111_320.0
                val dx = (lon2 - lon1) * 0.722 * 111_320.0
                return kotlin.math.hypot(dx, dy)
            }

            // Bus starts sitting right at stop1 (0m away, terminus dwell until vpTimestamp + 120s),
            // then travels toward stop2 (arriving vpTimestamp + 560s -> well past nowEpoch!).
            // Note entityId = "14" initially (Regione Toscana sequential index).
            var currentVpBytes = buildFeedMessage(
                timestamp = vpTimestamp,
                entities = listOf(
                    buildVehicleEntity(
                        id = "14",
                        tripId = "trip-stable-42",
                        routeId = "470",
                        lat = stop1.latitude.toFloat(),
                        lon = stop1.longitude.toFloat(),
                        stopId = stop1.gtfsStopId,
                        currentStopSeq = 1,
                    )
                ),
            )
            var currentTuBytes = buildFeedMessage(
                timestamp = vpTimestamp,
                entities = listOf(
                    buildTripUpdateEntity(
                        id = "tu-stable-42",
                        tripId = "trip-stable-42",
                        routeId = "470",
                        delaySeconds = 0,
                        stops = listOf(
                            Triple(1, stop1.gtfsStopId, Pair(0, vpTimestamp + 120L)),
                            Triple(2, stop2.gtfsStopId, Pair(0, vpTimestamp + 560L)),
                        ),
                    )
                ),
            )

            val fakeHttp = object : BinaryHttpClient {
                override suspend fun getBytes(url: String): ByteArray = when (url) {
                    ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> currentVpBytes
                    ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> currentTuBytes
                    else -> ByteArray(0)
                }
            }

            val repo = ToscanaGtfsRtTransitRepository(
                httpClient = fakeHttp,
                epochSecondsProvider = { nowEpoch },
                minutesOfDayProvider = { 600 },
                autoPoll = false,
            )

            assertTrue(repo.refreshNow())
            val bus1 = repo.observeLiveBuses().value.single()
            assertEquals("at-trip-trip-stable-42", bus1.id)
            val track1 = assertNotNull(bus1.motionTrack, "Terminus dwell (<30m from stop1) must not fail hop0")
            // Even though vpTimestamp is 260s old on arrival, damping must NOT kick in for a full 300s after receipt!
            assertEquals(nowEpoch + 290.0, track1.effectiveEpoch(nowEpoch + 290.0))
            assertTrue(track1.isMovingAt(nowEpoch.toDouble()))

            val posNow = bus1.waypointAt(nowEpoch.toDouble())
            val posPlus60 = bus1.waypointAt(nowEpoch + 60.0)
            val movedIn60s = metersBetween(posNow.latitude, posNow.longitude, posPlus60.latitude, posPlus60.longitude)
            assertTrue(movedIn60s > 60.0, "Bus must move at real speed after terminus departure, moved ${movedIn60s}m")

            // Now a new VP refresh arrives 60s later where entityId re-numbered from "14" -> "13"
            // AND the real bus is ~140m further ahead along the road: must keep same busId and rubber-band!
            nowEpoch += 60L
            val posBeforeVp2 = bus1.waypointAt(nowEpoch.toDouble())
            val aheadPt = bus1.waypointAt(nowEpoch + 80.0)
            currentVpBytes = buildFeedMessage(
                timestamp = nowEpoch,
                entities = listOf(
                    buildVehicleEntity(
                        id = "13", // shifted sequential index!
                        tripId = "trip-stable-42",
                        routeId = "470",
                        lat = aheadPt.latitude.toFloat(),
                        lon = aheadPt.longitude.toFloat(),
                        stopId = stop1.gtfsStopId,
                        currentStopSeq = 1,
                    )
                ),
            )
            currentTuBytes = buildFeedMessage(
                timestamp = nowEpoch,
                entities = listOf(
                    buildTripUpdateEntity(
                        id = "tu-stable-42",
                        tripId = "trip-stable-42",
                        routeId = "470",
                        delaySeconds = 0,
                        stops = listOf(
                            Triple(1, stop1.gtfsStopId, Pair(0, vpTimestamp + 120L)),
                            Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 240L)),
                        ),
                    )
                ),
            )

            assertTrue(repo.refreshNow())
            val bus2 = repo.observeLiveBuses().value.single()
            assertEquals("at-trip-trip-stable-42", bus2.id)
            val posAfterVp2 = bus2.waypointAt(nowEpoch.toDouble())
            val initialJump = metersBetween(posBeforeVp2.latitude, posBeforeVp2.longitude, posAfterVp2.latitude, posAfterVp2.longitude)
            assertTrue(
                initialJump < 15.0,
                "Expected stable tripId to rubber-band seamlessly across entityId reshuffle (<15m), got ${initialJump}m",
            )
        }

    private fun testMetersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dy = (lat2 - lat1) * 111_320.0
        val dx = (lon2 - lon1) * 0.722 * 111_320.0
        return kotlin.math.hypot(dx, dy)
    }

    @Test
    fun corruptedTwoSecondStopEtaDoesNotCreateSupersonicRocketHop() = runBlocking {
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!! // San Marco Basilica (route 470)
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!! // Stazione Scalette (SMN)
        val nowEpoch = 1_750_000_200L

        val vpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "1",
                    tripId = "trip-bogus-eta",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            ),
        )
        // Bogus 2-second ETA to stop2 (would imply >1000 km/h without urban speed cap!)
        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-bogus-eta",
                    tripId = "trip-bogus-eta",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 2L)),
                    ),
                )
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        assertTrue(repo.refreshNow())
        val bus = repo.observeLiveBuses().value.single()
        val track = assertNotNull(bus.motionTrack)
        // Check speed across every 1-second slice of the track: must never exceed ~55 km/h (15.6 m/s)
        var t = nowEpoch.toDouble()
        while (t < track.endEpochSeconds - 1.0) {
            val a = bus.waypointAt(t)
            val b = bus.waypointAt(t + 1.0)
            val stepMps = testMetersBetween(a.latitude, a.longitude, b.latitude, b.longitude)
            assertTrue(
                stepMps <= 15.6,
                "Expected urban hop speed cap (<=15.6 m/s), but bus moved ${stepMps}m in 1s at t=${t - nowEpoch}",
            )
            t += 1.0
        }
    }

    @Test
    fun slowNetworkFetchAnchorsBridgeToPostFetchClockAndCapsRubberBandSpeed() = runBlocking {
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!!
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!!
        var nowEpoch = 1_750_000_000L
        var simulateSlowDownloadSec = 0L

        var currentVpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "1",
                    tripId = "trip-slow-net",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            ),
        )
        var currentTuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-slow-net",
                    tripId = "trip-slow-net",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 240L)),
                    ),
                )
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray {
                if (url == ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL && simulateSlowDownloadSec > 0L) {
                    nowEpoch += simulateSlowDownloadSec
                    simulateSlowDownloadSec = 0L
                }
                return when (url) {
                    ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> currentVpBytes
                    ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> currentTuBytes
                    else -> ByteArray(0)
                }
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        assertTrue(repo.refreshNow())
        val bus1 = repo.observeLiveBuses().value.single()
        assertNotNull(bus1.motionTrack)

        // Advance 25s, then simulate a 6-second network download during refreshNow()
        nowEpoch += 25L
        val aheadPt = bus1.waypointAt(nowEpoch + 60.0)
        currentVpBytes = buildFeedMessage(
            timestamp = nowEpoch + 6L,
            entities = listOf(
                buildVehicleEntity(
                    id = "2",
                    tripId = "trip-slow-net",
                    routeId = "470",
                    lat = aheadPt.latitude.toFloat(),
                    lon = aheadPt.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            ),
        )
        currentTuBytes = buildFeedMessage(
            timestamp = nowEpoch + 6L,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-slow-net",
                    tripId = "trip-slow-net",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 210L)),
                    ),
                )
            ),
        )
        simulateSlowDownloadSec = 6L

        assertTrue(repo.refreshNow())
        // Clock is now post-fetch (t+6s). Rendered dot on screen was at bus1.waypointAt(nowEpoch)!
        val renderedBeforeSwap = bus1.waypointAt(nowEpoch.toDouble())
        val bus2 = repo.observeLiveBuses().value.single()
        val renderedAfterSwap = bus2.waypointAt(nowEpoch.toDouble())
        val swapJump = testMetersBetween(
            renderedBeforeSwap.latitude,
            renderedBeforeSwap.longitude,
            renderedAfterSwap.latitude,
            renderedAfterSwap.longitude,
        )
        assertTrue(
            swapJump < 10.0,
            "Post-fetch clock must keep swap jump <10m even after 6s HTTP latency, got ${swapJump}m",
        )

        // Verify rubber-band catch-up stays gentle (<=15.0 m/s, ~54 km/h, no 90 km/h rocket lunge)
        val p0 = bus2.waypointAt(nowEpoch.toDouble())
        val p5 = bus2.waypointAt(nowEpoch + 5.0)
        val catchUpMps = testMetersBetween(p0.latitude, p0.longitude, p5.latitude, p5.longitude) / 5.0
        assertTrue(
            catchUpMps <= 15.0,
            "Rubber-band catch-up must stay <=15 m/s (~54 km/h), got ${catchUpMps} m/s",
        )
    }

    @Test
    fun deadReckoningOvershootHoldsSmoothlyInsteadOfTeleportingBackwards() = runBlocking {
        val stop1 = FlorenceGtfsCatalog.stopsByGtfsId["139521"]!!
        val stop2 = FlorenceGtfsCatalog.stopsByGtfsId["139816"]!!
        var nowEpoch = 1_750_000_000L

        var currentVpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "1",
                    tripId = "trip-overshoot",
                    routeId = "470",
                    lat = stop1.latitude.toFloat(),
                    lon = stop1.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            ),
        )
        var currentTuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-overshoot",
                    tripId = "trip-overshoot",
                    routeId = "470",
                    delaySeconds = 0,
                    stops = listOf(
                        Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 160L)),
                    ),
                )
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> currentVpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> currentTuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
        )

        assertTrue(repo.refreshNow())
        val bus1 = repo.observeLiveBuses().value.single()

        // 70s later, dead-reckoning is ~40% of the way to stop2, but the real bus was stuck at a red light
        // near stop1 and now reports a delayed ETA (+220s to stop2).
        nowEpoch += 70L
        val posBefore = bus1.waypointAt(nowEpoch.toDouble())
        val behindPt = bus1.waypointAt((nowEpoch - 55L).toDouble()) // way behind posBefore!
        val overshootGap = testMetersBetween(posBefore.latitude, posBefore.longitude, behindPt.latitude, behindPt.longitude)
        assertTrue(overshootGap > 60.0, "Setup should overshoot by >60m, got ${overshootGap}m")

        currentVpBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildVehicleEntity(
                    id = "1",
                    tripId = "trip-overshoot",
                    routeId = "470",
                    lat = behindPt.latitude.toFloat(),
                    lon = behindPt.longitude.toFloat(),
                    stopId = stop1.gtfsStopId,
                    currentStopSeq = 1,
                )
            ),
        )
        currentTuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-overshoot",
                    tripId = "trip-overshoot",
                    routeId = "470",
                    delaySeconds = 120,
                    stops = listOf(
                        Triple(2, stop2.gtfsStopId, Pair(0, nowEpoch + 220L)),
                    ),
                )
            ),
        )

        assertTrue(repo.refreshNow())
        val bus2 = repo.observeLiveBuses().value.single()
        val posAfter = bus2.waypointAt(nowEpoch.toDouble())
        val backwardJump = testMetersBetween(posBefore.latitude, posBefore.longitude, posAfter.latitude, posAfter.longitude)
        assertTrue(
            backwardJump < 15.0,
            "Overshoot must hold smoothly at prevPt instead of jumping ${overshootGap}m backwards, jumped ${backwardJump}m",
        )
    }

    @Test
    fun onDemandScheduleLoadsFullDayForIndividualGtfsStopAndOverlaysLiveDelay() = runBlocking {
        val nowEpoch = 1_750_000_000L // mapped to 10:00 (600 min)
        val stopId = "134512" // Pecori Vecchietti (non-hub GTFS stop)
        val baseUrl = "https://example.test/schedules"
        val scheduleJson =
            """{"s":"134512","g":"2026-12-21","w":{"14":[330,605,1380],"C2":[610]},"a":{"14":[360]},"u":{"14":[420]}}"""

        // Live TripUpdate for line 14 (routeId 468) scheduled at 10:05 (+4 min delay -> estimated 10:09)
        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-14",
                    tripId = "trip-14-live",
                    routeId = "468",
                    delaySeconds = 240, // +4 min
                    stops = listOf(
                        Triple(1, stopId, Pair(240, nowEpoch + 9 * 60L)),
                    ),
                )
            ),
        )

        var scheduleHttpCalls = 0
        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                "$baseUrl/$stopId.json" -> {
                    scheduleHttpCalls++
                    scheduleJson.encodeToByteArray()
                }
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { epoch -> 600 + ((epoch - nowEpoch) / 60L).toInt() },
            autoPoll = false,
            schedulesBaseUrl = baseUrl,
        )

        assertTrue(repo.refreshNow())
        repo.ensureStopScheduleLoaded(stopId)
        assertEquals(1, scheduleHttpCalls)

        // Second call hits in-memory cache with 0 extra HTTP requests
        repo.ensureStopScheduleLoaded(stopId)
        assertEquals(1, scheduleHttpCalls)

        val enrichedStop = assertNotNull(repo.getStop(stopId))
        assertEquals(listOf("14", "C2"), enrichedStop.lineIds)

        val weekday = repo.getDaySchedule(stopId, lineFilter = null, serviceDay = ServiceDay.WEEKDAY)
        assertEquals(4, weekday.totalTrips)
        assertEquals("05:30", weekday.firstTime)
        assertEquals("23:00", weekday.lastTime)

        val allSlots = weekday.hours.flatMap { it.slots }
        val liveSlot = allSlots.first { it.lineId == "14" && it.totalMinutes == 605 }
        assertTrue(liveSlot.isLiveWindow)
        assertTrue(liveSlot.isNext)
        assertEquals(4, liveSlot.delayMinutes)

        val nightSlot = allSlots.first { it.lineId == "14" && it.totalMinutes == 1380 }
        assertFalse(nightSlot.isLiveWindow)
        assertEquals(0, nightSlot.delayMinutes)

        val filteredC2 = repo.getDaySchedule(stopId, lineFilter = "C2", serviceDay = ServiceDay.WEEKDAY)
        assertEquals(1, filteredC2.totalTrips)
        assertEquals("10:10", filteredC2.firstTime)

        val saturday = repo.getDaySchedule(stopId, lineFilter = null, serviceDay = ServiceDay.SATURDAY)
        assertEquals(1, saturday.totalTrips)
        assertEquals("06:00", saturday.firstTime)

        val sunday = repo.getDaySchedule(stopId, lineFilter = null, serviceDay = ServiceDay.SUNDAY)
        assertEquals(1, sunday.totalTrips)
        assertEquals("07:00", sunday.firstTime)
    }

    @Test
    fun onDemandSchedulePersistsToDiskLruCacheAcrossRepositoryInstances() = runBlocking {
        val nowEpoch = 1_750_000_000L
        val baseUrl = "https://example.test/schedules"
        val smnJson = """{"s":"SMN","g":"2026-12-21","w":{"6":[360,390],"14":[405]},"a":{"6":[420]},"u":{"6":[480]}}"""

        val fakeStorage = InMemoryKeyValueStorage()
        var fetchCalls = 0

        val onlineHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                "$baseUrl/SMN.json" -> {
                    fetchCalls++
                    smnJson.encodeToByteArray()
                }
                else -> ByteArray(0)
            }
        }

        val firstRepo = ToscanaGtfsRtTransitRepository(
            httpClient = onlineHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
            storage = fakeStorage,
            schedulesBaseUrl = baseUrl,
        )
        firstRepo.ensureStopScheduleLoaded("SMN")
        assertEquals(1, fetchCalls)
        assertEquals(3, firstRepo.getDaySchedule("SMN", null, ServiceDay.WEEKDAY).totalTrips)

        // Second repository starts cold (empty memory) and offline, reading from disk LRU cache
        val offlineHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray {
                throw RuntimeException("Offline")
            }
        }
        val secondRepo = ToscanaGtfsRtTransitRepository(
            httpClient = offlineHttp,
            epochSecondsProvider = { nowEpoch + 60L },
            minutesOfDayProvider = { 601 },
            autoPoll = false,
            storage = fakeStorage,
            schedulesBaseUrl = baseUrl,
        )
        secondRepo.ensureStopScheduleLoaded("SMN")

        val restored = secondRepo.getDaySchedule("SMN", null, ServiceDay.WEEKDAY)
        assertEquals(3, restored.totalTrips)
        assertEquals("06:00", restored.firstTime)
        assertEquals("06:45", restored.lastTime)
    }

    @Test
    fun onDemandScheduleFallsBackGracefullyAndThrottlesRetriesOnFailure() = runBlocking {
        var nowEpoch = 1_750_000_000L
        val baseUrl = "https://example.test/schedules"
        var attempts = 0

        val failingHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray {
                if (url.startsWith(baseUrl)) attempts++
                throw RuntimeException("404 Not Found")
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = failingHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { 600 },
            autoPoll = false,
            schedulesBaseUrl = baseUrl,
        )

        repo.ensureStopScheduleLoaded("SMN")
        assertEquals(1, attempts)
        // Within 60s cooldown, repeated calls do not spam HTTP
        nowEpoch += 15L
        repo.ensureStopScheduleLoaded("SMN")
        assertEquals(1, attempts)
        // Hub stop still falls back cleanly to offline seed timetable
        assertTrue(repo.getDaySchedule("SMN", null, ServiceDay.WEEKDAY).totalTrips > 0)
        assertFalse(repo.isScheduleLoading("SMN"))
    }

    @Test
    fun tripDetailAdvancesPastStaleGpsSequenceAndAvoidsRawStopIdDestination() = runBlocking {
        val nowEpoch = 1_750_000_600L // 16:08
        // Route 475 = Linea 28 ("T1 piazza Dalmazia - Sesto Fiorentino Volpaia")
        // Vehicle reports stale currentStopSequence = 1 (4 min in the past), and last stop "999999" is outside catalog.
        val vpBytes = buildFeedMessage(
            timestamp = nowEpoch - 240L,
            entities = listOf(
                buildVehicleEntity(
                    id = "veh-28",
                    tripId = "trip-28-stale",
                    routeId = "475",
                    lat = 43.7880f,
                    lon = 11.2400f,
                    stopId = "139816",
                    currentStopSeq = 1,
                )
            ),
        )
        val tuBytes = buildFeedMessage(
            timestamp = nowEpoch,
            entities = listOf(
                buildTripUpdateEntity(
                    id = "tu-28",
                    tripId = "trip-28-stale",
                    routeId = "475",
                    delaySeconds = 360,
                    stops = listOf(
                        Triple(1, "139816", Pair(360, nowEpoch - 240L)), // 4m ago -> PASSED
                        Triple(2, "139521", Pair(360, nowEpoch - 60L)),  // 1m ago -> PASSED
                        Triple(3, "134512", Pair(300, nowEpoch + 30L)),  // right now -> CURRENT
                        Triple(4, "999999", Pair(180, nowEpoch + 600L)), // unknown terminus -> UPCOMING
                    ),
                )
            ),
        )

        val fakeHttp = object : BinaryHttpClient {
            override suspend fun getBytes(url: String): ByteArray = when (url) {
                ToscanaGtfsRtTransitRepository.VEHICLE_POSITIONS_URL -> vpBytes
                ToscanaGtfsRtTransitRepository.TRIP_UPDATES_URL -> tuBytes
                else -> ByteArray(0)
            }
        }

        val repo = ToscanaGtfsRtTransitRepository(
            httpClient = fakeHttp,
            epochSecondsProvider = { nowEpoch },
            minutesOfDayProvider = { epoch -> 968 + ((epoch - nowEpoch) / 60L).toInt() }, // 16:08
            autoPoll = false,
        )

        assertTrue(repo.refreshNow())
        val detail = repo.getTripDetail("28", "134512")

        assertEquals("Sesto Fiorentino Volpaia", detail.destination)
        assertEquals(com.fabiocati.firenzebus.shared.domain.model.TripStopState.PASSED, detail.stops[0].state)
        assertEquals(com.fabiocati.firenzebus.shared.domain.model.TripStopState.PASSED, detail.stops[1].state)
        assertEquals(com.fabiocati.firenzebus.shared.domain.model.TripStopState.CURRENT, detail.stops[2].state)
        assertEquals(com.fabiocati.firenzebus.shared.domain.model.TripStopState.UPCOMING, detail.stops[3].state)
    }

    private class InMemoryKeyValueStorage : KeyValueStorage {
        private val strings = MutableStateFlow<Map<String, String>>(emptyMap())
        private val sets = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

        override fun observeString(key: String): Flow<String?> = strings.map { it[key] }
        override suspend fun getString(key: String): String? = strings.value[key]
        override suspend fun putString(key: String, value: String) {
            strings.value = strings.value + (key to value)
        }

        override fun observeStringSet(key: String): Flow<Set<String>?> = sets.map { it[key] }
        override suspend fun getStringSet(key: String): Set<String>? = sets.value[key]
        override suspend fun putStringSet(key: String, values: Set<String>) {
            sets.value = sets.value + (key to values)
        }
    }

    // ---- Tiny protobuf test builders ----

    private fun buildFeedMessage(timestamp: Long, entities: List<ByteArray>): ByteArray {
        val out = mutableListOf<Byte>()
        val header = mutableListOf<Byte>()
        header.writeStringField(1, "2.0")
        header.writeVarintField(3, timestamp)
        out.writeBytesField(1, header.toByteArray())
        for (ent in entities) {
            out.writeBytesField(2, ent)
        }
        return out.toByteArray()
    }

    private fun buildVehicleEntity(
        id: String,
        tripId: String,
        routeId: String,
        lat: Float,
        lon: Float,
        stopId: String,
        currentStopSeq: Int,
    ): ByteArray {
        val trip = mutableListOf<Byte>().apply {
            writeStringField(1, tripId)
            writeStringField(5, routeId)
        }
        val pos = mutableListOf<Byte>().apply {
            writeFloatField(1, lat)
            writeFloatField(2, lon)
        }
        val vp = mutableListOf<Byte>().apply {
            writeBytesField(1, trip.toByteArray())
            writeBytesField(2, pos.toByteArray())
            writeVarintField(3, currentStopSeq.toLong())
            writeStringField(7, stopId)
        }
        return mutableListOf<Byte>().apply {
            writeStringField(1, id)
            writeBytesField(4, vp.toByteArray())
        }.toByteArray()
    }

    private fun buildTripUpdateEntity(
        id: String,
        tripId: String,
        routeId: String,
        delaySeconds: Int,
        stops: List<Triple<Int, String, Pair<Int, Long>>>,
    ): ByteArray {
        val trip = mutableListOf<Byte>().apply {
            writeStringField(1, tripId)
            writeStringField(5, routeId)
        }
        val tu = mutableListOf<Byte>().apply {
            writeBytesField(1, trip.toByteArray())
            for ((seq, stopId, event) in stops) {
                val arr = mutableListOf<Byte>().apply {
                    writeVarintField(1, event.first.toLong())
                    writeVarintField(2, event.second)
                }
                val stu = mutableListOf<Byte>().apply {
                    writeVarintField(1, seq.toLong())
                    writeBytesField(2, arr.toByteArray())
                    writeStringField(4, stopId)
                }
                writeBytesField(2, stu.toByteArray())
            }
            writeVarintField(5, delaySeconds.toLong())
        }
        return mutableListOf<Byte>().apply {
            writeStringField(1, id)
            writeBytesField(3, tu.toByteArray())
        }.toByteArray()
    }

    private fun buildAlertEntity(id: String, routeId: String, header: String): ByteArray {
        val selector = mutableListOf<Byte>().apply { writeStringField(2, routeId) }
        val translation = mutableListOf<Byte>().apply {
            writeStringField(1, header)
            writeStringField(2, "it")
        }
        val translatedString = mutableListOf<Byte>().apply { writeBytesField(1, translation.toByteArray()) }
        val alert = mutableListOf<Byte>().apply {
            writeBytesField(5, selector.toByteArray())
            writeBytesField(10, translatedString.toByteArray())
        }
        return mutableListOf<Byte>().apply {
            writeStringField(1, id)
            writeBytesField(5, alert.toByteArray())
        }.toByteArray()
    }

    private fun MutableList<Byte>.writeVarint(value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                add(v.toByte())
                return
            }
            add(((v and 0x7FL) or 0x80L).toByte())
            v = v ushr 7
        }
    }

    private fun MutableList<Byte>.writeTag(fieldNumber: Int, wireType: Int) {
        writeVarint(((fieldNumber shl 3) or wireType).toLong())
    }

    private fun MutableList<Byte>.writeVarintField(fieldNumber: Int, value: Long) {
        writeTag(fieldNumber, 0)
        writeVarint(value)
    }

    private fun MutableList<Byte>.writeBytesField(fieldNumber: Int, bytes: ByteArray) {
        writeTag(fieldNumber, 2)
        writeVarint(bytes.size.toLong())
        for (b in bytes) add(b)
    }

    private fun MutableList<Byte>.writeStringField(fieldNumber: Int, text: String) {
        writeBytesField(fieldNumber, text.encodeToByteArray())
    }

    private fun MutableList<Byte>.writeFloatField(fieldNumber: Int, value: Float) {
        writeTag(fieldNumber, 5)
        val bits = value.toRawBits()
        add((bits and 0xFF).toByte())
        add(((bits ushr 8) and 0xFF).toByte())
        add(((bits ushr 16) and 0xFF).toByte())
        add(((bits ushr 24) and 0xFF).toByte())
    }
}
