package com.my.app1

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
// import androidx.compose.foundation.rememberScrollState // No longer needed for MedicineManagementScreen's main column
// import androidx.compose.foundation.verticalScroll     // No longer needed for MedicineManagementScreen's main column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.my.app1.ui.theme.AppProjectTheme
import kotlinx.coroutines.launch
import java.util.*
// Add import for BluetoothViewModel if it's in a different package
// import com.my.app1.BluetoothViewModel // Assuming it's in the same package based on SettingsScreen

// --- Constants ---
const val MEDICINE_ALARM_CHANNEL_ID = "MEDICINE_ALARM_CHANNEL"
const val MEDICINE_ALARM_CHANNEL_NAME = "Medicine Reminders"

// --- Data Entity ---
@Entity(tableName = "medicines")
@TypeConverters(Converters::class)
data class Medicine(
    @PrimaryKey val id: UUID = UUID.randomUUID(),
    val name: String,
    val dosage: String,
    val alarmTimes: List<String> = emptyList(),
    val duration: String,
    val notes: String? = null,
    val inventoryCount: Int,
    var remainingCount: Int,
    val alarmDays: Set<Int>? = null // null means daily
)

// --- Main Activity ---
class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        enableEdgeToEdge()

        setContent {
            AppProjectTheme {
                val navController = rememberNavController()
                val context = LocalContext.current
                val medicineViewModel: MedicineViewModel = viewModel(
                    factory = MedicineViewModelFactory(context.applicationContext as Application)
                )
                val bluetoothViewModel: BluetoothViewModel = viewModel() // Hoisted ViewModel
                val sharedPreferences = remember {
                    context.getSharedPreferences("com.my.app1.PREFS", Context.MODE_PRIVATE)
                }
                val locationHelper = remember { LocationHelper(context) }

                NavHost(navController = navController, startDestination = "home") {
                    composable("home") {
                        AppHomeScreen(
                            medicineViewModel = medicineViewModel,
                            onNavigateToMedicineManagement = { navController.navigate("management") },
                            onNavigateToSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("management") {
                        MedicineManagementScreen(
                            activity = this@MainActivity,
                            medicineViewModel = medicineViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            sharedPreferences = sharedPreferences,
                            locationHelper = locationHelper,
                            bluetoothViewModel = bluetoothViewModel, // Pass the hoisted ViewModel
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(MEDICINE_ALARM_CHANNEL_ID, MEDICINE_ALARM_CHANNEL_NAME, importance).apply {
                description = "Channel for medicine reminder alarms"
                enableVibration(true)
                val audioAttributes = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build()
                setSound(Settings.System.DEFAULT_ALARM_ALERT_URI, audioAttributes)
            }
            val notificationManager: NotificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
}

// --- Screens and Composables ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppHomeScreen(
    modifier: Modifier = Modifier,
    medicineViewModel: MedicineViewModel,
    onNavigateToMedicineManagement: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val medicines by medicineViewModel.medicines.collectAsState()

    Scaffold(
        modifier = modifier,
        topBar = { CenterAlignedTopAppBar(title = { Text("Medicine Reminder") }) }
    ) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "Welcome!", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 16.dp))
            Text(text = "Your Current Medicines:", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            if (medicines.isEmpty()) {
                Text(text = "No medicines added yet.", modifier = Modifier.padding(bottom = 16.dp))
            } else {
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(medicines, key = { it.id }) { medicine ->
                        HomeScreenMedicineListItem(medicine = medicine)
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onNavigateToMedicineManagement, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("Manage Medicines")
            }
            Button(onClick = onNavigateToSettings, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("Settings")
            }
        }
    }
}

@Composable
fun HomeScreenMedicineListItem(medicine: Medicine) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = medicine.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = "D: ${medicine.dosage}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (medicine.alarmTimes.isNotEmpty()) {
                Text(
                    text = "A: ${medicine.alarmTimes.first()} (${formatAlarmDays(medicine.alarmDays)})",
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineManagementScreen(
    modifier: Modifier = Modifier,
    activity: Activity,
    medicineViewModel: MedicineViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    val medicines by medicineViewModel.medicines.collectAsState()
    var medicineToEdit by remember { mutableStateOf<Medicine?>(null) }
    var showExactAlarmPermissionDialog by remember { mutableStateOf(false) }
    val alarmManager = remember { context.getSystemService(Context.ALARM_SERVICE) as AlarmManager }

    val scope = rememberCoroutineScope()
    var showDeleteConfirmationDialogFor by remember { mutableStateOf<Medicine?>(null) }

    LaunchedEffect(key1 = Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                // Consider prompting user or guiding them to settings if SCHEDULE_EXACT_ALARM is not granted and canScheduleExactAlarms is false.
            }
        }
        // Simplified POST_NOTIFICATIONS check, actual launching removed for brevity in this step
    }
    
    if (showExactAlarmPermissionDialog) { 
        AlertDialog(
            onDismissRequest = { showExactAlarmPermissionDialog = false },
            title = { Text("Exact Alarm Permission Needed") },
            text = { Text("To ensure timely medicine reminders, this app needs permission to schedule exact alarms. Please grant this permission in the app settings.") },
            confirmButton = {
                TextButton(onClick = {
                    showExactAlarmPermissionDialog = false
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = android.net.Uri.fromParts("package", context.packageName, null)
                        context.startActivity(this)
                    }
                }) { Text("Open Settings") }
            },
            dismissButton = { TextButton(onClick = { showExactAlarmPermissionDialog = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Medicine Management") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = onNavigateToSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") } }
            )
        },
        modifier = modifier // Pass the original modifier to the Scaffold
    ) { localInnerPadding ->
        LazyColumn( // The entire screen content is now in a LazyColumn
            modifier = Modifier
                .padding(localInnerPadding) // Apply Scaffold's padding first
                .fillMaxSize()             // Then, fill the available space
                .padding(horizontal = 16.dp), // Apply horizontal padding for content
            verticalArrangement = Arrangement.spacedBy(8.dp) // Consistent spacing between items
        ) {
            // Item 1: The Add/Edit Form
            item {
                AddMedicineForm(
                    modifier = Modifier.padding(top = 16.dp), // Add some top padding for the form
                    initialMedicine = medicineToEdit,
                    alarmManager = alarmManager,
                    promptForExactAlarmPermission = { showExactAlarmPermissionDialog = true },
                    onAddMedicine = { medicine ->
                        scope.launch {
                            medicineViewModel.addMedicine(medicine).join()
                            Toast.makeText(context, "Medicine Added: ${medicine.name}", Toast.LENGTH_SHORT).show()
                            medicineToEdit = null
                            onNavigateBack()
                        }
                    },
                    onUpdateMedicine = { medicine ->
                        scope.launch {
                            medicineViewModel.updateMedicineDetails(medicine).join()
                            Toast.makeText(context, "Medicine Updated: ${medicine.name}", Toast.LENGTH_SHORT).show()
                            medicineToEdit = null
                        }
                    },
                    onFormClose = { medicineToEdit = null }
                )
            }

            // Item 2: Divider and Title for the list
            item {
                Spacer(modifier = Modifier.height(8.dp)) // Adjusted spacer
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))
                Text("My Medicines", style = MaterialTheme.typography.headlineSmall)
            }

            // Items 3+: The list of medicines
            if (medicines.isEmpty()) {
                item {
                    Text(
                        "No medicines added yet. Add one using the form above.",
                        modifier = Modifier.padding(vertical = 16.dp) // Padding for the empty message
                    )
                }
            } else {
                items(medicines, key = { it.id }) { medicine ->
                    MedicineListItem(
                        medicine = medicine,
                        onTakeDose = { med -> medicineViewModel.takeDose(med) },
                        onDeleteMedicine = { med -> showDeleteConfirmationDialogFor = med },
                        onEditMedicine = { med -> medicineToEdit = med }
                    )
                }
            }
            
            // Spacer at the bottom for scroll padding
            item { 
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmationDialogFor != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmationDialogFor = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to delete '${showDeleteConfirmationDialogFor?.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            showDeleteConfirmationDialogFor?.let { medicineToDelete ->
                                medicineViewModel.deleteMedicine(medicineToDelete).join()
                                Toast.makeText(context, "'${medicineToDelete.name}' deleted.", Toast.LENGTH_SHORT).show()
                            }
                            showDeleteConfirmationDialogFor = null
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmationDialogFor = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddMedicineForm(
    modifier: Modifier = Modifier,
    initialMedicine: Medicine?,
    alarmManager: AlarmManager, 
    promptForExactAlarmPermission: () -> Unit, 
    onAddMedicine: (Medicine) -> Unit,
    onUpdateMedicine: (Medicine) -> Unit,
    onFormClose: () -> Unit
) {
    var name by remember(initialMedicine) { mutableStateOf(initialMedicine?.name ?: "") }
    var dosage by remember(initialMedicine) { mutableStateOf(initialMedicine?.dosage ?: "") }
    val alarmTimesList = remember(initialMedicine) { mutableStateListOf(*(initialMedicine?.alarmTimes?.sorted()?.toTypedArray() ?: emptyArray())) }
    var duration by remember(initialMedicine) { mutableStateOf(initialMedicine?.duration ?: "") }
    var notes by remember(initialMedicine) { mutableStateOf(initialMedicine?.notes ?: "") }
    var inventoryCountText by remember(initialMedicine) { mutableStateOf(initialMedicine?.inventoryCount?.toString() ?: "") }
    
    var isCustomDaySelection by remember(initialMedicine) {
        mutableStateOf(initialMedicine?.alarmDays?.isNotEmpty() ?: false)
    }
    var selectedDays by remember(initialMedicine) { 
        mutableStateOf(initialMedicine?.alarmDays ?: emptySet())
    }
    if (!isCustomDaySelection && selectedDays.isNotEmpty()){ 
        selectedDays = emptySet()
    }

    var showTimePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current

    var optionalDetailsExpanded by remember(initialMedicine) {
        mutableStateOf(
            initialMedicine?.duration?.isNotBlank() == true ||
            (initialMedicine?.inventoryCount ?: 0) != 0 || 
            initialMedicine?.notes?.isNotBlank() == true
        )
    }

    val timePickerDialog = TimePickerDialog(
        context,
        { _, hourOfDay, minute ->
            val newTime = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute)
            if (!alarmTimesList.contains(newTime)) {
                alarmTimesList.add(newTime)
                alarmTimesList.sort() 
            }
            showTimePicker = false 
        },
        Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        Calendar.getInstance().get(Calendar.MINUTE),
        true 
    )

    if (showTimePicker) {
        DisposableEffect(Unit) { 
            timePickerDialog.show()
            onDispose {
                if (timePickerDialog.isShowing) {
                    timePickerDialog.dismiss() 
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (initialMedicine == null) "Add New Medicine" else "Edit Medicine: ${initialMedicine.name}",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Medicine Name*") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = name.isBlank() && (initialMedicine != null || dosage.isNotBlank() || alarmTimesList.isNotEmpty()) 
        )

        OutlinedTextField(
            value = dosage,
            onValueChange = { dosage = it },
            label = { Text("Dosage (e.g., 1 pill, 10mg)*") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = dosage.isBlank() && (initialMedicine != null || name.isNotBlank() || alarmTimesList.isNotEmpty())
        )

        Text("Alarm Times*:", style = MaterialTheme.typography.titleMedium)
        if (alarmTimesList.isEmpty()) {
            Text("No alarm times set. Please add at least one.", style = MaterialTheme.typography.bodySmall, color = if(name.isNotBlank() || dosage.isNotBlank()) MaterialTheme.colorScheme.error else LocalContentColor.current)
        } else {
            FlowRow(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
                alarmTimesList.forEach { time ->
                    InputChip(
                        selected = false,
                        onClick = { /* Chips are not meant to be selected in this context */ },
                        label = { Text(time) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove time $time",
                                modifier = Modifier.size(18.dp).clickable { alarmTimesList.remove(time) }
                            )
                        }
                    )
                }
            }
        }
        OutlinedButton(
            onClick = { showTimePicker = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.AddAlarm, contentDescription = "Add Alarm Time Icon", modifier = Modifier.padding(end = 4.dp))
            Text("Add Alarm Time")
        }

        Text("Alarm Frequency:", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            FilterChip(
                selected = !isCustomDaySelection,
                onClick = {
                    isCustomDaySelection = false
                    selectedDays = emptySet() 
                },
                label = { Text("Daily") }
            )
            FilterChip(
                selected = isCustomDaySelection,
                onClick = { isCustomDaySelection = true },
                label = { Text("Custom") }
            )
        }

        AnimatedVisibility(visible = isCustomDaySelection) {
            Column {
                Text(
                    "Select Custom Alarm Days:",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 4.dp) 
                )
                DaySelector(
                    selectedDays = selectedDays,
                    onDaySelected = { day, isSelected ->
                        if (isSelected) {
                            selectedDays = selectedDays + day
                        } else {
                            selectedDays = selectedDays - day
                        }
                    }
                )
            }
        }
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { optionalDetailsExpanded = !optionalDetailsExpanded }
                .padding(vertical = 8.dp), 
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween 
        ) {
            Text(
                "Optional Details (Duration, Inventory, Notes)",
                style = MaterialTheme.typography.titleMedium
            )
            Icon(
                imageVector = if (optionalDetailsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (optionalDetailsExpanded) "Collapse optional details" else "Expand optional details"
            )
        }

        AnimatedVisibility(visible = optionalDetailsExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { 
                OutlinedTextField(
                    value = duration,
                    onValueChange = { duration = it },
                    label = { Text("Duration (e.g., 7 days, 1 month)") }, 
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = inventoryCountText,
                    onValueChange = { inventoryCountText = it },
                    label = { Text("Initial Inventory Count") }, 
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                OutlinedTextField(
                    value = notes ?: "",
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (initialMedicine != null) {
                TextButton(onClick = onFormClose, modifier = Modifier.padding(end = 8.dp)) {
                    Text("Cancel")
                }
            }
            Button(
                onClick = {
                    val finalInventory = inventoryCountText.toIntOrNull() ?: 0
                    if (name.isBlank() || dosage.isBlank() || alarmTimesList.isEmpty()) {
                        Toast.makeText(context, "Please fill required fields: Name, Dosage, and at least one Alarm Time.", Toast.LENGTH_LONG).show()
                        return@Button
                    }
                    val newRemainingCount = if (initialMedicine == null) {
                        finalInventory
                    } else {
                        val inventoryChange = finalInventory - initialMedicine.inventoryCount
                        (initialMedicine.remainingCount + inventoryChange).coerceAtLeast(0)
                    }
                    
                    val finalAlarmDays = if (!isCustomDaySelection) {
                        null 
                    } else {
                        if (selectedDays.isEmpty()) null else selectedDays 
                    }

                    val medicineData = Medicine(
                        id = initialMedicine?.id ?: UUID.randomUUID(),
                        name = name,
                        dosage = dosage,
                        alarmTimes = alarmTimesList.sorted(),
                        duration = duration, 
                        notes = notes?.takeIf { it.isNotBlank() },
                        inventoryCount = finalInventory, 
                        remainingCount = newRemainingCount,
                        alarmDays = finalAlarmDays
                    )
                    if (initialMedicine == null) {
                        onAddMedicine(medicineData)
                    } else {
                        onUpdateMedicine(medicineData)
                    }
                }
            ) {
                Text(if (initialMedicine == null) "Add Medicine" else "Update Medicine")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DaySelector(selectedDays: Set<Int>, onDaySelected: (Int, Boolean) -> Unit) { 
    val daysOfWeek = remember {
        listOf(
            "Mon" to Calendar.MONDAY,
            "Tue" to Calendar.TUESDAY,
            "Wed" to Calendar.WEDNESDAY,
            "Thu" to Calendar.THURSDAY,
            "Fri" to Calendar.FRIDAY,
            "Sat" to Calendar.SATURDAY,
            "Sun" to Calendar.SUNDAY
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp) 
    ) {
        daysOfWeek.forEach { (dayName, dayConstant) ->
            val isSelected = selectedDays.contains(dayConstant)
            FilterChip(
                selected = isSelected,
                onClick = { onDaySelected(dayConstant, !isSelected) },
                label = { Text(dayName, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

// MedicineList Composable is now integrated into MedicineManagementScreen's LazyColumn
// The MedicineListItem Composable remains as it was defined before.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineListItem(
    medicine: Medicine,
    onTakeDose: (Medicine) -> Unit,
    onDeleteMedicine: (Medicine) -> Unit,
    onEditMedicine: (Medicine) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = medicine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row { 
                    IconButton(onClick = { onEditMedicine(medicine) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit ${medicine.name}")
                    }
                    IconButton(onClick = { onDeleteMedicine(medicine) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete ${medicine.name}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text("Dosage: ${medicine.dosage}", style = MaterialTheme.typography.bodyMedium)
            if (medicine.alarmTimes.isNotEmpty()) {
                Text("Alarms: ${medicine.alarmTimes.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            Text("Frequency: ${formatAlarmDays(medicine.alarmDays)}", style = MaterialTheme.typography.bodySmall)
            if (medicine.duration.isNotBlank()){
                 Text("Duration: ${medicine.duration}", style = MaterialTheme.typography.bodySmall)
            }
            Text("Inventory: ${medicine.remainingCount} / ${medicine.inventoryCount}", style = MaterialTheme.typography.bodySmall)
            if (!medicine.notes.isNullOrBlank()) {
                Text("Notes: ${medicine.notes}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onTakeDose(medicine) },
                enabled = medicine.remainingCount > 0,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (medicine.remainingCount > 0) "Take Dose (Remaining: ${medicine.remainingCount})" else "No Doses Left")
            }
        }
    }
}

// --- Helper Functions ---
@Composable
fun formatAlarmDays(alarmDays: Set<Int>?): String {
    if (alarmDays.isNullOrEmpty()) return "Daily" 
    val dayMap = listOf(
        Calendar.MONDAY to "Mon", Calendar.TUESDAY to "Tue", Calendar.WEDNESDAY to "Wed",
        Calendar.THURSDAY to "Thu", Calendar.FRIDAY to "Fri", Calendar.SATURDAY to "Sat", Calendar.SUNDAY to "Sun"
    )
    return alarmDays.mapNotNull { dayInt -> dayMap.firstOrNull { it.first == dayInt }?.second }.joinToString(", ").ifEmpty { "Daily" }
}
