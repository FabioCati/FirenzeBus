package com.fabiocati.firenzebus.shared.data.mock

import com.fabiocati.firenzebus.shared.domain.model.GeoPoint
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import kotlin.math.hypot

object FlorenceSeedData {

    const val REFERENCE_HOUR = 17
    const val REFERENCE_MINUTE = 32

    val FLORENCE_CENTER = GeoPoint(
        latitude = 43.7731,
        longitude = 11.2560,
        mapX = 210f,
        mapY = 240f,
    )

    val stops: List<Stop> = listOf(
        Stop(
            id = "FOR",
            name = "Fortezza",
            shortName = "Fortezza",
            area = "Viale Filippo Strozzi",
            location = GeoPoint(43.7815, 11.2486, 148f, 120f),
            lineIds = listOf("1", "11", "14", "C1"),
        ),
        Stop(
            id = "LIB",
            name = "Piazza Libertà",
            shortName = "Libertà",
            area = "Viale Matteotti",
            location = GeoPoint(43.7841, 11.2618, 268f, 86f),
            lineIds = listOf("1", "7", "11", "12", "13", "17"),
        ),
        Stop(
            id = "SMN",
            name = "Stazione SMN",
            shortName = "Stazione SMN",
            area = "Piazza della Stazione",
            location = GeoPoint(43.7764, 11.2478, 128f, 192f),
            lineIds = listOf("1", "6", "7", "11", "12", "13", "14", "17", "23", "C2"),
        ),
        Stop(
            id = "SMA",
            name = "San Marco",
            shortName = "San Marco",
            area = "Piazza San Marco",
            location = GeoPoint(43.7782, 11.2589, 252f, 162f),
            lineIds = listOf("1", "6", "7", "14", "17", "23", "C1"),
        ),
        Stop(
            id = "DUO",
            name = "Duomo / Martelli",
            shortName = "Duomo",
            area = "Via de' Martelli",
            location = GeoPoint(43.7736, 11.2557, 214f, 222f),
            lineIds = listOf("6", "14", "17", "23", "C1", "C2"),
        ),
        Stop(
            id = "BEC",
            name = "Piazza Beccaria",
            shortName = "Beccaria",
            area = "Viale Gramsci",
            location = GeoPoint(43.7709, 11.2709, 344f, 218f),
            lineIds = listOf("6", "12", "13", "14", "23", "C2"),
        ),
        Stop(
            id = "CAR",
            name = "Ponte alla Carraia",
            shortName = "Carraia",
            area = "Piazza Goldoni",
            location = GeoPoint(43.7703, 11.2475, 138f, 280f),
            lineIds = listOf("6", "11", "C2", "C3"),
        ),
        Stop(
            id = "SGC",
            name = "Santa Croce",
            shortName = "Santa Croce",
            area = "Corso dei Tintori",
            location = GeoPoint(43.7679, 11.2623, 294f, 296f),
            lineIds = listOf("13", "23", "C1", "C2", "C3"),
        ),
        Stop(
            id = "PRO",
            name = "Porta Romana",
            shortName = "Porta Romana",
            area = "Piazzale Porta Romana",
            location = GeoPoint(43.7606, 11.2435, 112f, 396f),
            lineIds = listOf("11", "12", "13", "C3"),
        ),
        Stop(
            id = "PMI",
            name = "P.le Michelangelo",
            shortName = "Michelangelo",
            area = "Viale Michelangelo",
            location = GeoPoint(43.7629, 11.2651, 318f, 382f),
            lineIds = listOf("12", "13"),
        ),
    )

    val stopsById: Map<String, Stop> = stops.associateBy { it.id }

    private fun line(
        id: String,
        colorHex: String,
        freqMin: Int,
        dest: String,
        isC: Boolean,
        highFreq: Boolean,
        stopIds: List<String>,
    ): TransitLine = TransitLine(
        id = id,
        colorHex = colorHex,
        frequencyMinutes = freqMin,
        frequencyLabel = "$freqMin min",
        destination = dest,
        isCenterLine = isC,
        isHighFrequency = highFreq,
        routePoints = stopIds.mapNotNull { stopsById[it]?.location },
        orderedStopIds = stopIds,
    )

    val lines: List<TransitLine> = listOf(
        line("1", "#0B57D0", 8, "Bolognese · Stazione SMN", false, true, listOf("FOR", "SMN", "SMA", "LIB")),
        line("6", "#006A6A", 10, "Novoli · Ospedale Torregalli", false, true, listOf("SMN", "CAR", "DUO", "SMA", "BEC")),
        line("7", "#1A66DB", 12, "Stazione SMN · Fiesole", false, false, listOf("SMN", "SMA", "LIB")),
        line("11", "#B34D00", 10, "Galluzzo · Salviatino", false, true, listOf("PRO", "CAR", "SMN", "FOR", "LIB")),
        line("12", "#5339C9", 12, "Anello Viali · Michelangelo", false, false, listOf("SMN", "LIB", "BEC", "PMI", "PRO")),
        line("13", "#7C25B8", 12, "Anello Viali · Santa Croce", false, false, listOf("PRO", "PMI", "SGC", "BEC", "LIB", "SMN")),
        line("14", "#0B61A4", 7, "Careggi · Rovezzano", false, true, listOf("FOR", "SMN", "DUO", "SMA", "BEC")),
        line("17", "#B3261E", 9, "Cascine · Verga", false, true, listOf("SMN", "DUO", "SMA", "LIB")),
        line("23", "#146C2E", 6, "Nuovo Pignone · Nave a Rovez.", false, true, listOf("SMN", "DUO", "SMA", "BEC", "SGC")),
        line("C1", "#B84314", 15, "Centro storico · Santa Croce", true, false, listOf("FOR", "SMA", "DUO", "SGC")),
        line("C2", "#9A5B00", 15, "Stazione · Lungarno · Beccaria", true, false, listOf("SMN", "CAR", "DUO", "SGC", "BEC")),
        line("C3", "#A4262C", 18, "Oltrarno · Porta Romana", true, false, listOf("CAR", "PRO", "SGC")),
    )

    val linesById: Map<String, TransitLine> = lines.associateBy { it.id }

    fun initialBuses(): List<LiveBus> {
        data class BusSeed(
            val id: String,
            val lineId: String,
            val progress: Double,
            val dir: Int,
            val speed: Double,
            val delay: Int,
            val nextStop: String,
        )

        val seeds = listOf(
            BusSeed("b1", "1", 0.12, 1, 0.011, 0, "Stazione SMN"),
            BusSeed("b6", "6", 0.48, 1, 0.010, 3, "Duomo / Martelli"),
            BusSeed("b7", "7", 0.72, -1, 0.009, -2, "San Marco"),
            BusSeed("b11", "11", 0.30, 1, 0.011, 5, "Stazione SMN"),
            BusSeed("b12", "12", 0.62, 1, 0.008, 2, "P.le Michelangelo"),
            BusSeed("b13", "13", 0.24, -1, 0.009, 6, "Porta Romana"),
            BusSeed("b14", "14", 0.56, 1, 0.012, -1, "San Marco"),
            BusSeed("b17", "17", 0.18, 1, 0.010, 4, "Duomo / Martelli"),
            BusSeed("b23", "23", 0.40, 1, 0.013, 1, "San Marco"),
            BusSeed("bC1", "C1", 0.65, -1, 0.009, 0, "Duomo / Martelli"),
            BusSeed("bC2", "C2", 0.33, 1, 0.008, 7, "Duomo / Martelli"),
            BusSeed("bC3", "C3", 0.52, 1, 0.008, 2, "Santa Croce"),
        )

        return seeds.map { seed ->
            val route = linesById[seed.lineId]?.routePoints.orEmpty()
            LiveBus(
                id = seed.id,
                lineId = seed.lineId,
                progress = seed.progress,
                direction = seed.dir,
                speed = seed.speed,
                delayMinutes = seed.delay,
                nextStopName = seed.nextStop,
                position = interpolateAlongRoute(route, seed.progress),
            )
        }
    }

    fun interpolateAlongRoute(points: List<GeoPoint>, t: Double): GeoPoint {
        if (points.isEmpty()) return FLORENCE_CENTER
        if (points.size == 1) return points.first()

        val clamped = t.coerceIn(0.0, 1.0)
        val segLengths = DoubleArray(points.size - 1)
        var totalLength = 0.0
        for (i in 0 until points.size - 1) {
            val len = hypot(
                (points[i + 1].mapX - points[i].mapX).toDouble(),
                (points[i + 1].mapY - points[i].mapY).toDouble(),
            )
            segLengths[i] = len
            totalLength += len
        }
        var target = clamped * totalLength
        for (i in segLengths.indices) {
            if (target <= segLengths[i] || i == segLengths.lastIndex) {
                val frac = if (segLengths[i] == 0.0) 0.0 else target / segLengths[i]
                val a = points[i]
                val b = points[i + 1]
                return GeoPoint(
                    latitude = a.latitude + (b.latitude - a.latitude) * frac,
                    longitude = a.longitude + (b.longitude - a.longitude) * frac,
                    mapX = (a.mapX + (b.mapX - a.mapX) * frac).toFloat(),
                    mapY = (a.mapY + (b.mapY - a.mapY) * frac).toFloat(),
                )
            }
            target -= segLengths[i]
        }
        return points.first()
    }
}
