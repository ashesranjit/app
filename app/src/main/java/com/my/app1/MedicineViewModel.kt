package com.my.app1

import android.app.Application
import android.util.Log // Keep for Log.w in updateMedicineDetails
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job // Ensure Job is imported

// Removed the embedded BluetoothScheduleUploader object

open class MedicineViewModel(application: Application) : AndroidViewModel(application) {

    private val medicineDao = AppDatabase.getDatabase(application).medicineDao()
    private val alarmScheduler: AlarmScheduler = AndroidAlarmScheduler(application)
    // Instantiate the correct BluetoothScheduleUploader from BluetoothScheduleUploader.kt
    private val bluetoothScheduleUploader = BluetoothScheduleUploader(application.applicationContext)

    val medicines: StateFlow<List<Medicine>> = medicineDao.getAllMedicines()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    open fun addMedicine(medicine: Medicine): Job {
        return viewModelScope.launch {
            medicineDao.insertMedicine(medicine)
            alarmScheduler.scheduleAlarms(medicine)
            // Use the instantiated uploader
            bluetoothScheduleUploader.uploadSchedule(medicine)
        }
    }

    open fun deleteMedicine(medicine: Medicine): Job { // Return type Job
        return viewModelScope.launch { // Return the Job
            medicineDao.deleteMedicine(medicine)
            alarmScheduler.cancelAlarms(medicine)
            // Optionally, you might want to send a "delete schedule" command here too
            // e.g., bluetoothScheduleUploader.deleteSchedule(medicine)
        }
    }

    open fun updateMedicineDetails(updatedMedicine: Medicine): Job { // Return type Job
        return viewModelScope.launch { // Return the Job
            val oldMedicine = medicineDao.getMedicineByIdSuspend(updatedMedicine.id)

            if (oldMedicine != null) {
                alarmScheduler.cancelAlarms(oldMedicine) // Corrected typo: cancelAlarms
            } else {
                Log.w("MedicineViewModel", "Old medicine data not found for ID: ${updatedMedicine.id} during update. Attempting to cancel with new data.")
                alarmScheduler.cancelAlarms(updatedMedicine) 
            }

            medicineDao.updateMedicine(updatedMedicine)
            alarmScheduler.scheduleAlarms(updatedMedicine)
            // Use the instantiated uploader
            bluetoothScheduleUploader.uploadSchedule(updatedMedicine)
        }
    }

    open fun takeDose(medicine: Medicine) {
        if (medicine.remainingCount > 0) {
            val updatedMedicine = medicine.copy(remainingCount = medicine.remainingCount - 1)
            viewModelScope.launch {
                medicineDao.updateMedicine(updatedMedicine)
            }
        }
    }
}

class MedicineViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MedicineViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MedicineViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
