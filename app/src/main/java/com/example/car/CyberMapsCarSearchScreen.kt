package com.example.car

import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.data.CyberMapsNavigationState
import com.example.data.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

class CyberMapsCarSearchScreen(
    carContext: CarContext,
    private val initialQuery: String? = null,
) : Screen(carContext) {

    private var results: List<Destination> = emptyList()
    private var isLoading: Boolean = false
    private var hasSearched: Boolean = false
    private var searchJob: Job? = null

    init {
        if (!initialQuery.isNullOrBlank()) {
            triggerSearch(initialQuery, debounceMs = 0L)
        }
    }

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()

        if (results.isEmpty() && !isLoading) {
            listBuilder.setNoItemsMessage(
                carContext.getString(
                    if (hasSearched) R.string.car_search_no_results else R.string.car_search_empty
                )
            )
        } else {
            results.take(6).forEach { destination ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(destination.name)
                        .addText(destination.address)
                        .setOnClickListener {
                            CyberMapsNavigationState.setDestination(destination)
                            screenManager.popToRoot()
                        }
                        .build()
                )
            }
        }

        val callback = object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {
                if (searchText.trim().length >= 3) {
                    triggerSearch(searchText.trim(), debounceMs = 450L)
                }
            }

            override fun onSearchSubmitted(searchText: String) {
                if (searchText.isNotBlank()) {
                    triggerSearch(searchText.trim(), debounceMs = 0L)
                }
            }
        }

        val builder = SearchTemplate.Builder(callback)
            .setHeaderAction(Action.BACK)
            .setSearchHint(carContext.getString(R.string.car_search_hint))
            .setLoading(isLoading)
            .setItemList(listBuilder.build())

        if (!initialQuery.isNullOrBlank() && !hasSearched) {
            builder.setInitialSearchText(initialQuery)
        }

        return builder.build()
    }

    private fun triggerSearch(query: String, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = lifecycleScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            isLoading = true
            hasSearched = true
            invalidate()

            val geocoded = geocodeQuery(query)
            results = geocoded
            isLoading = false
            invalidate()
        }
    }

    private suspend fun geocodeQuery(query: String): List<Destination> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(carContext, Locale.getDefault())
        val addresses: List<Address> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(
                        query,
                        6,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addresses)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        },
                    )
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, 6) ?: emptyList()
                }
            }
        }.getOrDefault(emptyList())

        return addresses.map { addr ->
            val title = addr.featureName?.takeIf { it.isNotBlank() }
                ?: addr.getAddressLine(0)?.substringBefore(",")
                ?: query
            val subtitle = addr.getAddressLine(0)
                ?: String.format(Locale.GERMANY, "%.4f, %.4f", addr.latitude, addr.longitude)
            Destination(
                name = title,
                address = subtitle,
                latitude = addr.latitude,
                longitude = addr.longitude,
            )
        }
    }
}
