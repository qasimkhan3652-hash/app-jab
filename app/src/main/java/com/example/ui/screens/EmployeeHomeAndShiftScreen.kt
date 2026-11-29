package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.LocalShiftEntity
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.ui.JabSettingsState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SwipeShiftControl
import com.example.ui.theme.*
import com.example.util.LocationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EmployeeHomeAndShiftScreen(
    profile: EmployeeProfile,
    shifts: List<LocalShiftEntity>,
    schedules: List<DutySchedule>,
    payslips: List<PayslipRecord>,
    announcements: List<Announcement>,
    settings: JabSettingsState,
    onStartShift: (DutySchedule?, String, String, String, Double, Double, Double, String, Boolean) -> Unit,
    onEndShift: (LocalShiftEntity, Double, Double, Double, Boolean) -> Unit,
    onNavigateToPayroll: () -> Unit,
    onNavigateToSchedules: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeShift = remember(shifts, profile.userId) {
        shifts.firstOrNull {
            it.userId == profile.userId &&
                it.endTimeMillis == null &&
                it.status != ShiftStatus.ABSENT.name
        }
    }
    val todaySchedule = remember(schedules) {
        val today = UaeTimeUtils.todayIso()
        schedules.firstOrNull { it.dutyDate == today && it.status != ScheduleStatus.CANCELLED.name }
            ?: schedules.firstOrNull { it.status != ScheduleStatus.CANCELLED.name }
    }

    var clientInput by remember(todaySchedule) { mutableStateOf(todaySchedule?.clientName ?: "Emaar Hospitality Residences") }
    var locationInput by remember(todaySchedule) { mutableStateOf(todaySchedule?.propertyLocation ?: "Dubai Marina, UAE") }
    var unitInput by remember(todaySchedule) { mutableStateOf(todaySchedule?.unitNumber ?: "Apt 1402") }

    var isCapturingGps by remember { mutableStateOf(false) }
    var lastGpsSummary by remember { mutableStateOf("Swipe a control below to capture GPS & timestamp") }
    var pendingGeofenceWarningDialog by remember { mutableStateOf<String?>(null) }
    var pendingRequestedEnd by remember { mutableStateOf(false) }

    var nowTickMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeShift?.transactionId) {
        if (activeShift != null) {
            while (true) {
                nowTickMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    fun executeShiftAction(isEndAction: Boolean, granted: Boolean) {
        scope.launch {
            isCapturingGps = true
            val gps = LocationHelper.captureCurrentGps(context, granted)
            val deviceId = LocationHelper.getDeviceId(context)
            lastGpsSummary = if (gps.available) {
                "GPS ${String.format("%.4f", gps.latitude)}, ${String.format("%.4f", gps.longitude)} (±${gps.accuracyMeters.toInt()}m) • Device ${deviceId.take(8)}"
            } else {
                "GPS unavailable — recorded offline-safe without coordinates • Device ${deviceId.take(8)}"
            }

            val scheduleTarget = todaySchedule
            val distance = if (gps.available && scheduleTarget != null) {
                LocationHelper.distanceMeters(gps.latitude, gps.longitude, scheduleTarget.targetLat, scheduleTarget.targetLng)
            } else 0.0
            val outsideGeofence = gps.available && scheduleTarget != null && distance > scheduleTarget.geofenceRadiusMeters

            if (outsideGeofence && scheduleTarget != null) {
                pendingGeofenceWarningDialog =
                    "You appear ${distance.toInt()}m away from ${scheduleTarget.propertyLocation}. Rule: ${settings.geofenceMode.label}."
            }

            if (!isEndAction && activeShift == null) {
                onStartShift(
                    scheduleTarget,
                    clientInput,
                    locationInput,
                    unitInput,
                    gps.latitude,
                    gps.longitude,
                    gps.accuracyMeters,
                    deviceId,
                    outsideGeofence
                )
            } else if (isEndAction && activeShift != null) {
                onEndShift(
                    activeShift,
                    gps.latitude,
                    gps.longitude,
                    gps.accuracyMeters,
                    outsideGeofence
                )
            }
            isCapturingGps = false
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        executeShiftAction(pendingRequestedEnd, granted)
    }

    fun launchWithLocationCheck(isEndAction: Boolean) {
        pendingRequestedEnd = isEndAction
        if (hasLocationPermission()) {
            executeShiftAction(isEndAction, true)
        } else {
            locationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val ownShifts = remember(shifts, profile.userId) { shifts.filter { it.userId == profile.userId } }
    val weeklyMinutes = remember(ownShifts) { ownShifts.take(7).sumOf { it.totalMinutes } }
    val monthlyMinutes = remember(ownShifts) { ownShifts.take(30).sumOf { it.totalMinutes } }
    val latestPayslip = payslips.firstOrNull()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen 2: Employee Header Card
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = profile.fullName.split(" ").mapNotNull { it.firstOrNull()?.uppercaseChar() }.take(2).joinToString("").ifBlank { "JB" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.fullName,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${profile.employeeCode} • ${StaffRole.fromRaw(profile.role).label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = profile.department,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        label = if (activeShift != null) "ON SHIFT" else "OFF DUTY",
                        containerColor = if (activeShift != null) StatusSyncedBg else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (activeShift != null) StatusSyncedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Screen 3: Swipe to Start / End Shift Card
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Shift Attendance (Swipe + GPS)", style = MaterialTheme.typography.titleMedium)
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = "GPS enabled",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (activeShift != null) {
                        val elapsedSec = ((nowTickMillis - activeShift.startTimeMillis) / 1000L).coerceAtLeast(0L)
                        val hrs = elapsedSec / 3600L
                        val mins = (elapsedSec % 3600L) / 60L
                        val secs = elapsedSec % 60L
                        Surface(
                            color = if (activeShift.locationWarning) StatusPendingBg else StatusSyncedBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Active Shift • Started ${UaeTimeUtils.formatTimeOnly(activeShift.startTimeMillis)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (activeShift.locationWarning) StatusPendingAmber else StatusSyncedGreen
                                    )
                                    Text(
                                        text = String.format("%02d:%02d:%02d", hrs, mins, secs),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (activeShift.locationWarning) StatusPendingAmber else StatusSyncedGreen
                                    )
                                }
                                Text(
                                    text = "${activeShift.clientName} — ${activeShift.propertyLocation} (${activeShift.unitNumber})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF121C1A)
                                )
                                Text(
                                    text = "Start GPS: ${String.format("%.4f", activeShift.startLat)}, ${String.format("%.4f", activeShift.startLng)} (±${activeShift.startAccuracy.toInt()}m) • ${if (activeShift.createdOnline) "Online" else "Saved Offline"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF394B47)
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = clientInput,
                            onValueChange = { clientInput = it },
                            label = { Text("Client Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = locationInput,
                                onValueChange = { locationInput = it },
                                label = { Text("Property Location") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = unitInput,
                                onValueChange = { unitInput = it },
                                label = { Text("Apt / Villa") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    SwipeShiftControl(
                        isShiftActive = activeShift != null,
                        isBusy = isCapturingGps,
                        onStartShiftTriggered = { launchWithLocationCheck(isEndAction = false) },
                        onEndShiftTriggered = { launchWithLocationCheck(isEndAction = true) }
                    )

                    Text(
                        text = lastGpsSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // KPI Summary Grid (Hours & Salary)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiMetricCard(
                    title = "Weekly Hours",
                    value = UaeTimeUtils.formatDurationMinutes(weeklyMinutes),
                    subtitle = "${ownShifts.take(7).size} logged shifts",
                    icon = Icons.Default.Schedule,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Monthly Hours",
                    value = UaeTimeUtils.formatDurationMinutes(monthlyMinutes),
                    subtitle = "OT: ${ownShifts.take(30).sumOf { it.overtimeMinutes }}m",
                    icon = Icons.Default.CalendarMonth,
                    accentColor = JabGoldSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            ElevatedCard(
                onClick = onNavigateToPayroll,
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Salary & Payslip Summary",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = UaeTimeUtils.formatAed(latestPayslip?.totalPayableAed ?: profile.basicSalaryAed),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = latestPayslip?.let { "${it.periodLabel} • ${it.paymentStatus.replace("_", " ")}" }
                                ?: "Base: ${UaeTimeUtils.formatAed(profile.basicSalaryAed)} • OT Rate: AED ${profile.overtimeRateAed.toInt()}/hr",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = "View payslips",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }

        // Today's Assigned Duty Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Today's Assigned Duty", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onNavigateToSchedules, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("All Schedules")
                }
            }
            if (todaySchedule == null) {
                EmptyStateCard(
                    title = "No Schedule Assigned Today",
                    message = "Published schedules appear here and remain available offline once downloaded."
                )
            } else {
                ElevatedCard(shape = MaterialTheme.shapes.medium) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(todaySchedule.clientName, style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                label = "${todaySchedule.startTime} - ${todaySchedule.endTime}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = "${todaySchedule.propertyLocation} • ${todaySchedule.unitNumber}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Team: ${todaySchedule.assignedNamesSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Supervisor: ${todaySchedule.supervisorName} (${todaySchedule.supervisorPhone})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (todaySchedule.specialInstructions.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "Instructions: ${todaySchedule.specialInstructions}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pending Notifications / Announcements
        if (announcements.isNotEmpty()) {
            item {
                Text("Company Announcements", style = MaterialTheme.typography.titleMedium)
            }
            items(announcements.take(3), key = { it.id.ifBlank { it.title } }) { ann ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Campaign, contentDescription = null, tint = JabGoldSecondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(ann.title, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(ann.body, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Recent Attendance History
        item {
            Text("Attendance History (${ownShifts.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (ownShifts.isEmpty()) {
            item {
                Text(
                    "No shift logs yet. Swipe the shift control above to record your first GPS-verified shift.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(ownShifts.take(15), key = { it.transactionId }) { shift ->
                ShiftHistoryRow(shift = shift)
            }
        }
    }

    if (pendingGeofenceWarningDialog != null) {
        AlertDialog(
            onDismissRequest = { pendingGeofenceWarningDialog = null },
            icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = JabGoldSecondary) },
            title = { Text("Outside Assigned Work Location") },
            text = { Text(pendingGeofenceWarningDialog ?: "") },
            confirmButton = {
                TextButton(onClick = { pendingGeofenceWarningDialog = null }) { Text("Understood") }
            }
        )
    }
}

@Composable
fun ShiftHistoryRow(shift: LocalShiftEntity) {
    val syncColor = when (shift.syncStatus) {
        SyncState.SYNCED.name -> StatusSyncedGreen to StatusSyncedBg
        SyncState.FAILED.name -> StatusFailedRed to StatusFailedBg
        else -> StatusPendingAmber to StatusPendingBg
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${UaeTimeUtils.formatDayOfWeek(shift.dutyDate)} • ${shift.clientName}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    label = shift.syncStatus,
                    containerColor = syncColor.second,
                    contentColor = syncColor.first
                )
            }
            Text(
                text = "${shift.propertyLocation} (${shift.unitNumber})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val endText = shift.endTimeMillis?.let { UaeTimeUtils.formatTimeOnly(it) } ?: "Active"
                Text(
                    text = "${UaeTimeUtils.formatTimeOnly(shift.startTimeMillis)} – $endText (${UaeTimeUtils.formatDurationMinutes(shift.totalMinutes)})",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = if (shift.locationWarning) "⚠ Location Flagged" else shift.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (shift.locationWarning) StatusPendingAmber else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
