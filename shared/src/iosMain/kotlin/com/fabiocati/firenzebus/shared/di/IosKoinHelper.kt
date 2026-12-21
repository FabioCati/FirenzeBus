package com.fabiocati.firenzebus.shared.di

import com.fabiocati.firenzebus.shared.data.storage.IosUserDefaultsStorage
import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.presentation.FavoritesViewModel
import com.fabiocati.firenzebus.shared.presentation.LinesViewModel
import com.fabiocati.firenzebus.shared.presentation.MapViewModel
import com.fabiocati.firenzebus.shared.presentation.ScheduleViewModel
import com.fabiocati.firenzebus.shared.presentation.ThemeViewModel
import com.fabiocati.firenzebus.shared.presentation.TripDetailViewModel
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.dsl.module

private val iosPlatformModule = module {
    single<KeyValueStorage> { IosUserDefaultsStorage() }
}

/**
 * Entry point invoked once from SwiftUI [iOSApp] to bootstrap Koin and expose
 * the shared ViewModels (with SKIE AsyncSequence / StateFlow interop).
 */
object IosKoinProvider {
    private var koinInstance: Koin? = null

    fun start(): Koin {
        koinInstance?.let { return it }
        val app = startKoin {
            modules(iosPlatformModule, sharedTransitModule)
        }
        koinInstance = app.koin
        return app.koin
    }

    private fun koin(): Koin = koinInstance ?: start()

    fun mapViewModel(): MapViewModel = koin().get()
    fun scheduleViewModel(): ScheduleViewModel = koin().get()
    fun tripDetailViewModel(): TripDetailViewModel = koin().get()
    fun linesViewModel(): LinesViewModel = koin().get()
    fun favoritesViewModel(): FavoritesViewModel = koin().get()
    fun themeViewModel(): ThemeViewModel = koin().get()
}
