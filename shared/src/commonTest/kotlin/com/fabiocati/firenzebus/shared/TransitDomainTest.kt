package com.fabiocati.firenzebus.shared

import com.fabiocati.firenzebus.shared.data.mock.FlorenceMockTransitRepository
import com.fabiocati.firenzebus.shared.data.repository.LocalFavoritesRepository
import com.fabiocati.firenzebus.shared.data.repository.LocalSettingsRepository
import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.DayPeriod
import com.fabiocati.firenzebus.shared.domain.model.GeoDistance
import com.fabiocati.firenzebus.shared.domain.model.PunctualityFormatter
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.TripStopState
import com.fabiocati.firenzebus.shared.domain.model.UserLocation
import com.fabiocati.firenzebus.shared.domain.usecase.ObserveLiveMapUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.SearchTransitUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ToggleFavoriteUseCase
import com.fabiocati.firenzebus.shared.presentation.MapViewModel
import com.fabiocati.firenzebus.shared.presentation.SharedTransitSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class InMemoryKeyValueStorage : KeyValueStorage {
    private val strings = mutableMapOf<String, MutableStateFlow<String?>>()
    private val sets = mutableMapOf<String, MutableStateFlow<Set<String>?>>()

    override fun observeString(key: String): Flow<String?> =
        strings.getOrPut(key) { MutableStateFlow(null) }.asStateFlow()

    override suspend fun getString(key: String): String? = strings[key]?.value

    override suspend fun putString(key: String, value: String) {
        strings.getOrPut(key) { MutableStateFlow(value) }.value = value
    }

    override fun observeStringSet(key: String): Flow<Set<String>?> =
        sets.getOrPut(key) { MutableStateFlow(null) }.asStateFlow()

    override suspend fun getStringSet(key: String): Set<String>? = sets[key]?.value

    override suspend fun putStringSet(key: String, values: Set<String>) {
        sets.getOrPut(key) { MutableStateFlow(values) }.value = values
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TransitDomainTest {

    private fun createRepo(): FlorenceMockTransitRepository =
        FlorenceMockTransitRepository(enableLiveSimulation = false)

    @Test
    fun punctualityStatusAndExplicitLabelsMatchSpecification() {
        assertEquals(PunctualityStatus.ON_TIME, PunctualityStatus.fromDelayMinutes(0))
        assertEquals("In orario", PunctualityFormatter.fullLabel(0))

        assertEquals(PunctualityStatus.ON_TIME, PunctualityStatus.fromDelayMinutes(-2))
        assertEquals("-2 min anticipo", PunctualityFormatter.fullLabel(-2))

        assertEquals(PunctualityStatus.SLIGHT_DELAY, PunctualityStatus.fromDelayMinutes(2))
        assertEquals("+2 min ritardo", PunctualityFormatter.fullLabel(2))

        assertEquals(PunctualityStatus.HEAVY_DELAY, PunctualityStatus.fromDelayMinutes(5))
        assertEquals("+5 min ritardo", PunctualityFormatter.fullLabel(5))
    }

    @Test
    fun arrivalsComputeScheduledVsEstimatedAndRespectFilters() {
        val repo = createRepo()
        val allSmn = repo.getArrivalsForStop("SMN", BusFilter.ALL)
        assertEquals(10, allSmn.size)
        assertTrue(allSmn.zipWithNext().all { (a, b) -> a.etaMinutes <= b.etaMinutes })

        // Verify scheduled + delay == estimated
        allSmn.forEach { arrival ->
            val sched = parseHM(arrival.scheduledTimeText)
            val est = parseHM(arrival.estimatedTimeText)
            assertEquals((sched + arrival.delayMinutes + 1440) % 1440, est)
        }

        val delayed = repo.getArrivalsForStop("SMN", BusFilter.DELAYED)
        assertTrue(delayed.isNotEmpty())
        assertTrue(delayed.all { it.delayMinutes >= 2 })

        val lineC = repo.getArrivalsForStop("DUO", BusFilter.LINE_C)
        assertTrue(lineC.isNotEmpty())
        assertTrue(lineC.all { it.isCenterLine })

        val highFreq = repo.getArrivalsForStop("SMN", BusFilter.HIGH_FREQUENCY)
        assertTrue(highFreq.isNotEmpty())
        assertTrue(highFreq.all { it.isHighFrequency })
    }

    @Test
    fun dayScheduleFiltersByServiceDayAndSingleLine() {
        val repo = createRepo()
        val weekdayAll = repo.getDaySchedule("SMN", null, ServiceDay.WEEKDAY)
        val saturdayAll = repo.getDaySchedule("SMN", null, ServiceDay.SATURDAY)
        val sundayAll = repo.getDaySchedule("SMN", null, ServiceDay.SUNDAY)

        assertTrue(weekdayAll.totalTrips > saturdayAll.totalTrips)
        assertTrue(saturdayAll.totalTrips > sundayAll.totalTrips)

        val periods = weekdayAll.hours.map { it.period }.toSet()
        assertEquals(setOf(DayPeriod.MORNING, DayPeriod.AFTERNOON, DayPeriod.EVENING), periods)
        assertTrue(weekdayAll.hours.any { it.isCurrentHour && it.hour == 17 })
        assertTrue(sundayAll.hours.first().hour >= 6)

        val line14Only = repo.getDaySchedule("SMN", "14", ServiceDay.WEEKDAY)
        assertEquals(listOf("14"), line14Only.filteredLineIds)
        assertTrue(line14Only.hours.flatMap { it.slots }.all { it.lineId == "14" })
        assertEquals(1, line14Only.hours.flatMap { it.slots }.count { it.isNext })
    }

    @Test
    fun tripDetailContainsOrderedStopsWithOriginTerminusAndCurrentBus() {
        val repo = createRepo()
        val trip = repo.getTripDetail(lineId = "14", originStopId = "DUO")

        assertEquals("14", trip.lineId)
        assertTrue(trip.tripCode.startsWith("AT 14-"))
        assertTrue(trip.stops.isNotEmpty())
        assertTrue(trip.stops.any { it.isOrigin && it.stopId == "DUO" })
        assertTrue(trip.stops.last().isTerminus)
        assertEquals(1, trip.stops.count { it.state == TripStopState.CURRENT })
    }

    @Test
    fun favoritesAndThemePersistInKeyValueStorage() = runTest {
        val storage = InMemoryKeyValueStorage()
        val repoScope = TestScope(UnconfinedTestDispatcher(testScheduler))

        val favoritesRepo = LocalFavoritesRepository(storage = storage, scope = repoScope)
        assertTrue(favoritesRepo.isFavorite("SMN"))
        assertFalse(favoritesRepo.isFavorite("FOR"))

        favoritesRepo.toggleFavorite("FOR")
        assertTrue(favoritesRepo.isFavorite("FOR"))
        assertTrue("FOR" in (storage.getStringSet(LocalFavoritesRepository.KEY_FAVORITES) ?: emptySet()))

        favoritesRepo.toggleFavorite("SMN")
        assertFalse(favoritesRepo.isFavorite("SMN"))

        val settingsRepo = LocalSettingsRepository(storage = storage, scope = repoScope)
        assertEquals(AppThemeMode.SYSTEM, settingsRepo.themeMode.value)
        settingsRepo.setThemeMode(AppThemeMode.DARK)
        assertEquals(AppThemeMode.DARK, settingsRepo.themeMode.value)
        assertEquals("dark", storage.getString(LocalSettingsRepository.KEY_THEME_MODE))
    }

    @Test
    fun geoDistanceFindsNearestStopAndFormatsDistance() {
        val repo = createRepo()
        val nearDuomo = UserLocation(latitude = 43.7735, longitude = 11.2556)
        val nearest = GeoDistance.findNearestStop(nearDuomo, repo.stops)
        assertNotNull(nearest)
        assertEquals("DUO", nearest.id)

        assertEquals("1 m", GeoDistance.formatDistance(0))
        assertEquals("140 m", GeoDistance.formatDistance(140))
        assertEquals("1 km", GeoDistance.formatDistance(1000))
        assertEquals("1,3 km", GeoDistance.formatDistance(1280))
    }

    @Test
    fun mapViewModelAutoSelectsNearestStopAndRespectsManualSelection() = runTest {
        val repo = createRepo()
        val storage = InMemoryKeyValueStorage()
        val vmScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val favoritesRepo = LocalFavoritesRepository(storage = storage, scope = vmScope)
        val session = SharedTransitSession()
        val vm = MapViewModel(
            transitRepository = repo,
            favoritesRepository = favoritesRepo,
            observeLiveMap = ObserveLiveMapUseCase(repo),
            searchTransit = SearchTransitUseCase(repo),
            toggleFavorite = ToggleFavoriteUseCase(favoritesRepo),
            session = session,
            scope = vmScope,
        )

        // Default before GPS is SMN with focus tick 0
        assertEquals("SMN", vm.uiState.value.selectedStop?.id)
        assertEquals(0, vm.uiState.value.cameraFocusTick)

        // First GPS fix near Duomo -> auto-selects DUO and triggers zoom focus
        vm.onUserLocationUpdated(latitude = 43.7735, longitude = 11.2556)
        assertEquals("DUO", vm.uiState.value.selectedStop?.id)
        assertEquals(1, vm.uiState.value.cameraFocusTick)
        assertNotNull(vm.uiState.value.selectedStopDistanceMeters)
        assertTrue((vm.uiState.value.selectedStopDistanceMeters ?: Int.MAX_VALUE) < 100)

        // User manually picks Fortezza -> subsequent GPS drift does NOT hijack selection
        vm.onSelectStop("FOR")
        assertEquals("FOR", vm.uiState.value.selectedStop?.id)
        val tickAfterManual = vm.uiState.value.cameraFocusTick
        vm.onUserLocationUpdated(latitude = 43.7840, longitude = 11.2617) // near Libertà
        assertEquals("FOR", vm.uiState.value.selectedStop?.id)
        assertEquals(tickAfterManual, vm.uiState.value.cameraFocusTick)

        // Tapping MyLocation FAB re-selects nearest stop (LIB) and increments focus tick
        vm.onFocusUserLocation()
        assertEquals("LIB", vm.uiState.value.selectedStop?.id)
        assertEquals(tickAfterManual + 1, vm.uiState.value.cameraFocusTick)
    }

    @Test
    fun mapViewModelTriggersZoomEvenWhenNearestStopMatchesDefaultSmn() = runTest {
        val repo = createRepo()
        val storage = InMemoryKeyValueStorage()
        val vmScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val favoritesRepo = LocalFavoritesRepository(storage = storage, scope = vmScope)
        val session = SharedTransitSession()
        val vm = MapViewModel(
            transitRepository = repo,
            favoritesRepository = favoritesRepo,
            observeLiveMap = ObserveLiveMapUseCase(repo),
            searchTransit = SearchTransitUseCase(repo),
            toggleFavorite = ToggleFavoriteUseCase(favoritesRepo),
            session = session,
            scope = vmScope,
        )

        // GPS right next to default stop SMN -> cameraFocusTick MUST still increment to zoom in on buses
        vm.onUserLocationUpdated(latitude = 43.7764, longitude = 11.2478)
        assertEquals("SMN", vm.uiState.value.selectedStop?.id)
        assertEquals(1, vm.uiState.value.cameraFocusTick)
    }

    private fun parseHM(text: String): Int {
        val parts = text.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }
}
