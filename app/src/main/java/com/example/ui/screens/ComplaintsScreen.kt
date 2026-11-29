package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.local.LocalComplaintEntity
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.data.repository.SyncPayloadSerializer
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.LocationHelper
import com.example.util.WhatsAppHelper
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
fun ComplaintsScreen(
    profile: EmployeeProfile,
    complaints: List<LocalComplaintEntity>,
    onSubmitComplaint: (String, String, String, String, String, List<String>, Double?, Double?) -> Unit,
    onUpdateComplaint: (String, ComplaintStatus, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val role = StaffRole.fromRaw(profile.role)

    var showReportForm by remember { mutableStateOf(false) }
    var investigatingTarget by remember { mutableStateOf<LocalComplaintEntity?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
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
                    Text("Complaints & Damage Reports", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Offline-first incident & photo logging",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showReportForm = !showReportForm },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("toggle_complaint_form_button")
                ) {
                    Icon(if (showReportForm) Icons.Default.Close else Icons.Default.AddAPhoto, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (showReportForm) "Close" else "Report")
                }
            }
        }

        if (showReportForm) {
            item {
                ComplaintReportFormCard(
                    profile = profile,
                    onSubmit = { client, loc, unit, cat, desc, photos, lat, lng ->
                        onSubmitComplaint(client, loc, unit, cat, desc, photos, lat, lng)
                        showReportForm = false
                    }
                )
            }
        }

        item {
            Text("Incident Log (${complaints.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (complaints.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Complaints or Damage Reports",
                    message = "Tap Report above to log property damage, missing items, or access issues—even without internet.",
                    actionLabel = "Log Incident Report",
                    onAction = { showReportForm = true }
                )
            }
        } else {
            items(complaints, key = { it.transactionId }) { item ->
                val status = ComplaintStatus.fromRaw(item.status)
                val statusColors = when (status) {
                    ComplaintStatus.PENDING -> StatusPendingAmber to StatusPendingBg
                    ComplaintStatus.UNDER_INVESTIGATION -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
                    ComplaintStatus.RESOLVED -> StatusSyncedGreen to StatusSyncedBg
                }
                val photos = remember(item.photosJson) { SyncPayloadSerializer.decodeStringList(item.photosJson) }

                ElevatedCard(shape = MaterialTheme.shapes.medium) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${item.category} • ${item.clientName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            StatusPill(status.label, statusColors.second, statusColors.first)
                        }
                        Text(
                            "${item.propertyLocation} (${item.unitNumber}) • Reported by ${item.employeeCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(item.description, style = MaterialTheme.typography.bodyMedium)

                        if (photos.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                photos.forEach { encoded ->
                                    val bmp = remember(encoded) { decodeBase64Bitmap(encoded) }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Complaint attachment",
                                            modifier = Modifier
                                                .size(72.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                            }
                        }

                        if (item.internalComments.isNotBlank() || item.investigationResult.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (item.internalComments.isNotBlank()) {
                                        Text("Notes: ${item.internalComments}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (item.investigationResult.isNotBlank()) {
                                        Text("Resolution: ${item.investigationResult}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${UaeTimeUtils.formatDateTime(item.reportedAtMillis)} • Sync: ${item.syncStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                IconButton(
                                    onClick = {
                                        val msg = "*JAB Incident Report (${item.category})*\nClient: ${item.clientName}\nProperty: ${item.propertyLocation} (${item.unitNumber})\nBy: ${item.employeeName} (${item.employeeCode})\nStatus: ${status.label}\nDetails: ${item.description}"
                                        WhatsAppHelper.sendMessage(context, msg)
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Notify via WhatsApp")
                                }
                                if (role.isAdminRole || role == StaffRole.SUPERVISOR) {
                                    FilledTonalButton(
                                        onClick = { investigatingTarget = item },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Review")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (investigatingTarget != null) {
        val target = investigatingTarget!!
        var status by remember(target) { mutableStateOf(ComplaintStatus.fromRaw(target.status)) }
        var comments by remember(target) { mutableStateOf(target.internalComments) }
        var result by remember(target) { mutableStateOf(target.investigationResult) }

        AlertDialog(
            onDismissRequest = { investigatingTarget = null },
            title = { Text("Investigate Complaint") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.clientName} (${target.unitNumber})", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ComplaintStatus.entries.forEach { st ->
                            FilterChip(
                                selected = status == st,
                                onClick = { status = st },
                                label = { Text(st.label) }
                            )
                        }
                    }
                    OutlinedTextField(value = comments, onValueChange = { comments = it }, label = { Text("Internal Comments") }, maxLines = 2)
                    OutlinedTextField(value = result, onValueChange = { result = it }, label = { Text("Investigation Result") }, maxLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateComplaint(target.transactionId, status, comments, result)
                    investigatingTarget = null
                }) { Text("Save Update") }
            },
            dismissButton = {
                TextButton(onClick = { investigatingTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ComplaintReportFormCard(
    profile: EmployeeProfile,
    onSubmit: (String, String, String, String, String, List<String>, Double?, Double?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clientName by remember { mutableStateOf("Emaar Hospitality Residences") }
    var propertyLocation by remember { mutableStateOf("Dubai Marina, Marina Gate Tower 2") }
    var unitNumber by remember { mutableStateOf("Apt 1402") }
    var category by remember { mutableStateOf(ComplaintCategory.DAMAGED_FURNITURE.label) }
    var description by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    val photoBase64List = remember { mutableStateListOf<String>() }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        uris.forEach { uri ->
            compressUriToBase64(context, uri)?.let { encoded ->
                if (photoBase64List.size < 5) photoBase64List.add(encoded)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            compressUriToBase64(context, uri)?.let { encoded ->
                if (photoBase64List.size < 5) photoBase64List.add(encoded)
            }
        }
    }

    ElevatedCard(shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("New Complaint / Damage Report", style = MaterialTheme.typography.titleMedium)
            Text(
                "Reporting Employee: ${profile.fullName} (${profile.employeeCode})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = clientName,
                onValueChange = { clientName = it },
                label = { Text("Client Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("complaint_client_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = propertyLocation,
                    onValueChange = { propertyLocation = it },
                    label = { Text("Property Location *") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = unitNumber,
                    onValueChange = { unitNumber = it },
                    label = { Text("Apt / Villa *") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Complaint Category", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ComplaintCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat.label,
                        onClick = { category = cat.label },
                        label = { Text(cat.label) }
                    )
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Detailed Description *") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("complaint_description_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Gallery (${photoBase64List.size}/5)")
                }
                OutlinedButton(
                    onClick = {
                        val photoDir = File(context.cacheDir, "photos").apply { mkdirs() }
                        val photoFile = File(photoDir, "comp_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                        pendingCameraUri = uri
                        cameraLauncher.launch(uri)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera")
                }
            }

            if (photoBase64List.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    photoBase64List.forEach { encoded ->
                        val bmp = remember(encoded) { decodeBase64Bitmap(encoded) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Selected evidence photo",
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    scope.launch {
                        isSubmitting = true
                        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        val gps = LocationHelper.captureCurrentGps(context, hasLoc)
                        onSubmit(
                            clientName,
                            propertyLocation,
                            unitNumber,
                            category,
                            description,
                            photoBase64List.toList(),
                            if (gps.available) gps.latitude else null,
                            if (gps.available) gps.longitude else null
                        )
                        isSubmitting = false
                    }
                },
                enabled = !isSubmitting && clientName.isNotBlank() && propertyLocation.isNotBlank() && unitNumber.isNotBlank() && description.trim().length >= 3,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("submit_complaint_button")
            ) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isSubmitting) "Saving..." else "Submit Report (Offline-Safe)")
            }
        }
    }
}

private fun compressUriToBase64(context: Context, uri: Uri): String? {
    return try {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        val original = BitmapFactory.decodeStream(stream)
        stream.close()
        if (original == null) return null
        val maxDim = 480
        val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
        val scaled = Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 65, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) {
        null
    }
}

private fun decodeBase64Bitmap(encoded: String): Bitmap? {
    return try {
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}
