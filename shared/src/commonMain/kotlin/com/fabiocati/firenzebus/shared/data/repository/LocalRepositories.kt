package com.fabiocati.firenzebus.shared.data.repository

import com.fabiocati.firenzebus.shared.data.storage.KeyValueStorage
import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode
import com.fabiocati.firenzebus.shared.domain.repository.FavoritesRepository
import com.fabiocati.firenzebus.shared.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LocalFavoritesRepository(
    private val storage: KeyValueStorage,
    defaultFavorites: Set<String> = DEFAULT_FAVORITES,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : FavoritesRepository {

    private val _favoriteStopIds = MutableStateFlow(defaultFavorites)
    override val favoriteStopIds: StateFlow<Set<String>> = _favoriteStopIds.asStateFlow()

    init {
        scope.launch {
            storage.observeStringSet(KEY_FAVORITES).collect { stored ->
                if (stored != null) {
                    _favoriteStopIds.value = stored
                }
            }
        }
    }

    override suspend fun toggleFavorite(stopId: String) {
        val current = _favoriteStopIds.value
        val updated = if (stopId in current) current - stopId else current + stopId
        _favoriteStopIds.value = updated
        storage.putStringSet(KEY_FAVORITES, updated)
    }

    override fun isFavorite(stopId: String): Boolean = stopId in _favoriteStopIds.value

    companion object {
        const val KEY_FAVORITES = "firenzebus_favorite_stops"
        val DEFAULT_FAVORITES = setOf("SMN", "DUO")
    }
}

class LocalSettingsRepository(
    private val storage: KeyValueStorage,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : SettingsRepository {

    private val _themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    override val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    init {
        scope.launch {
            storage.observeString(KEY_THEME_MODE).collect { stored ->
                if (stored != null) {
                    _themeMode.value = AppThemeMode.fromStorage(stored)
                }
            }
        }
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        storage.putString(KEY_THEME_MODE, mode.storageValue)
    }

    override suspend fun toggleLightDark(currentlyDark: Boolean) {
        val next = if (currentlyDark) AppThemeMode.LIGHT else AppThemeMode.DARK
        setThemeMode(next)
    }

    companion object {
        const val KEY_THEME_MODE = "firenzebus_theme_mode"
    }
}
