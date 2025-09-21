package com.my.app1

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.Looper
import android.util.Log
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.io.IOException
import java.util.Locale

class LocationHelper(private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission") // Permissions are checked before calling this
    fun getCurrentLocation(
        onSuccess: (latitude: Double, longitude: Double) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000) // 10 second timeout for location
            .setMaxUpdates(1)
            .build()

        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                fusedLocationClient.removeLocationUpdates(this) // Stop updates after getting one
                locationResult.lastLocation?.let { location ->
                    onSuccess(location.latitude, location.longitude)
                } ?: run {
                    onError(Exception("Failed to get location from result."))
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper() // Use main looper for callbacks
            )
        } catch (e: SecurityException) {
            onError(e)
            Log.e("LocationHelper", "SecurityException in requestLocationUpdates", e)
        } catch (e: Exception) {
            onError(e)
            Log.e("LocationHelper", "Exception in requestLocationUpdates", e)
        }
    }

    fun getAddressFromCoordinates(latitude: Double, longitude: Double, callback: (String?) -> Unit) {
        if (!Geocoder.isPresent()) {
            Log.w("LocationHelper", "Geocoder not present on this device.")
            callback("Address lookup: Service not available on device")
            return
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                    if (addresses.isNotEmpty()) {
                        callback(formatAddress(addresses[0]))
                    } else {
                        callback("Address lookup: No address found for location")
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val addresses: List<Address>? = geocoder.getFromLocation(latitude, longitude, 1)
                if (!addresses.isNullOrEmpty()) {
                    callback(formatAddress(addresses[0]))
                } else {
                    callback("Address lookup: No address found for location")
                }
            }
        } catch (e: IOException) {
            Log.e("LocationHelper", "Geocoder IOException: ${e.message}", e)
            callback("Address lookup: Network or service error")
        } catch (e: IllegalArgumentException) {
            Log.e("LocationHelper", "Geocoder IllegalArgumentException: ${e.message}", e)
            callback("Address lookup: Invalid location data")
        }
    }

    private fun formatAddress(address: Address): String {
        val addressLines = mutableListOf<String>()
        for (i in 0..address.maxAddressLineIndex) {
            addressLines.add(address.getAddressLine(i))
        }
        return addressLines.joinToString(separator = "\n")
    }
}
