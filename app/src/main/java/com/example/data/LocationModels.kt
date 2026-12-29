package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float,
    val bearingDeg: Float,
    val accuracyMeters: Float,
    val timestampMillis: Long,
    val hasBearing: Boolean,
)

data class Destination(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
)

enum class CarConnectionStatus {
    NOT_CONNECTED,
    ANDROID_AUTO,
    AUTOMOTIVE_OS,
}

/**
 * Shared in-process state bridging Android Auto CarAppService and mobile UI.
 */
object CyberMapsNavigationState {
    private val _activeDestination = MutableStateFlow<Destination?>(null)
    val activeDestination: StateFlow<Destination?> = _activeDestination.asStateFlow()

    private val _pendingSearchQuery = MutableStateFlow<String?>(null)
    val pendingSearchQuery: StateFlow<String?> = _pendingSearchQuery.asStateFlow()

    fun setDestination(destination: Destination?) {
        _activeDestination.value = destination
        if (destination != null) {
            _pendingSearchQuery.value = null
        }
    }

    fun setPendingSearchQuery(query: String?) {
        _pendingSearchQuery.value = query
    }

    fun clearDestination() {
        _activeDestination.value = null
    }
}
