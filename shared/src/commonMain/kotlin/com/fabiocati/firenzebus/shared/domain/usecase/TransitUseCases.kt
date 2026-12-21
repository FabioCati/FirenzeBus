package com.fabiocati.firenzebus.shared.domain.usecase

import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.DaySchedule
import com.fabiocati.firenzebus.shared.domain.model.FeedFreshness
import com.fabiocati.firenzebus.shared.domain.model.FleetSummary
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.SearchResults
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import com.fabiocati.firenzebus.shared.domain.repository.FavoritesRepository
import com.fabiocati.firenzebus.shared.domain.repository.TransitRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class LiveMapSnapshot(
    val stops: List<Stop>,
    val lines: List<TransitLine>,
    val buses: List<LiveBus>,
    val fleetSummary: FleetSummary,
    val feedFreshness: FeedFreshness = FeedFreshness(),
)

class ObserveLiveMapUseCase(
    private val transitRepository: TransitRepository,
) {
    operator fun invoke(): Flow<LiveMapSnapshot> =
        combine(
            transitRepository.observeLiveBuses(),
            transitRepository.observeFeedFreshness(),
        ) { buses, freshness ->
            LiveMapSnapshot(
                stops = transitRepository.stops,
                lines = transitRepository.lines,
                buses = buses,
                fleetSummary = FleetSummary(
                    activeBuses = buses.size,
                    onTimeCount = buses.count { it.delayMinutes <= 0 },
                    heavyDelayCount = buses.count { it.delayMinutes >= 4 },
                ),
                feedFreshness = freshness,
            )
        }
}

class ObserveStopArrivalsUseCase(
    private val transitRepository: TransitRepository,
) {
    operator fun invoke(stopId: String, filter: BusFilter): Flow<List<Arrival>> =
        transitRepository.observeArrivalsForStop(stopId, filter)
}

class GetDayScheduleUseCase(
    private val transitRepository: TransitRepository,
) {
    operator fun invoke(
        stopId: String,
        lineFilter: String?,
        serviceDay: ServiceDay,
    ): DaySchedule = transitRepository.getDaySchedule(stopId, lineFilter, serviceDay)
}

class GetTripDetailUseCase(
    private val transitRepository: TransitRepository,
) {
    operator fun invoke(lineId: String, originStopId: String): TripDetail =
        transitRepository.getTripDetail(lineId, originStopId)
}

class ToggleFavoriteUseCase(
    private val favoritesRepository: FavoritesRepository,
) {
    suspend operator fun invoke(stopId: String) {
        favoritesRepository.toggleFavorite(stopId)
    }
}

class SearchTransitUseCase(
    private val transitRepository: TransitRepository,
) {
    operator fun invoke(query: String): SearchResults = transitRepository.search(query)
}
