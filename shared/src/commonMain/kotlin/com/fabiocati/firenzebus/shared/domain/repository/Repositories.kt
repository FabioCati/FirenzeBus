package com.fabiocati.firenzebus.shared.domain.repository

import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode
import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.DaySchedule
import com.fabiocati.firenzebus.shared.domain.model.FeedFreshness
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.SearchResults
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Core transit data contract designed to be backed either by [FlorenceMockTransitRepository]
 * or a future static GTFS + GTFS-RT (VehiclePositions & TripUpdates) Autolinee Toscane feed.
 */
interface TransitRepository {
    val stops: List<Stop>
    val lines: List<TransitLine>
    val referenceHour: Int
    val referenceMinute: Int

    fun getStop(stopId: String): Stop?
    fun getLine(lineId: String): TransitLine?

    fun observeLiveBuses(): StateFlow<List<LiveBus>>
    fun observeFeedFreshness(): StateFlow<FeedFreshness>
    fun observeScheduleRevision(): StateFlow<Int>
    fun isScheduleLoading(stopId: String): Boolean
    suspend fun ensureStopScheduleLoaded(stopId: String)
    fun observeArrivalsForStop(stopId: String, filter: BusFilter): Flow<List<Arrival>>
    fun getArrivalsForStop(stopId: String, filter: BusFilter): List<Arrival>
    fun getDaySchedule(stopId: String, lineFilter: String?, serviceDay: ServiceDay): DaySchedule
    fun getTripDetail(lineId: String, originStopId: String): TripDetail
    fun search(query: String): SearchResults
}

interface FavoritesRepository {
    val favoriteStopIds: StateFlow<Set<String>>
    suspend fun toggleFavorite(stopId: String)
    fun isFavorite(stopId: String): Boolean
}

interface SettingsRepository {
    val themeMode: StateFlow<AppThemeMode>
    suspend fun setThemeMode(mode: AppThemeMode)
    suspend fun toggleLightDark(currentlyDark: Boolean)
}
