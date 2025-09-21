package com.my.app1

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build 
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.my.app1.MEDICINE_ALARM_CHANNEL_ID

private const val GEOFENCE_ENTER_NOTIFICATION_ID = 2 // Unique ID for enter notification
private const val GEOFENCE_EXIT_NOTIFICATION_ID = 3  // Unique ID for exit notification

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    private val TAG = "GeofenceReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent)

        if (geofencingEvent == null) {
            Log.e(TAG, "GeofencingEvent is null. Cannot process geofence transition.")
            return
        }

        if (geofencingEvent.hasError()) {
            val errorMessage = "Geofence Error code: " + geofencingEvent.errorCode
            Log.e(TAG, errorMessage)
            // Potentially send a generic error notification to the user or log to a dashboard
            return
        }

        val geofenceTransition = geofencingEvent.geofenceTransition

        if (geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            val triggeringGeofences = geofencingEvent.triggeringGeofences
            val geofenceDetails = getGeofenceTransitionDetails(geofenceTransition, triggeringGeofences)
            Log.i(TAG, "User entered geofence area: $geofenceDetails")

            val notificationTitle = "Welcome Home!"
            val notificationText = "Time to check your medicine schedule?"
            sendNotification(context, notificationTitle, notificationText, GEOFENCE_ENTER_NOTIFICATION_ID)

        } else if (geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT) {
            val triggeringGeofences = geofencingEvent.triggeringGeofences
            Log.i(TAG, "User exited geofence area: " + getGeofenceTransitionDetails(geofenceTransition, triggeringGeofences))
            
            // Send a notification for exiting home
            val notificationTitle = "Leaving Home?"
            val notificationText = "Don\'t forget your medicines for the day!"
            sendNotification(context, notificationTitle, notificationText, GEOFENCE_EXIT_NOTIFICATION_ID)

        } else {
            Log.e(TAG, "Geofence transition error: Invalid transition type $geofenceTransition")
        }
    }

    private fun getGeofenceTransitionDetails(
        transitionType: Int,
        triggeringGeofences: List<Geofence>?
    ): String {
        val transitionString = when (transitionType) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "ENTER"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "EXIT"
            else -> "UNKNOWN"
        }
        val triggeringGeofencesIdsList = triggeringGeofences?.map { it.requestId } ?: emptyList()
        return "Transition: $transitionString, Triggering Geofences: ${triggeringGeofencesIdsList.joinToString()}"
    }

    private fun sendNotification(context: Context, title: String, message: String, notificationId: Int) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(context, notificationId /* Use unique request code per notification */, intent, pendingIntentFlags)

        val builder = NotificationCompat.Builder(context, MEDICINE_ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground) 
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            with(NotificationManagerCompat.from(context)) {
                notify(notificationId, builder.build())
                Log.i(TAG, "Notification sent (ID: $notificationId): $title - $message")
            }
        } else {
            Log.w(TAG, "Post Notifications permission not granted. Cannot send geofence notification (ID: $notificationId).")
        }
    }
}