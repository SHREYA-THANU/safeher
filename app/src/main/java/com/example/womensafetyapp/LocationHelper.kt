package com.example.womensafetyapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.concurrent.atomic.AtomicBoolean

data class LocationFetchResult(
    val location: Location?,
    val isCached: Boolean
)

/**
 * Retrieves the device's current location with a bounded timeout and last-known fallback.
 */
object LocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun formatMapsUrl(location: Location): String {
        return "https://maps.google.com/?q=${location.latitude},${location.longitude}"
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation(
        context: Context,
        timeoutMs: Long = 5000L,
        onResult: (Location?) -> Unit
    ) {
        fetchCurrentLocationWithSource(context, timeoutMs) { result ->
            onResult(result.location)
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocationWithSource(
        context: Context,
        timeoutMs: Long = 5000L,
        onResult: (LocationFetchResult) -> Unit
    ) {
        if (!hasLocationPermission(context)) {
            onResult(LocationFetchResult(location = null, isCached = false))
            return
        }

        val client = LocationServices.getFusedLocationProviderClient(context)
        val cancellationSource = CancellationTokenSource()
        val handler = Handler(Looper.getMainLooper())
        val delivered = AtomicBoolean(false)

        fun finish(result: LocationFetchResult) {
            if (delivered.compareAndSet(false, true)) {
                handler.removeCallbacksAndMessages(null)
                cancellationSource.cancel()
                onResult(result)
            }
        }

        fun fallbackToLastLocation() {
            try {
                client.lastLocation
                    .addOnSuccessListener { last ->
                        finish(LocationFetchResult(location = last, isCached = last != null))
                    }
                    .addOnFailureListener {
                        finish(LocationFetchResult(location = null, isCached = false))
                    }
            } catch (_: SecurityException) {
                finish(LocationFetchResult(location = null, isCached = false))
            }
        }

        handler.postDelayed({ fallbackToLastLocation() }, timeoutMs)

        try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancellationSource.token)
                .addOnSuccessListener { current ->
                    if (current != null) {
                        finish(LocationFetchResult(location = current, isCached = false))
                    } else {
                        fallbackToLastLocation()
                    }
                }
                .addOnFailureListener {
                    fallbackToLastLocation()
                }
        } catch (_: SecurityException) {
            finish(LocationFetchResult(location = null, isCached = false))
        }
    }
}
