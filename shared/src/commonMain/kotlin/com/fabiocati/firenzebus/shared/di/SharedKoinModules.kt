package com.fabiocati.firenzebus.shared.di

import com.fabiocati.firenzebus.shared.data.mock.FlorenceMockTransitRepository
import com.fabiocati.firenzebus.shared.data.remote.BinaryHttpClient
import com.fabiocati.firenzebus.shared.data.remote.ToscanaGtfsRtTransitRepository
import com.fabiocati.firenzebus.shared.data.remote.createPlatformHttpClient
import com.fabiocati.firenzebus.shared.data.repository.LocalFavoritesRepository
import com.fabiocati.firenzebus.shared.data.repository.LocalSettingsRepository
import com.fabiocati.firenzebus.shared.domain.repository.FavoritesRepository
import com.fabiocati.firenzebus.shared.domain.repository.SettingsRepository
import com.fabiocati.firenzebus.shared.domain.repository.TransitRepository
import com.fabiocati.firenzebus.shared.domain.usecase.GetDayScheduleUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.GetTripDetailUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ObserveLiveMapUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ObserveStopArrivalsUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.SearchTransitUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ToggleFavoriteUseCase
import com.fabiocati.firenzebus.shared.presentation.FavoritesViewModel
import com.fabiocati.firenzebus.shared.presentation.LinesViewModel
import com.fabiocati.firenzebus.shared.presentation.MapViewModel
import com.fabiocati.firenzebus.shared.presentation.ScheduleViewModel
import com.fabiocati.firenzebus.shared.presentation.SharedTransitSession
import com.fabiocati.firenzebus.shared.presentation.ThemeViewModel
import com.fabiocati.firenzebus.shared.presentation.TripDetailViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

val sharedTransitModule: Module = module {
    // Live GTFS-RT feeds from Regione Toscana Open Data (https://dati.toscana.it/dataset/rt-oraritr)
    // with automatic offline fallback to FlorenceMockTransitRepository
    single<BinaryHttpClient> { createPlatformHttpClient() }
    single<TransitRepository> {
        ToscanaGtfsRtTransitRepository(
            httpClient = get(),
            fallback = FlorenceMockTransitRepository(enableLiveSimulation = false),
            storage = get(),
        )
    }
    single<FavoritesRepository> { LocalFavoritesRepository(storage = get()) }
    single<SettingsRepository> { LocalSettingsRepository(storage = get()) }

    // UseCases
    factory { ObserveLiveMapUseCase(transitRepository = get()) }
    factory { ObserveStopArrivalsUseCase(transitRepository = get()) }
    factory { GetDayScheduleUseCase(transitRepository = get()) }
    factory { GetTripDetailUseCase(transitRepository = get()) }
    factory { ToggleFavoriteUseCase(favoritesRepository = get()) }
    factory { SearchTransitUseCase(transitRepository = get()) }

    // Cross-screen state continuity
    single { SharedTransitSession() }

    // Per-screen ViewModels (singletons inside Koin scope to preserve state seamlessly on Android & iOS)
    single {
        MapViewModel(
            transitRepository = get(),
            favoritesRepository = get(),
            observeLiveMap = get(),
            searchTransit = get(),
            toggleFavorite = get(),
            session = get(),
        )
    }
    single {
        ScheduleViewModel(
            transitRepository = get(),
            getDaySchedule = get(),
            session = get(),
        )
    }
    single {
        TripDetailViewModel(
            transitRepository = get(),
            getTripDetail = get(),
            session = get(),
        )
    }
    single {
        LinesViewModel(
            transitRepository = get(),
            session = get(),
        )
    }
    single {
        FavoritesViewModel(
            transitRepository = get(),
            favoritesRepository = get(),
            toggleFavorite = get(),
            session = get(),
        )
    }
    single {
        ThemeViewModel(
            settingsRepository = get(),
        )
    }
}
