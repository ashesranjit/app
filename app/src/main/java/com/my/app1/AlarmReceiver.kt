package com.my.app1

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast // Keep if BluetoothAlarmSimulator uses it.
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date // Added for Date in syncTimeWithHardware
import java.util.Locale // Added for Locale in syncTimeWithHardware
import java.text.SimpleDateFormat // Added for SimpleDateFormat in syncTimeWithHardware

// Assuming Converters is in this package or imported
// import com.my.app1.Converters

// Placeholder for Bluetooth communication - Can be removed if not used elsewhere
object BluetoothAlarmSimulator {
    private const val TAG = "BluetoothAlarmSim"

    fun sendAlarmData(context: Context?, medicineName: String, medicineDosage: String, alarmTime: String) {
        if (context == null) {
            Log.e(TAG, "Context is null, cannot simulate sending Bluetooth data.")
            return
        }
        val dataPayloadToSend = alarmTime
        Log.d(TAG, "Simulating sending data to Bluetooth device. Payload to send: '$dataPayloadToSend'. (Full alarm context: Medicine='$medicineName', Dosage='$medicineDosage', Time='$alarmTime')")
        // Toast.makeText(context, "Simulated BT: Send Time '$dataPayloadToSend' (for $medicineName)", Toast.LENGTH_LONG).show() // Optional Toast
    }

    // New function for time synchronization
    fun syncTimeWithHardware(context: Context?) {
        if (context == null) {
            Log.e(TAG, "Context is null, cannot simulate sending current time for sync.")
            return
        }
        val currentTimeMillis = System.currentTimeMillis()
        // For logging, let's format it. The hardware might prefer milliseconds directly.
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ", Locale.getDefault())
        val formattedTime = sdf.format(Date(currentTimeMillis))

        Log.d(TAG, "Simulating sending current mobile time to hardware for synchronization. Time: '$formattedTime' (Millis: $currentTimeMillis)")
        // Optional: Toast.makeText(context, "Simulated BT: Syncing time - $formattedTime", Toast.LENGTH_LONG).show()
    }
}

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        // MEDICINE_ALARM_CHANNEL_ID is already defined in MainActivity,
        // but defining it here too or referencing it from a common consts file is fine.
        const val MEDICINE_ALARM_CHANNEL_ID = "MEDICINE_ALARM_CHANNEL"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) {
            Log.e("AlarmReceiver", "Context or Intent is null, cannot process alarm.")
            return
        }

        val medicineIdString = intent.getStringExtra("MEDICINE_ID")
        val medicineName = intent.getStringExtra("MEDICINE_NAME") ?: "Your Medicine"
        val medicineDosage = intent.getStringExtra("MEDICINE_DOSAGE") ?: "" 
        val alarmTime = intent.getStringExtra("ALARM_TIME") ?: "" 
        val selectedDaysStr = intent.getStringExtra("SELECTED_DAYS")

        if (medicineIdString == null || alarmTime.isEmpty()) {
            Log.e("AlarmReceiver", "MEDICINE_ID or ALARM_TIME is null/empty. Cannot process or reschedule alarm.")
            return
        }

        if (!selectedDaysStr.isNullOrEmpty()) {
            val selectedDaysSet = Converters.fromStringToIntSet(selectedDaysStr) 
            val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            if (selectedDaysSet != null && !selectedDaysSet.isEmpty() && !selectedDaysSet.contains(today)) { 
                Log.d("AlarmReceiver", "Alarm for $medicineName at $alarmTime received, but not for today (day $today). Selected days: $selectedDaysStr. Rescheduling only.")
                rescheduleAlarm(context, medicineIdString, medicineName, medicineDosage, alarmTime, selectedDaysStr)
                return 
            }
        }

        val notificationId = (medicineIdString.hashCode() + alarmTime.hashCode())

        Log.d("AlarmReceiver", "Alarm FIRED for $medicineName at $alarmTime (Notification ID: $notificationId), Selected Days: $selectedDaysStr")

        val mainActivityIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingActivityIntent = PendingIntent.getActivity(
            context,
            notificationId,
            mainActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenIntent = Intent(context, AlarmFullScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("MEDICINE_NAME", medicineName)
            putExtra("MEDICINE_DOSAGE", medicineDosage)
            putExtra("ALARM_TIME", alarmTime)
        }
        val fullScreenPendingIntentRequestCode = notificationId + 1 
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            fullScreenPendingIntentRequestCode, 
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificationBuilder = NotificationCompat.Builder(context, MEDICINE_ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground) 
            .setContentTitle("Medicine Reminder: $medicineName")
            .setContentText("It's time for your $medicineName ($medicineDosage) at $alarmTime.")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("It's time for your $medicineName ($medicineDosage) at $alarmTime. Remember to take your dose."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingActivityIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSound(Settings.System.DEFAULT_ALARM_ALERT_URI)
            .setVibrate(longArrayOf(0, 500, 200, 500))

        val notificationManager = NotificationManagerCompat.from(context)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            notificationManager.notify(notificationId, notificationBuilder.build())
        } else {
            Log.w("AlarmReceiver", "POST_NOTIFICATIONS permission not granted. Cannot show notification.")
        }

        // --- START NEW BLUETOOTH TRIGGER LOGIC ---
        if (alarmTime.isNotEmpty() && medicineName != "Your Medicine") {
            val pendingResult: PendingResult = goAsync()
            GlobalScope.launch(Dispatchers.IO) {
                try {
                    Log.d("AlarmReceiver", "Attempting to send Bluetooth trigger for $medicineName at $alarmTime")
                    val uploader = BluetoothScheduleUploader(context.applicationContext)
                    uploader.sendAlarmTrigger(medicineName, alarmTime)
                    Log.i("AlarmReceiver", "Bluetooth trigger for $medicineName at $alarmTime sent successfully.")
                } catch (e: Exception) {
                    Log.e("AlarmReceiver", "Error sending Bluetooth alarm trigger for $medicineName at $alarmTime", e)
                } finally {
                    pendingResult.finish()
                }
            }
        } else {
            Log.w("AlarmReceiver", "Skipped sending Bluetooth trigger due to invalid medicineName or alarmTime. Name: '$medicineName', Time: '$alarmTime'")
        }
        // --- END NEW BLUETOOTH TRIGGER LOGIC ---

        // Comment out or remove the old simulator call:
        // BluetoothAlarmSimulator.sendAlarmData(context, medicineName, medicineDosage, alarmTime)

        rescheduleAlarm(context, medicineIdString, medicineName, medicineDosage, alarmTime, selectedDaysStr)
    }

    private fun rescheduleAlarm(
        context: Context,
        medicineId: String,
        medicineName: String,
        medicineDosage: String,
        timeStr: String,
        selectedDaysStr: String?
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            Log.w("AlarmScheduler", "Cannot reschedule exact alarms. Permission may have been revoked.")
            return
        }

        try {
            val parts = timeStr.split(":")
            if (parts.size != 2) {
                Log.e("AlarmScheduler", "Invalid time format for rescheduling: $timeStr")
                return
            }
            val hour = parts[0].toInt()
            val minute = parts[1].toInt()

            val calendar = Calendar.getInstance().apply {
                timeInMillis = System.currentTimeMillis()
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val selectedDays = Converters.fromStringToIntSet(selectedDaysStr)

            if (selectedDays.isNullOrEmpty()) {
                calendar.add(Calendar.DATE, 1) 
                Log.d("AlarmScheduler", "Daily alarm. Rescheduling for ${calendar.time}")
            } else {
                calendar.add(Calendar.DATE, 1) 
                while (true) {
                    val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
                    if (selectedDays.contains(dayOfWeek)) {
                        break
                    }
                    calendar.add(Calendar.DATE, 1)
                }
                Log.d("AlarmScheduler", "Custom days selected. Rescheduling for next valid day: ${calendar.time}")
            }

            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = "com.my.app1.MEDICINE_ALARM"
                putExtra("MEDICINE_ID", medicineId)
                putExtra("MEDICINE_NAME", medicineName)
                putExtra("MEDICINE_DOSAGE", medicineDosage)
                putExtra("ALARM_TIME", timeStr)
                if (selectedDaysStr != null) {
                    putExtra("SELECTED_DAYS", selectedDaysStr)
                }
            }
            val requestCode = medicineId.hashCode() + timeStr.hashCode()

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            }
            Log.d("AlarmScheduler", "Rescheduled alarm for $medicineName at $timeStr (ReqCode: $requestCode) for next trigger at ${calendar.time}. Selected days: $selectedDaysStr")

        } catch (e: NumberFormatException) {
            Log.e("AlarmScheduler", "Error parsing time for rescheduling $medicineName: $timeStr", e)
        } catch (e: Exception) {
            Log.e("AlarmScheduler", "Error rescheduling alarm for $medicineName at $timeStr", e)
        }
    }
}
