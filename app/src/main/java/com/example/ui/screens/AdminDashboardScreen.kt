package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.example.data.local.LocalComplaintEntity
import com.example.data.local.LocalShiftEntity
import com.example.data.local.LocalVehicleLogEntity
import com.example.data.local.SyncQueueEntity
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.ui.JabSettingsState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.PdfReportGenerator
import com.example.util.WhatsAppHelper

private enum class AdminSection(val label: String) {
    OVERVIEW("Overview"),
    STAFF("Staff & HR"),
    ATTENDANCE("Attendance"),
    PAYROLL("Payroll"),
    CLIENTS_FLEET("Clients & Fleet"),
    COMMS_REPORTS("Comms & Reports"),
    AUDIT_SETTINGS("Audit & Sync")
}

@Composable
fun AdminDashboardScreen(
    profile: EmployeeProfile,
    employees: List<EmployeeProfile>,
    shifts: List<LocalShiftEntity>,
    schedules: List<DutySchedule>,
    payslips: List<PayslipRecord>,
    complaints: List<LocalComplaintEntity>,
    vehicleLogs: List<LocalVehicleLogEntity>,
    clients: List<ClientRecord>,
    properties: List<PropertyRecord>,
    vehicles: List<VehicleRecord>,
    auditLogs: List<AuditLog>,
    syncQueue: List<SyncQueueEntity>,
    settings: JabSettingsState,
    onLoadStarterData: () -> Unit,
    onSaveEmployee: (EmployeeProfile) -> Unit,
    onReviewShift: (String, Boolean, String, String) -> Unit,
    onGeneratePayslip: (PayslipRecord) -> Unit,
    onAddClient: (String, String, String) -> Unit,
    onAddProperty: (String, String, String, String, String, Double, Double, Long) -> Unit,
    onAddVehicle: (String, String, String, String, Long) -> Unit,
    onSendAnnouncement: (String, String, String, List<String>, Boolean) -> Unit,
    onUpdateSettings: ((JabSettingsState) -> JabSettingsState) -> Unit,
    onTriggerSync: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeSection by remember { mutableStateOf(AdminSection.OVERVIEW) }
    var showAddEmployeeDialog by remember { mutableStateOf(false) }
    var showGeneratePayrollDialog by remember { mutableStateOf(false) }
    var showAddClientDialog by remember { mutableStateOf(false) }
    var showAddPropertyDialog by remember { mutableStateOf(false) }
    var showAddVehicleDialog by remember { mutableStateOf(false) }
    var showBroadcastDialog by remember { mutableStateOf(false) }

    val activeStaffCount = employees.count { it.active }.coerceAtLeast(1)
    val openComplaintsCount = complaints.count { it.status != ComplaintStatus.RESOLVED.name }
    val pendingOvertimeCount = shifts.count { it.overtimeMinutes > 0 && !it.overtimeApproved }
    val totalFleetKm = vehicleLogs.sumOf { it.totalKm }

    Column(modifier = modifier.fillMaxSize()) {
        // Horizontal Admin Module Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AdminSection.entries.forEach { sec ->
                FilterChip(
                    selected = activeSection == sec,
                    onClick = { activeSection = sec },
                    label = { Text(sec.label) },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("admin_chip_${sec.name.lowercase()}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeSection) {
                AdminSection.OVERVIEW -> {
                    item {
                        Column {
                            Text("Admin Command Center", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "JAB Cleaning Service LLC • Central Cloud + Offline Sync",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Staff Capacity",
                                value = "$activeStaffCount / 50",
                                subtitle = "${employees.size} profiles total",
                                icon = Icons.Default.Badge,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = "Today Attendance",
                                value = "${shifts.count { it.dutyDate == UaeTimeUtils.todayIso() }}",
                                subtitle = "$pendingOvertimeCount OT pending",
                                icon = Icons.Default.HowToReg,
                                accentColor = StatusSyncedGreen,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Complaints",
                                value = "$openComplaintsCount Open",
                                subtitle = "${complaints.size} total reports",
                                icon = Icons.Default.Report,
                                accentColor = JabGoldSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = "Fleet & KM",
                                value = "$totalFleetKm KM",
                                subtitle = "${vehicles.size} vehicle(s)",
                                icon = Icons.Default.LocalShipping,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        ElevatedCard(shape = MaterialTheme.shapes.large) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Quick Operations & UAE Demo Data", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Load starter Dubai clients (Emaar Hospitality), Marina Gate Tower 2 geofence, fleet vehicle DUBAI-12345, and the AED 3,000 illustrative payslip in one tap.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onLoadStarterData,
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("load_starter_data_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Initialize UAE Starter Workspace")
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { showAddEmployeeDialog = true },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) { Text("+ Staff") }
                                    OutlinedButton(
                                        onClick = { showGeneratePayrollDialog = true },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) { Text("+ Payslip") }
                                }
                            }
                        }
                    }
                }

                AdminSection.STAFF -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Employees (${employees.size}/50)", style = MaterialTheme.typography.titleLarge)
                            Button(onClick = { showAddEmployeeDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Staff")
                            }
                        }
                    }
                    if (employees.isEmpty()) {
                        item {
                            EmptyStateCard("No Employees Loaded", "Add staff or initialize the UAE starter workspace.")
                        }
                    } else {
                        items(employees, key = { it.userId.ifBlank { it.employeeCode } }) { emp ->
                            ElevatedCard(shape = MaterialTheme.shapes.medium) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${emp.fullName} (${emp.employeeCode})", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${StaffRole.fromRaw(emp.role).label} • ${emp.department}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = emp.active,
                                            onCheckedChange = { newActive ->
                                                onSaveEmployee(emp.copy(active = newActive))
                                            }
                                        )
                                    }
                                    Text(
                                        "Base: ${UaeTimeUtils.formatAed(emp.basicSalaryAed)} • OT: AED ${emp.overtimeRateAed.toInt()}/hr • Offline expiry: ${emp.offlineExpiryDays}d",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                AdminSection.ATTENDANCE -> {
                    item {
                        Text("Attendance, Overtime & Exceptions (${shifts.size})", style = MaterialTheme.typography.titleLarge)
                    }
                    if (shifts.isEmpty()) {
                        item {
                            EmptyStateCard("No Attendance Records", "Staff shifts recorded online or offline will appear here.")
                        }
                    } else {
                        items(shifts, key = { "adm_${it.transactionId}" }) { shift ->
                            ElevatedCard(shape = MaterialTheme.shapes.medium) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${shift.employeeName} (${shift.employeeCode})", style = MaterialTheme.typography.titleSmall)
                                        StatusPill(
                                            label = shift.status,
                                            containerColor = if (shift.locationWarning) StatusPendingBg else StatusSyncedBg,
                                            contentColor = if (shift.locationWarning) StatusPendingAmber else StatusSyncedGreen
                                        )
                                    }
                                    Text("${shift.dutyDate} • ${shift.clientName} (${shift.unitNumber})", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "Net: ${UaeTimeUtils.formatDurationMinutes(shift.totalMinutes)} | OT: ${shift.overtimeMinutes}m | Approved: ${shift.overtimeApproved}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                onReviewShift(shift.transactionId, true, ShiftStatus.COMPLETED.name, "Overtime & attendance approved by ${profile.employeeCode}")
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) { Text("Approve OT") }
                                        OutlinedButton(
                                            onClick = {
                                                onReviewShift(shift.transactionId, false, ShiftStatus.ABSENT.name, "Marked absent by ${profile.employeeCode}")
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) { Text("Mark Absent") }
                                    }
                                }
                            }
                        }
                    }
                }

                AdminSection.PAYROLL -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Payroll & Payslips (${payslips.size})", style = MaterialTheme.typography.titleLarge)
                            Button(onClick = { showGeneratePayrollDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Payroll")
                            }
                        }
                    }
                    items(payslips, key = { "adm_pay_${it.id}_${it.periodKey}" }) { slip ->
                        ElevatedCard(shape = MaterialTheme.shapes.medium) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${slip.employeeName} (${slip.periodLabel})", style = MaterialTheme.typography.titleSmall)
                                    StatusPill(
                                        label = if (slip.locked) "LOCKED" else slip.paymentStatus.replace("_", " "),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    "Base ${UaeTimeUtils.formatAed(slip.basicSalaryAed)} + OT ${UaeTimeUtils.formatAed(slip.overtimeAmountAed)} + Bonus ${UaeTimeUtils.formatAed(slip.bonusAed)} - Ded ${UaeTimeUtils.formatAed(slip.deductionsAed)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "Total Payable: ${UaeTimeUtils.formatAed(slip.totalPayableAed)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val file = PdfReportGenerator.generatePayslipPdf(context, slip)
                                            onShowMessage("Generated PDF: ${file.name}")
                                            PdfReportGenerator.openOrShareFile(context, file, "application/pdf", "Share Payslip PDF")
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) { Text("PDF Slip") }
                                    if (!slip.locked) {
                                        Button(
                                            onClick = {
                                                onGeneratePayslip(slip.copy(locked = true, paymentStatus = PaymentStatus.PAID.name))
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) { Text("Lock & Mark Paid") }
                                    }
                                }
                            }
                        }
                    }
                }

                AdminSection.CLIENTS_FLEET -> {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { showAddClientDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text("+ Client")
                            }
                            FilledTonalButton(onClick = { showAddPropertyDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text("+ Property")
                            }
                            FilledTonalButton(onClick = { showAddVehicleDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text("+ Vehicle")
                            }
                        }
                    }
                    item { Text("Clients (${clients.size})", style = MaterialTheme.typography.titleMedium) }
                    items(clients, key = { it.id.ifBlank { it.name } }) { c ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            ListItem(
                                headlineContent = { Text(c.name) },
                                supportingContent = { Text("${c.area} • ${c.contactPhone}") },
                                leadingContent = { Icon(Icons.Default.Business, contentDescription = null) }
                            )
                        }
                    }
                    item { Text("Properties & Geofences (${properties.size})", style = MaterialTheme.typography.titleMedium) }
                    items(properties, key = { it.id.ifBlank { it.name } }) { p ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            ListItem(
                                headlineContent = { Text("${p.name} (${p.unitPrefix})") },
                                supportingContent = { Text("${p.clientName} • ${p.locationArea} • Radius ${p.geofenceRadiusMeters}m") },
                                leadingContent = { Icon(Icons.Default.Apartment, contentDescription = null) }
                            )
                        }
                    }
                    item { Text("Fleet Vehicles (${vehicles.size})", style = MaterialTheme.typography.titleMedium) }
                    items(vehicles, key = { it.id.ifBlank { it.registration } }) { v ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            ListItem(
                                headlineContent = { Text("${v.registration} — ${v.modelDetails}") },
                                supportingContent = { Text("Driver: ${v.assignedDriverName} • Odometer: ${v.currentOdometerKm} KM") },
                                leadingContent = { Icon(Icons.Default.DirectionsCar, contentDescription = null) }
                            )
                        }
                    }
                }

                AdminSection.COMMS_REPORTS -> {
                    item {
                        ElevatedCard(shape = MaterialTheme.shapes.large) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Company Announcements & WhatsApp", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Send in-app push announcements and format official WhatsApp dispatches for staff schedules, duty changes, and reminders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { showBroadcastDialog = true },
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Icon(Icons.Default.Campaign, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Create Announcement / WhatsApp Blast")
                                }
                            }
                        }
                    }
                    item {
                        ElevatedCard(shape = MaterialTheme.shapes.large) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Export Attendance & Payroll Reports", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val shiftRecords = shifts.map { s ->
                                                ShiftRecord(
                                                    id = s.transactionId,
                                                    userId = s.userId,
                                                    employeeCode = s.employeeCode,
                                                    employeeName = s.employeeName,
                                                    supervisorId = s.supervisorId,
                                                    scheduleId = s.scheduleId,
                                                    clientName = s.clientName,
                                                    propertyLocation = s.propertyLocation,
                                                    unitNumber = s.unitNumber,
                                                    dutyDate = s.dutyDate,
                                                    startTimeMillis = s.startTimeMillis,
                                                    endTimeMillis = s.endTimeMillis,
                                                    breakMinutes = s.breakMinutes,
                                                    totalMinutes = s.totalMinutes,
                                                    overtimeMinutes = s.overtimeMinutes,
                                                    overtimeApproved = s.overtimeApproved,
                                                    status = s.status,
                                                    startLat = s.startLat,
                                                    startLng = s.startLng,
                                                    startAccuracy = s.startAccuracy,
                                                    endLat = s.endLat,
                                                    endLng = s.endLng,
                                                    endAccuracy = s.endAccuracy,
                                                    deviceId = s.deviceId,
                                                    createdOnline = s.createdOnline,
                                                    locationWarning = s.locationWarning,
                                                    correctionReason = s.correctionReason,
                                                    correctedBy = s.correctedBy,
                                                    transactionId = s.transactionId
                                                )
                                            }
                                            val file = PdfReportGenerator.generateAttendanceReportPdf(context, shiftRecords, "UAE Staff Attendance Report")
                                            onShowMessage("PDF Report ready: ${file.name}")
                                            PdfReportGenerator.openOrShareFile(context, file, "application/pdf", "Share Attendance PDF")
                                        },
                                        modifier = Modifier.weight(1f).height(50.dp)
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export PDF")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val shiftRecords = shifts.map { s ->
                                                ShiftRecord(
                                                    id = s.transactionId,
                                                    userId = s.userId,
                                                    employeeCode = s.employeeCode,
                                                    employeeName = s.employeeName,
                                                    supervisorId = s.supervisorId,
                                                    scheduleId = s.scheduleId,
                                                    clientName = s.clientName,
                                                    propertyLocation = s.propertyLocation,
                                                    unitNumber = s.unitNumber,
                                                    dutyDate = s.dutyDate,
                                                    startTimeMillis = s.startTimeMillis,
                                                    endTimeMillis = s.endTimeMillis,
                                                    breakMinutes = s.breakMinutes,
                                                    totalMinutes = s.totalMinutes,
                                                    overtimeMinutes = s.overtimeMinutes,
                                                    overtimeApproved = s.overtimeApproved,
                                                    status = s.status,
                                                    startLat = s.startLat,
                                                    startLng = s.startLng,
                                                    startAccuracy = s.startAccuracy,
                                                    endLat = s.endLat,
                                                    endLng = s.endLng,
                                                    endAccuracy = s.endAccuracy,
                                                    deviceId = s.deviceId,
                                                    createdOnline = s.createdOnline,
                                                    locationWarning = s.locationWarning,
                                                    correctionReason = s.correctionReason,
                                                    correctedBy = s.correctedBy,
                                                    transactionId = s.transactionId
                                                )
                                            }
                                            val file = PdfReportGenerator.generateAttendanceCsv(context, shiftRecords)
                                            onShowMessage("Excel CSV ready: ${file.name}")
                                            PdfReportGenerator.openOrShareFile(context, file, "text/csv", "Share Excel CSV Report")
                                        },
                                        modifier = Modifier.weight(1f).height(50.dp)
                                    ) {
                                        Icon(Icons.Default.TableView, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export Excel CSV")
                                    }
                                }
                            }
                        }
                    }
                }

                AdminSection.AUDIT_SETTINGS -> {
                    item {
                        ElevatedCard(shape = MaterialTheme.shapes.large) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("UAE Rules & Offline Policy Settings", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Offline Queue Test Hold", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Keep new shifts, complaints & KM logs in Room SQLite until toggled off to verify automatic sync.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = settings.offlineHoldMode,
                                        onCheckedChange = { held ->
                                            onUpdateSettings { it.copy(offlineHoldMode = held) }
                                        },
                                        modifier = Modifier.testTag("offline_hold_switch")
                                    )
                                }
                                HorizontalDivider()
                                Text("Geofence Enforcement Mode", style = MaterialTheme.typography.labelLarge)
                                GeofenceMode.entries.forEach { mode ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(
                                            selected = settings.geofenceMode == mode,
                                            onClick = { onUpdateSettings { it.copy(geofenceMode = mode) } }
                                        )
                                        Text(mode.label, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Button(
                                    onClick = onTriggerSync,
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Force Sync Queue Now (${syncQueue.count { it.status != SyncState.SYNCED.name }} pending)")
                                }
                            }
                        }
                    }
                    item { Text("Offline Sync Queue History (${syncQueue.size})", style = MaterialTheme.typography.titleMedium) }
                    items(syncQueue.take(10), key = { it.transactionId }) { q ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            ListItem(
                                headlineContent = { Text("${q.entityType} • ${q.status}") },
                                supportingContent = { Text("${q.transactionId} • ${UaeTimeUtils.formatDateTime(q.originalTimestampMillis)}") }
                            )
                        }
                    }
                    item { Text("Immutable Security Audit Logs (${auditLogs.size})", style = MaterialTheme.typography.titleMedium) }
                    items(auditLogs.take(15), key = { it.id.ifBlank { "${it.action}_${it.targetId}" } }) { log ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            ListItem(
                                headlineContent = { Text("${log.action} (${log.targetType})") },
                                supportingContent = { Text("${log.actorName} (${log.actorRole}): ${log.details}") }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddEmployeeDialog) {
        var code by remember { mutableStateOf("EMP-0${employees.size + 2}") }
        var name by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("+97150") }
        var role by remember { mutableStateOf(StaffRole.CLEANER) }
        var salary by remember { mutableStateOf("2500") }
        var otRate by remember { mutableStateOf("20") }
        AlertDialog(
            onDismissRequest = { showAddEmployeeDialog = false },
            title = { Text("Add / Provision Employee") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Employee ID") }, singleLine = true)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(StaffRole.CLEANER, StaffRole.DRIVER, StaffRole.SUPERVISOR).forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = salary, onValueChange = { salary = it }, label = { Text("Base AED") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(value = otRate, onValueChange = { otRate = it }, label = { Text("OT AED/hr") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && email.isNotBlank(),
                    onClick = {
                        onSaveEmployee(
                            EmployeeProfile(
                                userId = "staff_${System.currentTimeMillis()}",
                                employeeCode = code,
                                fullName = name,
                                email = email,
                                phone = phone,
                                role = role.name,
                                department = if (role == StaffRole.DRIVER) "Fleet Logistics" else "Residential Cleaning",
                                active = true,
                                supervisorId = profile.userId,
                                basicSalaryAed = salary.toDoubleOrNull() ?: 2500.0,
                                overtimeRateAed = otRate.toDoubleOrNull() ?: 20.0
                            )
                        )
                        showAddEmployeeDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddEmployeeDialog = false }) { Text("Cancel") } }
        )
    }

    if (showGeneratePayrollDialog) {
        val target = employees.firstOrNull() ?: profile
        var periodLabel by remember { mutableStateOf("November 2026") }
        var basic by remember { mutableStateOf(target.basicSalaryAed.toInt().toString()) }
        var otHours by remember { mutableStateOf("15") }
        var otRate by remember { mutableStateOf(target.overtimeRateAed.toInt().toString()) }
        var bonus by remember { mutableStateOf("200") }
        var deductions by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showGeneratePayrollDialog = false },
            title = { Text("Generate Monthly Payslip") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Employee: ${target.fullName} (${target.employeeCode})", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(value = periodLabel, onValueChange = { periodLabel = it }, label = { Text("Period Label") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = basic, onValueChange = { basic = it }, label = { Text("Basic AED") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(value = otHours, onValueChange = { otHours = it }, label = { Text("OT Hrs") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = otRate, onValueChange = { otRate = it }, label = { Text("OT Rate") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        OutlinedTextField(value = bonus, onValueChange = { bonus = it }, label = { Text("Bonus AED") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    OutlinedTextField(value = deductions, onValueChange = { deductions = it }, label = { Text("Deductions AED") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val b = basic.toDoubleOrNull() ?: 2500.0
                    val hrs = otHours.toDoubleOrNull() ?: 0.0
                    val rate = otRate.toDoubleOrNull() ?: 20.0
                    val otAmt = hrs * rate
                    val bon = bonus.toDoubleOrNull() ?: 0.0
                    val ded = deductions.toDoubleOrNull() ?: 0.0
                    val net = (b + otAmt + bon - ded).coerceAtLeast(0.0)
                    onGeneratePayslip(
                        PayslipRecord(
                            userId = target.userId,
                            employeeCode = target.employeeCode,
                            employeeName = target.fullName,
                            designation = StaffRole.fromRaw(target.role).label,
                            periodLabel = periodLabel,
                            periodKey = "2026-11",
                            basicSalaryAed = b,
                            approvedOvertimeHours = hrs,
                            overtimeRateAed = rate,
                            overtimeAmountAed = otAmt,
                            bonusAed = bon,
                            deductionsAed = ded,
                            totalPayableAed = net,
                            paymentStatus = PaymentStatus.READY_FOR_PAYMENT.name,
                            locked = false
                        )
                    )
                    showGeneratePayrollDialog = false
                }) { Text("Generate Payslip") }
            },
            dismissButton = { TextButton(onClick = { showGeneratePayrollDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddClientDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("+97150") }
        var area by remember { mutableStateOf("Dubai Marina") }
        AlertDialog(
            onDismissRequest = { showAddClientDialog = false },
            title = { Text("Add Client") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Client Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact Phone") }, singleLine = true)
                    OutlinedTextField(value = area, onValueChange = { area = it }, label = { Text("Area / Emirate") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    onAddClient(name, phone, area)
                    showAddClientDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddClientDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddPropertyDialog) {
        val c = clients.firstOrNull()
        var name by remember { mutableStateOf("") }
        var area by remember { mutableStateOf("JVC, Dubai") }
        var unit by remember { mutableStateOf("Villa 14") }
        AlertDialog(
            onDismissRequest = { showAddPropertyDialog = false },
            title = { Text("Add Property & Geofence") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Property Name") }, singleLine = true)
                    OutlinedTextField(value = area, onValueChange = { area = it }, label = { Text("Location Area") }, singleLine = true)
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Default Unit / Villa") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    onAddProperty(c?.id ?: "client_direct", c?.name ?: "JAB Client", name, area, unit, 25.055, 55.209, 300L)
                    showAddPropertyDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddPropertyDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddVehicleDialog) {
        var reg by remember { mutableStateOf("DUBAI-") }
        var model by remember { mutableStateOf("Nissan Urvan") }
        var km by remember { mutableStateOf("12000") }
        AlertDialog(
            onDismissRequest = { showAddVehicleDialog = false },
            title = { Text("Add Fleet Vehicle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = reg, onValueChange = { reg = it }, label = { Text("Registration") }, singleLine = true)
                    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model Details") }, singleLine = true)
                    OutlinedTextField(value = km, onValueChange = { km = it }, label = { Text("Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = reg.isNotBlank(), onClick = {
                    onAddVehicle(reg, model, profile.userId, profile.fullName, km.toLongOrNull() ?: 0L)
                    showAddVehicleDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddVehicleDialog = false }) { Text("Cancel") } }
        )
    }

    if (showBroadcastDialog) {
        var title by remember { mutableStateOf("Weekly Schedule & Safety Update") }
        var body by remember { mutableStateOf("All teams: please check your updated Dubai duty schedules and capture GPS before starting shifts.") }
        var sendWhatsApp by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showBroadcastDialog = false },
            title = { Text("Company Announcement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message") }, minLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sendWhatsApp, onCheckedChange = { sendWhatsApp = it })
                        Text("Open WhatsApp dispatch after publishing", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val targets = (employees.map { it.userId } + profile.userId).distinct()
                    onSendAnnouncement(title, body, "ALL", targets, sendWhatsApp)
                    if (sendWhatsApp) {
                        WhatsAppHelper.sendMessage(context, "*JAB Cleaning Service LLC*\n*$title*\n$body")
                    }
                    showBroadcastDialog = false
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showBroadcastDialog = false }) { Text("Cancel") } }
        )
    }
}
