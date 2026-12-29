package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real Android LocationManager GPS tracker shared between the phone UI and Android Auto HUD.
 */
class LocationTracker private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _location = MutableStateFlow<LocationSnapshot?>(null)
    val location: StateFlow<LocationSnapshot?> = _location.asStateFlow()

    private val _hasPermission = MutableStateFlow(isPermissionGranted())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private var activeConsumers = 0
    private var isRegistered = false

    private val listener = LocationListener { loc ->
        _location.value = loc.toSnapshot()
    }

    private fun isPermissionGranted(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun checkLocationPermission(): Boolean {
        val granted = isPermissionGranted()
        _hasPermission.value = granted
        return granted
    }

    @SuppressLint("MissingPermission")
    fun startUpdates() {
        activeConsumers += 1
        val granted = checkLocationPermission()
        val manager = locationManager ?: return
        if (!granted || isRegistered) return

        val providers = buildList {
            if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (isEmpty()) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }

        // Seed with freshest known real location if available
        providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }?.let { latest ->
            _location.value = latest.toSnapshot()
        }

        var subscribed = false
        for (provider in providers) {
            runCatching {
                manager.requestLocationUpdates(
                    provider,
                    1500L,
                    3f,
                    listener,
                    Looper.getMainLooper(),
                )
                subscribed = true
            }
        }
        isRegistered = subscribed
    }

    fun refreshAfterPermissionGranted() {
        if (checkLocationPermission() && activeConsumers > 0 && !isRegistered) {
            // Re-run registration without incrementing consumer count twice
            activeConsumers -= 1
            startUpdates()
        }
    }

    fun stopUpdates() {
        activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
        if (activeConsumers == 0 && isRegistered) {
            runCatching { locationManager?.removeUpdates(listener) }
            isRegistered = false
        }
    }

    private fun Location.toSnapshot(): LocationSnapshot = LocationSnapshot(
        latitude = latitude,
        longitude = longitude,
        speedKmh = if (hasSpeed()) (speed * 3.6f).coerceAtLeast(0f) else 0f,
        bearingDeg = if (hasBearing()) bearing else 0f,
        accuracyMeters = if (hasAccuracy()) accuracy else 0f,
        timestampMillis = time,
        hasBearing = hasBearing(),
    )

    companion object {
        @Volatile
        private var instance: LocationTracker? = null

        fun getInstance(context: Context): LocationTracker =
            instance ?: synchronized(this) {
                instance ?: LocationTracker(context).also { instance = it }
            }
    }
}
