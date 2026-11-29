package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_profiles")
data class CachedProfileEntity(
    @PrimaryKey val userId: String,
    val employeeCode: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val role: String,
    val department: String,
    val active: Boolean,
    val supervisorId: String,
    val assignedVehicleId: String,
    val basicSalaryAed: Double,
    val overtimeRateAed: Double,
    val trustedDeviceId: String,
    val offlineExpiryDays: Long,
    val lastVerifiedOnlineMillis: Long
)

@Entity(
    tableName = "local_shifts",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["dutyDate"]),
        Index(value = ["syncStatus"]),
        Index(value = ["userId", "status"])
    ]
)
data class LocalShiftEntity(
    @PrimaryKey val transactionId: String,
    val userId: String,
    val employeeCode: String,
    val employeeName: String,
    val supervisorId: String,
    val scheduleId: String,
    val clientName: String,
    val propertyLocation: String,
    val unitNumber: String,
    val dutyDate: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long?,
    val breakMinutes: Long,
    val totalMinutes: Long,
    val overtimeMinutes: Long,
    val overtimeApproved: Boolean,
    val status: String,
    val startLat: Double,
    val startLng: Double,
    val startAccuracy: Double,
    val endLat: Double?,
    val endLng: Double?,
    val endAccuracy: Double?,
    val deviceId: String,
    val createdOnline: Boolean,
    val locationWarning: Boolean,
    val correctionReason: String,
    val correctedBy: String,
    val syncStatus: String // SYNCED, PENDING, FAILED
)

@Entity(
    tableName = "local_schedules",
    indices = [
        Index(value = ["dutyDate"]),
        Index(value = ["supervisorId"])
    ]
)
data class LocalScheduleEntity(
    @PrimaryKey val scheduleId: String,
    val clientName: String,
    val propertyLocation: String,
    val unitNumber: String,
    val dutyDate: String,
    val startTime: String,
    val endTime: String,
    val assignedUserIdsCsv: String,
    val assignedNamesSummary: String,
    val supervisorId: String,
    val supervisorName: String,
    val supervisorPhone: String,
    val driverId: String,
    val driverName: String,
    val specialInstructions: String,
    val targetLat: Double,
    val targetLng: Double,
    val geofenceRadiusMeters: Long,
    val status: String
)

@Entity(
    tableName = "local_complaints",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["status"]),
        Index(value = ["syncStatus"]),
        Index(value = ["reportedAtMillis"])
    ]
)
data class LocalComplaintEntity(
    @PrimaryKey val transactionId: String,
    val userId: String,
    val employeeCode: String,
    val employeeName: String,
    val supervisorId: String,
    val clientName: String,
    val propertyLocation: String,
    val unitNumber: String,
    val category: String,
    val description: String,
    val photosJson: String,
    val reportedAtMillis: Long,
    val gpsLat: Double?,
    val gpsLng: Double?,
    val status: String,
    val assignedSupervisorName: String,
    val internalComments: String,
    val investigationResult: String,
    val createdOnline: Boolean,
    val syncStatus: String
)

@Entity(
    tableName = "local_vehicle_logs",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["vehicleReg"]),
        Index(value = ["dutyDate"]),
        Index(value = ["syncStatus"])
    ]
)
data class LocalVehicleLogEntity(
    @PrimaryKey val transactionId: String,
    val userId: String,
    val employeeCode: String,
    val driverName: String,
    val vehicleReg: String,
    val vehicleDetails: String,
    val dutyDate: String,
    val startKm: Long,
    val endKm: Long?,
    val totalKm: Long,
    val fuelExpenseAed: Double,
    val odometerWarning: Boolean,
    val overrideApproved: Boolean,
    val damageNotes: String,
    val maintenanceNotes: String,
    val startLat: Double?,
    val startLng: Double?,
    val endLat: Double?,
    val endLng: Double?,
    val status: String,
    val createdOnline: Boolean,
    val syncStatus: String
)

@Entity(
    tableName = "local_payslips",
    indices = [Index(value = ["userId", "periodKey"])]
)
data class LocalPayslipEntity(
    @PrimaryKey val payslipId: String,
    val userId: String,
    val employeeCode: String,
    val employeeName: String,
    val designation: String,
    val periodLabel: String,
    val periodKey: String,
    val basicSalaryAed: Double,
    val approvedOvertimeHours: Double,
    val overtimeRateAed: Double,
    val overtimeAmountAed: Double,
    val bonusAed: Double,
    val deductionsAed: Double,
    val totalPayableAed: Double,
    val paymentStatus: String,
    val locked: Boolean,
    val overtimeRuleName: String,
    val workingDays: Long
)

@Entity(
    tableName = "local_documents",
    indices = [Index(value = ["userId", "expiryDateIso"])]
)
data class LocalDocumentEntity(
    @PrimaryKey val docId: String,
    val userId: String,
    val employeeCode: String,
    val employeeName: String,
    val docType: String,
    val title: String,
    val documentNumber: String,
    val expiryDateIso: String,
    val fileUriOrSummary: String,
    val encryptedRef: String,
    val downloadPermitted: Boolean
)

@Entity(
    tableName = "sync_queue",
    indices = [
        Index(value = ["status"]),
        Index(value = ["originalTimestampMillis"]),
        Index(value = ["collectionName", "documentId"])
    ]
)
data class SyncQueueEntity(
    @PrimaryKey val transactionId: String,
    val entityType: String, // SHIFT_START, SHIFT_END, COMPLAINT, VEHICLE_START, VEHICLE_END
    val collectionName: String,
    val documentId: String,
    val operation: String, // SET or UPDATE
    val payloadJson: String,
    val originalTimestampMillis: Long,
    val retryCount: Int,
    val status: String, // PENDING, FAILED, SYNCED
    val errorMessage: String
)

@Dao
interface JabLocalDao {
    // --- PROFILE CACHE ---
    @Query("SELECT * FROM cached_profiles WHERE userId = :uid LIMIT 1")
    fun observeProfile(uid: String): Flow<CachedProfileEntity?>

    @Query("SELECT * FROM cached_profiles WHERE userId = :uid LIMIT 1")
    suspend fun getProfile(uid: String): CachedProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: CachedProfileEntity)

    // --- ATTENDANCE / SHIFTS ---
    @Query("SELECT * FROM local_shifts WHERE userId = :uid ORDER BY startTimeMillis DESC")
    fun observeUserShifts(uid: String): Flow<List<LocalShiftEntity>>

    @Query("SELECT * FROM local_shifts ORDER BY startTimeMillis DESC")
    fun observeAllLocalShifts(): Flow<List<LocalShiftEntity>>

    @Query("SELECT * FROM local_shifts WHERE syncStatus = :syncStatus ORDER BY startTimeMillis DESC")
    fun observeShiftsBySyncStatus(syncStatus: String): Flow<List<LocalShiftEntity>>

    @Query("SELECT * FROM local_shifts WHERE transactionId = :txId LIMIT 1")
    suspend fun getShiftByTx(txId: String): LocalShiftEntity?

    @Query("SELECT * FROM local_shifts WHERE userId = :uid AND endTimeMillis IS NULL AND status != 'ABSENT' LIMIT 1")
    suspend fun getActiveShiftForUser(uid: String): LocalShiftEntity?

    @Query("SELECT transactionId FROM local_shifts WHERE syncStatus != 'SYNCED'")
    suspend fun getUnsyncedShiftIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShift(shift: LocalShiftEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShifts(shifts: List<LocalShiftEntity>)

    @Query("UPDATE local_shifts SET syncStatus = :syncStatus WHERE transactionId = :txId")
    suspend fun updateShiftSyncStatus(txId: String, syncStatus: String)

    // --- SCHEDULES ---
    @Query("SELECT * FROM local_schedules ORDER BY dutyDate DESC, startTime ASC")
    fun observeSchedules(): Flow<List<LocalScheduleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchedules(schedules: List<LocalScheduleEntity>)

    // --- COMPLAINTS & DAMAGE REPORTS ---
    @Query("SELECT * FROM local_complaints ORDER BY reportedAtMillis DESC")
    fun observeComplaints(): Flow<List<LocalComplaintEntity>>

    @Query("SELECT * FROM local_complaints WHERE userId = :uid ORDER BY reportedAtMillis DESC")
    fun observeUserComplaints(uid: String): Flow<List<LocalComplaintEntity>>

    @Query("SELECT * FROM local_complaints WHERE transactionId = :txId LIMIT 1")
    suspend fun getComplaintByTx(txId: String): LocalComplaintEntity?

    @Query("SELECT transactionId FROM local_complaints WHERE syncStatus != 'SYNCED'")
    suspend fun getUnsyncedComplaintIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComplaint(complaint: LocalComplaintEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComplaints(complaints: List<LocalComplaintEntity>)

    @Query("UPDATE local_complaints SET syncStatus = :syncStatus WHERE transactionId = :txId")
    suspend fun updateComplaintSyncStatus(txId: String, syncStatus: String)

    // --- DRIVER VEHICLE & ODOMETER LOGS ---
    @Query("SELECT * FROM local_vehicle_logs ORDER BY dutyDate DESC, startKm DESC")
    fun observeVehicleLogs(): Flow<List<LocalVehicleLogEntity>>

    @Query("SELECT * FROM local_vehicle_logs WHERE userId = :uid ORDER BY dutyDate DESC, startKm DESC")
    fun observeDriverVehicleLogs(uid: String): Flow<List<LocalVehicleLogEntity>>

    @Query("SELECT * FROM local_vehicle_logs WHERE transactionId = :txId LIMIT 1")
    suspend fun getVehicleLogByTx(txId: String): LocalVehicleLogEntity?

    @Query("SELECT * FROM local_vehicle_logs WHERE userId = :uid AND endKm IS NULL LIMIT 1")
    suspend fun getOpenVehicleLogForUser(uid: String): LocalVehicleLogEntity?

    @Query("SELECT transactionId FROM local_vehicle_logs WHERE syncStatus != 'SYNCED'")
    suspend fun getUnsyncedVehicleLogIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicleLog(log: LocalVehicleLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicleLogs(logs: List<LocalVehicleLogEntity>)

    @Query("UPDATE local_vehicle_logs SET syncStatus = :syncStatus WHERE transactionId = :txId")
    suspend fun updateVehicleLogSyncStatus(txId: String, syncStatus: String)

    // --- PAYSLIPS & DOCUMENTS ---
    @Query("SELECT * FROM local_payslips WHERE userId = :uid ORDER BY periodKey DESC")
    fun observeUserPayslips(uid: String): Flow<List<LocalPayslipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayslips(payslips: List<LocalPayslipEntity>)

    @Query("SELECT * FROM local_documents WHERE userId = :uid ORDER BY expiryDateIso ASC")
    fun observeUserDocuments(uid: String): Flow<List<LocalDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocuments(docs: List<LocalDocumentEntity>)

    // --- OFFLINE SYNC QUEUE ---
    @Query("SELECT * FROM sync_queue WHERE status != 'SYNCED' ORDER BY originalTimestampMillis ASC")
    fun observePendingQueue(): Flow<List<SyncQueueEntity>>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status != 'SYNCED'")
    fun observePendingSyncCount(): Flow<Int>

    @Query("SELECT * FROM sync_queue ORDER BY originalTimestampMillis DESC LIMIT 50")
    fun observeAllQueueItems(): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE status != 'SYNCED' ORDER BY originalTimestampMillis ASC")
    suspend fun getPendingQueueSnapshot(): List<SyncQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueSync(item: SyncQueueEntity)

    @Query("UPDATE sync_queue SET status = :status, retryCount = :retryCount, errorMessage = :errorMessage WHERE transactionId = :txId")
    suspend fun updateQueueItemStatus(txId: String, status: String, retryCount: Int, errorMessage: String)

    @Query("DELETE FROM sync_queue WHERE status = 'SYNCED'")
    suspend fun clearSyncedQueue()

    // --- ATOMIC OFFLINE-FIRST TRANSACTIONS ---
    @Transaction
    suspend fun recordOfflineShiftWithQueue(shift: LocalShiftEntity, queueItem: SyncQueueEntity) {
        upsertShift(shift)
        enqueueSync(queueItem)
    }

    @Transaction
    suspend fun recordOfflineComplaintWithQueue(complaint: LocalComplaintEntity, queueItem: SyncQueueEntity) {
        upsertComplaint(complaint)
        enqueueSync(queueItem)
    }

    @Transaction
    suspend fun recordOfflineVehicleLogWithQueue(log: LocalVehicleLogEntity, queueItem: SyncQueueEntity) {
        upsertVehicleLog(log)
        enqueueSync(queueItem)
    }

    @Transaction
    suspend fun markEntityAndQueueSynced(
        collectionName: String,
        documentId: String,
        queueTransactionId: String,
        retryCount: Int
    ) {
        updateQueueItemStatus(queueTransactionId, "SYNCED", retryCount, "")
        when (collectionName) {
            "shifts" -> updateShiftSyncStatus(documentId, "SYNCED")
            "complaints" -> updateComplaintSyncStatus(documentId, "SYNCED")
            "vehicle_logs" -> updateVehicleLogSyncStatus(documentId, "SYNCED")
        }
    }

    @Transaction
    suspend fun markEntityAndQueueFailed(
        collectionName: String,
        documentId: String,
        queueTransactionId: String,
        retryCount: Int,
        errorMessage: String
    ) {
        updateQueueItemStatus(queueTransactionId, "FAILED", retryCount, errorMessage)
        when (collectionName) {
            "shifts" -> updateShiftSyncStatus(documentId, "FAILED")
            "complaints" -> updateComplaintSyncStatus(documentId, "FAILED")
            "vehicle_logs" -> updateVehicleLogSyncStatus(documentId, "FAILED")
        }
    }

    @Transaction
    suspend fun upsertRemoteShiftsPreservingPending(remoteShifts: List<LocalShiftEntity>) {
        val unsyncedIds = getUnsyncedShiftIds().toHashSet()
        val safeUpdates = remoteShifts.filterNot { it.transactionId in unsyncedIds }
        if (safeUpdates.isNotEmpty()) upsertShifts(safeUpdates)
    }

    @Transaction
    suspend fun upsertRemoteComplaintsPreservingPending(remoteComplaints: List<LocalComplaintEntity>) {
        val unsyncedIds = getUnsyncedComplaintIds().toHashSet()
        val safeUpdates = remoteComplaints.filterNot { it.transactionId in unsyncedIds }
        if (safeUpdates.isNotEmpty()) upsertComplaints(safeUpdates)
    }

    @Transaction
    suspend fun upsertRemoteVehicleLogsPreservingPending(remoteLogs: List<LocalVehicleLogEntity>) {
        val unsyncedIds = getUnsyncedVehicleLogIds().toHashSet()
        val safeUpdates = remoteLogs.filterNot { it.transactionId in unsyncedIds }
        if (safeUpdates.isNotEmpty()) upsertVehicleLogs(safeUpdates)
    }
}

@Database(
    entities = [
        CachedProfileEntity::class,
        LocalShiftEntity::class,
        LocalScheduleEntity::class,
        LocalComplaintEntity::class,
        LocalVehicleLogEntity::class,
        LocalPayslipEntity::class,
        LocalDocumentEntity::class,
        SyncQueueEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class JabLocalDatabase : RoomDatabase() {
    abstract fun jabDao(): JabLocalDao

    companion object {
        @Volatile
        private var INSTANCE: JabLocalDatabase? = null

        fun getInstance(context: Context): JabLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JabLocalDatabase::class.java,
                    "jab_staff_offline.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}
