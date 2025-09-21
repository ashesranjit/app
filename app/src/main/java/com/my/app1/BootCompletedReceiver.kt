package com.my.app1

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) {
            Log.e("BootCompletedReceiver", "Context is null, cannot process boot event.")
            return
        }

        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d("BootCompletedReceiver", "Boot completed event received. Re-scheduling alarms.")

            coroutineScope.launch {
                try {
                    val database = AppDatabase.getDatabase(context.applicationContext)
                    val medicineDao = database.medicineDao()
                    val alarmScheduler: AlarmScheduler = AndroidAlarmScheduler(context.applicationContext)

                    // It's important that DAO operations and a loop over many medicines
                    // happen off the main thread, which is why we're in a coroutine.
                    val medicines = medicineDao.getAllMedicines().firstOrNull() // Get current list once

                    if (medicines.isNullOrEmpty()) {
                        Log.d("BootCompletedReceiver", "No medicines found to reschedule.")
                    } else {
                        medicines.forEach { medicine ->
                            Log.d("BootCompletedReceiver", "Re-scheduling alarms for ${medicine.name}")
                            alarmScheduler.scheduleAlarms(medicine)
                        }
                        Log.d("BootCompletedReceiver", "Finished re-scheduling alarms for ${medicines.size} medicines.")
                    }
                } catch (e: Exception) {
                    Log.e("BootCompletedReceiver", "Error re-scheduling alarms after boot", e)
                }
            }
        }
    }
}
