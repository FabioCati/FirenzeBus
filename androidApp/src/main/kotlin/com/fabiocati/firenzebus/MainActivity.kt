package com.fabiocati.firenzebus

import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import com.fabiocati.firenzebus.shared.data.mock.FlorenceMockTransitRepository
import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.presentation.MapUiState
import com.fabiocati.firenzebus.shared.presentation.ScheduleUiState
import com.fabiocati.firenzebus.ui.navigation.FirenzeBusRoot
import com.fabiocati.firenzebus.ui.navigation.FirenzeFormFactor
import com.fabiocati.firenzebus.ui.screens.MapScreen
import com.fabiocati.firenzebus.ui.theme.FirenzeBusTheme
import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        val reducedMotion = isReducedMotionEnabled()

        setContent {
            FirenzeBusRoot(reducedMotion = reducedMotion)
        }
    }

    private fun isReducedMotionEnabled(): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        return scale == 0f
    }
}

@Preview(name = "Phone Light", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable Dark", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet Light", device = Devices.TABLET, showBackground = true)
@Composable
fun FirenzeBusMapPreview() {
    val repo = remember { FlorenceMockTransitRepository(enableLiveSimulation = false) }
    val smn = repo.getStop("SMN")!!
    val mapState = MapUiState(
        stops = repo.stops,
        lines = repo.lines,
        buses = com.fabiocati.firenzebus.shared.data.mock.FlorenceSeedData.initialBuses(),
        selectedStop = smn,
        isSelectedStopFavorite = true,
        arrivals = repo.getArrivalsForStop("SMN", BusFilter.ALL),
    )
    val scheduleState = ScheduleUiState(
        stop = smn,
        serviceDay = ServiceDay.WEEKDAY,
        daySchedule = repo.getDaySchedule("SMN", null, ServiceDay.WEEKDAY),
        availableLines = smn.lineIds.mapNotNull { repo.getLine(it) },
    )
    val hazeState = remember { HazeState() }
    FirenzeBusTheme(themeMode = AppThemeMode.LIGHT) {
        MapScreen(
            mapState = mapState,
            scheduleState = scheduleState,
            activeTripDetail = null,
            formFactor = FirenzeFormFactor.PHONE,
            hingeWidthDp = 0.dp,
            hazeState = hazeState,
            reducedMotion = true,
            onSelectStop = {},
            onTapBus = {},
            onDismissToast = {},
            onSelectFilter = {},
            onSelectSheetTab = {},
            onSearchQueryChange = {},
            onClearSearch = {},
            onPickSearchStop = {},
            onPickSearchLine = {},
            onToggleFavorite = {},
            onSelectServiceDay = {},
            onSelectScheduleLine = {},
            onOpenTrip = { _, _ -> },
            onCloseTrip = {},
            onRecenter = {},
            onToggleTheme = {},
        )
    }
}
