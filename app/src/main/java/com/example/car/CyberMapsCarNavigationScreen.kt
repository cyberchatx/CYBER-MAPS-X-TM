package com.example.car

import android.location.Location
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.data.CyberMapsNavigationState
import com.example.data.Destination
import com.example.data.LocationSnapshot
import com.example.data.LocationTracker
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.TimeZone

class CyberMapsCarNavigationScreen(
    carContext: CarContext,
    private val surfaceRenderer: CyberMapsSurfaceRenderer,
    private val locationTracker: LocationTracker,
) : Screen(carContext) {

    private var currentLocation: LocationSnapshot? = locationTracker.location.value
    private var activeDestination: Destination? = CyberMapsNavigationState.activeDestination.value
    private var isPanMode: Boolean = false
    private var isNavigationReportedStarted: Boolean = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                owner.lifecycleScope.launch {
                    locationTracker.location.collectLatest { loc ->
                        currentLocation = loc
                        surfaceRenderer.updateState(currentLocation, activeDestination, isPanMode)
                        if (activeDestination != null) {
                            invalidate()
                        }
                    }
                }
                owner.lifecycleScope.launch {
                    CyberMapsNavigationState.activeDestination.collectLatest { dest ->
                        activeDestination = dest
                        updateNavigationManagerState(dest)
                        surfaceRenderer.updateState(currentLocation, activeDestination, isPanMode)
                        invalidate()
                    }
                }
            }
        })
    }

    fun onCarConfigurationUpdated() {
        surfaceRenderer.refreshThemeAndRedraw()
        invalidate()
    }

    private fun updateNavigationManagerState(destination: Destination?) {
        val navManager = carContext.getCarService(NavigationManager::class.java)
        if (destination != null && !isNavigationReportedStarted) {
            runCatching { navManager.navigationStarted() }
            isNavigationReportedStarted = true
        } else if (destination == null && isNavigationReportedStarted) {
            runCatching { navManager.navigationEnded() }
            isNavigationReportedStarted = false
        }
    }

    override fun onGetTemplate(): Template {
        val searchIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_search)
        ).build()
        val infoIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_info)
        ).build()
        val stopIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_stop)
        ).build()

        val actionStripBuilder = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(searchIcon)
                    .setTitle(carContext.getString(R.string.car_action_search))
                    .setOnClickListener {
                        screenManager.push(CyberMapsCarSearchScreen(carContext, initialQuery = null))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(infoIcon)
                    .setTitle(carContext.getString(R.string.car_action_info))
                    .setOnClickListener {
                        screenManager.push(CyberMapsCarInfoScreen(carContext, locationTracker))
                    }
                    .build()
            )

        if (activeDestination != null) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(stopIcon)
                    .setTitle(carContext.getString(R.string.car_action_stop))
                    .setOnClickListener {
                        CyberMapsNavigationState.clearDestination()
                    }
                    .build()
            )
        }

        // First param = light mode (day), second param = dark mode (night)
        val adaptiveBackground = CarColor.createCustom(
            0xFFEAF3FA.toInt(),
            0xFF020C18.toInt(),
        )
        val builder = NavigationTemplate.Builder()
            .setActionStrip(actionStripBuilder.build())
            .setBackgroundColor(adaptiveBackground)

        // Guard API Level 2+ interactive map controls so older API Level 1 head units also work seamlessly
        if (carContext.carAppApiLevel >= 2) {
            val zoomInIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_zoom_in)
            ).build()
            val zoomOutIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_zoom_out)
            ).build()
            val recenterIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_recenter)
            ).build()

            val mapActionStrip = ActionStrip.Builder()
                .addAction(Action.PAN)
                .addAction(
                    Action.Builder()
                        .setIcon(zoomInIcon)
                        .setOnClickListener { surfaceRenderer.zoomIn() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(zoomOutIcon)
                        .setOnClickListener { surfaceRenderer.zoomOut() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setIcon(recenterIcon)
                        .setOnClickListener { surfaceRenderer.recenter() }
                        .build()
                )
                .build()

            builder.setMapActionStrip(mapActionStrip)
            builder.setPanModeListener { panMode ->
                isPanMode = panMode
                surfaceRenderer.updateState(currentLocation, activeDestination, isPanMode)
            }
        }

        val dest = activeDestination
        if (dest != null) {
            val distanceMeters = computeDistanceMeters(currentLocation, dest)
            val displayDistance = if (distanceMeters >= 1000.0) {
                Distance.create(distanceMeters / 1000.0, Distance.UNIT_KILOMETERS)
            } else {
                Distance.create(distanceMeters.coerceAtLeast(10.0), Distance.UNIT_METERS)
            }

            val speedMs = currentLocation?.speedKmh?.takeIf { it > 10f }?.div(3.6) ?: 12.5
            val remainingSeconds = (distanceMeters / speedMs).toLong().coerceAtLeast(30L)
            val arrivalMillis = System.currentTimeMillis() + remainingSeconds * 1000L

            val navArrow = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_nav_arrow)
            ).build()

            val maneuver = Maneuver.Builder(
                if (distanceMeters < 100.0) Maneuver.TYPE_DESTINATION else Maneuver.TYPE_STRAIGHT
            )
                .setIcon(navArrow)
                .build()

            val step = Step.Builder(dest.name)
                .setManeuver(maneuver)
                .setRoad(dest.address)
                .build()

            val routingInfo = RoutingInfo.Builder()
                .setCurrentStep(step, displayDistance)
                .build()

            val travelEstimate = TravelEstimate.Builder(
                displayDistance,
                DateTimeWithZone.create(arrivalMillis, TimeZone.getDefault()),
            )
                .setRemainingTimeSeconds(remainingSeconds)
                .setRemainingDistanceColor(
                    CarColor.createCustom(0xFF006E8A.toInt(), 0xFF00E5FF.toInt())
                )
                .setRemainingTimeColor(
                    CarColor.createCustom(0xFF007A43.toInt(), 0xFF00E676.toInt())
                )
                .build()

            builder.setNavigationInfo(routingInfo)
            builder.setDestinationTravelEstimate(travelEstimate)
        }

        return builder.build()
    }

    private fun computeDistanceMeters(loc: LocationSnapshot?, dest: Destination): Double {
        if (loc == null) return 0.0
        val out = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude, out)
        return out[0].toDouble()
    }
}
