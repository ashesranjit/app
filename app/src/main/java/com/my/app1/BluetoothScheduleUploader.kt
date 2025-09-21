package com.my.app1

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import java.io.IOException
// import java.util.UUID // UUID will be fully qualified

class BluetoothScheduleUploader(private val context: Context) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter
    private val sharedPreferences: SharedPreferences by lazy {
        context.getSharedPreferences("com.my.app1.AppPrefs", Context.MODE_PRIVATE) // Ensure this matches your actual prefs name
    }

    companion object {
        private const val TAG = "BluetoothUploader"
        private const val KEY_SELECTED_BLUETOOTH_DEVICE_ADDRESS = "selectedBluetoothDeviceAddress"
        // Ensure this UUID matches the one your hardware SPP service is using
        val SPP_UUID: java.util.UUID = java.util.UUID.fromString("a0634bf4-35eb-481a-87e6-16f6d571ff07") 
    }

    fun uploadSchedule(medicine: Medicine) {
        Log.d(TAG, "Attempting to upload schedule for: ${medicine.name}")

        val deviceAddress = sharedPreferences.getString(KEY_SELECTED_BLUETOOTH_DEVICE_ADDRESS, null)

        if (deviceAddress == null) {
            Log.w(TAG, "No Bluetooth device address selected in SharedPreferences.")
            // Toast.makeText(context, "No Bluetooth device selected. Please select one in Settings.", Toast.LENGTH_LONG).show()
            // Consider a less intrusive way to notify if this is called frequently or from background
            return
        }

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            Log.w(TAG, "Bluetooth not available or not enabled.")
            // Toast.makeText(context, "Bluetooth not enabled. Please enable it.", Toast.LENGTH_LONG).show()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "BLUETOOTH_CONNECT permission not granted for schedule upload.")
                // Toast.makeText(context, "BLUETOOTH_CONNECT permission required.", Toast.LENGTH_LONG).show()
                return
            }
        }

        val bluetoothDevice: BluetoothDevice?
        try {
            bluetoothDevice = bluetoothAdapter.getRemoteDevice(deviceAddress)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid Bluetooth address for schedule upload: $deviceAddress", e)
            return
        }

        var deviceName = getDeviceName(bluetoothDevice, deviceAddress)
        Log.d(TAG, "Target device for schedule: $deviceName ($deviceAddress)")

        connectAndSendData(bluetoothDevice, deviceName, "Schedule for ${medicine.name}") { socket ->
            val dataString = "Medicine: ${medicine.name}\nDosage: ${medicine.dosage}\nAlarms: ${medicine.alarmTimes.joinToString(", ")}\nDays: ${formatAlarmDaysForHardware(medicine.alarmDays)}\nEND_OF_SCHEDULE\n"
            val bytesToSend = dataString.toByteArray(Charsets.UTF_8)
            Log.d(TAG, "Sending schedule data:\n$dataString")
            socket.outputStream.write(bytesToSend)
            socket.outputStream.flush()
            Log.i(TAG, "Schedule data sent successfully to $deviceName.")
            // Toast.makeText(context, "Schedule sent to $deviceName", Toast.LENGTH_SHORT).show() // Might be too noisy
        }
    }

    fun sendAlarmTrigger(medicineName: String, alarmTime: String) {
        Log.d(TAG, "Attempting to send alarm trigger for: $medicineName at $alarmTime")

        val deviceAddress = sharedPreferences.getString(KEY_SELECTED_BLUETOOTH_DEVICE_ADDRESS, null)
        if (deviceAddress == null) {
            Log.w(TAG, "No Bluetooth device address selected for trigger.")
            return
        }

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            Log.w(TAG, "Bluetooth not available or not enabled for trigger.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "BLUETOOTH_CONNECT permission not granted for trigger.")
                return
            }
        }

        val bluetoothDevice: BluetoothDevice?
        try {
            bluetoothDevice = bluetoothAdapter.getRemoteDevice(deviceAddress)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid Bluetooth address for trigger: $deviceAddress", e)
            return
        }

        var deviceName = getDeviceName(bluetoothDevice, deviceAddress)
        Log.d(TAG, "Target device for trigger: $deviceName ($deviceAddress)")

        connectAndSendData(bluetoothDevice, deviceName, "Alarm Trigger for $medicineName") { socket ->
            val dataString = "TRIGGER_NOW:${medicineName}:${alarmTime}\n"
            val bytesToSend = dataString.toByteArray(Charsets.UTF_8)
            Log.d(TAG, "Sending trigger data: $dataString")
            socket.outputStream.write(bytesToSend)
            socket.outputStream.flush()
            Log.i(TAG, "Alarm trigger sent successfully to $deviceName.")
            // Toast.makeText(context, "Alarm trigger sent to $deviceName", Toast.LENGTH_SHORT).show() // Likely too noisy from a receiver
        }
    }

    private fun getDeviceName(device: BluetoothDevice?, defaultName: String): String {
        device ?: return defaultName
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "BLUETOOTH_CONNECT permission not granted for fetching device name.")
                return defaultName
            }
            device.name ?: defaultName
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException getting device name for $defaultName. BLUETOOTH_CONNECT likely missing or device not discoverable.")
            defaultName
        }
    }

    private fun connectAndSendData(device: BluetoothDevice, deviceNameForLog: String, operationDescription: String, action: (BluetoothSocket) -> Unit) {
        var socket: BluetoothSocket? = null
        try {
            Log.d(TAG, "Creating Bluetooth RFCOMM socket for $operationDescription...")
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID)

            Log.d(TAG, "Attempting to connect socket for $operationDescription to $deviceNameForLog...")
            socket.connect() // This can block, consider running in a background thread if not already.
            Log.i(TAG, "Successfully connected for $operationDescription to $deviceNameForLog")

            action(socket) // Execute the data sending logic

        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException during $operationDescription with $deviceNameForLog: ${e.message}", e)
            // Toast.makeText(context, "Bluetooth permission error for $deviceNameForLog.", Toast.LENGTH_LONG).show()
        } catch (e: IOException) {
            Log.e(TAG, "IOException during $operationDescription with $deviceNameForLog: ${e.message}", e)
            // Consider specific user messages based on IOException details
            // Toast.makeText(context, "Error with $deviceNameForLog: ${e.message?.take(50)}", Toast.LENGTH_LONG).show()
        } finally {
            try {
                socket?.close()
                Log.d(TAG, "Bluetooth socket closed for $operationDescription with $deviceNameForLog.")
            } catch (e: IOException) {
                Log.e(TAG, "Could not close Bluetooth socket for $operationDescription with $deviceNameForLog", e)
            }
        }
    }
    
    // Helper to format alarm days for hardware, similar to UI one but potentially different format
    private fun formatAlarmDaysForHardware(alarmDays: Set<Int>?): String {
        if (alarmDays.isNullOrEmpty()) return "DAILY" // Or whatever your hardware expects
        // Example: "MON,TUE,WED"
        return alarmDays.mapNotNull { dayInt ->
            when (dayInt) {
                java.util.Calendar.MONDAY -> "MON"
                java.util.Calendar.TUESDAY -> "TUE"
                java.util.Calendar.WEDNESDAY -> "WED"
                java.util.Calendar.THURSDAY -> "THU"
                java.util.Calendar.FRIDAY -> "FRI"
                java.util.Calendar.SATURDAY -> "SAT"
                java.util.Calendar.SUNDAY -> "SUN"
                else -> null
            }
        }.joinToString(",")
    }
}
