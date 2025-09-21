package com.my.app1

import android.Manifest
import android.annotation.SuppressLint
// import android.app.Activity // Removed as it's no longer used
import android.bluetooth.BluetoothAdapter
// import android.bluetooth.BluetoothDevice // No longer directly used here
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
// import androidx.compose.material.icons.filled.ArrowBack // Replaced with AutoMirrored version
import androidx.compose.material.icons.automirrored.filled.ArrowBack // Added for RTL support
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
// import androidx.compose.runtime.mutableStateListOf // No longer needed for foundBleDevices here
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.my.app1.ui.theme.AppProjectTheme
import kotlinx.coroutines.launch
import java.util.Locale
import android.app.Activity // Keep for Preview, or handle preview differently

// --- SharedPreferences Keys and Constants ---
// internal const val KEY_SELECTED_BLUETOOTH_DEVICE_ADDRESS = "selectedBluetoothDeviceAddress" // Removed unused
internal const val KEY_TARGET_BLUETOOTH_MAC_ADDRESS = "target_ble_mac_address"
internal const val KEY_LOCATION_REMINDERS_ENABLED = "location_reminders_enabled"
internal const val KEY_GEOFENCE_RADIUS = "geofence_radius"
internal const val KEY_HOME_LATITUDE = "home_latitude"
internal const val KEY_HOME_LONGITUDE = "home_longitude"
internal const val DEFAULT_GEOFENCE_RADIUS_METERS = 100

private const val MY_APP_FIX_TAG = "MY_APP_FIX"

@SuppressLint("MissingPermission") // Permissions checked dynamically
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    sharedPreferences: SharedPreferences,
    locationHelper: LocationHelper,
    bluetoothViewModel: BluetoothViewModel, // Changed: Now a required parameter
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val bluetoothManager = remember { context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager? }
    val classicBluetoothAdapter = remember { bluetoothManager?.adapter }
    var isClassicBluetoothEnabled by remember { mutableStateOf(classicBluetoothAdapter?.isEnabled == true) }

    val bleConnectionState by bluetoothViewModel.connectionState.collectAsState()
    val bleStatusMessageFromVM by bluetoothViewModel.statusMessage.collectAsState()

    var targetBleDeviceMac by remember {
        mutableStateOf(sharedPreferences.getString(KEY_TARGET_BLUETOOTH_MAC_ADDRESS, BluetoothLeHelper.TARGET_DEVICE_ADDRESS))
    }

    var btConnectPermissionGranted by remember { mutableStateOf(false) }
    var btScanPermissionGranted by remember { mutableStateOf(false) }
    var fineLocationPermissionGranted by remember { mutableStateOf(false) }

    var homeLocationStatus by remember { mutableStateOf("Home location not set") }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var locationBasedRemindersEnabled by remember {
        mutableStateOf(sharedPreferences.getBoolean(KEY_LOCATION_REMINDERS_ENABLED, false))
    }
    var geofenceRadiusInput by remember {
        mutableStateOf(sharedPreferences.getInt(KEY_GEOFENCE_RADIUS, DEFAULT_GEOFENCE_RADIUS_METERS).toString())
    }

    fun updateAllPermissionsState() {
        fineLocationPermissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btConnectPermissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            btScanPermissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            btConnectPermissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
            btScanPermissionGranted = fineLocationPermissionGranted &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    LaunchedEffect(Unit) {
        updateAllPermissionsState()
        isClassicBluetoothEnabled = classicBluetoothAdapter?.isEnabled == true

        val savedLat = sharedPreferences.getFloat(KEY_HOME_LATITUDE, -1f)
        val savedLng = sharedPreferences.getFloat(KEY_HOME_LONGITUDE, -1f)
        if (savedLat != -1f && savedLng != -1f) {
            locationHelper.getAddressFromCoordinates(savedLat.toDouble(), savedLng.toDouble()) { address ->
                val coordsStr = String.format(Locale.US, "Coords: %.4f, %.4f", savedLat, savedLng)
                homeLocationStatus = if (!address.isNullOrBlank()) "$coordsStr\nAddress: $address" else coordsStr
            }
        }
    }

    val enableClassicBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = {
            isClassicBluetoothEnabled = classicBluetoothAdapter?.isEnabled == true
        }
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { permissionsResult ->
            updateAllPermissionsState()
            var allGranted = true
            permissionsResult.entries.forEach { entry ->
                Log.d(MY_APP_FIX_TAG, "Permission: ${entry.key}, Granted: ${entry.value}")
                if (!entry.value) allGranted = false
            }
            if (allGranted) {
                Toast.makeText(context, "All necessary permissions granted.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Some permissions were denied. Features may be limited.", Toast.LENGTH_LONG).show()
            }
        }
    )

    fun requestNeededPermissions() {
        val permissionsToRequest = mutableListOf<String>()
        if (!fineLocationPermissionGranted) permissionsToRequest.add(Manifest.permission.ACCESS_FINE_LOCATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!btConnectPermissionGranted) permissionsToRequest.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (!btScanPermissionGranted) permissionsToRequest.add(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.BLUETOOTH)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.BLUETOOTH_ADMIN)
            }
        }

        if (permissionsToRequest.isNotEmpty()) {
            Log.d(MY_APP_FIX_TAG, "Requesting permissions: ${permissionsToRequest.joinToString()}")
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            Toast.makeText(context, "All necessary permissions seem to be granted.", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            Log.d(MY_APP_FIX_TAG, "SettingsScreen onDispose.")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Text("Home Location", style = MaterialTheme.typography.headlineSmall) }
            item { Text(homeLocationStatus, style = MaterialTheme.typography.bodyMedium) }
            item {
                Button(
                    onClick = {
                        if (!fineLocationPermissionGranted) {
                            requestNeededPermissions()
                            Toast.makeText(context, "Location permission needed to fetch current location.", Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        isFetchingLocation = true
                        homeLocationStatus = "Fetching current location..."
                        locationHelper.getCurrentLocation(
                            onSuccess = { lat, lon ->
                                isFetchingLocation = false
                                sharedPreferences.edit()
                                    .putFloat(KEY_HOME_LATITUDE, lat.toFloat())
                                    .putFloat(KEY_HOME_LONGITUDE, lon.toFloat())
                                    .apply()
                                locationHelper.getAddressFromCoordinates(lat, lon) { address ->
                                    val coordsStr = String.format(Locale.US, "Coords: %.4f, %.4f", lat, lon)
                                    homeLocationStatus = if (!address.isNullOrBlank()) "$coordsStr\nAddress: $address" else coordsStr
                                }
                                Toast.makeText(context, "Home location updated!", Toast.LENGTH_SHORT).show()
                            },
                            onError = { errorMsg ->
                                isFetchingLocation = false
                                homeLocationStatus = "Error: $errorMsg"
                                Toast.makeText(context, "Error fetching location: $errorMsg", Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    enabled = !isFetchingLocation,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if(isFetchingLocation) "Fetching..." else "Set/Update Home Location") }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable Location-Based Reminders", modifier = Modifier.weight(1f))
                    Switch(
                        checked = locationBasedRemindersEnabled,
                        onCheckedChange = { isEnabled ->
                            locationBasedRemindersEnabled = isEnabled
                            scope.launch {
                                sharedPreferences.edit().putBoolean(KEY_LOCATION_REMINDERS_ENABLED, isEnabled).apply()
                                if (isEnabled) {
                                    Toast.makeText(context, "Location reminders enabled. Geofence TBD.", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Location reminders disabled.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                }
            }
            if (locationBasedRemindersEnabled) {
                item {
                    OutlinedTextField(
                        value = geofenceRadiusInput,
                        onValueChange = { newValue: String ->
                            if (newValue.all { it.isDigit() }) {
                                geofenceRadiusInput = newValue
                                val radiusInt = newValue.toIntOrNull()
                                if (radiusInt != null && radiusInt > 0) {
                                    scope.launch {
                                        sharedPreferences.edit().putInt(KEY_GEOFENCE_RADIUS, radiusInt).apply()
                                    }
                                } else {
                                    Toast.makeText(context, "Radius must be a positive number.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        label = { Text("Geofence Radius (meters)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            item { Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp)) }

            item { Text("General Bluetooth", style = MaterialTheme.typography.headlineSmall) }
            item {
                if (classicBluetoothAdapter == null) {
                    Text("Bluetooth not supported on this device.")
                } else {
                    Button(onClick = { requestNeededPermissions() }) { Text("Request/Update Permissions") }
                    Spacer(Modifier.height(8.dp))
                    if (!isClassicBluetoothEnabled) {
                        Button(onClick = {
                            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                            enableClassicBluetoothLauncher.launch(enableBtIntent)
                        }) { Text("Enable Bluetooth Adapter") }
                    } else {
                        Text("Bluetooth Adapter is ON", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp)) }

            item { Text("BLE Device (Medicine Reminder)", style = MaterialTheme.typography.headlineSmall) }
            item {
                OutlinedTextField(
                    value = targetBleDeviceMac ?: "",
                    onValueChange = { newText: String ->
                        val updatedMac = newText.uppercase(Locale.ROOT)
                        targetBleDeviceMac = updatedMac
                        sharedPreferences.edit().putString(KEY_TARGET_BLUETOOTH_MAC_ADDRESS, updatedMac).apply()
                        if (bleConnectionState is BleConnectionState.Connected) {
                           val currentDevice = (bleConnectionState as BleConnectionState.Connected).device
                           if(currentDevice.address != updatedMac) {
                               bluetoothViewModel.disconnectDevice()
                               Toast.makeText(context, "Target MAC changed. Disconnected previous device.", Toast.LENGTH_SHORT).show()
                           }
                        }
                        else if (bleConnectionState is BleConnectionState.Connecting) {
                            bluetoothViewModel.disconnectDevice()
                            Toast.makeText(context, "Target MAC changed during connection. Attempt cancelled.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    label = { Text("Target BLE Device MAC Address") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
            item {
                val connectButtonText = when (val state = bleConnectionState) {
                    is BleConnectionState.Connected -> "Connected: ${state.device.name ?: state.device.address}"
                    is BleConnectionState.Connecting -> "Connecting..."
                    else -> "Connect to Target BLE"
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (!isClassicBluetoothEnabled) {
                                Toast.makeText(context, "Bluetooth Adapter is OFF.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (!btConnectPermissionGranted || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !btScanPermissionGranted) ) {
                                Toast.makeText(context, "Required Bluetooth permissions not granted.", Toast.LENGTH_LONG).show()
                                requestNeededPermissions()
                                return@Button
                            }
                            if (targetBleDeviceMac.isNullOrBlank()) {
                                Toast.makeText(context, "Target MAC Address is empty", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (BluetoothAdapter.checkBluetoothAddress(targetBleDeviceMac!!)) {
                                 val targetDevice = classicBluetoothAdapter?.getRemoteDevice(targetBleDeviceMac!!)
                                 if (targetDevice != null) {
                                     bluetoothViewModel.connectToDevice(targetDevice)
                                 } else {
                                     Toast.makeText(context, "Failed to get remote device instance for MAC.", Toast.LENGTH_SHORT).show()
                                 }
                            } else {
                                Toast.makeText(context, "Invalid Target MAC Address format", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = !targetBleDeviceMac.isNullOrBlank() && (bleConnectionState is BleConnectionState.Disconnected || bleConnectionState is BleConnectionState.Error)
                    ) { Text(connectButtonText) }

                    Button(
                        onClick = { bluetoothViewModel.disconnectDevice() },
                        enabled = bleConnectionState is BleConnectionState.Connected || bleConnectionState is BleConnectionState.Connecting
                    ) { Text("Disconnect BLE") }
                }
            }
            item {
                val statusText = when (val state = bleConnectionState) {
                    is BleConnectionState.Connected -> "Status: Connected to ${state.device.name ?: state.device.address}"
                    is BleConnectionState.Connecting -> "Status: Connecting..."
                    is BleConnectionState.Disconnected -> "Status: Disconnected"
                    is BleConnectionState.Error -> "Status: Error: ${state.message}"
                }
                Text(statusText, style = MaterialTheme.typography.bodySmall)
                bleStatusMessageFromVM?.let { msg ->
                    Text("Detail: $msg", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { bluetoothViewModel.clearStatusMessage() }) {Text("Clear Detail")}
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    AppProjectTheme {
        val context = LocalContext.current
        val dummySharedPreferences = remember {
            context.getSharedPreferences("preview_prefs", Context.MODE_PRIVATE)
        }
        val dummyLocationHelper = remember { LocationHelper(context) }

        SettingsScreen(
            sharedPreferences = dummySharedPreferences,
            locationHelper = dummyLocationHelper,
            bluetoothViewModel = viewModel(), // Pass ViewModel for Preview
            onNavigateBack = {}
        )
    }
}
