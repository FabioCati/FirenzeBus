package com.fabiocati.firenzebus.shared.data.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSUserDefaults

class IosUserDefaultsStorage(
    private val userDefaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : KeyValueStorage {

    private val stringFlows = mutableMapOf<String, MutableStateFlow<String?>>()
    private val setFlows = mutableMapOf<String, MutableStateFlow<Set<String>?>>()

    private fun readString(key: String): String? = userDefaults.stringForKey(key)

    private fun readStringSet(key: String): Set<String>? {
        val raw = userDefaults.arrayForKey(key) ?: return null
        return raw.mapNotNull { it as? String }.toSet()
    }

    override fun observeString(key: String): Flow<String?> =
        stringFlows.getOrPut(key) { MutableStateFlow(readString(key)) }.asStateFlow()

    override suspend fun getString(key: String): String? = readString(key)

    override suspend fun putString(key: String, value: String) {
        userDefaults.setObject(value, forKey = key)
        userDefaults.synchronize()
        stringFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
    }

    override fun observeStringSet(key: String): Flow<Set<String>?> =
        setFlows.getOrPut(key) { MutableStateFlow(readStringSet(key)) }.asStateFlow()

    override suspend fun getStringSet(key: String): Set<String>? = readStringSet(key)

    override suspend fun putStringSet(key: String, values: Set<String>) {
        userDefaults.setObject(values.toList(), forKey = key)
        userDefaults.synchronize()
        setFlows.getOrPut(key) { MutableStateFlow(values) }.value = values
    }
}
