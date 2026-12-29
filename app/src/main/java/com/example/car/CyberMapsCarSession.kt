package com.example.car

import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.GeoIntentResult
import com.example.data.LocationTracker

class CyberMapsCarSession : Session() {

    private lateinit var locationTracker: LocationTracker
    private lateinit var surfaceRenderer: CyberMapsSurfaceRenderer
    private var mainScreen: CyberMapsCarNavigationScreen? = null

    override fun onCreateScreen(intent: Intent): Screen {
        locationTracker = LocationTracker.getInstance(carContext)
        surfaceRenderer = CyberMapsSurfaceRenderer(carContext, locationTracker)

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                locationTracker.startUpdates(LocationTracker.CONSUMER_CAR)
                surfaceRenderer.refreshTheme()
            }

            override fun onResume(owner: LifecycleOwner) {
                surfaceRenderer.onHostResume()
            }

            override fun onPause(owner: LifecycleOwner) {
                surfaceRenderer.onHostPause()
            }

            override fun onStop(owner: LifecycleOwner) {
                locationTracker.stopUpdates(LocationTracker.CONSUMER_CAR)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                locationTracker.stopUpdates(LocationTracker.CONSUMER_CAR)
                surfaceRenderer.release()
            }
        })

        val navigationManager = carContext.getCarService(NavigationManager::class.java)
        navigationManager.setNavigationManagerCallback(object : NavigationManagerCallback {
            override fun onStopNavigation() {
                CyberMapsNavigationState.clearDestination()
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.car_nav_stopped),
                    CarToast.LENGTH_SHORT,
                ).show()
            }

            override fun onAutoDriveEnabled() {
                // Intentionally no simulated driving / mock GPS playback.
                Log.i(TAG, "onAutoDriveEnabled received; simulated navigation is intentionally disabled")
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.car_nav_auto_drive_unsupported),
                    CarToast.LENGTH_LONG,
                ).show()
            }
        })

        val initialQuery = handleNavigationIntent(intent)
        val screen = CyberMapsCarNavigationScreen(carContext, surfaceRenderer, locationTracker)
        mainScreen = screen

        if (!initialQuery.isNullOrBlank()) {
            carContext.getCarService(ScreenManager::class.java)
                .push(CyberMapsCarSearchScreen(carContext, initialQuery))
        }
        return screen
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        super.onCarConfigurationChanged(newConfiguration)
        if (::surfaceRenderer.isInitialized) {
            surfaceRenderer.refreshTheme()
        }
        mainScreen?.onCarConfigurationUpdated()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val query = handleNavigationIntent(intent)
        if (!query.isNullOrBlank()) {
            carContext.getCarService(ScreenManager::class.java)
                .push(CyberMapsCarSearchScreen(carContext, query))
        }
    }

    private fun handleNavigationIntent(intent: Intent?): String? {
        return when (val parsed = CyberMapsConfig.parseGeoIntent(intent)) {
            is GeoIntentResult.ExactDestination -> {
                CyberMapsNavigationState.setDestination(parsed.destination)
                null
            }
            is GeoIntentResult.SearchQuery -> parsed.query
            null -> null
        }
    }

    companion object {
        private const val TAG = "CyberMapsCarSession"
    }
}
