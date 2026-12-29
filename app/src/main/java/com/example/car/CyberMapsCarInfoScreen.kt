package com.example.car

import android.content.Intent
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.R
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.LocationStatus
import com.example.data.LocationTracker
import com.example.data.MapRenderState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

class CyberMapsCarInfoScreen(
    carContext: CarContext,
    private val locationTracker: LocationTracker,
    private val surfaceRenderer: CyberMapsSurfaceRenderer,
) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                owner.lifecycleScope.launch {
                    CyberMapsNavigationState.carMapState.collectLatest { invalidate() }
                }
                owner.lifecycleScope.launch {
                    locationTracker.status.collectLatest { invalidate() }
                }
            }
        })
    }

    override fun onGetTemplate(): Template {
        val loc = locationTracker.location.value
        val locStatus = locationTracker.status.value
        val mapState = CyberMapsNavigationState.carMapState.value
        val mapError = CyberMapsNavigationState.carMapError.value
        val dest = CyberMapsNavigationState.activeDestination.value

        val gpsTitle = when (locStatus) {
            LocationStatus.ACTIVE -> carContext.getString(R.string.car_info_gps_active)
            LocationStatus.SEARCHING -> carContext.getString(R.string.label_waiting_gps)
            LocationStatus.GPS_DISABLED -> carContext.getString(R.string.car_gps_disabled)
            LocationStatus.LOST -> carContext.getString(R.string.car_gps_lost)
            LocationStatus.PERMISSION_DENIED -> carContext.getString(R.string.car_info_gps_missing)
        }

        val gpsText = if (loc != null) {
            String.format(
                Locale.GERMANY,
                "%.5f, %.5f • %.0f km/h (±%.0f m)",
                loc.latitude,
                loc.longitude,
                loc.speedKmh,
                loc.accuracyMeters,
            )
        } else {
            gpsTitle
        }

        val surfaceText = when (mapState) {
            MapRenderState.NO_SURFACE -> carContext.getString(R.string.car_surface_no_surface)
            MapRenderState.LOADING -> carContext.getString(R.string.car_surface_loading)
            MapRenderState.READY -> carContext.getString(R.string.car_surface_ready)
            MapRenderState.ERROR -> {
                val base = carContext.getString(R.string.car_surface_error)
                if (!mapError.isNullOrBlank()) "$base ($mapError)" else base
            }
            MapRenderState.RENDER_PROCESS_GONE -> carContext.getString(R.string.car_surface_crashed)
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_info_surface_title))
                    .addText(surfaceText)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(gpsTitle)
                    .addText(gpsText)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.app_name))
                    .addText(CyberMapsConfig.BASE_URL)
                    .build()
            )

        if (dest != null) {
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.active_destination_label))
                    .addText(dest.address)
                    .build()
            )
        }

        paneBuilder.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_info_reload_map))
                .setOnClickListener {
                    surfaceRenderer.reload()
                    invalidate()
                }
                .build()
        )

        paneBuilder.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_info_open_phone))
                .setOnClickListener {
                    val launchIntent = Intent(carContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    runCatching { carContext.startActivity(launchIntent) }
                }
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setHeaderAction(Action.BACK)
            .setTitle(carContext.getString(R.string.car_info_title))
            .build()
    }
}
