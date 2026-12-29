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
import androidx.car.app.navigation.model.Trip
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
import androidx.car.app.navigation.model.Destination as CarDestination

class CyberMapsCarNavigationScreen(
    carContext: CarContext,
    private val surfaceRenderer: CyberMapsSurfaceRenderer,
    private val locationTracker: LocationTracker,
) : Screen(carContext) {

    private var currentLocation: LocationSnapshot? = locationTracker.location.value
    private var activeDestination: Destination? = CyberMapsNavigationState.activeDestination.value
    private var isNavigationReportedStarted: Boolean = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                owner.lifecycleScope.launch {
                    locationTracker.location.collectLatest { loc ->
                        currentLocation = loc
                        val dest = activeDestination
                        if (dest != null) {
                            reportTripUpdate(loc, dest)
                            invalidate()
                        }
                    }
                }
                owner.lifecycleScope.launch {
                    CyberMapsNavigationState.activeDestination.collectLatest { dest ->
                        activeDestination = dest
                        updateNavigationManagerState(dest)
                        if (dest != null) {
                            reportTripUpdate(currentLocation, dest)
                        }
                        invalidate()
                    }
                }
            }
        })
    }

    fun onCarConfigurationUpdated() {
        surfaceRenderer.refreshTheme()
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

    private fun buildRoutingData(
        loc: LocationSnapshot?,
        dest: Destination,
    ): Pair<RoutingInfo, TravelEstimate>? {
        if (loc == null) return null
        val distanceMeters = computeDistanceMeters(loc, dest)
        val displayDistance = if (distanceMeters >= 1000.0) {
            Distance.create(distanceMeters / 1000.0, Distance.UNIT_KILOMETERS)
        } else {
            Distance.create(distanceMeters.coerceAtLeast(1.0), Distance.UNIT_METERS)
        }

        // Only compute remaining time from REAL measured GPS speed; never fabricate/simulate an ETA
        val realSpeedMs = if (loc.hasSpeed && loc.speedKmh >= MIN_MOVING_SPEED_KMH) {
            loc.speedKmh / 3.6
        } else {
            null
        }
        val remainingSeconds = if (realSpeedMs != null) {
            (distanceMeters / realSpeedMs).toLong().coerceAtLeast(1L)
        } else {
            TravelEstimate.REMAINING_TIME_UNKNOWN
        }
        val arrivalTimeMillis = if (remainingSeconds != TravelEstimate.REMAINING_TIME_UNKNOWN) {
            System.currentTimeMillis() + remainingSeconds * 1000L
        } else {
            0L
        }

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

        val estimateBuilder = TravelEstimate.Builder(
            displayDistance,
            DateTimeWithZone.create(arrivalTimeMillis, TimeZone.getDefault()),
        )
            .setRemainingTimeSeconds(remainingSeconds)
            .setRemainingDistanceColor(CarColor.BLUE)
            .setRemainingTimeColor(CarColor.GREEN)

        return routingInfo to estimateBuilder.build()
    }

    private fun reportTripUpdate(loc: LocationSnapshot?, dest: Destination) {
        val navManager = carContext.getCarService(NavigationManager::class.java)
        val routingData = buildRoutingData(loc, dest) ?: return
        val (routingInfo, travelEstimate) = routingData
        val carDest = CarDestination.Builder()
            .setName(dest.name)
            .setAddress(dest.address)
            .build()
        val trip = Trip.Builder()
            .addDestination(carDest, travelEstimate)
            .apply {
                routingInfo.currentStep?.let { step ->
                    routingInfo.currentDistance?.let { dist ->
                        addStep(step, travelEstimate)
                    }
                }
            }
            .build()
        runCatching { navManager.updateTrip(trip) }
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
                        screenManager.push(
                            CyberMapsCarInfoScreen(carContext, locationTracker, surfaceRenderer)
                        )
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

        val adaptiveBackground = CarColor.createCustom(
            0xFFEAF3FA.toInt(),
            0xFF020C18.toInt(),
        )
        val builder = NavigationTemplate.Builder()
            .setActionStrip(actionStripBuilder.build())
            .setBackgroundColor(adaptiveBackground)

        // Guard API Level 2+ interactive map controls so older API Level 1 head units also work cleanly
        val apiLevel = runCatching { carContext.carAppApiLevel }.getOrDefault(1)
        if (apiLevel >= 2) {
            val zoomInIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_zoom_in)
            ).build()
            val zoomOutIcon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, R.drawable.ic_car_zoom_out)
            ).build()
            val reloadIcon = CarIcon.Builder(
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
                        .setIcon(reloadIcon)
                        .setOnClickListener { surfaceRenderer.reload() }
                        .build()
                )
                .build()

            builder.setMapActionStrip(mapActionStrip)
            builder.setPanModeListener { }
        }

        val dest = activeDestination
        if (dest != null) {
            val routingData = buildRoutingData(currentLocation, dest)
            if (routingData != null) {
                builder.setNavigationInfo(routingData.first)
                builder.setDestinationTravelEstimate(routingData.second)
            }
        }

        return builder.build()
    }

    private fun computeDistanceMeters(loc: LocationSnapshot, dest: Destination): Double {
        val out = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude, out)
        return out[0].toDouble()
    }

    companion object {
        private const val MIN_MOVING_SPEED_KMH = 5f
    }
}
