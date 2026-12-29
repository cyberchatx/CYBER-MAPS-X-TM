package com.example.ui.mobile

import android.app.Application
import android.content.Intent
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Observer
import com.example.data.AndroidAutoDiagnostics
import com.example.data.AutoDiagnosticsSnapshot
import com.example.data.CarConnectionStatus
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.Destination
import com.example.data.GeoIntentResult
import com.example.data.LocationSnapshot
import com.example.data.LocationStatus
import com.example.data.LocationTracker
import com.example.data.MapRenderState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CyberMapsUiState(
    val currentUrl: String = CyberMapsConfig.BASE_URL,
    val loadingProgress: Int = 0,
    val isLoading: Boolean = true,
    val isPageError: Boolean = false,
    val errorDescription: String? = null,
    val canGoBack: Boolean = false,
    val isStatusSheetOpen: Boolean = false,
    val carConnectionStatus: CarConnectionStatus = CarConnectionStatus.NOT_CONNECTED,
    val hasLocationPermission: Boolean = false,
    val locationStatus: LocationStatus = LocationStatus.SEARCHING,
    val location: LocationSnapshot? = null,
    val carMapState: MapRenderState = MapRenderState.NO_SURFACE,
    val activeDestination: Destination? = null,
    val toastMessage: String? = null,
    val diagnostics: AutoDiagnosticsSnapshot = AutoDiagnosticsSnapshot(),
)

sealed interface WebViewCommand {
    data object Reload : WebViewCommand
    data class LoadUrl(val url: String) : WebViewCommand
    data object ClearCacheAndReload : WebViewCommand
    data object GoBack : WebViewCommand
}

class CyberMapsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val locationTracker = LocationTracker.getInstance(appContext)
    private var carConnection: CarConnection? = null
    private var isCarObserverAttached = false

    private val _uiState = MutableStateFlow(
        CyberMapsUiState(
            hasLocationPermission = runCatching { locationTracker.checkLocationPermission() }
                .getOrDefault(false),
            locationStatus = locationTracker.status.value,
            location = locationTracker.location.value,
            carMapState = CyberMapsNavigationState.carMapState.value,
            activeDestination = CyberMapsNavigationState.activeDestination.value,
            diagnostics = runCatching { AndroidAutoDiagnostics.inspect(appContext) }
                .getOrDefault(AutoDiagnosticsSnapshot()),
        )
    )
    val uiState: StateFlow<CyberMapsUiState> = _uiState.asStateFlow()

    private val _commands = MutableSharedFlow<WebViewCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<WebViewCommand> = _commands.asSharedFlow()

    private val carConnectionObserver = Observer<Int> { type ->
        val status = when (type) {
            CarConnection.CONNECTION_TYPE_PROJECTION -> CarConnectionStatus.ANDROID_AUTO
            CarConnection.CONNECTION_TYPE_NATIVE -> CarConnectionStatus.AUTOMOTIVE_OS
            else -> CarConnectionStatus.NOT_CONNECTED
        }
        _uiState.update { it.copy(carConnectionStatus = status) }
    }

    init {
        attachCarConnectionSafely()
    }

    private fun attachCarConnectionSafely() {
        runCatching {
            val connection = CarConnection(appContext)
            carConnection = connection
            connection.type.observeForever(carConnectionObserver)
            isCarObserverAttached = true
        }.onFailure { error ->
            Log.w(TAG, "CarConnection unavailable on this device: ${error.message}")
            carConnection = null
            isCarObserverAttached = false
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        locationTracker.checkLocationPermission()
        _uiState.update { it.copy(hasLocationPermission = granted) }
        if (granted) {
            locationTracker.refreshAfterPermissionGranted()
        }
    }

    fun refreshDiagnostics() {
        val snapshot = runCatching { AndroidAutoDiagnostics.inspect(appContext) }
            .getOrDefault(AutoDiagnosticsSnapshot())
        _uiState.update { it.copy(diagnostics = snapshot) }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        refreshDiagnostics()
        if (granted) {
            _uiState.update {
                it.copy(diagnostics = it.diagnostics.copy(hasBluetoothPermission = true))
            }
        }
    }

    fun startLocationUpdates() {
        runCatching { locationTracker.startUpdates(LocationTracker.CONSUMER_PHONE) }
            .onFailure { Log.w(TAG, "Failed to start location updates: ${it.message}") }
    }

    fun stopLocationUpdates() {
        runCatching { locationTracker.stopUpdates(LocationTracker.CONSUMER_PHONE) }
    }

    fun syncLocation(snapshot: LocationSnapshot?, status: LocationStatus) {
        _uiState.update { it.copy(location = snapshot, locationStatus = status) }
    }

    fun syncCarMapState(state: MapRenderState) {
        _uiState.update { it.copy(carMapState = state) }
    }

    fun syncActiveDestination(destination: Destination?) {
        _uiState.update { it.copy(activeDestination = destination) }
    }

    fun handleIncomingIntent(intent: Intent?) {
        when (val result = CyberMapsConfig.parseGeoIntent(intent)) {
            is GeoIntentResult.ExactDestination -> {
                CyberMapsNavigationState.setDestination(result.destination)
                _uiState.update { it.copy(activeDestination = result.destination) }
            }
            is GeoIntentResult.SearchQuery -> {
                CyberMapsNavigationState.setPendingSearchQuery(result.query)
            }
            null -> Unit
        }
    }

    fun onProgressChanged(progress: Int) {
        _uiState.update {
            it.copy(
                loadingProgress = progress,
                isLoading = progress < 100,
            )
        }
    }

    fun onPageStarted(url: String?) {
        CyberMapsNavigationState.updatePhoneMapState(MapRenderState.LOADING)
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                isLoading = true,
                isPageError = false,
                errorDescription = null,
            )
        }
    }

    fun onPageFinished(url: String?, canGoBack: Boolean) {
        CyberMapsNavigationState.updatePhoneMapState(MapRenderState.READY)
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                isLoading = false,
                loadingProgress = 100,
                canGoBack = canGoBack,
            )
        }
    }

    fun onPageError(description: String?) {
        CyberMapsNavigationState.updatePhoneMapState(MapRenderState.ERROR)
        _uiState.update {
            it.copy(
                isLoading = false,
                isPageError = true,
                errorDescription = description,
            )
        }
    }

    fun onRendererGone(message: String) {
        CyberMapsNavigationState.updatePhoneMapState(MapRenderState.RENDER_PROCESS_GONE)
        _uiState.update {
            it.copy(
                isLoading = false,
                isPageError = true,
                errorDescription = message,
                toastMessage = message,
            )
        }
    }

    fun onHistoryUpdated(canGoBack: Boolean) {
        _uiState.update { it.copy(canGoBack = canGoBack) }
    }

    fun setStatusSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isStatusSheetOpen = open) }
    }

    fun reload() {
        _uiState.update { it.copy(isPageError = false, errorDescription = null, isLoading = true) }
        _commands.tryEmit(WebViewCommand.Reload)
    }

    fun goHome() {
        _uiState.update {
            it.copy(
                isPageError = false,
                errorDescription = null,
                isLoading = true,
                isStatusSheetOpen = false,
            )
        }
        _commands.tryEmit(WebViewCommand.LoadUrl(CyberMapsConfig.BASE_URL))
    }

    fun clearCache() {
        _uiState.update { it.copy(isPageError = false, errorDescription = null, isLoading = true) }
        _commands.tryEmit(WebViewCommand.ClearCacheAndReload)
    }

    fun goBack() {
        _commands.tryEmit(WebViewCommand.GoBack)
    }

    fun clearDestination() {
        CyberMapsNavigationState.clearDestination()
        _uiState.update { it.copy(activeDestination = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        if (isCarObserverAttached) {
            runCatching { carConnection?.type?.removeObserver(carConnectionObserver) }
            isCarObserverAttached = false
        }
        carConnection = null
    }

    companion object {
        private const val TAG = "CyberMapsViewModel"
    }
}
