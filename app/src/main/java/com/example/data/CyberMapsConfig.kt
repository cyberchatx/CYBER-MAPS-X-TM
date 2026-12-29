package com.example.data

import android.content.Intent
import android.net.Uri
import kotlin.math.cos
import kotlin.math.sin

object CyberMapsConfig {
    const val BASE_URL = "https://cybermaps-x.base44.app"
    const val HOST_LABEL = "cybermaps-x.base44.app"

    /**
     * Parses a standard geo: URI (e.g. geo:52.52,13.405?q=Alexanderplatz or geo:0,0?q=Berlin)
     * into a [Destination] or raw search query.
     */
    fun parseGeoIntent(intent: Intent?): GeoIntentResult? {
        val data: Uri = intent?.data ?: return null
        if (!data.scheme.equals("geo", ignoreCase = true)) return null

        val schemeSpecific = data.schemeSpecificPart ?: return null
        val parts = schemeSpecific.split("?", limit = 2)
        val coordPart = parts[0]
        val queryParam = if (parts.size > 1) {
            parts[1].split("&")
                .firstOrNull { it.startsWith("q=") }
                ?.substringAfter("q=")
                ?.let { Uri.decode(it) }
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val coords = coordPart.split(",")
        val lat = coords.getOrNull(0)?.toDoubleOrNull()
        val lng = coords.getOrNull(1)?.toDoubleOrNull()

        if (lat != null && lng != null && !(lat == 0.0 && lng == 0.0)) {
            val label = queryParam
                ?.substringAfter("(", "")
                ?.substringBefore(")", "")
                ?.takeIf { it.isNotEmpty() }
                ?: queryParam
                ?: "%.5f, %.5f".format(lat, lng)
            return GeoIntentResult.ExactDestination(
                Destination(
                    name = label,
                    address = queryParam ?: "%.5f, %.5f".format(lat, lng),
                    latitude = lat,
                    longitude = lng,
                )
            )
        }

        if (!queryParam.isNullOrBlank()) {
            return GeoIntentResult.SearchQuery(queryParam)
        }
        return null
    }
}

sealed interface GeoIntentResult {
    data class ExactDestination(val destination: Destination) : GeoIntentResult
    data class SearchQuery(val query: String) : GeoIntentResult
}

/**
 * Helper to compute simple bearing (degrees) between two coordinates.
 */
fun bearingBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val phi1 = Math.toRadians(lat1)
    val phi2 = Math.toRadians(lat2)
    val dLambda = Math.toRadians(lon2 - lon1)
    val y = sin(dLambda) * cos(phi2)
    val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
    val deg = Math.toDegrees(kotlin.math.atan2(y, x))
    return ((deg + 360.0) % 360.0).toFloat()
}
