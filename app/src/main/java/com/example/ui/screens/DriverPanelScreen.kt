package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.LocalVehicleLogEntity
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.LocationHelper
import kotlinx.coroutines.launch

@Composable
fun DriverPanelScreen(
    profile: EmployeeProfile,
    vehicleLogs: List<LocalVehicleLogEntity>,
    vehicles: List<VehicleRecord>,
    schedules: List<DutySchedule>,
    onStartTrip: (String, String, Long, Double?, Double?) -> Unit,
    onEndTrip: (LocalVehicleLogEntity, Long, Double, String, String, Double?, Double?) -> Unit,
    onApproveOverride: (String, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val role = StaffRole.fromRaw(profile.role)

    val activeTrip = remember(vehicleLogs) { vehicleLogs.firstOrNull { it.status == VehicleLogStatus.OPEN.name } }
    val defaultVehicle = vehicles.firstOrNull()

    var vehicleReg by remember(defaultVehicle) { mutableStateOf(defaultVehicle?.registration ?: "DUBAI-12345") }
    var vehicleDetails by remember(defaultVehicle) { mutableStateOf(defaultVehicle?.modelDetails ?: "Toyota HiAce Crew Van") }
    var startKmInput by remember(defaultVehicle) { mutableStateOf((defaultVehicle?.currentOdometerKm ?: 45200L).toString()) }

    var endKmInput by remember(activeTrip) { mutableStateOf(((activeTrip?.startKm ?: 45200L) + 85L).toString()) }
    var fuelExpenseInput by remember { mutableStateOf("120.0") }
    var damageNotes by remember { mutableStateOf("") }
    var maintenanceNotes by remember { mutableStateOf("") }

    val totalKmLogged = remember(vehicleLogs) { vehicleLogs.sumOf { it.totalKm } }
    val totalFuelAed = remember(vehicleLogs) { vehicleLogs.sumOf { it.fuelExpenseAed } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Driver & Fleet Management", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "GPS trip shifts, odometer KM & fuel records (Offline-safe)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Total Distance",
                    value = "$totalKmLogged KM",
                    subtitle = "${vehicleLogs.size} trip record(s)",
                    icon = Icons.Default.DirectionsCar,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Fuel Expenses",
                    value = UaeTimeUtils.formatAed(totalFuelAed),
                    subtitle = vehicleReg,
                    icon = Icons.Default.LocalGasStation,
                    accentColor = JabGoldSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Start / End Driver Trip Card
        item {
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeTrip == null) {
                        Text("Start Driving Shift & Odometer", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = vehicleReg,
                                onValueChange = { vehicleReg = it },
                                label = { Text("Vehicle Reg") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("driver_vehicle_reg_input")
                            )
                            OutlinedTextField(
                                value = startKmInput,
                                onValueChange = { startKmInput = it },
                                label = { Text("Starting KM") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("driver_start_km_input")
                            )
                        }
                        OutlinedTextField(
                            value = vehicleDetails,
                            onValueChange = { vehicleDetails = it },
                            label = { Text("Vehicle Details") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val km = startKmInput.toLongOrNull() ?: 0L
                                scope.launch {
                                    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val gps = LocationHelper.captureCurrentGps(context, hasLoc)
                                    onStartTrip(
                                        vehicleReg,
                                        vehicleDetails,
                                        km,
                                        if (gps.available) gps.latitude else null,
                                        if (gps.available) gps.longitude else null
                                    )
                                }
                            },
                            enabled = vehicleReg.isNotBlank() && (startKmInput.toLongOrNull() ?: -1L) >= 0L,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("driver_start_trip_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start Driver Shift & Record KM")
                        }
                    } else {
                        Text("Active Trip — ${activeTrip.vehicleReg}", style = MaterialTheme.typography.titleMedium)
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${activeTrip.vehicleDetails} • Started at ${activeTrip.startKm} KM",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        val parsedEnd = endKmInput.toLongOrNull()
                        val odometerAnomaly = parsedEnd != null && parsedEnd < activeTrip.startKm
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = endKmInput,
                                onValueChange = { endKmInput = it },
                                label = { Text("Ending KM") },
                                isError = odometerAnomaly,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("driver_end_km_input")
                            )
                            OutlinedTextField(
                                value = fuelExpenseInput,
                                onValueChange = { fuelExpenseInput = it },
                                label = { Text("Fuel (AED)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (odometerAnomaly) {
                            Surface(color = StatusFailedBg, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = "Warning: Ending KM ($parsedEnd) is lower than Starting KM (${activeTrip.startKm}). Saving will flag this record for Admin verification.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusFailedRed,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else if (parsedEnd != null) {
                            Text(
                                text = "Calculated Total Distance: ${parsedEnd - activeTrip.startKm} KM",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        OutlinedTextField(
                            value = damageNotes,
                            onValueChange = { damageNotes = it },
                            label = { Text("Vehicle Damage / Inspection Notes (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = maintenanceNotes,
                            onValueChange = { maintenanceNotes = it },
                            label = { Text("Maintenance Alert (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                val endKm = endKmInput.toLongOrNull() ?: activeTrip.startKm
                                val fuel = fuelExpenseInput.toDoubleOrNull() ?: 0.0
                                scope.launch {
                                    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val gps = LocationHelper.captureCurrentGps(context, hasLoc)
                                    onEndTrip(
                                        activeTrip,
                                        endKm,
                                        fuel,
                                        damageNotes,
                                        maintenanceNotes,
                                        if (gps.available) gps.latitude else null,
                                        if (gps.available) gps.longitude else null
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("driver_end_trip_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("End Trip & Save Odometer")
                        }
                    }
                }
            }
        }

        // Daily Driving Schedule
        if (schedules.isNotEmpty()) {
            item {
                Text("Daily Driving Stops (${schedules.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(schedules.take(3), key = { "drv_${it.id}_${it.dutyDate}" }) { s ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${s.clientName} (${s.unitNumber})", style = MaterialTheme.typography.titleSmall)
                            Text("${s.propertyLocation} • ${s.startTime}–${s.endTime}", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Default.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Vehicle KM Logs History
        item {
            Text("Vehicle Kilometre Records (${vehicleLogs.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (vehicleLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Vehicle KM Records Yet",
                    message = "Start a driving shift above to log starting & ending odometer readings for DUBAI-12345."
                )
            }
        } else {
            items(vehicleLogs, key = { it.transactionId }) { log ->
                val flagged = log.odometerWarning && !log.overrideApproved
                ElevatedCard(shape = MaterialTheme.shapes.medium) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${log.vehicleReg} • ${log.dutyDate}", style = MaterialTheme.typography.titleSmall)
                            StatusPill(
                                label = if (flagged) "ODOMETER FLAGGED" else log.syncStatus,
                                containerColor = if (flagged) StatusFailedBg else StatusSyncedBg,
                                contentColor = if (flagged) StatusFailedRed else StatusSyncedGreen
                            )
                        }
                        Text(
                            "Start: ${log.startKm} KM  →  End: ${log.endKm?.toString() ?: "Active"} KM  |  Total: ${log.totalKm} KM",
                            style = MaterialTheme.typography.labelMedium
                        )
                        if (log.fuelExpenseAed > 0) {
                            Text("Fuel: ${UaeTimeUtils.formatAed(log.fuelExpenseAed)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (log.damageNotes.isNotBlank() || log.maintenanceNotes.isNotBlank()) {
                            Text(
                                "Notes: ${listOf(log.damageNotes, log.maintenanceNotes).filter { it.isNotBlank() }.joinToString(" | ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (flagged && role.isAdminRole) {
                            OutlinedButton(
                                onClick = { onApproveOverride(log.transactionId, log.totalKm) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Admin: Approve Odometer Correction")
                            }
                        }
                    }
                }
            }
        }
    }
}
