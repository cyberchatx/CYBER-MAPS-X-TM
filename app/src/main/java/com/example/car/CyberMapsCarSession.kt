package com.example.car

import android.content.Intent
import android.content.res.Configuration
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
        surfaceRenderer = CyberMapsSurfaceRenderer(carContext)

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                locationTracker.startUpdates()
                surfaceRenderer.refreshThemeAndRedraw()
            }

            override fun onStop(owner: LifecycleOwner) {
                locationTracker.stopUpdates()
            }

            override fun onDestroy(owner: LifecycleOwner) {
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
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.car_nav_auto_drive),
                    CarToast.LENGTH_SHORT,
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
        // Automatically adapt HUD surface and templates whenever car switches Day/Night, DPI, or screen size
        if (::surfaceRenderer.isInitialized) {
            surfaceRenderer.refreshThemeAndRedraw()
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
}
