package com.fabiocati.firenzebus.shared.di

import com.fabiocati.firenzebus.shared.data.storage.AndroidDataStoreStorage
import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

val androidPlatformModule: Module = module {
    single<KeyValueStorage> { AndroidDataStoreStorage(context = androidContext()) }
}
