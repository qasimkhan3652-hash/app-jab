package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalComplaintEntity
import com.example.data.local.LocalShiftEntity
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.WhatsAppHelper

@Composable
fun SupervisorPanelScreen(
    profile: EmployeeProfile,
    teamMembers: List<EmployeeProfile>,
    teamShifts: List<LocalShiftEntity>,
    teamSchedules: List<DutySchedule>,
    teamComplaints: List<LocalComplaintEntity>,
    onReviewShift: (String, Boolean, String, String) -> Unit,
    onPublishAnnouncement: (String, String, List<String>, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showTeamNoticeDialog by remember { mutableStateOf(false) }
    var correctionTarget by remember { mutableStateOf<LocalShiftEntity?>(null) }

    val activeToday = teamShifts.count { it.status == ShiftStatus.ACTIVE.name || it.status == ShiftStatus.COMPLETED.name }
    val openComplaints = teamComplaints.count { it.status != ComplaintStatus.RESOLVED.name }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Supervisor Operations", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Team schedules, attendance & field complaints",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { showTeamNoticeDialog = true },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("supervisor_announce_button")
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Notice")
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Assigned Team",
                    value = "${teamMembers.size}",
                    subtitle = "$activeToday shifts logged",
                    icon = Icons.Default.Groups,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Open Issues",
                    value = "$openComplaints",
                    subtitle = "${teamSchedules.size} active duties",
                    icon = Icons.Default.ReportProblem,
                    accentColor = JabGoldSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Security Notice matching Section 11
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Supervisor scope: Company-wide payroll and employee passport/visa vaults are restricted to HR & Accounts Admin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Text("Team Members (${teamMembers.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (teamMembers.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Team Members Assigned",
                    message = "Employees assigned to your supervisor ID appear here for attendance checks and team notices."
                )
            }
        } else {
            items(teamMembers, key = { it.userId.ifBlank { it.employeeCode } }) { member ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${member.fullName} (${member.employeeCode})", style = MaterialTheme.typography.titleSmall)
                            Text("${StaffRole.fromRaw(member.role).label} • ${member.department}", style = MaterialTheme.typography.bodySmall)
                        }
                        StatusPill(
                            label = if (member.active) "ACTIVE" else "INACTIVE",
                            containerColor = if (member.active) StatusSyncedBg else StatusFailedBg,
                            contentColor = if (member.active) StatusSyncedGreen else StatusFailedRed
                        )
                    }
                }
            }
        }

        item {
            Text("Team Attendance & Corrections (${teamShifts.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(teamShifts.take(15), key = { "sup_${it.transactionId}" }) { shift ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${shift.employeeName} (${shift.employeeCode})", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${shift.dutyDate} • ${shift.clientName} (${shift.unitNumber})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Hours: ${UaeTimeUtils.formatDurationMinutes(shift.totalMinutes)} • Status: ${shift.status}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    OutlinedButton(
                        onClick = { correctionTarget = shift },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Flag / Fix")
                    }
                }
            }
        }
    }

    if (showTeamNoticeDialog) {
        var title by remember { mutableStateOf("Team Briefing") }
        var body by remember { mutableStateOf("Please ensure GPS shift swipe at client gate and report any pre-existing damage.") }
        var alsoWhatsApp by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showTeamNoticeDialog = false },
            title = { Text("Send Team Announcement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message") }, minLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = alsoWhatsApp, onCheckedChange = { alsoWhatsApp = it })
                        Text("Also share via WhatsApp", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val uids = (teamMembers.map { it.userId } + profile.userId).distinct()
                    onPublishAnnouncement(title, body, uids, alsoWhatsApp)
                    if (alsoWhatsApp) {
                        WhatsAppHelper.sendMessage(context, "*JAB Team Notice: $title*\n$body")
                    }
                    showTeamNoticeDialog = false
                }) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { showTeamNoticeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (correctionTarget != null) {
        val target = correctionTarget!!
        var selectedStatus by remember(target) { mutableStateOf(ShiftStatus.CORRECTION_PENDING.name) }
        var reason by remember(target) { mutableStateOf("Clock-out missed at client villa; verified on-site until 17:00.") }
        AlertDialog(
            onDismissRequest = { correctionTarget = null },
            title = { Text("Attendance Correction / Absence") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.employeeName} — ${target.dutyDate}", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ShiftStatus.CORRECTION_PENDING, ShiftStatus.ABSENT, ShiftStatus.COMPLETED).forEach { st ->
                            FilterChip(
                                selected = selectedStatus == st.name,
                                onClick = { selectedStatus = st.name },
                                label = { Text(st.label) }
                            )
                        }
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason (Required for Audit)") }, maxLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReviewShift(target.transactionId, false, selectedStatus, reason)
                    correctionTarget = null
                }) { Text("Submit") }
            },
            dismissButton = {
                TextButton(onClick = { correctionTarget = null }) { Text("Cancel") }
            }
        )
    }
}
