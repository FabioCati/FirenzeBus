package com.fabiocati.firenzebus.shared.domain.model

import kotlinx.serialization.Serializable

/**
 * Geographic coordinate (WGS84) paired with normalized schematic coordinates (0..420 x 0..500)
 * matching the Florence editorial map projection used for offline fallback & line mini-maps.
 */
@Serializable
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val mapX: Float,
    val mapY: Float,
)

@Serializable
data class Stop(
    val id: String,
    val name: String,
    val shortName: String,
    val area: String,
    val location: GeoPoint,
    val lineIds: List<String>,
)

@Serializable
data class TransitLine(
    val id: String,
    val colorHex: String,
    val frequencyMinutes: Int,
    val frequencyLabel: String,
    val destination: String,
    val isCenterLine: Boolean,
    val isHighFrequency: Boolean,
    val routePoints: List<GeoPoint>,
    val orderedStopIds: List<String>,
)

enum class PunctualityStatus {
    ON_TIME,
    SLIGHT_DELAY,
    HEAVY_DELAY;

    companion object {
        fun fromDelayMinutes(delayMinutes: Int): PunctualityStatus = when {
            delayMinutes >= 4 -> HEAVY_DELAY
            delayMinutes >= 1 -> SLIGHT_DELAY
            else -> ON_TIME
        }
    }
}

object PunctualityFormatter {
    fun fullLabel(delayMinutes: Int): String = when {
        delayMinutes >= 1 -> "+$delayMinutes min ritardo"
        delayMinutes <= -1 -> "$delayMinutes min anticipo"
        else -> "In orario"
    }

    fun shortLabel(delayMinutes: Int): String = when {
        delayMinutes >= 1 -> "+${delayMinutes}m"
        delayMinutes <= -1 -> "${delayMinutes}m"
        else -> "In orario"
    }

    fun formatMinutesOfDay(totalMinutes: Int): String {
        val wrapped = ((totalMinutes % 1440) + 1440) % 1440
        val hour = wrapped / 60
        val minute = wrapped % 60
        return "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    }
}

data class MotionWaypoint(
    val latitude: Double,
    val longitude: Double,
    val epochSeconds: Double,
)

/**
 * Road-aligned motion track for a live bus between GTFS-RT snapshots.
 * Waypoints follow official Autolinee Toscane GTFS road geometry (`shapes.txt`)
 * with monotonic wall-clock timestamps for continuous 30–60 fps rendering.
 */
data class BusMotionTrack(
    val waypoints: List<MotionWaypoint>,
    val gpsAnchorEpochSeconds: Double,
    val dampingAnchorEpochSeconds: Double = gpsAnchorEpochSeconds,
) {
    companion object {
        const val FULL_SPEED_WINDOW_SECONDS = 300.0 // 5 minutes at 1:1 scheduled speed
        const val MAX_DAMPED_EXTRA_SECONDS = 360.0 // 6 minutes of smooth C¹ taper after the 5-min window
        const val DAMPING_SCALE_SECONDS = 180.0
        const val MAX_MOTION_HORIZON_SECONDS = FULL_SPEED_WINDOW_SECONDS + MAX_DAMPED_EXTRA_SECONDS // 660s (11 min)
    }

    val startEpochSeconds: Double
        get() = waypoints.firstOrNull()?.epochSeconds ?: 0.0

    val endEpochSeconds: Double
        get() = waypoints.lastOrNull()?.epochSeconds ?: 0.0

    /**
     * C¹-smooth drift damping: runs 1:1 with scheduled speed for the first 300s (5 minutes) after the anchor,
     * then smoothly eases pace so long server stalls never overshoot real traffic by multiple stops.
     */
    fun effectiveEpoch(epochSeconds: Double): Double {
        val dt = epochSeconds - dampingAnchorEpochSeconds
        if (dt <= FULL_SPEED_WINDOW_SECONDS) return epochSeconds
        val extra = (dt - FULL_SPEED_WINDOW_SECONDS).coerceAtMost(MAX_DAMPED_EXTRA_SECONDS)
        val dampedExtra = extra / (1.0 + extra / DAMPING_SCALE_SECONDS)
        return dampingAnchorEpochSeconds + FULL_SPEED_WINDOW_SECONDS + dampedExtra
    }

    fun isMovingAt(epochSeconds: Double): Boolean {
        if (waypoints.size < 2) return false
        if (epochSeconds >= dampingAnchorEpochSeconds + MAX_MOTION_HORIZON_SECONDS) return false
        return effectiveEpoch(epochSeconds) < endEpochSeconds
    }

    fun positionAt(epochSeconds: Double): MotionWaypoint? {
        if (waypoints.isEmpty()) return null
        val evalEpoch = effectiveEpoch(epochSeconds)
        val first = waypoints.first()
        if (waypoints.size == 1 || evalEpoch <= first.epochSeconds) {
            return first
        }
        val last = waypoints.last()
        if (evalEpoch >= last.epochSeconds) {
            return last
        }
        var lo = 0
        var hi = waypoints.lastIndex
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (waypoints[mid].epochSeconds <= evalEpoch) lo = mid else hi = mid
        }
        val a = waypoints[lo]
        val b = waypoints[hi]
        val dt = b.epochSeconds - a.epochSeconds
        if (dt <= 0.0) return b
        val t = ((evalEpoch - a.epochSeconds) / dt).coerceIn(0.0, 1.0)
        return MotionWaypoint(
            latitude = a.latitude + (b.latitude - a.latitude) * t,
            longitude = a.longitude + (b.longitude - a.longitude) * t,
            epochSeconds = epochSeconds,
        )
    }
}

data class LiveBus(
    val id: String,
    val lineId: String,
    val progress: Double,
    val direction: Int,
    val speed: Double,
    val delayMinutes: Int,
    val nextStopName: String,
    val position: GeoPoint,
    val isEstimatedPosition: Boolean = false,
    val motionTrack: BusMotionTrack? = null,
) {
    val status: PunctualityStatus
        get() = PunctualityStatus.fromDelayMinutes(delayMinutes)

    fun waypointAt(epochSeconds: Double): MotionWaypoint =
        motionTrack?.positionAt(epochSeconds)
            ?: MotionWaypoint(position.latitude, position.longitude, epochSeconds)

    fun isEstimatedAt(epochSeconds: Double): Boolean {
        val track = motionTrack ?: return isEstimatedPosition
        return epochSeconds > track.gpsAnchorEpochSeconds + 10.0 &&
            track.effectiveEpoch(epochSeconds) <= track.endEpochSeconds
    }
}

data class FeedFreshness(
    val isLive: Boolean = false,
    val feedTimestampSeconds: Long = 0L,
    val ageSeconds: Long = 0L,
) {
    val isStale: Boolean
        get() = isLive && ageSeconds >= 180L

    val shortLabel: String
        get() = when {
            !isLive -> "OFFLINE"
            ageSeconds < 60L -> "LIVE · ora"
            ageSeconds < 3600L -> "LIVE · ${ageSeconds / 60}m fa"
            else -> "LIVE · >1h fa"
        }
}

data class Arrival(
    val lineId: String,
    val colorHex: String,
    val destination: String,
    val isCenterLine: Boolean,
    val isHighFrequency: Boolean,
    val delayMinutes: Int,
    val status: PunctualityStatus,
    val etaMinutes: Int,
    val scheduledTimeText: String,
    val estimatedTimeText: String,
    val etaShortText: String,
) {
    val deltaFullText: String
        get() = PunctualityFormatter.fullLabel(delayMinutes)

    val deltaShortText: String
        get() = PunctualityFormatter.shortLabel(delayMinutes)
}

enum class ServiceDay(val label: String) {
    WEEKDAY("Feriale"),
    SATURDAY("Sabato"),
    SUNDAY("Festivo"),
}

enum class DayPeriod(val label: String) {
    MORNING("Mattina"),
    AFTERNOON("Pomeriggio"),
    EVENING("Sera"),
}

data class ScheduleSlot(
    val totalMinutes: Int,
    val hour: Int,
    val minute: Int,
    val timeText: String,
    val minuteText: String,
    val lineId: String,
    val colorHex: String,
    val isPast: Boolean,
    val isNext: Boolean,
    val isLiveWindow: Boolean,
    val delayMinutes: Int,
) {
    val status: PunctualityStatus
        get() = PunctualityStatus.fromDelayMinutes(delayMinutes)
}

data class ScheduleHourGroup(
    val hour: Int,
    val hourText: String,
    val isCurrentHour: Boolean,
    val isPastHour: Boolean,
    val period: DayPeriod,
    val slots: List<ScheduleSlot>,
)

data class DaySchedule(
    val stopId: String,
    val filteredLineIds: List<String>,
    val hours: List<ScheduleHourGroup>,
    val totalTrips: Int,
    val firstTime: String,
    val lastTime: String,
    val currentClockText: String,
    val currentHour: Int,
)

enum class TripStopState {
    PASSED,
    CURRENT,
    UPCOMING,
}

data class TripStop(
    val stopId: String,
    val name: String,
    val area: String,
    val scheduledTimeText: String,
    val estimatedTimeText: String,
    val etaLabel: String,
    val delayMinutes: Int,
    val status: PunctualityStatus,
    val state: TripStopState,
    val isOrigin: Boolean,
    val isTerminus: Boolean,
) {
    val deltaShortText: String
        get() = PunctualityFormatter.shortLabel(delayMinutes)
}

data class TripDetail(
    val lineId: String,
    val colorHex: String,
    val frequencyLabel: String,
    val tripCode: String,
    val vehicleNumber: String,
    val powerType: String,
    val crowding: String,
    val startName: String,
    val destination: String,
    val delayMinutes: Int,
    val status: PunctualityStatus,
    val stops: List<TripStop>,
) {
    val deltaFullText: String
        get() = PunctualityFormatter.fullLabel(delayMinutes)
}

enum class BusFilter(val label: String) {
    ALL("Tutte"),
    DELAYED("In ritardo"),
    HIGH_FREQUENCY("Alta freq."),
    LINE_C("Linee C"),
}

enum class StopSheetTab(val label: String) {
    LIVE("Live"),
    SCHEDULE("Orari oggi"),
}

enum class AppThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): AppThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class SearchResults(
    val stops: List<Stop> = emptyList(),
    val lines: List<TransitLine> = emptyList(),
) {
    val isEmpty: Boolean get() = stops.isEmpty() && lines.isEmpty()
}

data class FleetSummary(
    val activeBuses: Int = 0,
    val onTimeCount: Int = 0,
    val heavyDelayCount: Int = 0,
)

data class TripRequest(
    val lineId: String,
    val originStopId: String,
)

@Serializable
data class UserLocation(
    val latitude: Double,
    val longitude: Double,
)

object GeoDistance {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val DEG_TO_RAD = kotlin.math.PI / 180.0

    fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = (lat2 - lat1) * DEG_TO_RAD
        val dLon = (lon2 - lon1) * DEG_TO_RAD
        val rLat1 = lat1 * DEG_TO_RAD
        val rLat2 = lat2 * DEG_TO_RAD
        val sinLat = kotlin.math.sin(dLat / 2.0)
        val sinLon = kotlin.math.sin(dLon / 2.0)
        val a = sinLat * sinLat + kotlin.math.cos(rLat1) * kotlin.math.cos(rLat2) * sinLon * sinLon
        val c = 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun findNearestStop(location: UserLocation, stops: List<Stop>): Stop? =
        stops.minByOrNull { stop ->
            metersBetween(
                location.latitude,
                location.longitude,
                stop.location.latitude,
                stop.location.longitude,
            )
        }

    fun formatDistance(meters: Int): String = when {
        meters < 1000 -> "${meters.coerceAtLeast(1)} m"
        else -> {
            val tenthsKm = kotlin.math.round(meters / 100.0).toInt()
            val whole = tenthsKm / 10
            val frac = tenthsKm % 10
            if (frac == 0) "$whole km" else "$whole,$frac km"
        }
    }
}
