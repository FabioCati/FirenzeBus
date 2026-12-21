package com.fabiocati.firenzebus.shared.data.mock

import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.DayPeriod
import com.fabiocati.firenzebus.shared.domain.model.DaySchedule
import com.fabiocati.firenzebus.shared.domain.model.FeedFreshness
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local simulation repository mirroring the Florence transit network from index.html.
 * Designed as a clean drop-in mock for a future GTFS static + GTFS-RT repository.
 */
class FlorenceMockTransitRepository(
    override val referenceHour: Int = FlorenceSeedData.REFERENCE_HOUR,
    override val referenceMinute: Int = FlorenceSeedData.REFERENCE_MINUTE,
    enableLiveSimulation: Boolean = true,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : TransitRepository {

    override val stops: List<Stop> = FlorenceSeedData.stops
    override val lines: List<TransitLine> = FlorenceSeedData.lines

    private val stopsById = FlorenceSeedData.stopsById
    private val linesById = FlorenceSeedData.linesById

    private val _liveBuses = MutableStateFlow(FlorenceSeedData.initialBuses())
    private val _feedFreshness = MutableStateFlow(FeedFreshness(isLive = false))
    private val _scheduleRevision = MutableStateFlow(0)

    init {
        if (enableLiveSimulation) {
            scope.launch {
                while (isActive) {
                    delay(950L)
                    tickBuses()
                }
            }
        }
    }

    override fun getStop(stopId: String): Stop? = stopsById[stopId]

    override fun getLine(lineId: String): TransitLine? = linesById[lineId]

    override fun observeLiveBuses(): StateFlow<List<LiveBus>> = _liveBuses.asStateFlow()

    override fun observeFeedFreshness(): StateFlow<FeedFreshness> = _feedFreshness.asStateFlow()

    override fun observeScheduleRevision(): StateFlow<Int> = _scheduleRevision.asStateFlow()

    override fun isScheduleLoading(stopId: String): Boolean = false

    override suspend fun ensureStopScheduleLoaded(stopId: String) = Unit

    override fun observeArrivalsForStop(stopId: String, filter: BusFilter): Flow<List<Arrival>> =
        _liveBuses.map { buses -> computeArrivals(stopId, filter, buses) }

    override fun getArrivalsForStop(stopId: String, filter: BusFilter): List<Arrival> =
        computeArrivals(stopId, filter, _liveBuses.value)

    private fun computeArrivals(
        stopId: String,
        filter: BusFilter,
        buses: List<LiveBus>,
    ): List<Arrival> {
        val stop = stopsById[stopId] ?: return emptyList()
        val seedOffset = stopId.firstOrNull()?.code?.rem(5) ?: 0
        val nowTotal = referenceHour * 60 + referenceMinute

        val rows = stop.lineIds.mapIndexedNotNull { idx, lineId ->
            val line = linesById[lineId] ?: return@mapIndexedNotNull null
            val bus = buses.firstOrNull { it.lineId == lineId }
            val delay = bus?.delayMinutes ?: 0
            val baseWait = 2 + idx * 3 + (seedOffset % 2)
            val schedMin = nowTotal + baseWait
            val realMin = schedMin + delay
            val etaMin = max(0, realMin - nowTotal)
            val status = PunctualityStatus.fromDelayMinutes(delay)
            val destParts = line.destination.split(" · ")
            val dest = if (destParts.size >= 2) {
                if (idx % 2 == 0) destParts[1] else destParts[0]
            } else {
                line.destination
            }

            Arrival(
                lineId = lineId,
                colorHex = line.colorHex,
                destination = dest,
                isCenterLine = line.isCenterLine,
                isHighFrequency = line.isHighFrequency,
                delayMinutes = delay,
                status = status,
                etaMinutes = etaMin,
                scheduledTimeText = PunctualityFormatter.formatMinutesOfDay(schedMin),
                estimatedTimeText = PunctualityFormatter.formatMinutesOfDay(realMin),
                etaShortText = if (etaMin == 0) "Ora" else "$etaMin min",
            )
        }.sortedBy { it.etaMinutes }

        return when (filter) {
            BusFilter.ALL -> rows
            BusFilter.DELAYED -> rows.filter { it.delayMinutes >= 2 }
            BusFilter.HIGH_FREQUENCY -> rows.filter { it.isHighFrequency }
            BusFilter.LINE_C -> rows.filter { it.isCenterLine }
        }
    }

    override fun getDaySchedule(
        stopId: String,
        lineFilter: String?,
        serviceDay: ServiceDay,
    ): DaySchedule {
        val stop = stopsById[stopId]
            ?: return DaySchedule(
                stopId = stopId,
                filteredLineIds = emptyList(),
                hours = emptyList(),
                totalTrips = 0,
                firstTime = "--:--",
                lastTime = "--:--",
                currentClockText = PunctualityFormatter.formatMinutesOfDay(referenceHour * 60 + referenceMinute),
                currentHour = referenceHour,
            )

        val dayMult = when (serviceDay) {
            ServiceDay.WEEKDAY -> 1.0
            ServiceDay.SATURDAY -> 1.25
            ServiceDay.SUNDAY -> 1.55
        }
        val startHour = if (serviceDay == ServiceDay.SUNDAY) 6 else 5
        val startMin = 30
        val endHour = 23
        val endTotal = endHour * 60 + 55
        val nowTotal = referenceHour * 60 + referenceMinute
        val buses = _liveBuses.value

        val targetLines = if (!lineFilter.isNullOrBlank() && lineFilter != "all" && lineFilter in stop.lineIds) {
            listOf(lineFilter)
        } else {
            stop.lineIds
        }

        val rawSlots = mutableListOf<ScheduleSlot>()
        val stopCode = stopId.firstOrNull()?.code ?: 0

        targetLines.forEachIndexed { lIdx, lineId ->
            val line = linesById[lineId] ?: return@forEachIndexed
            val baseFreq = line.frequencyMinutes.coerceAtLeast(6)
            val stopShift = (stopCode + lIdx * 3) % max(4, min(baseFreq, 11))
            val liveDelay = buses.firstOrNull { it.lineId == lineId }?.delayMinutes ?: 0

            var t = startHour * 60 + startMin + (stopShift % baseFreq)
            while (t <= endTotal) {
                val h = t / 60
                val periodMult = when {
                    h in 7..9 || h in 16..19 -> 1.0
                    h >= 21 || h <= 6 -> 1.55
                    else -> 1.25
                }
                val step = max(6, (baseFreq * dayMult * periodMult).roundToInt())
                val inLiveWindow = t in nowTotal..(nowTotal + 35)
                val slotDelay = if (t in nowTotal..(nowTotal + 45)) liveDelay else 0

                rawSlots += ScheduleSlot(
                    totalMinutes = t,
                    hour = h,
                    minute = t % 60,
                    timeText = PunctualityFormatter.formatMinutesOfDay(t),
                    minuteText = (t % 60).toString().padStart(2, '0'),
                    lineId = lineId,
                    colorHex = line.colorHex,
                    isPast = t < nowTotal,
                    isNext = false,
                    isLiveWindow = inLiveWindow,
                    delayMinutes = slotDelay,
                )
                t += step
            }
        }

        rawSlots.sortWith(compareBy<ScheduleSlot> { it.totalMinutes }.thenBy { it.lineId })

        val nextIdx = rawSlots.indexOfFirst { it.totalMinutes >= nowTotal }
        if (nextIdx >= 0) {
            rawSlots[nextIdx] = rawSlots[nextIdx].copy(isNext = true)
        }

        val byHour = rawSlots.groupBy { it.hour }
        val hourGroups = (startHour..endHour).mapNotNull { hour ->
            val slots = byHour[hour].orEmpty()
            if (slots.isEmpty()) return@mapNotNull null
            ScheduleHourGroup(
                hour = hour,
                hourText = hour.toString().padStart(2, '0'),
                isCurrentHour = hour == referenceHour,
                isPastHour = hour < referenceHour,
                period = when {
                    hour < 12 -> DayPeriod.MORNING
                    hour < 19 -> DayPeriod.AFTERNOON
                    else -> DayPeriod.EVENING
                },
                slots = slots,
            )
        }

        return DaySchedule(
            stopId = stopId,
            filteredLineIds = targetLines,
            hours = hourGroups,
            totalTrips = rawSlots.size,
            firstTime = rawSlots.firstOrNull()?.timeText ?: "--:--",
            lastTime = rawSlots.lastOrNull()?.timeText ?: "--:--",
            currentClockText = PunctualityFormatter.formatMinutesOfDay(nowTotal),
            currentHour = referenceHour,
        )
    }

    override fun getTripDetail(lineId: String, originStopId: String): TripDetail {
        val line = linesById[lineId] ?: lines.first()
        val bus = _liveBuses.value.firstOrNull { it.lineId == line.id }
        val delay = bus?.delayMinutes ?: 0
        val nowTotal = referenceHour * 60 + referenceMinute

        var orderedStops = line.orderedStopIds.mapNotNull { stopsById[it] }
        if (bus != null && bus.direction < 0) {
            orderedStops = orderedStops.reversed()
        }
        if (orderedStops.isEmpty()) {
            orderedStops = stops.filter { line.id in it.lineIds }
        }

        val originIdx = orderedStops.indexOfFirst { it.id == originStopId }.coerceAtLeast(0)
        val currentIdx = if (bus != null && orderedStops.size > 1) {
            val effectiveProgress = if (bus.direction < 0) 1.0 - bus.progress else bus.progress
            (effectiveProgress * (orderedStops.size - 1)).roundToInt()
                .coerceIn(0, orderedStops.lastIndex)
        } else {
            min(originIdx, 1).coerceAtMost(orderedStops.lastIndex.coerceAtLeast(0))
        }

        val matchedOrigin = getArrivalsForStop(originStopId, BusFilter.ALL)
            .firstOrNull { it.lineId == line.id }
        val anchorSchedMin = matchedOrigin?.scheduledTimeText?.let { text ->
            val parts = text.split(":")
            val h = parts.getOrNull(0)?.toIntOrNull()
            val m = parts.getOrNull(1)?.toIntOrNull()
            if (h != null && m != null) h * 60 + m else null
        } ?: (nowTotal + 4)

        val tripStops = orderedStops.mapIndexed { idx, stop ->
            val schedMin = anchorSchedMin + (idx - originIdx) * 4
            val stopDelay = if (idx < currentIdx) max(-1, delay - 1) else delay
            val realMin = schedMin + stopDelay
            val etaMin = realMin - nowTotal
            val status = PunctualityStatus.fromDelayMinutes(stopDelay)
            val state = when {
                idx < currentIdx -> TripStopState.PASSED
                idx == currentIdx -> TripStopState.CURRENT
                else -> TripStopState.UPCOMING
            }
            val etaLabel = when {
                state == TripStopState.PASSED -> "Transitato"
                etaMin <= 0 -> "In arrivo"
                else -> "tra $etaMin min"
            }

            TripStop(
                stopId = stop.id,
                name = stop.name,
                area = stop.area,
                scheduledTimeText = PunctualityFormatter.formatMinutesOfDay(schedMin),
                estimatedTimeText = PunctualityFormatter.formatMinutesOfDay(realMin),
                etaLabel = etaLabel,
                delayMinutes = stopDelay,
                status = status,
                state = state,
                isOrigin = stop.id == originStopId,
                isTerminus = idx == orderedStops.lastIndex,
            )
        }

        val seed = line.id.first().code + (line.id.getOrNull(1)?.code ?: 0)
        val tripCode = "AT ${line.id}-${400 + (seed * 13) % 580}"
        val vehicleNumber = "#${2100 + (seed * 37) % 1800}"
        val powerType = when {
            line.isCenterLine -> "Elettrico"
            seed % 2 == 0 -> "Ibrido"
            else -> "Euro 6"
        }
        val crowding = when {
            delay >= 5 -> "Alta"
            delay >= 2 -> "Media"
            else -> "Bassa"
        }

        return TripDetail(
            lineId = line.id,
            colorHex = line.colorHex,
            frequencyLabel = line.frequencyLabel,
            tripCode = tripCode,
            vehicleNumber = vehicleNumber,
            powerType = powerType,
            crowding = crowding,
            startName = tripStops.firstOrNull()?.name ?: line.destination.substringBefore(" · "),
            destination = tripStops.lastOrNull()?.name ?: line.destination,
            delayMinutes = delay,
            status = PunctualityStatus.fromDelayMinutes(delay),
            stops = tripStops,
        )
    }

    override fun search(query: String): SearchResults {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return SearchResults()

        val stopMatches = stops.filter { stop ->
            stop.name.lowercase().contains(trimmed) ||
                stop.area.lowercase().contains(trimmed) ||
                stop.lineIds.any { it.lowercase() == trimmed }
        }.take(5)

        val lineMatches = lines.filter { line ->
            line.id.lowercase() == trimmed ||
                line.destination.lowercase().contains(trimmed)
        }.take(3)

        return SearchResults(stops = stopMatches, lines = lineMatches)
    }

    fun tickBuses() {
        _liveBuses.update { current ->
            current.map { bus ->
                var nextProgress = bus.progress + bus.direction * bus.speed
                var nextDirection = bus.direction
                if (nextProgress >= 1.0) {
                    nextProgress = 1.0
                    nextDirection = -1
                } else if (nextProgress <= 0.0) {
                    nextProgress = 0.0
                    nextDirection = 1
                }
                val line = linesById[bus.lineId]
                val route = line?.routePoints.orEmpty()
                val nextStopName = resolveNextStopName(line, nextProgress, nextDirection) ?: bus.nextStopName
                bus.copy(
                    progress = nextProgress,
                    direction = nextDirection,
                    position = FlorenceSeedData.interpolateAlongRoute(route, nextProgress),
                    nextStopName = nextStopName,
                )
            }
        }
    }

    private fun resolveNextStopName(
        line: TransitLine?,
        progress: Double,
        direction: Int,
    ): String? {
        if (line == null || line.orderedStopIds.size < 2) return null
        val ordered = if (direction < 0) line.orderedStopIds.reversed() else line.orderedStopIds
        val effective = if (direction < 0) 1.0 - progress else progress
        val idx = ((effective * (ordered.size - 1)).toInt() + 1).coerceIn(0, ordered.lastIndex)
        return stopsById[ordered[idx]]?.name
    }
}
