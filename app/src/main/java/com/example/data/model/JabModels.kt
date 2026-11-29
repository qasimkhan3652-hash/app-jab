package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StaffRole(val label: String) {
    SUPER_ADMIN("Super Admin"),
    HR_ADMIN("HR Admin"),
    ACCOUNTS_ADMIN("Accounts Admin"),
    SUPERVISOR("Supervisor"),
    CLEANER("Cleaner"),
    DRIVER("Driver");

    val isAdminRole: Boolean
        get() = this == SUPER_ADMIN || this == HR_ADMIN || this == ACCOUNTS_ADMIN

    companion object {
        fun fromRaw(raw: String?): StaffRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CLEANER
    }
}

enum class PanelMode(val label: String) {
    EMPLOYEE("Employee App"),
    DRIVER("Driver Panel"),
    SUPERVISOR("Supervisor Panel"),
    ADMIN("Admin Dashboard")
}

enum class ShiftStatus(val label: String) {
    ACTIVE("On Shift"),
    COMPLETED("Completed"),
    FLAGGED("Location Flagged"),
    CORRECTION_PENDING("Correction Pending"),
    ABSENT("Absent");

    companion object {
        fun fromRaw(raw: String?): ShiftStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COMPLETED
    }
}

enum class ScheduleStatus(val label: String) {
    PUBLISHED("Published"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): ScheduleStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PUBLISHED
    }
}

enum class ComplaintStatus(val label: String) {
    PENDING("Pending"),
    UNDER_INVESTIGATION("Under Investigation"),
    RESOLVED("Resolved");

    companion object {
        fun fromRaw(raw: String?): ComplaintStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class ComplaintCategory(val label: String) {
    BROKEN_PROPERTY("Broken property"),
    DAMAGED_FURNITURE("Damaged furniture"),
    MISSING_ITEMS("Missing items"),
    CUSTOMER_COMPLAINT("Customer complaint"),
    CLEANING_ISSUE("Cleaning issue"),
    ACCESS_PROBLEM("Access problem"),
    OTHER("Other")
}

enum class VehicleLogStatus(val label: String) {
    OPEN("Trip Active"),
    CLOSED("Completed"),
    FLAGGED("Odometer Flagged");

    companion object {
        fun fromRaw(raw: String?): VehicleLogStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

enum class PaymentStatus(val label: String) {
    DRAFT("Draft"),
    READY_FOR_PAYMENT("Ready for Payment"),
    PAID("Paid");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

enum class DocumentType(val label: String) {
    PASSPORT("Passport"),
    UAE_VISA("UAE Visa"),
    EMIRATES_ID("Emirates ID"),
    LABOUR_CONTRACT("Labour Contract"),
    OTHER("Other Document");

    companion object {
        fun fromRaw(raw: String?): DocumentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class SyncState {
    SYNCED,
    PENDING,
    FAILED
}

enum class GeofenceMode(val label: String) {
    ACCEPT_WITH_WARNING("Accept with Warning"),
    FLAG_FOR_APPROVAL("Flag for Supervisor Approval"),
    REQUIRE_ONSITE("Strict On-Site Warning")
}

@Keep
@IgnoreExtraProperties
data class EmployeeProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = StaffRole.CLEANER.name,
    val department: String = "Residential Cleaning",
    val active: Boolean = true,
    val supervisorId: String = "",
    val assignedVehicleId: String = "",
    val basicSalaryAed: Double = 2500.0,
    val overtimeRateAed: Double = 20.0,
    val trustedDeviceId: String = "",
    val offlineExpiryDays: Long = 7L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShiftRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val supervisorId: String = "",
    val scheduleId: String = "",
    val clientName: String = "",
    val propertyLocation: String = "",
    val unitNumber: String = "",
    val dutyDate: String = "",
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long? = null,
    val breakMinutes: Long = 0L,
    val totalMinutes: Long = 0L,
    val overtimeMinutes: Long = 0L,
    val overtimeApproved: Boolean = false,
    val status: String = ShiftStatus.ACTIVE.name,
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
    val startAccuracy: Double = 0.0,
    val endLat: Double? = null,
    val endLng: Double? = null,
    val endAccuracy: Double? = null,
    val deviceId: String = "",
    val createdOnline: Boolean = true,
    val locationWarning: Boolean = false,
    val correctionReason: String = "",
    val correctedBy: String = "",
    val transactionId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DutySchedule(
    @DocumentId val id: String = "",
    val clientName: String = "",
    val propertyLocation: String = "",
    val unitNumber: String = "",
    val dutyDate: String = "",
    val startTime: String = "08:00",
    val endTime: String = "17:00",
    val assignedUserIds: List<String> = emptyList(),
    val assignedNamesSummary: String = "",
    val supervisorId: String = "",
    val supervisorName: String = "",
    val supervisorPhone: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val specialInstructions: String = "",
    val targetLat: Double = 25.0805,
    val targetLng: Double = 55.1403,
    val geofenceRadiusMeters: Long = 250L,
    val status: String = ScheduleStatus.PUBLISHED.name,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ComplaintReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val supervisorId: String = "",
    val clientName: String = "",
    val propertyLocation: String = "",
    val unitNumber: String = "",
    val category: String = ComplaintCategory.CLEANING_ISSUE.label,
    val description: String = "",
    val photoUrls: List<String> = emptyList(),
    val reportedAtMillis: Long = 0L,
    val gpsLat: Double? = null,
    val gpsLng: Double? = null,
    val status: String = ComplaintStatus.PENDING.name,
    val assignedSupervisorName: String = "",
    val internalComments: String = "",
    val investigationResult: String = "",
    val createdOnline: Boolean = true,
    val transactionId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VehicleLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val driverName: String = "",
    val vehicleReg: String = "",
    val vehicleDetails: String = "",
    val dutyDate: String = "",
    val startKm: Long = 0L,
    val endKm: Long? = null,
    val totalKm: Long = 0L,
    val fuelExpenseAed: Double = 0.0,
    val odometerWarning: Boolean = false,
    val overrideApproved: Boolean = false,
    val damageNotes: String = "",
    val maintenanceNotes: String = "",
    val startLat: Double? = null,
    val startLng: Double? = null,
    val endLat: Double? = null,
    val endLng: Double? = null,
    val status: String = VehicleLogStatus.OPEN.name,
    val createdOnline: Boolean = true,
    val transactionId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PayslipRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val designation: String = "Cleaner",
    val periodLabel: String = "",
    val periodKey: String = "",
    val basicSalaryAed: Double = 2500.0,
    val approvedOvertimeHours: Double = 0.0,
    val overtimeRateAed: Double = 20.0,
    val overtimeAmountAed: Double = 0.0,
    val bonusAed: Double = 0.0,
    val deductionsAed: Double = 0.0,
    val totalPayableAed: Double = 2500.0,
    val paymentStatus: String = PaymentStatus.READY_FOR_PAYMENT.name,
    val locked: Boolean = false,
    val overtimeRuleName: String = "UAE Labour Standard +25%",
    val workingDays: Long = 26L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmployeeDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val docType: String = DocumentType.PASSPORT.name,
    val title: String = "",
    val documentNumber: String = "",
    val expiryDateIso: String = "",
    val fileUriOrSummary: String = "",
    val encryptedRef: String = "",
    val downloadPermitted: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId val id: String = "",
    val title: String = "",
    val body: String = "",
    val audienceRole: String = "ALL",
    val targetUids: List<String> = emptyList(),
    val supervisorId: String = "",
    val authorName: String = "",
    val authorUid: String = "",
    val whatsappFormatted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ClientRecord(
    @DocumentId val id: String = "",
    val name: String = "",
    val contactPhone: String = "",
    val area: String = "",
    val active: Boolean = true,
    val allowedUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PropertyRecord(
    @DocumentId val id: String = "",
    val clientId: String = "",
    val clientName: String = "",
    val name: String = "",
    val locationArea: String = "",
    val unitPrefix: String = "",
    val latitude: Double = 25.0805,
    val longitude: Double = 55.1403,
    val geofenceRadiusMeters: Long = 250L,
    val allowedUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VehicleRecord(
    @DocumentId val id: String = "",
    val registration: String = "",
    val modelDetails: String = "",
    val assignedDriverUid: String = "",
    val assignedDriverName: String = "",
    val currentOdometerKm: Long = 0L,
    val maintenanceStatus: String = "Operational",
    val allowedUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
