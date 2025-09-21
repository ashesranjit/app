package com.my.app1

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update // Required for .update

// Sealed interface for detailed connection state
sealed interface BleConnectionState {
    object Disconnected : BleConnectionState
    object Connecting : BleConnectionState
    data class Connected(val device: BluetoothDevice, val gatt: BluetoothGatt?) : BleConnectionState // Include device
    data class Error(val message: String) : BleConnectionState
}

@SuppressLint("MissingPermission") // Ensure you handle permissions correctly in your UI/Activity
class BluetoothViewModel(application: Application) : AndroidViewModel(application) {

    private var bleHelper: BluetoothLeHelper? = null

    // --- StateFlows to expose to the UI ---

    private val _connectionState = MutableStateFlow<BleConnectionState>(BleConnectionState.Disconnected)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _foundDevices = MutableStateFlow<List<BluetoothDevice>>(emptyList())
    val foundDevices: StateFlow<List<BluetoothDevice>> = _foundDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    // General status/log messages from BLE operations
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Helper to easily check if connected
    val isConnected: Boolean
        get() = _connectionState.value is BleConnectionState.Connected

    // To store the currently connected device details
    private var currentConnectedDevice: BluetoothDevice? = null
    // private var currentGatt: BluetoothGatt? = null // gatt is part of Connected state now

    // TODO: Add shouldAutoConnectDevice logic if needed, e.g., based on a saved MAC address from SharedPreferences
    // For now, it will be false.
    private val autoConnectMacAddress: String? = null // Placeholder, load from SharedPreferences if needed

    init {
        // Initialize bleHelper here
        bleHelper = BluetoothLeHelper(
            context = application.applicationContext,
            onDeviceFound = { device ->
                // Add to list only if not already present
                _foundDevices.update { currentList ->
                    if (currentList.none { it.address == device.address }) {
                        currentList + device
                    } else {
                        currentList
                    }
                }
            },
            onConnected = { gatt ->
                currentConnectedDevice = gatt.device
                // currentGatt = gatt // Store in state
                _connectionState.value = BleConnectionState.Connected(gatt.device, gatt)
                _statusMessage.value = "Connected to ${gatt.device.name ?: gatt.device.address}"
                // _foundDevices.value = emptyList() // Optional: Clear found devices list upon connection
                _isScanning.value = false // Typically stop scanning upon successful connection
            },
            onDisconnected = {
                val deviceName = currentConnectedDevice?.name ?: currentConnectedDevice?.address ?: "device"
                _connectionState.value = BleConnectionState.Disconnected
                _statusMessage.value = "Disconnected from $deviceName"
                currentConnectedDevice = null
                // currentGatt = null
            },
            onDataSent = { success ->
                _statusMessage.value = if (success) "Data sent successfully" else "Failed to send data"
            },
            onError = { errorMessage ->
                // If an error leads to disconnection, update state accordingly
                if (_connectionState.value !is BleConnectionState.Connected) { // Check if not already connected
                     _connectionState.value = BleConnectionState.Error(errorMessage)
                } else if (_connectionState.value is BleConnectionState.Connecting) { // If it was connecting
                    _connectionState.value = BleConnectionState.Error(errorMessage)
                }
                _statusMessage.value = "Error: $errorMessage"
                _isScanning.value = false // Stop scanning on error too
            },
            shouldAutoConnectDevice = { deviceToAutoConnect ->
                autoConnectMacAddress != null && deviceToAutoConnect.address == autoConnectMacAddress
            }
        )
    }

    // --- Public functions to be called from UI ---

    fun startBleScan() {
        if (bleHelper?.hasPermissions() == true) { // Corrected to use hasPermissions
            _foundDevices.value = emptyList() // Clear previous results
            _isScanning.value = true
            _statusMessage.value = "Scanning for devices..."
            bleHelper?.startScan()
        } else {
            _statusMessage.value = "Bluetooth permissions not granted."
            // TODO: Consider a way to request permissions from ViewModel or signal UI to do so
        }
    }

    fun stopBleScan() {
        if (bleHelper?.hasPermissions() == true) { // Corrected to use hasPermissions
            bleHelper?.stopScan()
            _isScanning.value = false
            _statusMessage.value = "Scan stopped."
        }
    }

    fun connectToDevice(device: BluetoothDevice) {
        if (bleHelper?.hasPermissions() == true) { // Corrected to use hasPermissions
            _connectionState.value = BleConnectionState.Connecting
            _statusMessage.value = "Connecting to ${device.name ?: device.address}..."
            bleHelper?.connectToDevice(device)
        } else {
            _statusMessage.value = "Bluetooth permissions not granted for connection."
        }
    }

    fun disconnectDevice() {
        bleHelper?.disconnect() // Simply call disconnect on the helper
        // The onDisconnected callback in bleHelper should handle other state updates.
        _connectionState.value = BleConnectionState.Disconnected
        _statusMessage.value = "Disconnecting..."
    }

    fun sendTimeSyncData() {
        val currentState = _connectionState.value
        if (currentState is BleConnectionState.Connected) { 
            bleHelper?.sendCurrentTimeToCustomCharacteristic() 
            _statusMessage.value = "Attempting to send time sync..."
        } else {
            _statusMessage.value = "Cannot send data: Not connected."
        }
    }

    fun sendScheduleData(scheduleJson: String) {
        val currentState = _connectionState.value
        if (currentState is BleConnectionState.Connected) {
            bleHelper?.sendScheduleDataToHardware(scheduleJson) 
            _statusMessage.value = "Attempting to send schedule..."
        } else {
            _statusMessage.value = "Cannot send data: Not connected."
        }
    }

    fun triggerAlarmOnDevice() {
        val currentState = _connectionState.value
        if (currentState is BleConnectionState.Connected) {
            bleHelper?.sendAlarmTriggerToHardware("TRIGGER") 
            _statusMessage.value = "Attempting to trigger alarm..."
        } else {
            _statusMessage.value = "Cannot send data: Not connected."
        }
    }
    
    // Call this to clear status messages from UI
    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    // Ensure proper cleanup when ViewModel is cleared
    override fun onCleared() {
        super.onCleared()
        bleHelper?.disconnect()
        _connectionState.value = BleConnectionState.Disconnected // Ensure state reflects this
        bleHelper = null // Release helper
        _statusMessage.value = "Bluetooth resources cleared."
    }
}
