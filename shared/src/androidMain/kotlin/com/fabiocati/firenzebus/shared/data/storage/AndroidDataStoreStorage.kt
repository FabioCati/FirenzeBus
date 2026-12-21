package com.fabiocati.firenzebus.shared.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.firenzeBusDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "firenzebus_preferences",
)

class AndroidDataStoreStorage(
    private val context: Context,
) : KeyValueStorage {

    override fun observeString(key: String): Flow<String?> {
        val prefKey = stringPreferencesKey(key)
        return context.firenzeBusDataStore.data.map { prefs -> prefs[prefKey] }
    }

    override suspend fun getString(key: String): String? {
        val prefKey = stringPreferencesKey(key)
        return context.firenzeBusDataStore.data.first()[prefKey]
    }

    override suspend fun putString(key: String, value: String) {
        val prefKey = stringPreferencesKey(key)
        context.firenzeBusDataStore.edit { prefs ->
            prefs[prefKey] = value
        }
    }

    override fun observeStringSet(key: String): Flow<Set<String>?> {
        val prefKey = stringSetPreferencesKey(key)
        return context.firenzeBusDataStore.data.map { prefs -> prefs[prefKey] }
    }

    override suspend fun getStringSet(key: String): Set<String>? {
        val prefKey = stringSetPreferencesKey(key)
        return context.firenzeBusDataStore.data.first()[prefKey]
    }

    override suspend fun putStringSet(key: String, values: Set<String>) {
        val prefKey = stringSetPreferencesKey(key)
        context.firenzeBusDataStore.edit { prefs ->
            prefs[prefKey] = values
        }
    }
}
