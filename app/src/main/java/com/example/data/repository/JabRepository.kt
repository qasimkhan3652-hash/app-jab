package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.R
import com.example.data.local.*
import com.example.data.model.*
import com.example.data.remote.OperationType
import com.example.data.remote.UaeTimeUtils
import com.example.data.remote.awaitResult
import com.example.data.remote.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.util.UUID

class JabRepository(
    private val db: FirebaseFirestore,
    private val localDb: JabLocalDatabase,
    private val appContext: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        localDb = JabLocalDatabase.getInstance(context.applicationContext),
        appContext = context.applicationContext
    )

    private val dao = localDb.jabDao()

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    fun isCurrentlyOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun observeNetworkConnectivity(): Flow<Boolean> = callbackFlow {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        trySend(isCurrentlyOnline())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }
            override fun onLost(network: Network) {
                trySend(isCurrentlyOnline())
            }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(request, callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    // --- OFFLINE ROOM FLOWS ---
    fun observeLocalProfile(uid: String): Flow<CachedProfileEntity?> = dao.observeProfile(uid)
    fun observeLocalShifts(uid: String): Flow<List<LocalShiftEntity>> = dao.observeUserShifts(uid)
    fun observeAllLocalShifts(): Flow<List<LocalShiftEntity>> = dao.observeAllLocalShifts()
    fun observeLocalSchedules(): Flow<List<LocalScheduleEntity>> = dao.observeSchedules()
    fun observeLocalComplaints(): Flow<List<LocalComplaintEntity>> = dao.observeComplaints()
    fun observeLocalVehicleLogs(): Flow<List<LocalVehicleLogEntity>> = dao.observeVehicleLogs()
    fun observeLocalPayslips(uid: String): Flow<List<LocalPayslipEntity>> = dao.observeUserPayslips(uid)
    fun observeLocalDocuments(uid: String): Flow<List<LocalDocumentEntity>> = dao.observeUserDocuments(uid)
    fun observePendingSyncQueue(): Flow<List<SyncQueueEntity>> = dao.observePendingQueue()
    fun observeAllSyncQueue(): Flow<List<SyncQueueEntity>> = dao.observeAllQueueItems()

    // --- REALTIME FIRESTORE OBSERVATION ---
    fun observeUserProfileRemote(uid: String): Flow<EmployeeProfile?> {
        if (uid.isBlank()) return flowOf(null)
        return db.collection("users").document(uid)
            .snapshots()
            .map { snap ->
                snap.toObject(EmployeeProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .onEach { profile ->
                if (profile != null) {
                    dao.upsertProfile(
                        CachedProfileEntity(
                            userId = profile.userId.ifBlank { uid },
                            employeeCode = profile.employeeCode,
                            fullName = profile.fullName,
                            email = profile.email,
                            phone = profile.phone,
                            role = profile.role,
                            department = profile.department,
                            active = profile.active,
                            supervisorId = profile.supervisorId,
                            assignedVehicleId = profile.assignedVehicleId,
                            basicSalaryAed = profile.basicSalaryAed,
                            overtimeRateAed = profile.overtimeRateAed,
                            trustedDeviceId = profile.trustedDeviceId,
                            offlineExpiryDays = profile.offlineExpiryDays,
                            lastVerifiedOnlineMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, "users/$uid")
                }
                throw error
            }
    }

    fun observeEmployees(role: StaffRole, uid: String): Flow<List<EmployeeProfile>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminRole -> db.collection("users")
            role == StaffRole.SUPERVISOR -> db.collection("users").whereEqualTo("supervisorId", uid)
            else -> db.collection("users").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(EmployeeProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.employeeCode }
        }
    }

    fun observeShiftsRemote(role: StaffRole, uid: String): Flow<List<ShiftRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminRole -> db.collection("shifts")
            role == StaffRole.SUPERVISOR -> db.collection("shifts").whereEqualTo("supervisorId", uid)
            else -> db.collection("shifts").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(ShiftRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.startTimeMillis }
        }.onEach { remote ->
            val entities = remote.map { r ->
                LocalShiftEntity(
                    transactionId = r.transactionId.ifBlank { r.id },
                    userId = r.userId,
                    employeeCode = r.employeeCode,
                    employeeName = r.employeeName,
                    supervisorId = r.supervisorId,
                    scheduleId = r.scheduleId,
                    clientName = r.clientName,
                    propertyLocation = r.propertyLocation,
                    unitNumber = r.unitNumber,
                    dutyDate = r.dutyDate,
                    startTimeMillis = r.startTimeMillis,
                    endTimeMillis = r.endTimeMillis,
                    breakMinutes = r.breakMinutes,
                    totalMinutes = r.totalMinutes,
                    overtimeMinutes = r.overtimeMinutes,
                    overtimeApproved = r.overtimeApproved,
                    status = r.status,
                    startLat = r.startLat,
                    startLng = r.startLng,
                    startAccuracy = r.startAccuracy,
                    endLat = r.endLat,
                    endLng = r.endLng,
                    endAccuracy = r.endAccuracy,
                    deviceId = r.deviceId,
                    createdOnline = r.createdOnline,
                    locationWarning = r.locationWarning,
                    correctionReason = r.correctionReason,
                    correctedBy = r.correctedBy,
                    syncStatus = SyncState.SYNCED.name
                )
            }
            if (entities.isNotEmpty()) dao.upsertRemoteShiftsPreservingPending(entities)
        }
    }

    fun observeSchedulesRemote(role: StaffRole, uid: String): Flow<List<DutySchedule>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminRole -> db.collection("schedules")
            role == StaffRole.SUPERVISOR -> db.collection("schedules").whereEqualTo("supervisorId", uid)
            else -> db.collection("schedules").whereArrayContains("assignedUserIds", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(DutySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedWith(compareByDescending<DutySchedule> { it.dutyDate }.thenBy { it.startTime })
        }.onEach { remote ->
            val entities = remote.map { s ->
                LocalScheduleEntity(
                    scheduleId = s.id,
                    clientName = s.clientName,
                    propertyLocation = s.propertyLocation,
                    unitNumber = s.unitNumber,
                    dutyDate = s.dutyDate,
                    startTime = s.startTime,
                    endTime = s.endTime,
                    assignedUserIdsCsv = s.assignedUserIds.joinToString(","),
                    assignedNamesSummary = s.assignedNamesSummary,
                    supervisorId = s.supervisorId,
                    supervisorName = s.supervisorName,
                    supervisorPhone = s.supervisorPhone,
                    driverId = s.driverId,
                    driverName = s.driverName,
                    specialInstructions = s.specialInstructions,
                    targetLat = s.targetLat,
                    targetLng = s.targetLng,
                    geofenceRadiusMeters = s.geofenceRadiusMeters,
                    status = s.status
                )
            }
            if (entities.isNotEmpty()) dao.upsertSchedules(entities)
        }
    }

    fun observeComplaintsRemote(role: StaffRole, uid: String): Flow<List<ComplaintReport>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminRole -> db.collection("complaints")
            role == StaffRole.SUPERVISOR -> db.collection("complaints").whereEqualTo("supervisorId", uid)
            else -> db.collection("complaints").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(ComplaintReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.reportedAtMillis }
        }.onEach { remote ->
            val entities = remote.map { c ->
                LocalComplaintEntity(
                    transactionId = c.transactionId.ifBlank { c.id },
                    userId = c.userId,
                    employeeCode = c.employeeCode,
                    employeeName = c.employeeName,
                    supervisorId = c.supervisorId,
                    clientName = c.clientName,
                    propertyLocation = c.propertyLocation,
                    unitNumber = c.unitNumber,
                    category = c.category,
                    description = c.description,
                    photosJson = SyncPayloadSerializer.encodeStringList(c.photoUrls),
                    reportedAtMillis = c.reportedAtMillis,
                    gpsLat = c.gpsLat,
                    gpsLng = c.gpsLng,
                    status = c.status,
                    assignedSupervisorName = c.assignedSupervisorName,
                    internalComments = c.internalComments,
                    investigationResult = c.investigationResult,
                    createdOnline = c.createdOnline,
                    syncStatus = SyncState.SYNCED.name
                )
            }
            if (entities.isNotEmpty()) dao.upsertRemoteComplaintsPreservingPending(entities)
        }
    }

    fun observeVehicleLogsRemote(role: StaffRole, uid: String): Flow<List<VehicleLog>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) {
            db.collection("vehicle_logs")
        } else {
            db.collection("vehicle_logs").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(VehicleLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.dutyDate }
        }.onEach { remote ->
            val entities = remote.map { v ->
                LocalVehicleLogEntity(
                    transactionId = v.transactionId.ifBlank { v.id },
                    userId = v.userId,
                    employeeCode = v.employeeCode,
                    driverName = v.driverName,
                    vehicleReg = v.vehicleReg,
                    vehicleDetails = v.vehicleDetails,
                    dutyDate = v.dutyDate,
                    startKm = v.startKm,
                    endKm = v.endKm,
                    totalKm = v.totalKm,
                    fuelExpenseAed = v.fuelExpenseAed,
                    odometerWarning = v.odometerWarning,
                    overrideApproved = v.overrideApproved,
                    damageNotes = v.damageNotes,
                    maintenanceNotes = v.maintenanceNotes,
                    startLat = v.startLat,
                    startLng = v.startLng,
                    endLat = v.endLat,
                    endLng = v.endLng,
                    status = v.status,
                    createdOnline = v.createdOnline,
                    syncStatus = SyncState.SYNCED.name
                )
            }
            if (entities.isNotEmpty()) dao.upsertRemoteVehicleLogsPreservingPending(entities)
        }
    }

    fun observePayslipsRemote(role: StaffRole, uid: String): Flow<List<PayslipRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) {
            db.collection("payslips")
        } else {
            db.collection("payslips").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(PayslipRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.periodKey }
        }.onEach { remote ->
            val ownEntities = remote.filter { it.userId == uid }.map { p ->
                LocalPayslipEntity(
                    payslipId = p.id,
                    userId = p.userId,
                    employeeCode = p.employeeCode,
                    employeeName = p.employeeName,
                    designation = p.designation,
                    periodLabel = p.periodLabel,
                    periodKey = p.periodKey,
                    basicSalaryAed = p.basicSalaryAed,
                    approvedOvertimeHours = p.approvedOvertimeHours,
                    overtimeRateAed = p.overtimeRateAed,
                    overtimeAmountAed = p.overtimeAmountAed,
                    bonusAed = p.bonusAed,
                    deductionsAed = p.deductionsAed,
                    totalPayableAed = p.totalPayableAed,
                    paymentStatus = p.paymentStatus,
                    locked = p.locked,
                    overtimeRuleName = p.overtimeRuleName,
                    workingDays = p.workingDays
                )
            }
            if (ownEntities.isNotEmpty()) dao.upsertPayslips(ownEntities)
        }
    }

    fun observeDocumentsRemote(role: StaffRole, uid: String): Flow<List<EmployeeDocument>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) {
            db.collection("documents")
        } else {
            db.collection("documents").whereEqualTo("userId", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(EmployeeDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.expiryDateIso }
        }.onEach { remote ->
            val ownDocs = remote.filter { it.userId == uid }.map { d ->
                LocalDocumentEntity(
                    docId = d.id,
                    userId = d.userId,
                    employeeCode = d.employeeCode,
                    employeeName = d.employeeName,
                    docType = d.docType,
                    title = d.title,
                    documentNumber = d.documentNumber,
                    expiryDateIso = d.expiryDateIso,
                    fileUriOrSummary = d.fileUriOrSummary,
                    encryptedRef = d.encryptedRef,
                    downloadPermitted = d.downloadPermitted
                )
            }
            if (ownDocs.isNotEmpty()) dao.upsertDocuments(ownDocs)
        }
    }

    fun observeAnnouncementsRemote(role: StaffRole, uid: String): Flow<List<Announcement>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) {
            db.collection("announcements")
        } else {
            db.collection("announcements").whereArrayContains("targetUids", uid)
        }
        return query.snapshots().map { snap ->
            snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }
    }

    fun observeClientsRemote(role: StaffRole, uid: String): Flow<List<ClientRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) db.collection("clients")
        else db.collection("clients").whereArrayContains("allowedUids", uid)
        return query.snapshots().map {
            it.toObjects(ClientRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
    }

    fun observePropertiesRemote(role: StaffRole, uid: String): Flow<List<PropertyRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) db.collection("properties")
        else db.collection("properties").whereArrayContains("allowedUids", uid)
        return query.snapshots().map {
            it.toObjects(PropertyRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
    }

    fun observeVehiclesRemote(role: StaffRole, uid: String): Flow<List<VehicleRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) db.collection("vehicles")
        else db.collection("vehicles").whereArrayContains("allowedUids", uid)
        return query.snapshots().map {
            it.toObjects(VehicleRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
    }

    fun observeAuditLogsRemote(role: StaffRole, uid: String): Flow<List<AuditLog>> {
        if (uid.isBlank()) return flowOf(emptyList())
        val query = if (role.isAdminRole) db.collection("audit_logs")
        else db.collection("audit_logs").whereEqualTo("actorUid", uid)
        return query.snapshots().map { snap ->
            snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }
    }

    // --- PROFILE & ADMIN SETUP ---
    suspend fun registerInitialProfile(
        employeeCode: String,
        fullName: String,
        phone: String,
        role: StaffRole,
        department: String,
        deviceId: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val email = auth.currentUser?.email ?: "staff@jabcleaning.ae"
        val isBootstrappedAdmin = email.equals("qasimkhan.3652@gmail.com", ignoreCase = true)
        val effectiveRole = if (isBootstrappedAdmin) StaffRole.SUPER_ADMIN else {
            if (role == StaffRole.DRIVER) StaffRole.DRIVER else StaffRole.CLEANER
        }
        val payload = mapOf(
            "userId" to uid,
            "employeeCode" to employeeCode.trim().uppercase(),
            "fullName" to fullName.trim(),
            "email" to email,
            "phone" to phone.trim(),
            "role" to effectiveRole.name,
            "department" to department.trim(),
            "active" to true,
            "basicSalaryAed" to 2500.0,
            "overtimeRateAed" to 20.0,
            "trustedDeviceId" to deviceId,
            "offlineExpiryDays" to 7L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        return try {
            db.collection("users").document(uid).set(payload).awaitResult()
            if (isBootstrappedAdmin) {
                db.collection("admins").document(uid).set(
                    mapOf(
                        "userId" to uid,
                        "email" to email,
                        "grantedBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid")
            Result.failure(e)
        }
    }

    // --- OFFLINE-FIRST SHIFT ATTENDANCE ---
    suspend fun startShiftOfflineFirst(
        profile: EmployeeProfile,
        schedule: DutySchedule?,
        clientName: String,
        propertyLocation: String,
        unitNumber: String,
        lat: Double,
        lng: Double,
        accuracy: Double,
        deviceId: String,
        locationWarning: Boolean,
        offlineHoldMode: Boolean
    ): Result<String> {
        val uid = requireUserId()
        val existingActive = dao.getActiveShiftForUser(uid)
        if (existingActive != null) {
            return Result.failure(IllegalStateException("Duplicate entry prevented: You already have an active shift at ${existingActive.clientName}."))
        }
        val now = System.currentTimeMillis()
        val txId = "shift_${now}_${UUID.randomUUID().toString().take(6)}"
        val onlineNow = isCurrentlyOnline() && !offlineHoldMode
        val entity = LocalShiftEntity(
            transactionId = txId,
            userId = uid,
            employeeCode = profile.employeeCode,
            employeeName = profile.fullName,
            supervisorId = schedule?.supervisorId ?: profile.supervisorId,
            scheduleId = schedule?.id ?: "",
            clientName = clientName.ifBlank { "JAB Direct Assignment" },
            propertyLocation = propertyLocation.ifBlank { "Dubai, UAE" },
            unitNumber = unitNumber.ifBlank { "Unit 1" },
            dutyDate = UaeTimeUtils.todayIso(),
            startTimeMillis = now,
            endTimeMillis = null,
            breakMinutes = 0L,
            totalMinutes = 0L,
            overtimeMinutes = 0L,
            overtimeApproved = false,
            status = if (locationWarning) ShiftStatus.FLAGGED.name else ShiftStatus.ACTIVE.name,
            startLat = lat,
            startLng = lng,
            startAccuracy = accuracy,
            endLat = null,
            endLng = null,
            endAccuracy = null,
            deviceId = deviceId,
            createdOnline = onlineNow,
            locationWarning = locationWarning,
            correctionReason = "",
            correctedBy = "",
            syncStatus = SyncState.PENDING.name
        )
        dao.recordOfflineShiftWithQueue(
            shift = entity,
            queueItem = SyncQueueEntity(
                transactionId = txId,
                entityType = "SHIFT_START",
                collectionName = "shifts",
                documentId = txId,
                operation = "SET",
                payloadJson = SyncPayloadSerializer.encodeShiftCreate(entity),
                originalTimestampMillis = now,
                retryCount = 0,
                status = SyncState.PENDING.name,
                errorMessage = ""
            )
        )
        if (onlineNow) {
            syncPendingQueue()
        }
        return Result.success(txId)
    }

    suspend fun endShiftOfflineFirst(
        shift: LocalShiftEntity,
        lat: Double,
        lng: Double,
        accuracy: Double,
        breakMinutes: Long,
        standardDailyMinutes: Long,
        locationWarning: Boolean,
        offlineHoldMode: Boolean
    ): Result<Unit> {
        val now = System.currentTimeMillis()
        val rawMinutes = ((now - shift.startTimeMillis) / 60000L).coerceAtLeast(1L)
        val netMinutes = (rawMinutes - breakMinutes).coerceAtLeast(1L)
        val overtime = (netMinutes - standardDailyMinutes).coerceAtLeast(0L)
        val finalWarning = shift.locationWarning || locationWarning
        val updated = shift.copy(
            endTimeMillis = now,
            breakMinutes = breakMinutes,
            totalMinutes = netMinutes,
            overtimeMinutes = overtime,
            status = if (finalWarning) ShiftStatus.FLAGGED.name else ShiftStatus.COMPLETED.name,
            endLat = lat,
            endLng = lng,
            endAccuracy = accuracy,
            locationWarning = finalWarning,
            syncStatus = SyncState.PENDING.name
        )
        val queueTxId = "shift_end_${now}_${UUID.randomUUID().toString().take(6)}"
        dao.recordOfflineShiftWithQueue(
            shift = updated,
            queueItem = SyncQueueEntity(
                transactionId = queueTxId,
                entityType = "SHIFT_END",
                collectionName = "shifts",
                documentId = shift.transactionId,
                operation = "UPDATE",
                payloadJson = SyncPayloadSerializer.encodeShiftEndUpdate(updated),
                originalTimestampMillis = now,
                retryCount = 0,
                status = SyncState.PENDING.name,
                errorMessage = ""
            )
        )
        if (isCurrentlyOnline() && !offlineHoldMode) {
            syncPendingQueue()
        }
        return Result.success(Unit)
    }

    // --- OFFLINE-FIRST COMPLAINTS ---
    suspend fun submitComplaintOfflineFirst(
        profile: EmployeeProfile,
        clientName: String,
        propertyLocation: String,
        unitNumber: String,
        category: String,
        description: String,
        photoBase64List: List<String>,
        gpsLat: Double?,
        gpsLng: Double?,
        offlineHoldMode: Boolean
    ): Result<String> {
        val uid = requireUserId()
        val now = System.currentTimeMillis()
        val txId = "comp_${now}_${UUID.randomUUID().toString().take(6)}"
        val onlineNow = isCurrentlyOnline() && !offlineHoldMode
        val entity = LocalComplaintEntity(
            transactionId = txId,
            userId = uid,
            employeeCode = profile.employeeCode,
            employeeName = profile.fullName,
            supervisorId = profile.supervisorId,
            clientName = clientName.trim(),
            propertyLocation = propertyLocation.trim(),
            unitNumber = unitNumber.trim(),
            category = category,
            description = description.trim(),
            photosJson = SyncPayloadSerializer.encodeStringList(photoBase64List.take(5)),
            reportedAtMillis = now,
            gpsLat = gpsLat,
            gpsLng = gpsLng,
            status = ComplaintStatus.PENDING.name,
            assignedSupervisorName = "",
            internalComments = "",
            investigationResult = "",
            createdOnline = onlineNow,
            syncStatus = SyncState.PENDING.name
        )
        dao.recordOfflineComplaintWithQueue(
            complaint = entity,
            queueItem = SyncQueueEntity(
                transactionId = txId,
                entityType = "COMPLAINT",
                collectionName = "complaints",
                documentId = txId,
                operation = "SET",
                payloadJson = SyncPayloadSerializer.encodeComplaintCreate(entity),
                originalTimestampMillis = now,
                retryCount = 0,
                status = SyncState.PENDING.name,
                errorMessage = ""
            )
        )
        if (onlineNow) syncPendingQueue()
        return Result.success(txId)
    }

    // --- OFFLINE-FIRST DRIVER VEHICLE KM LOGS ---
    suspend fun startVehicleLogOfflineFirst(
        profile: EmployeeProfile,
        vehicleReg: String,
        vehicleDetails: String,
        startKm: Long,
        gpsLat: Double?,
        gpsLng: Double?,
        offlineHoldMode: Boolean
    ): Result<String> {
        val uid = requireUserId()
        val now = System.currentTimeMillis()
        val txId = "vtrip_${now}_${UUID.randomUUID().toString().take(6)}"
        val onlineNow = isCurrentlyOnline() && !offlineHoldMode
        val existingOpenTrip = dao.getOpenVehicleLogForUser(uid)
        if (existingOpenTrip != null) {
            return Result.failure(IllegalStateException("An active trip for ${existingOpenTrip.vehicleReg} is already open. End it before starting a new trip."))
        }
        val entity = LocalVehicleLogEntity(
            transactionId = txId,
            userId = uid,
            employeeCode = profile.employeeCode,
            driverName = profile.fullName,
            vehicleReg = vehicleReg.trim().uppercase(),
            vehicleDetails = vehicleDetails.trim(),
            dutyDate = UaeTimeUtils.todayIso(),
            startKm = startKm,
            endKm = null,
            totalKm = 0L,
            fuelExpenseAed = 0.0,
            odometerWarning = false,
            overrideApproved = false,
            damageNotes = "",
            maintenanceNotes = "",
            startLat = gpsLat,
            startLng = gpsLng,
            endLat = null,
            endLng = null,
            status = VehicleLogStatus.OPEN.name,
            createdOnline = onlineNow,
            syncStatus = SyncState.PENDING.name
        )
        dao.recordOfflineVehicleLogWithQueue(
            log = entity,
            queueItem = SyncQueueEntity(
                transactionId = txId,
                entityType = "VEHICLE_START",
                collectionName = "vehicle_logs",
                documentId = txId,
                operation = "SET",
                payloadJson = SyncPayloadSerializer.encodeVehicleStart(entity),
                originalTimestampMillis = now,
                retryCount = 0,
                status = SyncState.PENDING.name,
                errorMessage = ""
            )
        )
        if (onlineNow) syncPendingQueue()
        return Result.success(txId)
    }

    suspend fun endVehicleLogOfflineFirst(
        log: LocalVehicleLogEntity,
        endKm: Long,
        fuelExpenseAed: Double,
        damageNotes: String,
        maintenanceNotes: String,
        gpsLat: Double?,
        gpsLng: Double?,
        offlineHoldMode: Boolean
    ): Result<Boolean> {
        val now = System.currentTimeMillis()
        val invalidOdometer = endKm < log.startKm
        val totalKm = if (invalidOdometer) 0L else (endKm - log.startKm)
        val updated = log.copy(
            endKm = endKm,
            totalKm = totalKm,
            fuelExpenseAed = fuelExpenseAed,
            odometerWarning = invalidOdometer,
            damageNotes = damageNotes.trim(),
            maintenanceNotes = maintenanceNotes.trim(),
            endLat = gpsLat,
            endLng = gpsLng,
            status = if (invalidOdometer) VehicleLogStatus.FLAGGED.name else VehicleLogStatus.CLOSED.name,
            syncStatus = SyncState.PENDING.name
        )
        val queueTxId = "vtrip_end_${now}_${UUID.randomUUID().toString().take(6)}"
        dao.recordOfflineVehicleLogWithQueue(
            log = updated,
            queueItem = SyncQueueEntity(
                transactionId = queueTxId,
                entityType = "VEHICLE_END",
                collectionName = "vehicle_logs",
                documentId = log.transactionId,
                operation = "UPDATE",
                payloadJson = SyncPayloadSerializer.encodeVehicleEndUpdate(updated),
                originalTimestampMillis = now,
                retryCount = 0,
                status = SyncState.PENDING.name,
                errorMessage = ""
            )
        )
        if (isCurrentlyOnline() && !offlineHoldMode) syncPendingQueue()
        return Result.success(invalidOdometer)
    }

    // --- AUTOMATIC SYNC ENGINE ---
    suspend fun syncPendingQueue(): Int {
        if (!isCurrentlyOnline() || auth.currentUser == null) return 0
        val pending = dao.getPendingQueueSnapshot()
        var syncedCount = 0
        for (item in pending) {
            try {
                val docRef = db.collection(item.collectionName).document(item.documentId)
                val isCreate = item.operation == "SET"
                val map = SyncPayloadSerializer.decodeToFirestoreMap(item.payloadJson, isCreate)
                if (isCreate) {
                    docRef.set(map).awaitResult()
                } else {
                    docRef.update(map).awaitResult()
                }
                dao.markEntityAndQueueSynced(
                    collectionName = item.collectionName,
                    documentId = item.documentId,
                    queueTransactionId = item.transactionId,
                    retryCount = item.retryCount
                )
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "${item.collectionName}/${item.documentId}")
                dao.markEntityAndQueueFailed(
                    collectionName = item.collectionName,
                    documentId = item.documentId,
                    queueTransactionId = item.transactionId,
                    retryCount = item.retryCount + 1,
                    errorMessage = e.localizedMessage ?: "Sync failed"
                )
            }
        }
        return syncedCount
    }

    // --- ADMIN / SUPERVISOR MUTATIONS ---
    suspend fun logAuditEvent(actor: EmployeeProfile, action: String, targetType: String, targetId: String, details: String) {
        val uid = auth.currentUser?.uid ?: return
        val id = "aud_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        try {
            db.collection("audit_logs").document(id).set(
                mapOf(
                    "actorUid" to uid,
                    "actorName" to actor.fullName,
                    "actorRole" to actor.role,
                    "action" to action,
                    "targetType" to targetType,
                    "targetId" to targetId,
                    "details" to details,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "audit_logs/$id")
        }
    }

    suspend fun adminUpsertEmployee(actor: EmployeeProfile, emp: EmployeeProfile): Result<Unit> {
        val targetUid = emp.userId.ifBlank { "emp_${System.currentTimeMillis()}" }
        return try {
            val existing = db.collection("users").document(targetUid).get().awaitResult()
            if (existing.exists()) {
                db.collection("users").document(targetUid).update(
                    mapOf(
                        "employeeCode" to emp.employeeCode,
                        "fullName" to emp.fullName,
                        "phone" to emp.phone,
                        "role" to emp.role,
                        "department" to emp.department,
                        "active" to emp.active,
                        "supervisorId" to emp.supervisorId,
                        "assignedVehicleId" to emp.assignedVehicleId,
                        "basicSalaryAed" to emp.basicSalaryAed,
                        "overtimeRateAed" to emp.overtimeRateAed,
                        "offlineExpiryDays" to emp.offlineExpiryDays,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            } else {
                db.collection("users").document(targetUid).set(
                    mapOf(
                        "userId" to targetUid,
                        "employeeCode" to emp.employeeCode,
                        "fullName" to emp.fullName,
                        "email" to emp.email,
                        "phone" to emp.phone,
                        "role" to emp.role,
                        "department" to emp.department,
                        "active" to emp.active,
                        "supervisorId" to emp.supervisorId,
                        "assignedVehicleId" to emp.assignedVehicleId,
                        "basicSalaryAed" to emp.basicSalaryAed,
                        "overtimeRateAed" to emp.overtimeRateAed,
                        "offlineExpiryDays" to emp.offlineExpiryDays,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            logAuditEvent(actor, "UPSERT_EMPLOYEE", "users", targetUid, "Updated ${emp.employeeCode} (${emp.role}), active=${emp.active}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$targetUid")
            Result.failure(e)
        }
    }

    suspend fun approveOrCorrectShift(
        actor: EmployeeProfile,
        shiftId: String,
        overtimeApproved: Boolean,
        status: String,
        reason: String
    ): Result<Unit> {
        return try {
            val map = if (StaffRole.fromRaw(actor.role).isAdminRole) {
                mapOf(
                    "overtimeApproved" to overtimeApproved,
                    "status" to status,
                    "correctionReason" to reason,
                    "correctedBy" to actor.employeeCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "status" to status,
                    "correctionReason" to reason,
                    "correctedBy" to actor.employeeCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            db.collection("shifts").document(shiftId).update(map).awaitResult()
            logAuditEvent(actor, "SHIFT_REVIEW", "shifts", shiftId, "Status=$status, OTApproved=$overtimeApproved: $reason")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "shifts/$shiftId")
            Result.failure(e)
        }
    }

    suspend fun createSchedule(actor: EmployeeProfile, schedule: DutySchedule): Result<Unit> {
        val uid = requireUserId()
        val id = "sched_${System.currentTimeMillis()}"
        return try {
            db.collection("schedules").document(id).set(
                mapOf(
                    "clientName" to schedule.clientName,
                    "propertyLocation" to schedule.propertyLocation,
                    "unitNumber" to schedule.unitNumber,
                    "dutyDate" to schedule.dutyDate,
                    "startTime" to schedule.startTime,
                    "endTime" to schedule.endTime,
                    "assignedUserIds" to schedule.assignedUserIds,
                    "assignedNamesSummary" to schedule.assignedNamesSummary,
                    "supervisorId" to schedule.supervisorId.ifBlank { uid },
                    "supervisorName" to schedule.supervisorName.ifBlank { actor.fullName },
                    "supervisorPhone" to schedule.supervisorPhone.ifBlank { "+971500000000" },
                    "driverId" to schedule.driverId,
                    "driverName" to schedule.driverName,
                    "specialInstructions" to schedule.specialInstructions,
                    "targetLat" to schedule.targetLat,
                    "targetLng" to schedule.targetLng,
                    "geofenceRadiusMeters" to schedule.geofenceRadiusMeters,
                    "status" to ScheduleStatus.PUBLISHED.name,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "PUBLISH_SCHEDULE", "schedules", id, "${schedule.clientName} (${schedule.dutyDate})")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "schedules/$id")
            Result.failure(e)
        }
    }

    suspend fun updateComplaintInvestigation(
        actor: EmployeeProfile,
        complaintId: String,
        newStatus: ComplaintStatus,
        internalComments: String,
        investigationResult: String
    ): Result<Unit> {
        return try {
            db.collection("complaints").document(complaintId).update(
                mapOf(
                    "status" to newStatus.name,
                    "internalComments" to internalComments,
                    "investigationResult" to investigationResult,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "COMPLAINT_UPDATE", "complaints", complaintId, "Status=${newStatus.name}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "complaints/$complaintId")
            Result.failure(e)
        }
    }

    suspend fun generatePayslip(actor: EmployeeProfile, payslip: PayslipRecord): Result<Unit> {
        val id = payslip.id.ifBlank { "pay_${payslip.employeeCode}_${payslip.periodKey}".replace(Regex("[^a-zA-Z0-9_-]"), "_") }
        return try {
            val docRef = db.collection("payslips").document(id)
            val existing = docRef.get().awaitResult()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "employeeCode" to payslip.employeeCode,
                        "employeeName" to payslip.employeeName,
                        "designation" to payslip.designation,
                        "periodLabel" to payslip.periodLabel,
                        "periodKey" to payslip.periodKey,
                        "basicSalaryAed" to payslip.basicSalaryAed,
                        "approvedOvertimeHours" to payslip.approvedOvertimeHours,
                        "overtimeRateAed" to payslip.overtimeRateAed,
                        "overtimeAmountAed" to payslip.overtimeAmountAed,
                        "bonusAed" to payslip.bonusAed,
                        "deductionsAed" to payslip.deductionsAed,
                        "totalPayableAed" to payslip.totalPayableAed,
                        "paymentStatus" to payslip.paymentStatus,
                        "locked" to payslip.locked,
                        "overtimeRuleName" to payslip.overtimeRuleName,
                        "workingDays" to payslip.workingDays,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to payslip.userId,
                        "employeeCode" to payslip.employeeCode,
                        "employeeName" to payslip.employeeName,
                        "designation" to payslip.designation,
                        "periodLabel" to payslip.periodLabel,
                        "periodKey" to payslip.periodKey,
                        "basicSalaryAed" to payslip.basicSalaryAed,
                        "approvedOvertimeHours" to payslip.approvedOvertimeHours,
                        "overtimeRateAed" to payslip.overtimeRateAed,
                        "overtimeAmountAed" to payslip.overtimeAmountAed,
                        "bonusAed" to payslip.bonusAed,
                        "deductionsAed" to payslip.deductionsAed,
                        "totalPayableAed" to payslip.totalPayableAed,
                        "paymentStatus" to payslip.paymentStatus,
                        "locked" to payslip.locked,
                        "overtimeRuleName" to payslip.overtimeRuleName,
                        "workingDays" to payslip.workingDays,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            logAuditEvent(actor, "GENERATE_PAYSLIP", "payslips", id, "Net=${payslip.totalPayableAed} AED (${payslip.periodLabel})")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "payslips/$id")
            Result.failure(e)
        }
    }

    suspend fun addEmployeeDocument(actor: EmployeeProfile, doc: EmployeeDocument): Result<Unit> {
        val id = "doc_${System.currentTimeMillis()}"
        return try {
            db.collection("documents").document(id).set(
                mapOf(
                    "userId" to doc.userId,
                    "employeeCode" to doc.employeeCode,
                    "employeeName" to doc.employeeName,
                    "docType" to doc.docType,
                    "title" to doc.title,
                    "documentNumber" to doc.documentNumber,
                    "expiryDateIso" to doc.expiryDateIso,
                    "fileUriOrSummary" to doc.fileUriOrSummary,
                    "encryptedRef" to "enc://jab-vault/$id",
                    "downloadPermitted" to doc.downloadPermitted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "UPLOAD_DOCUMENT", "documents", id, "${doc.docType} for ${doc.employeeCode}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "documents/$id")
            Result.failure(e)
        }
    }

    suspend fun publishAnnouncement(actor: EmployeeProfile, title: String, body: String, audienceRole: String, targetUids: List<String>, whatsappFormatted: Boolean): Result<Unit> {
        val uid = requireUserId()
        val id = "ann_${System.currentTimeMillis()}"
        return try {
            db.collection("announcements").document(id).set(
                mapOf(
                    "title" to title.trim(),
                    "body" to body.trim(),
                    "audienceRole" to audienceRole,
                    "targetUids" to targetUids.distinct().take(60),
                    "supervisorId" to uid,
                    "authorName" to actor.fullName,
                    "authorUid" to uid,
                    "whatsappFormatted" to whatsappFormatted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "announcements/$id")
            Result.failure(e)
        }
    }

    suspend fun initializeUaeStarterWorkspace(actor: EmployeeProfile): Result<Unit> {
        val uid = requireUserId()
        val allowed = listOf(uid)
        return try {
            val clientRef = db.collection("clients").document("client_emaar")
            if (!clientRef.get().awaitResult().exists()) {
                clientRef.set(
                    mapOf(
                        "name" to "Emaar Hospitality Residences",
                        "contactPhone" to "+97143661688",
                        "area" to "Downtown Dubai",
                        "active" to true,
                        "allowedUids" to allowed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            val propRef = db.collection("properties").document("prop_marina_gate")
            if (!propRef.get().awaitResult().exists()) {
                propRef.set(
                    mapOf(
                        "clientId" to "client_emaar",
                        "clientName" to "Emaar Hospitality Residences",
                        "name" to "Marina Gate Tower 2",
                        "locationArea" to "Dubai Marina, UAE",
                        "unitPrefix" to "Apt 1402",
                        "latitude" to 25.0884,
                        "longitude" to 55.1466,
                        "geofenceRadiusMeters" to 350L,
                        "allowedUids" to allowed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            val vehRef = db.collection("vehicles").document("veh_dubai_12345")
            if (!vehRef.get().awaitResult().exists()) {
                vehRef.set(
                    mapOf(
                        "registration" to "DUBAI-12345",
                        "modelDetails" to "Toyota HiAce Crew Van (White)",
                        "assignedDriverUid" to uid,
                        "assignedDriverName" to actor.fullName,
                        "currentOdometerKm" to 45200L,
                        "maintenanceStatus" to "Operational",
                        "allowedUids" to allowed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            }
            // Sample AED 3,000 payslip matching specification
            generatePayslip(
                actor,
                PayslipRecord(
                    id = "pay_sample_${actor.employeeCode}_2026_11",
                    userId = uid,
                    employeeCode = actor.employeeCode,
                    employeeName = actor.fullName,
                    designation = StaffRole.fromRaw(actor.role).label,
                    periodLabel = "November 2026",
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
                    overtimeRuleName = "UAE Labour Law Standard (+25%)",
                    workingDays = 26L
                )
            )
            // Sample schedule for today
            createSchedule(
                actor,
                DutySchedule(
                    clientName = "Emaar Hospitality Residences",
                    propertyLocation = "Dubai Marina, Marina Gate Tower 2",
                    unitNumber = "Apt 1402",
                    dutyDate = UaeTimeUtils.todayIso(),
                    startTime = "08:00",
                    endTime = "17:00",
                    assignedUserIds = listOf(uid),
                    assignedNamesSummary = actor.fullName,
                    supervisorId = uid,
                    supervisorName = actor.fullName,
                    supervisorPhone = actor.phone.ifBlank { "+971501234567" },
                    driverId = uid,
                    driverName = actor.fullName,
                    specialInstructions = "Deep clean kitchen marble countertops, sanitize balcony glass, verify AC vents.",
                    targetLat = 25.0884,
                    targetLng = 55.1466,
                    geofenceRadiusMeters = 350L
                )
            )
            addEmployeeDocument(
                actor,
                EmployeeDocument(
                    userId = uid,
                    employeeCode = actor.employeeCode,
                    employeeName = actor.fullName,
                    docType = DocumentType.EMIRATES_ID.name,
                    title = "UAE Emirates ID",
                    documentNumber = "784-1992-4829104-1",
                    expiryDateIso = "2027-08-15",
                    fileUriOrSummary = "Verified digital copy stored in encrypted vault",
                    downloadPermitted = true
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "starter_workspace")
            Result.failure(e)
        }
    }

    suspend fun addClient(actor: EmployeeProfile, name: String, phone: String, area: String, allowedUids: List<String>): Result<Unit> {
        val id = "cli_${System.currentTimeMillis()}"
        return try {
            db.collection("clients").document(id).set(
                mapOf(
                    "name" to name.trim(),
                    "contactPhone" to phone.trim(),
                    "area" to area.trim(),
                    "active" to true,
                    "allowedUids" to allowedUids.distinct().take(60),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "ADD_CLIENT", "clients", id, name.trim())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "clients/$id")
            Result.failure(e)
        }
    }

    suspend fun addProperty(
        actor: EmployeeProfile,
        clientId: String,
        clientName: String,
        name: String,
        area: String,
        unitPrefix: String,
        lat: Double,
        lng: Double,
        radiusMeters: Long,
        allowedUids: List<String>
    ): Result<Unit> {
        val id = "prop_${System.currentTimeMillis()}"
        return try {
            db.collection("properties").document(id).set(
                mapOf(
                    "clientId" to clientId,
                    "clientName" to clientName,
                    "name" to name.trim(),
                    "locationArea" to area.trim(),
                    "unitPrefix" to unitPrefix.trim(),
                    "latitude" to lat,
                    "longitude" to lng,
                    "geofenceRadiusMeters" to radiusMeters,
                    "allowedUids" to allowedUids.distinct().take(60),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "ADD_PROPERTY", "properties", id, "$name ($unitPrefix)")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "properties/$id")
            Result.failure(e)
        }
    }

    suspend fun addVehicle(
        actor: EmployeeProfile,
        registration: String,
        modelDetails: String,
        driverUid: String,
        driverName: String,
        odometerKm: Long,
        allowedUids: List<String>
    ): Result<Unit> {
        val id = "veh_${System.currentTimeMillis()}"
        return try {
            db.collection("vehicles").document(id).set(
                mapOf(
                    "registration" to registration.trim().uppercase(),
                    "modelDetails" to modelDetails.trim(),
                    "assignedDriverUid" to driverUid,
                    "assignedDriverName" to driverName,
                    "currentOdometerKm" to odometerKm,
                    "maintenanceStatus" to "Operational",
                    "allowedUids" to allowedUids.distinct().take(60),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "ADD_VEHICLE", "vehicles", id, registration.trim().uppercase())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "vehicles/$id")
            Result.failure(e)
        }
    }

    suspend fun approveVehicleOdometerOverride(actor: EmployeeProfile, logId: String, correctedTotalKm: Long): Result<Unit> {
        return try {
            db.collection("vehicle_logs").document(logId).update(
                mapOf(
                    "overrideApproved" to true,
                    "odometerWarning" to false,
                    "totalKm" to correctedTotalKm,
                    "status" to VehicleLogStatus.CLOSED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
            logAuditEvent(actor, "ODOMETER_OVERRIDE", "vehicle_logs", logId, "Approved totalKm=$correctedTotalKm")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "vehicle_logs/$logId")
            Result.failure(e)
        }
    }
}
