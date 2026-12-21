package com.fabiocati.firenzebus.shared.presentation

import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.StopSheetTab
import com.fabiocati.firenzebus.shared.domain.model.TripRequest
import com.fabiocati.firenzebus.shared.domain.model.UserLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared reactive session coordinated across per-screen ViewModels so that
 * selected stop, filters, live/schedule tab, open trip, and master-detail selections
 * remain 100% continuous across configuration changes, foldable postures, and theme switches.
 */
data class TransitSessionState(
    val selectedStopId: String = "SMN",
    val selectedLineId: String? = null,
    val detailLineId: String = "14",
    val detailFavoriteStopId: String = "SMN",
    val activeTrip: TripRequest? = null,
    val busFilter: BusFilter = BusFilter.ALL,
    val sheetTab: StopSheetTab = StopSheetTab.LIVE,
    val scheduleLineFilter: String? = null,
    val scheduleServiceDay: ServiceDay = ServiceDay.WEEKDAY,
    val toastBusId: String? = null,
    val searchQuery: String = "",
    val recenterTick: Int = 0,
    val userLocation: UserLocation? = null,
    val hasUserManuallySelectedStop: Boolean = false,
    val lastAutoResolvedStopCount: Int = 0,
    val cameraFocusTick: Int = 0,
)

class SharedTransitSession {
    private val _state = MutableStateFlow(TransitSessionState())
    val state: StateFlow<TransitSessionState> = _state.asStateFlow()

    fun selectStop(stopId: String, validLineIdsForStop: List<String>? = null) {
        _state.update { current ->
            val keepScheduleLine = current.scheduleLineFilter != null &&
                validLineIdsForStop?.contains(current.scheduleLineFilter) == true
            current.copy(
                selectedStopId = stopId,
                selectedLineId = null,
                activeTrip = null,
                toastBusId = null,
                searchQuery = "",
                scheduleLineFilter = if (keepScheduleLine) current.scheduleLineFilter else null,
                hasUserManuallySelectedStop = true,
                cameraFocusTick = current.cameraFocusTick + 1,
            )
        }
    }

    fun selectLineOnMap(lineId: String?, anchorStopId: String? = null) {
        _state.update { current ->
            current.copy(
                selectedLineId = lineId,
                selectedStopId = anchorStopId ?: current.selectedStopId,
                activeTrip = null,
                toastBusId = null,
                searchQuery = "",
                hasUserManuallySelectedStop = if (anchorStopId != null) true else current.hasUserManuallySelectedStop,
                cameraFocusTick = if (anchorStopId != null) current.cameraFocusTick + 1 else current.cameraFocusTick,
            )
        }
    }

    fun updateUserLocation(location: UserLocation) {
        _state.update { current ->
            current.copy(userLocation = location)
        }
    }

    fun autoSelectNearestStop(
        stopId: String,
        validLineIdsForStop: List<String>? = null,
        catalogStopCount: Int,
    ) {
        _state.update { current ->
            if (current.hasUserManuallySelectedStop) return@update current
            val keepScheduleLine = current.scheduleLineFilter != null &&
                validLineIdsForStop?.contains(current.scheduleLineFilter) == true
            current.copy(
                selectedStopId = stopId,
                scheduleLineFilter = if (keepScheduleLine) current.scheduleLineFilter else null,
                lastAutoResolvedStopCount = catalogStopCount,
                cameraFocusTick = current.cameraFocusTick + 1,
            )
        }
    }

    fun focusNearestStop(
        stopId: String,
        validLineIdsForStop: List<String>? = null,
        catalogStopCount: Int,
    ) {
        _state.update { current ->
            val keepScheduleLine = current.scheduleLineFilter != null &&
                validLineIdsForStop?.contains(current.scheduleLineFilter) == true
            current.copy(
                selectedStopId = stopId,
                selectedLineId = null,
                activeTrip = null,
                busFilter = BusFilter.ALL,
                toastBusId = null,
                searchQuery = "",
                scheduleLineFilter = if (keepScheduleLine) current.scheduleLineFilter else null,
                hasUserManuallySelectedStop = false,
                lastAutoResolvedStopCount = catalogStopCount,
                cameraFocusTick = current.cameraFocusTick + 1,
            )
        }
    }

    fun tapBus(busId: String, lineId: String) {
        _state.update { current ->
            current.copy(
                toastBusId = busId,
                selectedLineId = if (current.selectedLineId == lineId) null else lineId,
            )
        }
    }

    fun dismissBusToast() {
        _state.update { it.copy(toastBusId = null) }
    }

    fun setBusFilter(filter: BusFilter) {
        _state.update { it.copy(busFilter = filter, selectedLineId = null) }
    }

    fun setSheetTab(tab: StopSheetTab) {
        _state.update { it.copy(sheetTab = tab) }
    }

    fun setScheduleLineFilter(lineId: String?) {
        _state.update { it.copy(scheduleLineFilter = lineId) }
    }

    fun setScheduleServiceDay(day: ServiceDay) {
        _state.update { it.copy(scheduleServiceDay = day) }
    }

    fun openTrip(lineId: String, originStopId: String? = null) {
        _state.update { current ->
            val stopId = originStopId ?: current.selectedStopId
            current.copy(
                selectedLineId = lineId,
                selectedStopId = stopId,
                activeTrip = TripRequest(lineId = lineId, originStopId = stopId),
                toastBusId = null,
                searchQuery = "",
            )
        }
    }

    fun closeTrip() {
        _state.update { it.copy(activeTrip = null) }
    }

    fun selectDetailLine(lineId: String) {
        _state.update { it.copy(detailLineId = lineId) }
    }

    fun selectDetailFavorite(stopId: String) {
        _state.update { it.copy(detailFavoriteStopId = stopId) }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun recenterFlorence() {
        _state.update { current ->
            current.copy(
                selectedStopId = "SMN",
                selectedLineId = null,
                activeTrip = null,
                busFilter = BusFilter.ALL,
                toastBusId = null,
                searchQuery = "",
                recenterTick = current.recenterTick + 1,
                cameraFocusTick = current.cameraFocusTick + 1,
            )
        }
    }
}
