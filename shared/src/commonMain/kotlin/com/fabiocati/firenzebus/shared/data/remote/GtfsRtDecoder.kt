package com.fabiocati.firenzebus.shared.data.remote

/**
 * Pure Kotlin Multiplatform binary Protocol Buffers decoder for GTFS-Realtime v2.0 feeds
 * (https://gtfs.org/documentation/realtime/proto/).
 *
 * Zero external protobuf codegen dependencies — works identically on Android JVM and iOS Native.
 */

data class GtfsFeedMessage(
    val timestampSeconds: Long = 0L,
    val entities: List<GtfsFeedEntity> = emptyList(),
)

data class GtfsFeedEntity(
    val id: String = "",
    val isDeleted: Boolean = false,
    val tripUpdate: GtfsTripUpdate? = null,
    val vehicle: GtfsVehiclePosition? = null,
    val alert: GtfsAlert? = null,
)

data class GtfsTripDescriptor(
    val tripId: String = "",
    val routeId: String = "",
    val directionId: Int = 0,
    val startTime: String = "",
    val startDate: String = "",
)

data class GtfsVehicleDescriptor(
    val id: String = "",
    val label: String = "",
    val licensePlate: String = "",
)

data class GtfsPosition(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val bearing: Float = 0f,
    val speed: Float = 0f,
)

data class GtfsVehiclePosition(
    val entityId: String = "",
    val trip: GtfsTripDescriptor = GtfsTripDescriptor(),
    val vehicle: GtfsVehicleDescriptor = GtfsVehicleDescriptor(),
    val position: GtfsPosition? = null,
    val currentStopSequence: Int = 0,
    val stopId: String = "",
    val currentStatus: Int = 2, // 0=INCOMING_AT, 1=STOPPED_AT, 2=IN_TRANSIT_TO
    val timestampSeconds: Long = 0L,
    val occupancyStatus: Int? = null, // 0..6 GTFS-RT OccupancyStatus
)

data class GtfsStopTimeEvent(
    val delaySeconds: Int? = null,
    val timeSeconds: Long? = null,
)

data class GtfsStopTimeUpdate(
    val stopSequence: Int = 0,
    val stopId: String = "",
    val arrival: GtfsStopTimeEvent? = null,
    val departure: GtfsStopTimeEvent? = null,
    val scheduleRelationship: Int = 0, // 0=SCHEDULED, 1=SKIPPED, 2=NO_DATA
) {
    val effectiveTimeSeconds: Long?
        get() = arrival?.timeSeconds ?: departure?.timeSeconds

    val effectiveDelaySeconds: Int?
        get() = arrival?.delaySeconds ?: departure?.delaySeconds
}

data class GtfsTripUpdate(
    val entityId: String = "",
    val trip: GtfsTripDescriptor = GtfsTripDescriptor(),
    val vehicle: GtfsVehicleDescriptor = GtfsVehicleDescriptor(),
    val stopTimeUpdates: List<GtfsStopTimeUpdate> = emptyList(),
    val timestampSeconds: Long = 0L,
    val delaySeconds: Int? = null,
)

data class GtfsAlert(
    val entityId: String = "",
    val routeIds: Set<String> = emptySet(),
    val stopIds: Set<String> = emptySet(),
    val headerText: String = "",
    val descriptionText: String = "",
)

object GtfsRtDecoder {

    fun decodeFeedMessage(bytes: ByteArray): GtfsFeedMessage {
        val reader = ProtoReader(bytes, 0, bytes.size)
        var headerTimestamp = 0L
        val entities = mutableListOf<GtfsFeedEntity>()

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x7L).toInt()

            when (fieldNumber) {
                1 if wireType == 2 -> {
                    val sub = reader.readSubReader()
                    headerTimestamp = decodeHeaderTimestamp(sub)
                }
                2 if wireType == 2 -> {
                    val sub = reader.readSubReader()
                    entities += decodeFeedEntity(sub)
                }
                else -> reader.skipField(wireType)
            }
        }
        return GtfsFeedMessage(timestampSeconds = headerTimestamp, entities = entities)
    }

    private fun decodeHeaderTimestamp(reader: ProtoReader): Long {
        var timestamp = 0L
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                3 if wt == 0 -> timestamp = reader.readVarint()
                else -> reader.skipField(wt)
            }
        }
        return timestamp
    }

    private fun decodeFeedEntity(reader: ProtoReader): GtfsFeedEntity {
        var id = ""
        var isDeleted = false
        var tripUpdate: GtfsTripUpdate? = null
        var vehicle: GtfsVehiclePosition? = null
        var alert: GtfsAlert? = null

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 2 -> id = reader.readString()
                2 if wt == 0 -> isDeleted = reader.readVarint() != 0L
                3 if wt == 2 -> tripUpdate = decodeTripUpdate(reader.readSubReader(), id)
                4 if wt == 2 -> vehicle = decodeVehiclePosition(reader.readSubReader(), id)
                5 if wt == 2 -> alert = decodeAlert(reader.readSubReader(), id)
                else -> reader.skipField(wt)
            }
        }

        // Propagate entityId if id field appeared after the nested message
        return GtfsFeedEntity(
            id = id,
            isDeleted = isDeleted,
            tripUpdate = tripUpdate?.copy(entityId = id),
            vehicle = vehicle?.copy(entityId = id),
            alert = alert?.copy(entityId = id),
        )
    }

    private fun decodeTripDescriptor(reader: ProtoReader): GtfsTripDescriptor {
        var tripId = ""
        var startTime = ""
        var startDate = ""
        var routeId = ""
        var directionId = 0

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 2 -> tripId = reader.readString()
                2 if wt == 2 -> startTime = reader.readString()
                3 if wt == 2 -> startDate = reader.readString()
                5 if wt == 2 -> routeId = reader.readString()
                6 if wt == 0 -> directionId = reader.readVarint().toInt()
                else -> reader.skipField(wt)
            }
        }
        return GtfsTripDescriptor(
            tripId = tripId,
            routeId = routeId,
            directionId = directionId,
            startTime = startTime,
            startDate = startDate,
        )
    }

    private fun decodeVehicleDescriptor(reader: ProtoReader): GtfsVehicleDescriptor {
        var id = ""
        var label = ""
        var plate = ""
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 2 -> id = reader.readString()
                2 if wt == 2 -> label = reader.readString()
                3 if wt == 2 -> plate = reader.readString()
                else -> reader.skipField(wt)
            }
        }
        return GtfsVehicleDescriptor(id = id, label = label, licensePlate = plate)
    }

    private fun decodePosition(reader: ProtoReader): GtfsPosition {
        var lat = 0.0
        var lon = 0.0
        var bearing = 0f
        var speed = 0f
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 5 -> lat = reader.readFloat().toDouble()
                2 if wt == 5 -> lon = reader.readFloat().toDouble()
                3 if wt == 5 -> bearing = reader.readFloat()
                5 if wt == 5 -> speed = reader.readFloat()
                else -> reader.skipField(wt)
            }
        }
        return GtfsPosition(latitude = lat, longitude = lon, bearing = bearing, speed = speed)
    }

    private fun decodeVehiclePosition(reader: ProtoReader, entityId: String): GtfsVehiclePosition {
        var trip = GtfsTripDescriptor()
        var position: GtfsPosition? = null
        var currentStopSeq = 0
        var currentStatus = 2
        var timestamp = 0L
        var stopId = ""
        var vehicle = GtfsVehicleDescriptor()
        var occupancyStatus: Int? = null

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 2 -> trip = decodeTripDescriptor(reader.readSubReader())
                2 if wt == 2 -> position = decodePosition(reader.readSubReader())
                3 if wt == 0 -> currentStopSeq = reader.readVarint().toInt()
                4 if wt == 0 -> currentStatus = reader.readVarint().toInt()
                5 if wt == 0 -> timestamp = reader.readVarint()
                7 if wt == 2 -> stopId = reader.readString()
                8 if wt == 2 -> vehicle = decodeVehicleDescriptor(reader.readSubReader())
                9 if wt == 0 -> occupancyStatus = reader.readVarint().toInt()
                else -> reader.skipField(wt)
            }
        }

        return GtfsVehiclePosition(
            entityId = entityId,
            trip = trip,
            vehicle = vehicle,
            position = position,
            currentStopSequence = currentStopSeq,
            stopId = stopId,
            currentStatus = currentStatus,
            timestampSeconds = timestamp,
            occupancyStatus = occupancyStatus,
        )
    }

    private fun decodeStopTimeEvent(reader: ProtoReader): GtfsStopTimeEvent {
        var delay: Int? = null
        var time: Long? = null
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 0 -> delay = reader.readVarint().toInt()
                2 if wt == 0 -> time = reader.readVarint()
                else -> reader.skipField(wt)
            }
        }
        return GtfsStopTimeEvent(delaySeconds = delay, timeSeconds = time)
    }

    private fun decodeStopTimeUpdate(reader: ProtoReader): GtfsStopTimeUpdate {
        var stopSequence = 0
        var arrival: GtfsStopTimeEvent? = null
        var departure: GtfsStopTimeEvent? = null
        var stopId = ""
        var scheduleRelationship = 0

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 0 -> stopSequence = reader.readVarint().toInt()
                2 if wt == 2 -> arrival = decodeStopTimeEvent(reader.readSubReader())
                3 if wt == 2 -> departure = decodeStopTimeEvent(reader.readSubReader())
                4 if wt == 2 -> stopId = reader.readString()
                5 if wt == 0 -> scheduleRelationship = reader.readVarint().toInt()
                else -> reader.skipField(wt)
            }
        }
        return GtfsStopTimeUpdate(
            stopSequence = stopSequence,
            stopId = stopId,
            arrival = arrival,
            departure = departure,
            scheduleRelationship = scheduleRelationship,
        )
    }

    private fun decodeTripUpdate(reader: ProtoReader, entityId: String): GtfsTripUpdate {
        var trip = GtfsTripDescriptor()
        val stopUpdates = mutableListOf<GtfsStopTimeUpdate>()
        var vehicle = GtfsVehicleDescriptor()
        var timestamp = 0L
        var delay: Int? = null

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                1 if wt == 2 -> trip = decodeTripDescriptor(reader.readSubReader())
                2 if wt == 2 -> stopUpdates += decodeStopTimeUpdate(reader.readSubReader())
                3 if wt == 2 -> vehicle = decodeVehicleDescriptor(reader.readSubReader())
                4 if wt == 0 -> timestamp = reader.readVarint()
                5 if wt == 0 -> delay = reader.readVarint().toInt()
                else -> reader.skipField(wt)
            }
        }
        return GtfsTripUpdate(
            entityId = entityId,
            trip = trip,
            vehicle = vehicle,
            stopTimeUpdates = stopUpdates,
            timestampSeconds = timestamp,
            delaySeconds = delay,
        )
    }

    private fun decodeAlert(reader: ProtoReader, entityId: String): GtfsAlert {
        val routeIds = mutableSetOf<String>()
        val stopIds = mutableSetOf<String>()
        var headerText = ""
        var descriptionText = ""

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                5 if wt == 2 -> decodeEntitySelector(reader.readSubReader(), routeIds, stopIds)
                10 if wt == 2 -> headerText = decodeTranslatedString(reader.readSubReader())
                11 if wt == 2 -> descriptionText = decodeTranslatedString(reader.readSubReader())
                else -> reader.skipField(wt)
            }
        }
        return GtfsAlert(
            entityId = entityId,
            routeIds = routeIds,
            stopIds = stopIds,
            headerText = headerText,
            descriptionText = descriptionText,
        )
    }

    private fun decodeEntitySelector(
        reader: ProtoReader,
        routeIds: MutableSet<String>,
        stopIds: MutableSet<String>,
    ) {
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            when (fn) {
                2 if wt == 2 -> routeIds += reader.readString()
                5 if wt == 2 -> stopIds += reader.readString()
                else -> reader.skipField(wt)
            }
        }
    }

    private fun decodeTranslatedString(reader: ProtoReader): String {
        var firstText = ""
        var italianText = ""
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 0x7L).toInt()
            if (fn == 1 && wt == 2) {
                val sub = reader.readSubReader()
                var text = ""
                var lang = ""
                while (sub.hasRemaining()) {
                    val sTag = sub.readVarint()
                    val sFn = (sTag ushr 3).toInt()
                    val sWt = (sTag and 0x7L).toInt()
                    when (sFn) {
                        1 if sWt == 2 -> text = sub.readString()
                        2 if sWt == 2 -> lang = sub.readString()
                        else -> sub.skipField(sWt)
                    }
                }
                if (firstText.isEmpty()) firstText = text
                if (lang.equals("it", ignoreCase = true) && text.isNotEmpty()) italianText = text
            } else {
                reader.skipField(wt)
            }
        }
        return italianText.ifEmpty { firstText }
    }
}

private class ProtoReader(
    private val data: ByteArray,
    private var offset: Int,
    private val limit: Int,
) {
    fun hasRemaining(): Boolean = offset < limit

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (offset < limit && shift < 64) {
            val b = data[offset++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
        }
        return result
    }

    fun readFixed32(): Int {
        if (offset + 4 > limit) {
            offset = limit
            return 0
        }
        val b0 = data[offset++].toInt() and 0xFF
        val b1 = data[offset++].toInt() and 0xFF
        val b2 = data[offset++].toInt() and 0xFF
        val b3 = data[offset++].toInt() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    fun readFloat(): Float = Float.fromBits(readFixed32())

    fun readSubReader(): ProtoReader {
        val len = readVarint().toInt().coerceAtLeast(0)
        val start = offset
        val end = (offset + len).coerceAtMost(limit)
        offset = end
        return ProtoReader(data, start, end)
    }

    fun readString(): String {
        val len = readVarint().toInt().coerceAtLeast(0)
        val start = offset
        val end = (offset + len).coerceAtMost(limit)
        offset = end
        return data.decodeToString(startIndex = start, endIndex = end)
    }

    fun skipField(wireType: Int) {
        when (wireType) {
            0 -> readVarint()
            1 -> offset = (offset + 8).coerceAtMost(limit)
            2 -> {
                val len = readVarint().toInt().coerceAtLeast(0)
                offset = (offset + len).coerceAtMost(limit)
            }
            5 -> offset = (offset + 4).coerceAtMost(limit)
            else -> offset = limit
        }
    }
}
