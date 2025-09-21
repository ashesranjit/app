package com.my.app1

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
// No need to import Converters if it's in the same package and methods are static.
// If Converters methods were not static, an instance or companion access would be needed.
// Converters.fromIntSetToString is a static method on the companion object.
import java.util.Calendar
import java.util.UUID

interface AlarmScheduler {
    fun scheduleAlarms(medicine: Medicine)
    fun cancelAlarms(medicine: Medicine)
}

class AndroidAlarmScheduler(private val context: Context) : AlarmScheduler {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun scheduleAlarms(medicine: Medicine) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            Log.w("AlarmScheduler", "Cannot schedule exact alarms. Please grant permission.")
            return
        }

        // Convert the set of selected days to a comma-separated string
        // This uses the TypeConverter method we defined earlier.
        // It will be null if medicine.alarmDays is null or empty.
        val selectedDaysString = Converters.fromIntSetToString(medicine.alarmDays)

        medicine.alarmTimes.forEachIndexed { index, timeStr ->
            try {
                val parts = timeStr.split(":")
                if (parts.size != 2) {
                    Log.e("AlarmScheduler", "Invalid time format: $timeStr for medicine ${medicine.name}")
                    return@forEachIndexed
                }
                val hour = parts[0].toInt()
                val minute = parts[1].toInt()

                val calendar = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (before(Calendar.getInstance())) {
                        add(Calendar.DATE, 1)
                    }
                }

                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = "com.my.app1.MEDICINE_ALARM"
                    putExtra("MEDICINE_ID", medicine.id.toString())
                    putExtra("MEDICINE_NAME", medicine.name)
                    putExtra("MEDICINE_DOSAGE", medicine.dosage)
                    putExtra("ALARM_TIME", timeStr)
                    // Add the selected days string as an extra
                    // If selectedDaysString is null, this extra might not be added or added as null,
                    // AlarmReceiver needs to handle this (e.g., null means daily).
                    if (selectedDaysString != null) { // Explicitly add only if not null
                        putExtra("SELECTED_DAYS", selectedDaysString)
                    }
                }
                // Request code must be unique for each alarm instance (medicineId + alarmTime is good)
                val requestCode = medicine.id.hashCode() + timeStr.hashCode()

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
                Log.d("AlarmScheduler", "Scheduled EXACT alarm for ${medicine.name} at $timeStr (Days: $selectedDaysString, ReqCode: $requestCode) for trigger at ${calendar.time}")

            } catch (e: NumberFormatException) {
                Log.e("AlarmScheduler", "Error parsing time for ${medicine.name}: $timeStr", e)
            } catch (e: Exception) {
                Log.e("AlarmScheduler", "Error scheduling alarm for ${medicine.name} at $timeStr", e)
            }
        }
    }

    override fun cancelAlarms(medicine: Medicine) {
        medicine.alarmTimes.forEachIndexed { index, timeStr ->
            try {
                 val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = "com.my.app1.MEDICINE_ALARM"
                    // IMPORTANT: For cancellation, the Intent used to create the PendingIntent
                    // must match according to filterEquals(). Extras are NOT considered by filterEquals.
                    // So, we don't need to add MEDICINE_ID, MEDICINE_NAME, SELECTED_DAYS etc. here for cancellation
                    // as long as the requestCode is the unique identifier for the PendingIntent.
                }
                val requestCode = medicine.id.hashCode() + timeStr.hashCode()

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE // Use FLAG_NO_CREATE to check if it exists before cancelling
                )

                if (pendingIntent != null) { // Only cancel if it actually exists
                    alarmManager.cancel(pendingIntent)
                    pendingIntent.cancel() 
                    Log.d("AlarmScheduler", "Cancelled alarm for ${medicine.name} at $timeStr (ReqCode: $requestCode)")
                } else {
                    Log.d("AlarmScheduler", "No alarm found to cancel for ${medicine.name} at $timeStr (ReqCode: $requestCode)")
                }
            } catch (e: Exception) {
                Log.e("AlarmScheduler", "Error cancelling alarm for ${medicine.name} at $timeStr", e)
            }
        }
    }
}
