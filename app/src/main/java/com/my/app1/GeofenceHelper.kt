package com.my.app1

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

class GeofenceHelper(private val context: Context) {

    private val TAG = "GeofenceHelper"
    private val geofencingClient = LocationServices.getGeofencingClient(context)

    companion object {
        const val GEOFENCE_ID_HOME = "HOME_GEOFENCE"
        // GEOFENCE_RADIUS_METERS constant removed - will be passed as a parameter
    }

    private val geofencePendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE // Required for Android 12+
        )
    }

    // Updated to accept radius as a parameter
    fun addGeofence(latitude: Double, longitude: Double, radiusInMeters: Float) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Fine location permission not granted, cannot add geofence.")
            return
        }

        if (radiusInMeters <= 0) {
            Log.w(TAG, "Invalid radius ($radiusInMeters meters). Geofence not added.")
            return
        }

        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID_HOME) 
            .setCircularRegion(
                latitude,
                longitude,
                radiusInMeters // Use the passed-in radius
            )
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()

        val geofencingRequest = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER) 
            .addGeofence(geofence)
            .build()

        geofencingClient.addGeofences(geofencingRequest, geofencePendingIntent)?.run {
            addOnSuccessListener {
                Log.i(TAG, "Geofence added successfully for ID: ${geofence.requestId} with radius: $radiusInMeters meters")
            }
            addOnFailureListener { exception ->
                Log.e(TAG, "Failed to add geofence: ${exception.message}", exception)
            }
        }
    }

    fun removeGeofence() {
        geofencingClient.removeGeofences(geofencePendingIntent)?.run {
            addOnSuccessListener {
                Log.i(TAG, "Geofence removed successfully.")
            }
            addOnFailureListener { exception ->
                Log.e(TAG, "Failed to remove geofence: ${exception.message}", exception)
            }
        }
    }
}