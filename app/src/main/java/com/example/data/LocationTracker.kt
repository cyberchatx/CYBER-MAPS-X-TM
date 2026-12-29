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
 * Single shared Android LocationManager GPS tracker used by both the phone UI and Android Auto.
 * Tracks active consumers by unique ID so duplicate listeners are never registered.
 */
class LocationTracker private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _location = MutableStateFlow<LocationSnapshot?>(null)
    val location: StateFlow<LocationSnapshot?> = _location.asStateFlow()

    private val _hasPermission = MutableStateFlow(isPermissionGranted())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _status = MutableStateFlow(initialStatus())
    val status: StateFlow<LocationStatus> = _status.asStateFlow()

    private val lock = Any()
    private val consumers = linkedSetOf<String>()
    private var isRegistered = false
    internal var registrationCountForTests = 0
        private set

    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            _location.value = loc.toSnapshot()
            _status.value = LocationStatus.ACTIVE
        }

        override fun onProviderEnabled(provider: String) {
            synchronized(lock) {
                if (consumers.isNotEmpty() && isPermissionGranted()) {
                    reregisterLocked()
                }
            }
        }

        override fun onProviderDisabled(provider: String) {
            synchronized(lock) {
                val manager = locationManager ?: return
                val anyActive = isAnyPrimaryProviderEnabled(manager)
                _status.value = if (!anyActive) {
                    LocationStatus.GPS_DISABLED
                } else {
                    LocationStatus.LOST
                }
            }
        }
    }

    private fun initialStatus(): LocationStatus {
        if (!isPermissionGranted()) return LocationStatus.PERMISSION_DENIED
        val manager = locationManager ?: return LocationStatus.GPS_DISABLED
        return if (isAnyPrimaryProviderEnabled(manager)) {
            LocationStatus.SEARCHING
        } else {
            LocationStatus.GPS_DISABLED
        }
    }

    private fun isAnyPrimaryProviderEnabled(manager: LocationManager): Boolean {
        return runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ||
            runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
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
        if (!granted) {
            synchronized(lock) {
                unregisterLocked()
            }
            _status.value = LocationStatus.PERMISSION_DENIED
        }
        return granted
    }

    /**
     * Starts real GPS updates for the given unique consumer ID (e.g. "phone_ui", "car_session").
     * Calling this multiple times with the same ID is strictly idempotent.
     */
    fun startUpdates(consumerId: String = DEFAULT_CONSUMER) {
        synchronized(lock) {
            consumers.add(consumerId)
            val granted = isPermissionGranted()
            _hasPermission.value = granted
            if (!granted) {
                unregisterLocked()
                _status.value = LocationStatus.PERMISSION_DENIED
                return
            }
            if (!isRegistered) {
                registerLocked()
            }
        }
    }

    fun refreshAfterPermissionGranted() {
        synchronized(lock) {
            val granted = isPermissionGranted()
            _hasPermission.value = granted
            if (!granted) {
                unregisterLocked()
                _status.value = LocationStatus.PERMISSION_DENIED
                return
            }
            if (consumers.isNotEmpty() && !isRegistered) {
                registerLocked()
            }
        }
    }

    /**
     * Stops GPS updates for the given unique consumer ID. Underlying LocationManager updates
     * are only removed once every consumer has disconnected.
     */
    fun stopUpdates(consumerId: String = DEFAULT_CONSUMER) {
        synchronized(lock) {
            consumers.remove(consumerId)
            if (consumers.isEmpty()) {
                unregisterLocked()
            }
        }
    }

    fun activeConsumerCount(): Int = synchronized(lock) { consumers.size }

    fun isListenerRegistered(): Boolean = synchronized(lock) { isRegistered }

    @SuppressLint("MissingPermission")
    private fun registerLocked() {
        val manager = locationManager ?: run {
            _status.value = LocationStatus.GPS_DISABLED
            return
        }

        val providers = buildList {
            if (runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (isEmpty() && runCatching { manager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }

        if (providers.isEmpty()) {
            _status.value = LocationStatus.GPS_DISABLED
            isRegistered = false
            return
        }

        // Seed with freshest known real location if available
        providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }?.let { latest ->
            _location.value = latest.toSnapshot()
            _status.value = LocationStatus.ACTIVE
        } ?: run {
            _status.value = if (isAnyPrimaryProviderEnabled(manager)) {
                LocationStatus.SEARCHING
            } else {
                LocationStatus.GPS_DISABLED
            }
        }

        var subscribed = false
        for (provider in providers) {
            runCatching {
                manager.requestLocationUpdates(
                    provider,
                    1500L,
                    2f,
                    listener,
                    Looper.getMainLooper(),
                )
                subscribed = true
            }
        }
        isRegistered = subscribed
        if (subscribed) {
            registrationCountForTests += 1
        }
    }

    private fun reregisterLocked() {
        unregisterLocked()
        registerLocked()
    }

    private fun unregisterLocked() {
        if (isRegistered) {
            runCatching { locationManager?.removeUpdates(listener) }
            isRegistered = false
        }
    }

    internal fun resetForTests() {
        synchronized(lock) {
            consumers.clear()
            unregisterLocked()
            registrationCountForTests = 0
            _location.value = null
            _status.value = initialStatus()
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
        hasSpeed = hasSpeed(),
        provider = provider,
    )

    companion object {
        const val DEFAULT_CONSUMER = "default"
        const val CONSUMER_PHONE = "phone_ui"
        const val CONSUMER_CAR = "car_session"

        @Volatile
        private var instance: LocationTracker? = null

        fun getInstance(context: Context): LocationTracker =
            instance ?: synchronized(this) {
                instance ?: LocationTracker(context).also { instance = it }
            }

        internal fun resetInstanceForTests() {
            synchronized(this) {
                instance?.resetForTests()
                instance = null
            }
        }
    }
}
