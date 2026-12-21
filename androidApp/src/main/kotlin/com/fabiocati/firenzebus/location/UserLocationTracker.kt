package com.fabiocati.firenzebus.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Stable
class UserLocationController(
    private val onRequestFocus: () -> Unit,
) {
    fun requestFocusOnUserLocation() = onRequestFocus()
}

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

private fun Context.hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Observes the device's real GPS / fused location using Android's framework [LocationManager]
 * (zero Play Services dependency), requests runtime location permissions once on launch,
 * and exposes [UserLocationController.requestFocusOnUserLocation] for the MyLocation FAB.
 */
@Composable
fun rememberUserLocationController(
    onLocationUpdated: (latitude: Double, longitude: Double) -> Unit,
    onFocusUserLocation: () -> Unit,
): UserLocationController {
    val isPreview = LocalInspectionMode.current
    if (isPreview) {
        return remember(onFocusUserLocation) { UserLocationController(onFocusUserLocation) }
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnLocationUpdated by rememberUpdatedState(onLocationUpdated)
    val currentOnFocusUserLocation by rememberUpdatedState(onFocusUserLocation)

    var hasPermission by remember { mutableStateOf(context.hasLocationPermission()) }
    var askedOnLaunch by rememberSaveable { mutableStateOf(false) }
    var pendingFocusAfterGrant by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            context.hasLocationPermission()
        hasPermission = granted
        if (granted) {
            refreshTrigger++
            if (pendingFocusAfterGrant) {
                pendingFocusAfterGrant = false
                currentOnFocusUserLocation()
            }
        } else if (pendingFocusAfterGrant) {
            pendingFocusAfterGrant = false
            // Fall back to Florence overview / default stop when location permission is denied
            currentOnFocusUserLocation()
        }
    }

    // Request location permission automatically once on startup if not yet granted
    LaunchedEffect(Unit) {
        if (!hasPermission && !askedOnLaunch) {
            askedOnLaunch = true
            permissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    // Lifecycle-aware location observation when permission is granted
    DisposableEffect(lifecycleOwner, hasPermission, refreshTrigger) {
        if (!hasPermission) {
            onDispose { }
        } else {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (locationManager == null) {
                onDispose { }
            } else {
                var cancellationSignal: CancellationSignal? = null
                val listener = LocationListener { location ->
                    currentOnLocationUpdated(location.latitude, location.longitude)
                }

                fun startListening() {
                    if (!context.hasLocationPermission()) return
                    // 1. Immediate best last-known fix for instant nearest-stop selection
                    bestLastKnownLocation(locationManager)?.let { best ->
                        currentOnLocationUpdated(best.latitude, best.longitude)
                    }
                    // 2. Request a fast single fresh fix (API 30+)
                    cancellationSignal?.cancel()
                    cancellationSignal = requestSingleFreshFix(context, locationManager) { fresh ->
                        currentOnLocationUpdated(fresh.latitude, fresh.longitude)
                    }
                    // 3. Keep user dot gently updated while app is in foreground
                    registerContinuousUpdates(locationManager, listener)
                }

                fun stopListening() {
                    cancellationSignal?.cancel()
                    cancellationSignal = null
                    runCatching { locationManager.removeUpdates(listener) }
                }

                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            hasPermission = context.hasLocationPermission()
                            if (hasPermission) startListening()
                        }
                        Lifecycle.Event.ON_PAUSE -> stopListening()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    startListening()
                }

                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    stopListening()
                }
            }
        }
    }

    return remember(context, permissionLauncher) {
        UserLocationController(
            onRequestFocus = {
                val grantedNow = context.hasLocationPermission()
                hasPermission = grantedNow
                if (grantedNow) {
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    lm?.let { manager ->
                        bestLastKnownLocation(manager)?.let { best ->
                            currentOnLocationUpdated(best.latitude, best.longitude)
                        }
                    }
                    refreshTrigger++
                    currentOnFocusUserLocation()
                } else {
                    pendingFocusAfterGrant = true
                    permissionLauncher.launch(LOCATION_PERMISSIONS)
                }
            },
        )
    }
}

@SuppressLint("MissingPermission")
private fun bestLastKnownLocation(locationManager: LocationManager): Location? {
    val candidateProviders = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(LocationManager.FUSED_PROVIDER)
        }
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.PASSIVE_PROVIDER)
    }

    var best: Location? = null
    for (provider in candidateProviders) {
        val loc = runCatching {
            if (locationManager.allProviders.contains(provider)) {
                locationManager.getLastKnownLocation(provider)
            } else {
                null
            }
        }.getOrNull() ?: continue

        if (best == null || isBetterLocation(loc, best)) {
            best = loc
        }
    }
    return best
}

private fun isBetterLocation(candidate: Location, currentBest: Location): Boolean {
    val timeDeltaMs = candidate.time - currentBest.time
    val isSignificantlyNewer = timeDeltaMs > 120_000L
    val isSignificantlyOlder = timeDeltaMs < -120_000L
    if (isSignificantlyNewer) return true
    if (isSignificantlyOlder) return false

    val accuracyDelta = candidate.accuracy - currentBest.accuracy
    val isMoreAccurate = accuracyDelta < 0f
    val isSignificantlyLessAccurate = accuracyDelta > 150f
    return when {
        isMoreAccurate -> true
        timeDeltaMs > 0L && !isSignificantlyLessAccurate -> true
        else -> false
    }
}

@SuppressLint("MissingPermission")
private fun requestSingleFreshFix(
    context: Context,
    locationManager: LocationManager,
    onResult: (Location) -> Unit,
): CancellationSignal? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val provider = choosePreferredProvider(locationManager) ?: return null
    val signal = CancellationSignal()
    runCatching {
        locationManager.getCurrentLocation(
            provider,
            signal,
            ContextCompat.getMainExecutor(context),
        ) { location ->
            if (location != null) {
                onResult(location)
            }
        }
    }
    return signal
}

@SuppressLint("MissingPermission")
private fun registerContinuousUpdates(
    locationManager: LocationManager,
    listener: LocationListener,
) {
    val providers = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            locationManager.allProviders.contains(LocationManager.FUSED_PROVIDER)
        ) {
            add(LocationManager.FUSED_PROVIDER)
        } else {
            if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (locationManager.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }
    }

    for (provider in providers) {
        runCatching {
            if (locationManager.isProviderEnabled(provider)) {
                locationManager.requestLocationUpdates(
                    provider,
                    15_000L,
                    20f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }
    }
}

private fun choosePreferredProvider(locationManager: LocationManager): String? {
    val preferred = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(LocationManager.FUSED_PROVIDER)
        }
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }
    return preferred.firstOrNull { provider ->
        runCatching {
            locationManager.allProviders.contains(provider) && locationManager.isProviderEnabled(provider)
        }.getOrDefault(false)
    }
}
