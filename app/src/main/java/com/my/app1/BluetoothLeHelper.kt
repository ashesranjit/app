package com.my.app1

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid // Required for ScanFilter by Service UUID
import android.util.Log
import androidx.core.app.ActivityCompat
import java.nio.ByteBuffer 
import java.nio.ByteOrder 
import java.util.Calendar 
import java.util.UUID

// UUIDs for the NEW custom Medicine service and its characteristics
// These MUST match the UUIDs in your Arduino Sketch
private const val CUSTOM_MEDICINE_SERVICE_UUID_STRING = "19B10000-E8F2-537E-4F6C-D104768A1214"
private const val TIME_SYNC_CHAR_UUID_STRING = "19B10001-E8F2-537E-4F6C-D104768A1214"
private const val SCHEDULE_UPLOAD_CHAR_UUID_STRING = "19B10002-E8F2-537E-4F6C-D104768A1214"
private const val ALARM_TRIGGER_CHAR_UUID_STRING = "19B10003-E8F2-537E-4F6C-D104768A1214"

// Standard Bluetooth SIG UUIDs for Current Time Service (CTS) - Kept for reference or if still used for other devices
private const val CTS_SERVICE_UUID_STRING = "00001805-0000-1000-8000-00805f9b34fb"
private const val CTS_CURRENT_TIME_CHARACTERISTIC_UUID_STRING = "00002a2b-0000-1000-8000-00805f9b34fb"

@SuppressLint("MissingPermission") 
class BluetoothLeHelper(
    private val context: Context,
    private val onDeviceFound: (BluetoothDevice) -> Unit,
    private val onConnected: (BluetoothGatt) -> Unit,
    private val onDisconnected: () -> Unit,
    private val onDataSent: (Boolean) -> Unit, 
    private val onError: (String) -> Unit,
    private val shouldAutoConnectDevice: ((BluetoothDevice) -> Boolean)? = null
) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private var bluetoothGatt: BluetoothGatt? = null

    // Characteristics for the NEW custom service
    private var customTimeSyncCharacteristic: BluetoothGattCharacteristic? = null
    private var scheduleUploadCharacteristic: BluetoothGattCharacteristic? = null
    private var alarmTriggerCharacteristic: BluetoothGattCharacteristic? = null

    // Standard CTS characteristic (if you still want to support it for other devices or fallback)
    private var standardCurrentTimeCharacteristic: BluetoothGattCharacteristic? = null 

    private val handler = Handler(Looper.getMainLooper())
    private var scanning = false
    private var autoConnectionTriggeredInScanSession = false

    companion object {
        private const val SCAN_PERIOD: Long = 10000 
        private const val TAG = "BluetoothLeHelper"
        // Ensure this is accessible and defined if SettingsScreen relies on it as a default
        const val TARGET_DEVICE_ADDRESS = "34:94:54:28:22:B6" // Default/fallback MAC address

        // UUIDs for applications to reference (public)
        val APP_CUSTOM_MEDICINE_SERVICE_UUID: UUID = UUID.fromString(CUSTOM_MEDICINE_SERVICE_UUID_STRING)
        val APP_TIME_SYNC_CHAR_UUID: UUID = UUID.fromString(TIME_SYNC_CHAR_UUID_STRING)
        val APP_SCHEDULE_UPLOAD_CHAR_UUID: UUID = UUID.fromString(SCHEDULE_UPLOAD_CHAR_UUID_STRING)
        val APP_ALARM_TRIGGER_CHAR_UUID: UUID = UUID.fromString(ALARM_TRIGGER_CHAR_UUID_STRING)

        // Standard CTS UUIDs (public, if needed elsewhere)
        val SIG_CTS_SERVICE_UUID: UUID = UUID.fromString(CTS_SERVICE_UUID_STRING)
        val SIG_CTS_CURRENT_TIME_CHARACTERISTIC_UUID: UUID = UUID.fromString(CTS_CURRENT_TIME_CHARACTERISTIC_UUID_STRING)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            super.onScanResult(callbackType, result)
            Log.d(TAG, "Device found: ${result.device.name ?: "Unknown"} (${result.device.address})")
            onDeviceFound(result.device)

            if (!autoConnectionTriggeredInScanSession && shouldAutoConnectDevice?.invoke(result.device) == true) {
                autoConnectionTriggeredInScanSession = true
                Log.d(TAG, "Auto-connecting to device: ${result.device.address}")
                stopScan()
                connectToDevice(result.device)
            }
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            super.onBatchScanResults(results)
            for (result in results) {
                Log.d(TAG, "Device found (batch): ${result.device.name ?: "Unknown"} (${result.device.address})")
                onDeviceFound(result.device)
                if (!autoConnectionTriggeredInScanSession && shouldAutoConnectDevice?.invoke(result.device) == true) {
                    autoConnectionTriggeredInScanSession = true
                    Log.d(TAG, "Auto-connecting to device from batch: ${result.device.address}")
                    stopScan()
                    connectToDevice(result.device)
                    break 
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            super.onScanFailed(errorCode)
            Log.e(TAG, "Scan Failed: Code $errorCode")
            onError("Scan failed with error code: $errorCode")
            scanning = false
            autoConnectionTriggeredInScanSession = false
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val deviceAddress = gatt.device.address
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.d(TAG, "Successfully connected to $deviceAddress")
                    bluetoothGatt = gatt
                    Log.d(TAG, "Attempting to discover services...")
                    handler.post { bluetoothGatt?.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.d(TAG, "Successfully disconnected from $deviceAddress")
                    closeGattAndNotify()
                }
            } else {
                Log.w(TAG, "Connection failed with status: $status for $deviceAddress. Disconnecting...")
                onError("Connection failed with status: $status")
                closeGattAndNotify()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "Services discovered for ${gatt.device.address}")
                var atLeastOneExpectedCharFound = false

                val customMedicineService = gatt.getService(APP_CUSTOM_MEDICINE_SERVICE_UUID)
                if (customMedicineService != null) {
                    Log.i(TAG, "Custom Medicine Service found ($CUSTOM_MEDICINE_SERVICE_UUID_STRING).")
                    customTimeSyncCharacteristic = customMedicineService.getCharacteristic(APP_TIME_SYNC_CHAR_UUID)
                    if (customTimeSyncCharacteristic != null) {
                        Log.d(TAG, "Custom Time Sync characteristic found.")
                        atLeastOneExpectedCharFound = true
                    } else {
                        Log.w(TAG, "Custom Time Sync characteristic ($TIME_SYNC_CHAR_UUID_STRING) not found in custom service.")
                    }
                    scheduleUploadCharacteristic = customMedicineService.getCharacteristic(APP_SCHEDULE_UPLOAD_CHAR_UUID)
                    if (scheduleUploadCharacteristic != null) {
                        Log.d(TAG, "Schedule Upload characteristic found.")
                        atLeastOneExpectedCharFound = true
                    } else {
                        Log.w(TAG, "Schedule Upload characteristic ($SCHEDULE_UPLOAD_CHAR_UUID_STRING) not found in custom service.")
                    }
                    alarmTriggerCharacteristic = customMedicineService.getCharacteristic(APP_ALARM_TRIGGER_CHAR_UUID)
                    if (alarmTriggerCharacteristic != null) {
                        Log.d(TAG, "Alarm Trigger characteristic found.")
                        atLeastOneExpectedCharFound = true
                    } else {
                        Log.w(TAG, "Alarm Trigger characteristic ($ALARM_TRIGGER_CHAR_UUID_STRING) not found in custom service.")
                    }
                } else {
                    Log.w(TAG, "Custom Medicine Service ($CUSTOM_MEDICINE_SERVICE_UUID_STRING) not found on the device.")
                }

                val standardCtsService = gatt.getService(SIG_CTS_SERVICE_UUID)
                if (standardCtsService != null) {
                    standardCurrentTimeCharacteristic = standardCtsService.getCharacteristic(SIG_CTS_CURRENT_TIME_CHARACTERISTIC_UUID)
                    if (standardCurrentTimeCharacteristic != null) {
                        Log.d(TAG, "Standard Current Time characteristic (0x2A2B) found.")
                    } else {
                        Log.w(TAG, "Standard Current Time characteristic ($CTS_CURRENT_TIME_CHARACTERISTIC_UUID_STRING) not found in standard CTS service.")
                    }
                } else {
                    Log.w(TAG, "Standard Current Time Service ($CTS_SERVICE_UUID_STRING) not found on the device.")
                }

                if (!atLeastOneExpectedCharFound) {
                    Log.w(TAG, "None of the primary custom characteristics were found in the Custom Medicine Service.")
                }
                
                Log.d(TAG, "Service discovery finished. Notifying app of connection.")
                onConnected(gatt)

                if (customTimeSyncCharacteristic != null) {
                    Log.i(TAG, "Device connected and Custom Time Sync Characteristic found. Attempting automatic time sync.")
                    sendCurrentTimeToCustomCharacteristic()
                } else {
                    Log.w(TAG, "Custom Time Sync Characteristic not found, automatic time sync to custom char will not occur.")
                }

            } else {
                Log.w(TAG, "Service discovery failed with status $status for ${gatt.device.address}")
                onError("Service discovery failed with status: $status")
                closeGattAndNotify()
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            val charUuidString = characteristic.uuid.toString().lowercase()
            val handledCustomUuids = listOf(
                TIME_SYNC_CHAR_UUID_STRING.lowercase(),
                SCHEDULE_UPLOAD_CHAR_UUID_STRING.lowercase(),
                ALARM_TRIGGER_CHAR_UUID_STRING.lowercase()
            )
            val isCustomChar = charUuidString in handledCustomUuids
            val isStandardCtsChar = charUuidString == CTS_CURRENT_TIME_CHARACTERISTIC_UUID_STRING.lowercase()

            if (isCustomChar || isStandardCtsChar) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Log.d(TAG, "Data sent successfully to ${characteristic.uuid} on ${gatt.device.address}")
                    onDataSent(true)
                } else {
                    Log.e(TAG, "Failed to write characteristic ${characteristic.uuid}: $status for ${gatt.device.address}")
                    onError("Failed to send data to ${characteristic.uuid} with status: $status")
                    onDataSent(false)
                }
            } else {
                 Log.d(TAG, "onCharacteristicWrite for unhandled UUID: ${characteristic.uuid}")
            }
        }
    }

    fun hasPermissions(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                   ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED &&
                   ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) == PackageManager.PERMISSION_GRANTED &&
                   ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun startScan() {
        autoConnectionTriggeredInScanSession = false
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            onError("Bluetooth is not enabled or not available.")
            return
        }
        if (!hasPermissions()) {
            onError("Bluetooth permissions not granted.")
            return
        }
        if (scanning) {
            Log.d(TAG, "Scan already in progress.")
            return
        }
        val scanFilters: List<ScanFilter> = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(APP_CUSTOM_MEDICINE_SERVICE_UUID)).build()
        ) // Filter for your specific service UUID
        val scanSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        bluetoothAdapter.bluetoothLeScanner?.startScan(scanFilters, scanSettings, scanCallback)
        scanning = true
        Log.d(TAG, "BLE scan started for service ${APP_CUSTOM_MEDICINE_SERVICE_UUID}")
        handler.postDelayed({
            if (scanning) {
                stopScan()
                Log.d(TAG, "Scan timed out.")
                if (!autoConnectionTriggeredInScanSession) {
                     onError("Scan timed out. No suitable device found for auto-connection.")
                }
            }
        }, SCAN_PERIOD)
    }

    fun stopScan() {
        if (bluetoothAdapter == null || bluetoothAdapter.bluetoothLeScanner == null) {
            Log.w(TAG, "stopScan: Bluetooth adapter or LE scanner not available, cannot stop scan")
            return
        }
        if (scanning) {
            if (hasPermissions() || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) { 
                bluetoothAdapter.bluetoothLeScanner.stopScan(scanCallback)
                scanning = false
                Log.d(TAG, "BLE scan stopped.")
            } else {
                 Log.w(TAG, "stopScan: Missing scan permissions (API S+), cannot stop scan. This might be an issue.")
            }
        } else {
            Log.d(TAG, "Scan not in progress.")
        }
    }

    fun connectToDevice(device: BluetoothDevice) {
        if (!hasPermissions()) { 
            onError("Bluetooth connect permission not granted.")
            return
        }
        if (bluetoothAdapter == null) {
            onError("Bluetooth adapter not available.")
            return
        }
        if (scanning) {
            Log.d(TAG, "connectToDevice: Stopping active scan before connecting.")
            stopScan()
        }
        Log.d(TAG, "Attempting to connect to device: ${device.address}")
        bluetoothGatt = device.connectGatt(context, false, gattCallback) 
    }

    private fun writeToCharacteristic(characteristic: BluetoothGattCharacteristic?, data: ByteArray, charName: String) {
        if (bluetoothGatt == null) {
            onError("Not connected to any device for writing to $charName.")
            onDataSent(false)
            return
        }
        if (characteristic == null) {
            onError("$charName characteristic not found or not yet discovered.")
            onDataSent(false)
            return
        }
        if (!hasPermissions()) { 
             onError("Bluetooth connect permission not granted for sending data to $charName.")
             onDataSent(false)
             return
        }

        val properties = characteristic.properties
        if ((properties and BluetoothGattCharacteristic.PROPERTY_WRITE) == 0 &&
            (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) {
            onError("$charName characteristic does not support write operations. Ensure it is writable on the hardware.")
            onDataSent(false)
            return
        }

        val writeType = if ((properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val result = bluetoothGatt?.writeCharacteristic(characteristic, data, writeType)
            Log.d(TAG, "writeCharacteristic $charName (API 33+) result code: $result") 
            if (result != BluetoothGatt.GATT_SUCCESS ) { 
                 onError("Failed to initiate $charName write (API 33+). Status: $result")
                 onDataSent(false)
                 return 
            }
            if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE && result == BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "$charName write (NO_RESPONSE, API 33+) initiated and presumed successful.")
                onDataSent(true)
            }
        } else {
            characteristic.value = data
            characteristic.writeType = writeType
            @Suppress("DEPRECATION")
            val success = bluetoothGatt?.writeCharacteristic(characteristic) ?: false
            if (!success) {
                 onError("Failed to initiate $charName write (legacy). Call returned false.")
                 onDataSent(false)
            } else {
                Log.d(TAG, "$charName write initiated (legacy). Waiting for onCharacteristicWrite if not WRITE_NO_RESPONSE.")
                 if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
                     Log.d(TAG, "$charName write (NO_RESPONSE, legacy) initiated and presumed successful.")
                    onDataSent(true)
                }
            }
        }
    }

    fun sendScheduleDataToHardware(scheduleJson: String) {
        val data = scheduleJson.toByteArray(Charsets.UTF_8)
        writeToCharacteristic(scheduleUploadCharacteristic, data, "Schedule Upload")
    }

    fun sendAlarmTriggerToHardware(command: String) {
        val data = command.toByteArray(Charsets.UTF_8)
        writeToCharacteristic(alarmTriggerCharacteristic, data, "Alarm Trigger")
    }

    fun sendCurrentTimeToCustomCharacteristic() {
        if (customTimeSyncCharacteristic == null) {
            onError("Custom Time Sync Characteristic not available or not discovered.")
            return
        }
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1 
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val hours = calendar.get(Calendar.HOUR_OF_DAY)
        val minutes = calendar.get(Calendar.MINUTE)
        val seconds = calendar.get(Calendar.SECOND)
        val timeString = String.format("%04d-%02d-%02d %02d:%02d:%02d", year, month, day, hours, minutes, seconds)
        val data = timeString.toByteArray(Charsets.UTF_8)
        Log.d(TAG, "Sending Current Time to Custom Characteristic: $timeString")
        writeToCharacteristic(customTimeSyncCharacteristic, data, "Custom Time Sync")
    }
    
    fun sendCurrentTimeToStandardCharacteristic() {
        if (standardCurrentTimeCharacteristic == null) {
            onError("Standard Current Time Characteristic (0x2A2B) not available or not discovered.")
            return
        }
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val hours = calendar.get(Calendar.HOUR_OF_DAY)
        val minutes = calendar.get(Calendar.MINUTE)
        val seconds = calendar.get(Calendar.SECOND)
        var dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK) ; dayOfWeek = when (dayOfWeek) { Calendar.SUNDAY -> 7 else -> dayOfWeek - 1 }
        val fractions256 = 0 
        val adjustReasonManual = 0x01
        val currentTimeData = ByteArray(10)
        val buffer = ByteBuffer.wrap(currentTimeData).order(ByteOrder.LITTLE_ENDIAN) 
        buffer.putShort(year.toShort()); buffer.put(month.toByte()); buffer.put(day.toByte()); buffer.put(hours.toByte()); buffer.put(minutes.toByte()); buffer.put(seconds.toByte()); buffer.put(dayOfWeek.toByte()); buffer.put(fractions256.toByte()); buffer.put(adjustReasonManual.toByte())
        Log.d(TAG, "Sending Current Time to Standard Characteristic (0x2A2B): ${currentTimeData.joinToString { "%02X".format(it) }}")
        writeToCharacteristic(standardCurrentTimeCharacteristic, currentTimeData, "Standard Current Time (0x2A2B)")
    }

    fun disconnect() {
        closeGattAndNotify()
    }
    
    private fun closeGattAndNotify() {
        val gattToClose = bluetoothGatt
        bluetoothGatt = null 
        customTimeSyncCharacteristic = null
        scheduleUploadCharacteristic = null
        alarmTriggerCharacteristic = null
        standardCurrentTimeCharacteristic = null

        if (autoConnectionTriggeredInScanSession) {
            autoConnectionTriggeredInScanSession = false
            Log.d(TAG, "Resetting autoConnectionTriggeredInScanSession due to GATT closure.")
        }

        val callOnDisconnected = gattToClose != null || !scanning

        if (gattToClose != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                 Log.w(TAG, "Missing BLUETOOTH_CONNECT permission, cannot properly close GATT on API S+.")
            } else {
                 Log.d(TAG, "Closing GATT connection to ${gattToClose.device.address}.")
                 try {
                    gattToClose.disconnect()
                    gattToClose.close()
                 } catch (e: Exception) {
                    Log.e(TAG, "Exception during gatt close: ${e.message}")
                 }
            }
        } 
        if (callOnDisconnected) { 
            onDisconnected() 
        }
    }
}
