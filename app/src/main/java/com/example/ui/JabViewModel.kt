package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.model.*
import com.example.data.remote.UaeTimeUtils
import com.example.data.repository.JabRepository
import com.example.data.repository.SyncPayloadSerializer
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface ProfileGateState {
    data object Loading : ProfileGateState
    data object NeedsOnboarding : ProfileGateState
    data class Ready(val profile: EmployeeProfile) : ProfileGateState
    data class Error(val message: String) : ProfileGateState
}

sealed interface SyncHealthState {
    data object OnlineSynced : SyncHealthState
    data class OfflinePending(val pendingCount: Int) : SyncHealthState
    data class SyncFailed(val failedCount: Int, val reason: String) : SyncHealthState
}

data class JabSettingsState(
    val geofenceMode: GeofenceMode = GeofenceMode.ACCEPT_WITH_WARNING,
    val defaultBreakMinutes: Long = 60L,
    val standardDailyMinutes: Long = 480L,
    val overtimeMultiplier: Double = 1.25,
    val offlineHoldMode: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class JabViewModel(
    private val repository: JabRepository,
    val currentUserId: String
) : ViewModel() {

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _settings = MutableStateFlow(JabSettingsState())
    val settings: StateFlow<JabSettingsState> = _settings.asStateFlow()

    private val _selectedPanelMode = MutableStateFlow<PanelMode?>(null)

    val isDeviceOnline: StateFlow<Boolean> = repository.observeNetworkConnectivity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), repository.isCurrentlyOnline())

    val pendingSyncQueue: StateFlow<List<SyncQueueEntity>> = repository.observePendingSyncQueue()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allSyncQueueHistory: StateFlow<List<SyncQueueEntity>> = repository.observeAllSyncQueue()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val syncHealth: StateFlow<SyncHealthState> = combine(
        isDeviceOnline,
        pendingSyncQueue,
        _settings
    ) { online, queue, cfg ->
        val failed = queue.filter { it.status == SyncState.FAILED.name }
        val pending = queue.filter { it.status == SyncState.PENDING.name }
        when {
            failed.isNotEmpty() -> SyncHealthState.SyncFailed(failed.size, failed.first().errorMessage)
            !online || cfg.offlineHoldMode || pending.isNotEmpty() -> SyncHealthState.OfflinePending(pending.size)
            else -> SyncHealthState.OnlineSynced
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SyncHealthState.OnlineSynced)

    val profileState: StateFlow<ProfileGateState> = combine(
        repository.observeUserProfileRemote(currentUserId)
            .map<EmployeeProfile?, Result<EmployeeProfile?>> { Result.success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Remote profile stream error; falling back to local cache", fsErr ?: error)
                emit(Result.failure(fsErr ?: error))
            },
        repository.observeLocalProfile(currentUserId)
    ) { remoteResult, localCached ->
        val remote = remoteResult.getOrNull()
        when {
            remote != null -> ProfileGateState.Ready(remote)
            localCached != null -> ProfileGateState.Ready(
                EmployeeProfile(
                    id = localCached.userId,
                    userId = localCached.userId,
                    employeeCode = localCached.employeeCode,
                    fullName = localCached.fullName,
                    email = localCached.email,
                    phone = localCached.phone,
                    role = localCached.role,
                    department = localCached.department,
                    active = localCached.active,
                    supervisorId = localCached.supervisorId,
                    assignedVehicleId = localCached.assignedVehicleId,
                    basicSalaryAed = localCached.basicSalaryAed,
                    overtimeRateAed = localCached.overtimeRateAed,
                    trustedDeviceId = localCached.trustedDeviceId,
                    offlineExpiryDays = localCached.offlineExpiryDays
                )
            )
            remoteResult.isFailure -> ProfileGateState.Error(
                remoteResult.exceptionOrNull()?.localizedMessage ?: "Failed to load employee profile"
            )
            else -> ProfileGateState.NeedsOnboarding
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ProfileGateState.Loading)

    private val currentRoleFlow: Flow<StaffRole> = profileState
        .map { state ->
            when (state) {
                is ProfileGateState.Ready -> StaffRole.fromRaw(state.profile.role)
                else -> StaffRole.CLEANER
            }
        }
        .distinctUntilChanged()

    val activePanelMode: StateFlow<PanelMode> = combine(currentRoleFlow, _selectedPanelMode) { role, selected ->
        if (selected != null && (role == StaffRole.SUPER_ADMIN || selected == defaultPanelForRole(role))) {
            selected
        } else {
            defaultPanelForRole(role)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PanelMode.EMPLOYEE)

    // Combined Remote + Offline-First Local Shifts
    val shifts: StateFlow<List<LocalShiftEntity>> = currentRoleFlow.flatMapLatest { role ->
        val remoteTrigger = repository.observeShiftsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Shift listener warning", fsErr ?: error)
            }
        val localFlow = if (role.isAdminRole || role == StaffRole.SUPERVISOR) {
            repository.observeAllLocalShifts()
        } else {
            repository.observeLocalShifts(currentUserId)
        }
        combine(localFlow, remoteTrigger.onStart { emit(emptyList()) }) { localList, _ -> localList }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val schedules: StateFlow<List<DutySchedule>> = currentRoleFlow.flatMapLatest { role ->
        val remoteFlow = repository.observeSchedulesRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Schedule listener warning", fsErr ?: error)
            }
        combine(
            repository.observeLocalSchedules(),
            remoteFlow.onStart { emit(emptyList()) }
        ) { local, remote ->
            if (remote.isNotEmpty()) remote
            else local.map { l ->
                DutySchedule(
                    id = l.scheduleId,
                    clientName = l.clientName,
                    propertyLocation = l.propertyLocation,
                    unitNumber = l.unitNumber,
                    dutyDate = l.dutyDate,
                    startTime = l.startTime,
                    endTime = l.endTime,
                    assignedUserIds = l.assignedUserIdsCsv.split(",").filter { it.isNotBlank() },
                    assignedNamesSummary = l.assignedNamesSummary,
                    supervisorId = l.supervisorId,
                    supervisorName = l.supervisorName,
                    supervisorPhone = l.supervisorPhone,
                    driverId = l.driverId,
                    driverName = l.driverName,
                    specialInstructions = l.specialInstructions,
                    targetLat = l.targetLat,
                    targetLng = l.targetLng,
                    geofenceRadiusMeters = l.geofenceRadiusMeters,
                    status = l.status
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val complaints: StateFlow<List<LocalComplaintEntity>> = currentRoleFlow.flatMapLatest { role ->
        val remoteTrigger = repository.observeComplaintsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Complaint listener warning", fsErr ?: error)
            }
        combine(repository.observeLocalComplaints(), remoteTrigger.onStart { emit(emptyList()) }) { local, _ -> local }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val vehicleLogs: StateFlow<List<LocalVehicleLogEntity>> = currentRoleFlow.flatMapLatest { role ->
        val remoteTrigger = repository.observeVehicleLogsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "VehicleLog listener warning", fsErr ?: error)
            }
        combine(repository.observeLocalVehicleLogs(), remoteTrigger.onStart { emit(emptyList()) }) { local, _ -> local }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val payslips: StateFlow<List<PayslipRecord>> = currentRoleFlow.flatMapLatest { role ->
        val remoteFlow = repository.observePayslipsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Payslips listener warning", fsErr ?: error)
            }
        combine(repository.observeLocalPayslips(currentUserId), remoteFlow.onStart { emit(emptyList()) }) { local, remote ->
            if (remote.isNotEmpty()) remote
            else local.map { l ->
                PayslipRecord(
                    id = l.payslipId,
                    userId = l.userId,
                    employeeCode = l.employeeCode,
                    employeeName = l.employeeName,
                    designation = l.designation,
                    periodLabel = l.periodLabel,
                    periodKey = l.periodKey,
                    basicSalaryAed = l.basicSalaryAed,
                    approvedOvertimeHours = l.approvedOvertimeHours,
                    overtimeRateAed = l.overtimeRateAed,
                    overtimeAmountAed = l.overtimeAmountAed,
                    bonusAed = l.bonusAed,
                    deductionsAed = l.deductionsAed,
                    totalPayableAed = l.totalPayableAed,
                    paymentStatus = l.paymentStatus,
                    locked = l.locked,
                    overtimeRuleName = l.overtimeRuleName,
                    workingDays = l.workingDays
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val documents: StateFlow<List<EmployeeDocument>> = currentRoleFlow.flatMapLatest { role ->
        val remoteFlow = repository.observeDocumentsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Documents listener warning", fsErr ?: error)
            }
        combine(repository.observeLocalDocuments(currentUserId), remoteFlow.onStart { emit(emptyList()) }) { local, remote ->
            if (remote.isNotEmpty()) remote
            else local.map { l ->
                EmployeeDocument(
                    id = l.docId,
                    userId = l.userId,
                    employeeCode = l.employeeCode,
                    employeeName = l.employeeName,
                    docType = l.docType,
                    title = l.title,
                    documentNumber = l.documentNumber,
                    expiryDateIso = l.expiryDateIso,
                    fileUriOrSummary = l.fileUriOrSummary,
                    encryptedRef = l.encryptedRef,
                    downloadPermitted = l.downloadPermitted
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val employees: StateFlow<List<EmployeeProfile>> = currentRoleFlow.flatMapLatest { role ->
        repository.observeEmployees(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val announcements: StateFlow<List<Announcement>> = currentRoleFlow.flatMapLatest { role ->
        repository.observeAnnouncementsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val clients: StateFlow<List<ClientRecord>> = currentRoleFlow.flatMapLatest { role ->
        repository.observeClientsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val properties: StateFlow<List<PropertyRecord>> = currentRoleFlow.flatMapLatest { role ->
        repository.observePropertiesRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val vehicles: StateFlow<List<VehicleRecord>> = currentRoleFlow.flatMapLatest { role ->
        repository.observeVehiclesRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = currentRoleFlow.flatMapLatest { role ->
        repository.observeAuditLogsRemote(role, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        viewModelScope.launch {
            combine(isDeviceOnline, _settings) { online, cfg -> online && !cfg.offlineHoldMode }
                .distinctUntilChanged()
                .collect { canSync ->
                    if (canSync) {
                        val count = repository.syncPendingQueue()
                        if (count > 0) {
                            _toastMessage.value = "Synchronised $count pending offline record(s) to central server."
                        }
                    }
                }
        }
    }

    private fun defaultPanelForRole(role: StaffRole): PanelMode = when (role) {
        StaffRole.SUPER_ADMIN, StaffRole.HR_ADMIN, StaffRole.ACCOUNTS_ADMIN -> PanelMode.ADMIN
        StaffRole.SUPERVISOR -> PanelMode.SUPERVISOR
        StaffRole.DRIVER -> PanelMode.DRIVER
        StaffRole.CLEANER -> PanelMode.EMPLOYEE
    }

    fun selectPanelMode(mode: PanelMode) {
        _selectedPanelMode.value = mode
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun updateSettings(transform: (JabSettingsState) -> JabSettingsState) {
        _settings.update(transform)
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            if (_settings.value.offlineHoldMode) {
                _toastMessage.value = "Disable Offline Test Hold in Settings before syncing."
                return@launch
            }
            if (!repository.isCurrentlyOnline()) {
                _toastMessage.value = "Device is offline. Records remain safely queued in SQLite."
                return@launch
            }
            val synced = repository.syncPendingQueue()
            _toastMessage.value = if (synced > 0) {
                "Synchronised $synced queued record(s) successfully."
            } else {
                "All local records are already synchronised."
            }
        }
    }

    fun registerProfile(
        employeeCode: String,
        fullName: String,
        phone: String,
        role: StaffRole,
        department: String,
        deviceId: String
    ) {
        viewModelScope.launch {
            val res = repository.registerInitialProfile(employeeCode, fullName, phone, role, department, deviceId)
            res.onSuccess {
                _toastMessage.value = "Employee profile $employeeCode registered."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to register profile"
            }
        }
    }

    fun startShift(
        profile: EmployeeProfile,
        schedule: DutySchedule?,
        clientName: String,
        propertyLocation: String,
        unitNumber: String,
        lat: Double,
        lng: Double,
        accuracy: Double,
        deviceId: String,
        locationWarning: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.startShiftOfflineFirst(
                profile = profile,
                schedule = schedule,
                clientName = clientName,
                propertyLocation = propertyLocation,
                unitNumber = unitNumber,
                lat = lat,
                lng = lng,
                accuracy = accuracy,
                deviceId = deviceId,
                locationWarning = locationWarning,
                offlineHoldMode = _settings.value.offlineHoldMode
            )
            res.onSuccess {
                val mode = if (repository.isCurrentlyOnline() && !_settings.value.offlineHoldMode) "online" else "offline queue"
                _toastMessage.value = if (locationWarning) {
                    "Shift started ($mode) with geofence warning flagged."
                } else {
                    "Shift started and saved ($mode)."
                }
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Unable to start shift"
            }
        }
    }

    fun endShift(
        shift: LocalShiftEntity,
        lat: Double,
        lng: Double,
        accuracy: Double,
        locationWarning: Boolean
    ) {
        viewModelScope.launch {
            val cfg = _settings.value
            val res = repository.endShiftOfflineFirst(
                shift = shift,
                lat = lat,
                lng = lng,
                accuracy = accuracy,
                breakMinutes = cfg.defaultBreakMinutes,
                standardDailyMinutes = cfg.standardDailyMinutes,
                locationWarning = locationWarning,
                offlineHoldMode = cfg.offlineHoldMode
            )
            res.onSuccess {
                _toastMessage.value = "Shift ended and working hours calculated."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Unable to end shift"
            }
        }
    }

    fun submitComplaint(
        profile: EmployeeProfile,
        clientName: String,
        propertyLocation: String,
        unitNumber: String,
        category: String,
        description: String,
        photoBase64List: List<String>,
        gpsLat: Double?,
        gpsLng: Double?
    ) {
        viewModelScope.launch {
            val res = repository.submitComplaintOfflineFirst(
                profile = profile,
                clientName = clientName,
                propertyLocation = propertyLocation,
                unitNumber = unitNumber,
                category = category,
                description = description,
                photoBase64List = photoBase64List,
                gpsLat = gpsLat,
                gpsLng = gpsLng,
                offlineHoldMode = _settings.value.offlineHoldMode
            )
            res.onSuccess {
                val queued = !repository.isCurrentlyOnline() || _settings.value.offlineHoldMode
                _toastMessage.value = if (queued) {
                    "Complaint & photos saved offline. Will auto-upload when online."
                } else {
                    "Complaint submitted and synchronised."
                }
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to submit complaint"
            }
        }
    }

    fun startVehicleTrip(
        profile: EmployeeProfile,
        vehicleReg: String,
        vehicleDetails: String,
        startKm: Long,
        gpsLat: Double?,
        gpsLng: Double?
    ) {
        viewModelScope.launch {
            val res = repository.startVehicleLogOfflineFirst(
                profile = profile,
                vehicleReg = vehicleReg,
                vehicleDetails = vehicleDetails,
                startKm = startKm,
                gpsLat = gpsLat,
                gpsLng = gpsLng,
                offlineHoldMode = _settings.value.offlineHoldMode
            )
            res.onSuccess {
                _toastMessage.value = "Driver trip started at $startKm KM."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to start vehicle log"
            }
        }
    }

    fun endVehicleTrip(
        log: LocalVehicleLogEntity,
        endKm: Long,
        fuelExpenseAed: Double,
        damageNotes: String,
        maintenanceNotes: String,
        gpsLat: Double?,
        gpsLng: Double?
    ) {
        viewModelScope.launch {
            val res = repository.endVehicleLogOfflineFirst(
                log = log,
                endKm = endKm,
                fuelExpenseAed = fuelExpenseAed,
                damageNotes = damageNotes,
                maintenanceNotes = maintenanceNotes,
                gpsLat = gpsLat,
                gpsLng = gpsLng,
                offlineHoldMode = _settings.value.offlineHoldMode
            )
            res.onSuccess { flagged ->
                _toastMessage.value = if (flagged) {
                    "Warning: Ending KM ($endKm) is lower than Starting KM (${log.startKm}). Trip flagged for admin override."
                } else {
                    "Trip completed: ${endKm - log.startKm} KM recorded."
                }
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to end vehicle log"
            }
        }
    }

    fun loadStarterWorkspace(actor: EmployeeProfile) {
        viewModelScope.launch {
            val res = repository.initializeUaeStarterWorkspace(actor)
            res.onSuccess {
                _toastMessage.value = "Loaded UAE starter clients, DUBAI-12345 fleet, schedule & AED 3,000 sample payslip."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to load starter workspace"
            }
        }
    }

    fun saveEmployee(actor: EmployeeProfile, emp: EmployeeProfile) {
        viewModelScope.launch {
            repository.adminUpsertEmployee(actor, emp).onSuccess {
                _toastMessage.value = "Saved employee ${emp.employeeCode}."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to save employee"
            }
        }
    }

    fun reviewShift(actor: EmployeeProfile, shiftId: String, overtimeApproved: Boolean, status: String, reason: String) {
        viewModelScope.launch {
            repository.approveOrCorrectShift(actor, shiftId, overtimeApproved, status, reason).onSuccess {
                _toastMessage.value = "Shift attendance record updated."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to update shift"
            }
        }
    }

    fun publishSchedule(actor: EmployeeProfile, schedule: DutySchedule) {
        viewModelScope.launch {
            repository.createSchedule(actor, schedule).onSuccess {
                _toastMessage.value = "Schedule published to assigned staff."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to publish schedule"
            }
        }
    }

    fun updateComplaint(actor: EmployeeProfile, complaintId: String, status: ComplaintStatus, comments: String, resultText: String) {
        viewModelScope.launch {
            repository.updateComplaintInvestigation(actor, complaintId, status, comments, resultText).onSuccess {
                _toastMessage.value = "Complaint marked ${status.label}."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to update complaint"
            }
        }
    }

    fun savePayslip(actor: EmployeeProfile, payslip: PayslipRecord) {
        viewModelScope.launch {
            repository.generatePayslip(actor, payslip).onSuccess {
                _toastMessage.value = "Payslip generated for ${payslip.employeeName} (${UaeTimeUtils.formatAed(payslip.totalPayableAed)})."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to generate payslip"
            }
        }
    }

    fun uploadDocument(actor: EmployeeProfile, doc: EmployeeDocument) {
        viewModelScope.launch {
            repository.addEmployeeDocument(actor, doc).onSuccess {
                _toastMessage.value = "Document ${doc.title} added to encrypted vault."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to add document"
            }
        }
    }

    fun sendAnnouncement(actor: EmployeeProfile, title: String, body: String, audienceRole: String, targetUids: List<String>, whatsappFormatted: Boolean) {
        viewModelScope.launch {
            repository.publishAnnouncement(actor, title, body, audienceRole, targetUids, whatsappFormatted).onSuccess {
                _toastMessage.value = "Announcement published."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to publish announcement"
            }
        }
    }

    fun addClient(actor: EmployeeProfile, name: String, phone: String, area: String) {
        viewModelScope.launch {
            val allowed = (employees.value.map { it.userId } + currentUserId).distinct()
            repository.addClient(actor, name, phone, area, allowed).onSuccess {
                _toastMessage.value = "Client $name added."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to add client"
            }
        }
    }

    fun addProperty(actor: EmployeeProfile, clientId: String, clientName: String, name: String, area: String, unitPrefix: String, lat: Double, lng: Double, radius: Long) {
        viewModelScope.launch {
            val allowed = (employees.value.map { it.userId } + currentUserId).distinct()
            repository.addProperty(actor, clientId, clientName, name, area, unitPrefix, lat, lng, radius, allowed).onSuccess {
                _toastMessage.value = "Property $name added."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to add property"
            }
        }
    }

    fun addVehicle(actor: EmployeeProfile, reg: String, model: String, driverUid: String, driverName: String, km: Long) {
        viewModelScope.launch {
            val allowed = (employees.value.map { it.userId } + currentUserId).distinct()
            repository.addVehicle(actor, reg, model, driverUid, driverName, km, allowed).onSuccess {
                _toastMessage.value = "Vehicle $reg added."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to add vehicle"
            }
        }
    }

    fun approveOdometerOverride(actor: EmployeeProfile, logId: String, correctedTotalKm: Long) {
        viewModelScope.launch {
            repository.approveVehicleOdometerOverride(actor, logId, correctedTotalKm).onSuccess {
                _toastMessage.value = "Odometer override approved."
            }.onFailure { e ->
                _toastMessage.value = e.localizedMessage ?: "Failed to approve override"
            }
        }
    }

    fun logDocumentAccess(actor: EmployeeProfile, doc: EmployeeDocument) {
        viewModelScope.launch {
            repository.logAuditEvent(actor, "VIEW_OR_DOWNLOAD_DOCUMENT", "documents", doc.id, "${doc.docType} (${doc.documentNumber})")
        }
    }

    companion object {
        private const val TAG = "JabViewModel"
    }
}
