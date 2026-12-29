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
    val hasSpeed: Boolean = false,
    val provider: String? = null,
)

enum class LocationStatus {
    PERMISSION_DENIED,
    GPS_DISABLED,
    SEARCHING,
    ACTIVE,
    LOST,
}

enum class MapRenderState {
    NO_SURFACE,
    LOADING,
    READY,
    ERROR,
    RENDER_PROCESS_GONE,
}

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
 * Keeps destination, search queries, and real map rendering states synchronized.
 */
object CyberMapsNavigationState {
    private val _activeDestination = MutableStateFlow<Destination?>(null)
    val activeDestination: StateFlow<Destination?> = _activeDestination.asStateFlow()

    private val _pendingSearchQuery = MutableStateFlow<String?>(null)
    val pendingSearchQuery: StateFlow<String?> = _pendingSearchQuery.asStateFlow()

    private val _carMapState = MutableStateFlow(MapRenderState.NO_SURFACE)
    val carMapState: StateFlow<MapRenderState> = _carMapState.asStateFlow()

    private val _carMapError = MutableStateFlow<String?>(null)
    val carMapError: StateFlow<String?> = _carMapError.asStateFlow()

    private val _phoneMapState = MutableStateFlow(MapRenderState.LOADING)
    val phoneMapState: StateFlow<MapRenderState> = _phoneMapState.asStateFlow()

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

    fun updateCarMapState(state: MapRenderState, error: String? = null) {
        _carMapState.value = state
        _carMapError.value = if (state == MapRenderState.ERROR || state == MapRenderState.RENDER_PROCESS_GONE) {
            error
        } else {
            null
        }
    }

    fun updatePhoneMapState(state: MapRenderState) {
        _phoneMapState.value = state
    }

    internal fun resetForTests() {
        _activeDestination.value = null
        _pendingSearchQuery.value = null
        _carMapState.value = MapRenderState.NO_SURFACE
        _carMapError.value = null
        _phoneMapState.value = MapRenderState.LOADING
    }
}
