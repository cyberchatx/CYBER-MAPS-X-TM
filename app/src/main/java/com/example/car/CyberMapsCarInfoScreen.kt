package com.example.car

import android.content.Intent
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.example.MainActivity
import com.example.R
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.LocationTracker
import java.util.Locale

class CyberMapsCarInfoScreen(
    carContext: CarContext,
    private val locationTracker: LocationTracker,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val loc = locationTracker.location.value
        val hasPerm = locationTracker.checkLocationPermission()
        val dest = CyberMapsNavigationState.activeDestination.value

        val gpsText = when {
            !hasPerm -> carContext.getString(R.string.car_info_gps_missing)
            loc != null -> String.format(
                Locale.GERMANY,
                "%.5f, %.5f • %.0f km/h (±%.0f m)",
                loc.latitude,
                loc.longitude,
                loc.speedKmh,
                loc.accuracyMeters,
            )
            else -> carContext.getString(R.string.label_waiting_gps)
        }

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.app_name))
                    .addText(CyberMapsConfig.BASE_URL)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(
                        carContext.getString(
                            if (hasPerm) R.string.car_info_gps_active else R.string.car_info_gps_missing
                        )
                    )
                    .addText(gpsText)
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
