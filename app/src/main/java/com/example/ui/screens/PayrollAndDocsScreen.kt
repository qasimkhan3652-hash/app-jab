package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.PdfReportGenerator

@Composable
fun PayrollAndDocsScreen(
    profile: EmployeeProfile,
    payslips: List<PayslipRecord>,
    documents: List<EmployeeDocument>,
    onUploadDocument: (EmployeeDocument) -> Unit,
    onLogDocumentAccess: (EmployeeDocument) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val role = StaffRole.fromRaw(profile.role)
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddDocDialog by remember { mutableStateOf(false) }

    val ownPayslips = remember(payslips, profile.userId) {
        if (role.isAdminRole) payslips else payslips.filter { it.userId == profile.userId }
    }
    val ownDocuments = remember(documents, profile.userId) {
        if (role.isAdminRole) documents else documents.filter { it.userId == profile.userId }
    }

    // Illustrative AED 3,000 Sample Payslip fallback preview (matching spec Section 7 & prompt)
    val illustrativeSample = remember(profile) {
        PayslipRecord(
            id = "sample_aed_3000",
            userId = profile.userId,
            employeeCode = profile.employeeCode,
            employeeName = profile.fullName,
            designation = StaffRole.fromRaw(profile.role).label,
            periodLabel = "Sample Payslip (UAE)",
            periodKey = "2026-11",
            basicSalaryAed = 2500.0,
            approvedOvertimeHours = 15.0,
            overtimeRateAed = 20.0,
            overtimeAmountAed = 300.0,
            bonusAed = 200.0,
            deductionsAed = 0.0,
            totalPayableAed = 3000.0,
            paymentStatus = PaymentStatus.READY_FOR_PAYMENT.name,
            locked = false,
            overtimeRuleName = "UAE Labour Standard (+25%)",
            workingDays = 26L
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Salary & Payslips") },
                icon = { Icon(Icons.Default.Payments, contentDescription = null) },
                modifier = Modifier.testTag("tab_payroll")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Document Vault") },
                icon = { Icon(Icons.Default.Badge, contentDescription = null) },
                modifier = Modifier.testTag("tab_documents")
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    val featured = ownPayslips.firstOrNull() ?: illustrativeSample
                    PayslipDetailCard(
                        payslip = featured,
                        isIllustrative = ownPayslips.isEmpty(),
                        onDownloadPdf = {
                            val file = PdfReportGenerator.generatePayslipPdf(context, featured)
                            onShowMessage("Generated PDF: ${file.name}")
                            PdfReportGenerator.openOrShareFile(context, file, "application/pdf", "Open or Share JAB Salary Slip PDF")
                        }
                    )
                }

                item {
                    Text("Previous Salary Slips (${ownPayslips.size})", style = MaterialTheme.typography.titleMedium)
                }

                if (ownPayslips.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Illustrative Payslip Ready Above",
                            message = "When Accounts Admin finalizes your monthly payroll, all locked PDF payslips are stored here for offline viewing."
                        )
                    }
                } else {
                    items(ownPayslips, key = { it.id.ifBlank { "${it.employeeCode}_${it.periodKey}" } }) { slip ->
                        ElevatedCard(shape = MaterialTheme.shapes.medium) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${slip.periodLabel} • ${slip.employeeName}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${slip.employeeCode} • Net: ${UaeTimeUtils.formatAed(slip.totalPayableAed)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "${slip.paymentStatus.replace("_", " ")} ${if (slip.locked) "• LOCKED" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        val file = PdfReportGenerator.generatePayslipPdf(context, slip)
                                        onShowMessage("PDF saved: ${file.name}")
                                        PdfReportGenerator.openOrShareFile(context, file, "application/pdf", "Open JAB Salary Slip")
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Download PDF payslip")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Identity & UAE Visa Vault", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Encrypted storage with audit-logged access",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (role.isAdminRole) {
                            FilledTonalButton(
                                onClick = { showAddDocDialog = true },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("add_document_button")
                            ) {
                                Icon(Icons.Default.UploadFile, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add")
                            }
                        }
                    }
                }

                if (ownDocuments.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Employee Documents Uploaded",
                            message = "Passport, UAE Visa, Emirates ID, and Labour Contract copies uploaded by HR Admin appear here with expiry reminders."
                        )
                    }
                } else {
                    items(ownDocuments, key = { it.id.ifBlank { "${it.employeeCode}_${it.docType}_${it.documentNumber}" } }) { doc ->
                        val docType = DocumentType.fromRaw(doc.docType)
                        ElevatedCard(shape = MaterialTheme.shapes.medium) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = docType.label,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${doc.title} (${docType.label})", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${doc.employeeCode} • No: ${doc.documentNumber}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        "Expiry: ${doc.expiryDateIso} • ${doc.encryptedRef}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onLogDocumentAccess(doc)
                                        onShowMessage("Verified encrypted access to ${doc.title} (Audit logged)")
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = "View or download document")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDocDialog) {
        AddDocumentDialog(
            profile = profile,
            onDismiss = { showAddDocDialog = false },
            onSave = { doc ->
                onUploadDocument(doc)
                showAddDocDialog = false
            }
        )
    }
}

@Composable
fun PayslipDetailCard(
    payslip: PayslipRecord,
    isIllustrative: Boolean,
    onDownloadPdf: () -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isIllustrative) "JAB Cleaning Service LLC — Sample Payslip" else "${payslip.periodLabel} Payslip",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${payslip.employeeName} (${payslip.employeeCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = payslip.paymentStatus.replace("_", " "),
                    containerColor = StatusSyncedBg,
                    contentColor = StatusSyncedGreen
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Total Payable Salary", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            UaeTimeUtils.formatAed(payslip.totalPayableAed),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Icon(Icons.Default.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
            }

            PayslipLine("Fixed monthly salary", UaeTimeUtils.formatAed(payslip.basicSalaryAed))
            PayslipLine(
                "Approved overtime (${String.format("%.1f", payslip.approvedOvertimeHours)}h @ AED ${payslip.overtimeRateAed.toInt()}/h)",
                UaeTimeUtils.formatAed(payslip.overtimeAmountAed)
            )
            PayslipLine("Approved bonus", UaeTimeUtils.formatAed(payslip.bonusAed))
            PayslipLine("Deductions", "- ${UaeTimeUtils.formatAed(payslip.deductionsAed)}")

            HorizontalDivider()
            Text(
                "Policy: ${payslip.overtimeRuleName} • ${payslip.workingDays} days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onDownloadPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("download_payslip_pdf_button")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download / Open Official PDF Salary Slip")
            }
        }
    }
}

@Composable
private fun PayslipLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun AddDocumentDialog(
    profile: EmployeeProfile,
    onDismiss: () -> Unit,
    onSave: (EmployeeDocument) -> Unit
) {
    var selectedType by remember { mutableStateOf(DocumentType.PASSPORT) }
    var title by remember { mutableStateOf("UAE Residence Visa") }
    var docNumber by remember { mutableStateOf("201/2026/492011") }
    var expiryIso by remember { mutableStateOf("2027-11-30") }
    var fileSummary by remember { mutableStateOf("Attached via Android Photo Picker") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            fileSummary = "Photo attached (${uri.lastPathSegment ?: "selected"})"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload Employee Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DocumentType.PASSPORT, DocumentType.UAE_VISA, DocumentType.EMIRATES_ID).forEach { dt ->
                        FilterChip(
                            selected = selectedType == dt,
                            onClick = {
                                selectedType = dt
                                title = dt.label
                            },
                            label = { Text(dt.label) }
                        )
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Document Title") }, singleLine = true)
                OutlinedTextField(value = docNumber, onValueChange = { docNumber = it }, label = { Text("Document Number") }, singleLine = true)
                OutlinedTextField(value = expiryIso, onValueChange = { expiryIso = it }, label = { Text("Expiry Date (YYYY-MM-DD)") }, singleLine = true)
                OutlinedButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Attach Scan via Photo Picker")
                }
                Text(fileSummary, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    EmployeeDocument(
                        userId = profile.userId,
                        employeeCode = profile.employeeCode,
                        employeeName = profile.fullName,
                        docType = selectedType.name,
                        title = title,
                        documentNumber = docNumber,
                        expiryDateIso = expiryIso,
                        fileUriOrSummary = fileSummary,
                        downloadPermitted = true
                    )
                )
            }) { Text("Save to Vault") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
