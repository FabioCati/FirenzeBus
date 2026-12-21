package com.fabiocati.firenzebus

import android.app.Application
import com.fabiocati.firenzebus.shared.di.androidPlatformModule
import com.fabiocati.firenzebus.shared.di.sharedTransitModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.maplibre.android.MapLibre

class FirenzeBusApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { MapLibre.getInstance(this) }
        startKoin {
            androidContext(this@FirenzeBusApplication)
            modules(androidPlatformModule, sharedTransitModule)
        }
    }
}
