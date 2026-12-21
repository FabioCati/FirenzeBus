package com.fabiocati.firenzebus.shared.data.storage

import kotlinx.coroutines.flow.Flow

interface KeyValueStorage {
    fun observeString(key: String): Flow<String?>
    suspend fun getString(key: String): String?
    suspend fun putString(key: String, value: String)

    fun observeStringSet(key: String): Flow<Set<String>?>
    suspend fun getStringSet(key: String): Set<String>?
    suspend fun putStringSet(key: String, values: Set<String>)
}
