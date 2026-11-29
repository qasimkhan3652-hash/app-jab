package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalShiftEntity
import com.example.data.model.DutySchedule
import com.example.data.model.EmployeeProfile
import com.example.data.model.StaffRole
import com.example.data.remote.UaeTimeUtils
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.util.WhatsAppHelper

@Composable
fun SchedulesAndHoursScreen(
    profile: EmployeeProfile,
    schedules: List<DutySchedule>,
    shifts: List<LocalShiftEntity>,
    employees: List<EmployeeProfile>,
    onPublishSchedule: (DutySchedule) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val role = StaffRole.fromRaw(profile.role)
    var showCreateDialog by remember { mutableStateOf(false) }

    val ownShifts = remember(shifts, profile.userId, role) {
        if (role.isAdminRole) shifts else shifts.filter { it.userId == profile.userId }
    }
    val totalWeeklyMinutes = remember(ownShifts) { ownShifts.take(6).sumOf { it.totalMinutes } }
    val totalWeeklyOvertime = remember(ownShifts) { ownShifts.take(6).sumOf { it.overtimeMinutes } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Duty Schedules & Hours", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Offline-cached assignments & weekly UAE hours",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (role.isAdminRole) {
                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("new_schedule_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Assign")
                    }
                }
            }
        }

        // Weekly Working Hours Summary Table (Section 6)
        item {
            ElevatedCard(shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Weekly Working Hours", style = MaterialTheme.typography.titleMedium)
                        StatusPill(
                            label = "Total: ${UaeTimeUtils.formatDurationMinutes(totalWeeklyMinutes)}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("Date", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.3f))
                        Text("Shift", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.4f))
                        Text("Net", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(0.9f))
                        Text("OT", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(0.7f))
                    }
                    if (ownShifts.isEmpty()) {
                        Text(
                            "Hours populate automatically as shifts are completed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        ownShifts.take(6).forEach { s ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(UaeTimeUtils.formatDayOfWeek(s.dutyDate), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.3f))
                                val endStr = s.endTimeMillis?.let { UaeTimeUtils.formatTimeOnly(it) } ?: "Open"
                                Text(
                                    "${UaeTimeUtils.formatTimeOnly(s.startTimeMillis)}–$endStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.weight(1.4f)
                                )
                                Text(UaeTimeUtils.formatDurationMinutes(s.totalMinutes), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(0.9f))
                                Text(
                                    "${s.overtimeMinutes}m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (s.overtimeApproved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.7f)
                                )
                            }
                        }
                        HorizontalDivider()
                        Text(
                            "Approved & Pending Overtime: $totalWeeklyOvertime mins",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            Text("Published Schedules (${schedules.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (schedules.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Published Schedules Yet",
                    message = "Admin schedules published for you or your team appear here and remain readable offline."
                )
            }
        } else {
            items(schedules, key = { it.id.ifBlank { "${it.dutyDate}_${it.unitNumber}_${it.startTime}" } }) { sched ->
                ElevatedCard(shape = MaterialTheme.shapes.medium) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sched.clientName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${sched.propertyLocation} • ${sched.unitNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = "${sched.dutyDate} (${sched.startTime}–${sched.endTime})",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Text("Assigned Team: ${sched.assignedNamesSummary}", style = MaterialTheme.typography.bodySmall)
                        if (sched.driverName.isNotBlank()) {
                            Text("Driver: ${sched.driverName}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Supervisor: ${sched.supervisorName} (${sched.supervisorPhone})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (sched.specialInstructions.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = sched.specialInstructions,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val msg = buildString {
                                    appendLine("*JAB Cleaning Service LLC — Duty Schedule*")
                                    appendLine("Date: ${sched.dutyDate} (${sched.startTime} - ${sched.endTime})")
                                    appendLine("Client: ${sched.clientName}")
                                    appendLine("Location: ${sched.propertyLocation}, ${sched.unitNumber}")
                                    appendLine("Team: ${sched.assignedNamesSummary}")
                                    appendLine("Supervisor: ${sched.supervisorName} (${sched.supervisorPhone})")
                                    if (sched.specialInstructions.isNotBlank()) {
                                        appendLine("Instructions: ${sched.specialInstructions}")
                                    }
                                }
                                WhatsAppHelper.sendMessage(context, msg)
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Schedule via WhatsApp / Share")
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateScheduleDialog(
            currentProfile = profile,
            employees = employees,
            onDismiss = { showCreateDialog = false },
            onSave = { sched ->
                onPublishSchedule(sched)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun CreateScheduleDialog(
    currentProfile: EmployeeProfile,
    employees: List<EmployeeProfile>,
    onDismiss: () -> Unit,
    onSave: (DutySchedule) -> Unit
) {
    var clientName by remember { mutableStateOf("Emaar Hospitality Residences") }
    var propertyLocation by remember { mutableStateOf("Downtown Dubai, Boulevard Point") }
    var unitNumber by remember { mutableStateOf("Apt 2205") }
    var dutyDate by remember { mutableStateOf(UaeTimeUtils.todayIso()) }
    var startTime by remember { mutableStateOf("08:00") }
    var endTime by remember { mutableStateOf("17:00") }
    var instructions by remember { mutableStateOf("Deep clean kitchen, balcony glass, and master suite.") }

    val availableStaff = if (employees.isNotEmpty()) employees else listOf(currentProfile)
    val selectedIds = remember { mutableStateListOf(currentProfile.userId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Publish Duty Schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = clientName, onValueChange = { clientName = it }, label = { Text("Client Name") }, singleLine = true)
                OutlinedTextField(value = propertyLocation, onValueChange = { propertyLocation = it }, label = { Text("Property Location") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = unitNumber, onValueChange = { unitNumber = it }, label = { Text("Apt / Villa") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = dutyDate, onValueChange = { dutyDate = it }, label = { Text("Date") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Start") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("End") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("Special Instructions") }, maxLines = 2)
                Text("Assigned Staff (${selectedIds.size})", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    availableStaff.take(4).forEach { emp ->
                        val picked = emp.userId in selectedIds
                        FilterChip(
                            selected = picked,
                            onClick = {
                                if (picked && selectedIds.size > 1) selectedIds.remove(emp.userId)
                                else if (!picked) selectedIds.add(emp.userId)
                            },
                            label = { Text(emp.employeeCode) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = clientName.isNotBlank() && propertyLocation.isNotBlank() && unitNumber.isNotBlank() && dutyDate.trim().length >= 8,
                onClick = {
                    val names = availableStaff.filter { it.userId in selectedIds }.joinToString(", ") { it.fullName }.ifBlank { currentProfile.fullName }
                    onSave(
                        DutySchedule(
                            clientName = clientName.trim(),
                            propertyLocation = propertyLocation.trim(),
                            unitNumber = unitNumber.trim(),
                            dutyDate = dutyDate.trim(),
                            startTime = startTime.trim().ifBlank { "08:00" },
                            endTime = endTime.trim().ifBlank { "17:00" },
                            assignedUserIds = selectedIds.toList(),
                            assignedNamesSummary = names,
                            supervisorId = currentProfile.userId,
                            supervisorName = currentProfile.fullName,
                            supervisorPhone = currentProfile.phone.ifBlank { "+971501234567" },
                            specialInstructions = instructions.trim()
                        )
                    )
                }
            ) { Text("Publish") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
