package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.local.JabLocalDatabase
import com.example.data.model.EmployeeProfile
import com.example.data.model.PanelMode
import com.example.data.model.StaffRole
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.authStateFlow
import com.example.data.remote.signOut
import com.example.data.repository.JabRepository
import com.example.ui.components.SyncStatusBanner
import com.example.ui.screens.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class JabTab(val label: String, val icon: ImageVector) {
    SHIFT("Shift", Icons.Default.Fingerprint),
    SCHEDULES("Schedules", Icons.Default.CalendarMonth),
    PAYROLL_DOCS("Payroll", Icons.Default.AccountBalanceWallet),
    COMPLAINTS("Complaints", Icons.Default.ReportProblem),
    DRIVER("Driver KM", Icons.Default.DirectionsCar),
    SUPERVISOR("Team", Icons.Default.Groups),
    ADMIN("Admin", Icons.Default.AdminPanelSettings)
}

@Composable
fun JabAppShell(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val viewModel: JabViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        val localDb = JabLocalDatabase.getInstance(app)
                        val repo = JabRepository(db = db, localDb = localDb, appContext = app, auth = auth)
                        JabViewModel(repository = repo, currentUserId = user.uid)
                    }
                }
            )
            AuthenticatedJabContent(
                viewModel = viewModel,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedJabContent(
    viewModel: JabViewModel,
    onSignOut: () -> Unit
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val activePanelMode by viewModel.activePanelMode.collectAsStateWithLifecycle()
    val syncHealth by viewModel.syncHealth.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val shifts by viewModel.shifts.collectAsStateWithLifecycle()
    val schedules by viewModel.schedules.collectAsStateWithLifecycle()
    val complaints by viewModel.complaints.collectAsStateWithLifecycle()
    val vehicleLogs by viewModel.vehicleLogs.collectAsStateWithLifecycle()
    val payslips by viewModel.payslips.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val clients by viewModel.clients.collectAsStateWithLifecycle()
    val properties by viewModel.properties.collectAsStateWithLifecycle()
    val vehicles by viewModel.vehicles.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val syncQueue by viewModel.allSyncQueueHistory.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    when (val state = profileState) {
        ProfileGateState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("Loading JAB Staff workspace...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        ProfileGateState.NeedsOnboarding -> {
            OnboardingProfileScreen(
                onRegister = { code, name, phone, role, dept, devId ->
                    viewModel.registerProfile(code, name, phone, role, dept, devId)
                },
                onSignOut = onSignOut
            )
        }
        is ProfileGateState.Error -> {
            Box(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                ElevatedCard {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Workspace Connection Issue", style = MaterialTheme.typography.titleLarge)
                        Text(state.message, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = onSignOut, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Sign Out & Retry")
                        }
                    }
                }
            }
        }
        is ProfileGateState.Ready -> {
            val profile: EmployeeProfile = state.profile
            val role = StaffRole.fromRaw(profile.role)
            val tabs = remember(activePanelMode) {
                when (activePanelMode) {
                    PanelMode.EMPLOYEE -> listOf(JabTab.SHIFT, JabTab.SCHEDULES, JabTab.PAYROLL_DOCS, JabTab.COMPLAINTS)
                    PanelMode.DRIVER -> listOf(JabTab.DRIVER, JabTab.SHIFT, JabTab.SCHEDULES, JabTab.COMPLAINTS)
                    PanelMode.SUPERVISOR -> listOf(JabTab.SUPERVISOR, JabTab.SCHEDULES, JabTab.COMPLAINTS, JabTab.SHIFT)
                    PanelMode.ADMIN -> listOf(JabTab.ADMIN, JabTab.SCHEDULES, JabTab.PAYROLL_DOCS, JabTab.COMPLAINTS, JabTab.DRIVER)
                }
            }
            var selectedTab by remember(activePanelMode) { mutableStateOf(tabs.first()) }
            var showPanelSwitcher by remember { mutableStateOf(false) }

            if (selectedTab != tabs.first()) {
                BackHandler { selectedTab = tabs.first() }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 700.dp

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text("JAB Staff", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "${activePanelMode.label} • ${profile.employeeCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            actions = {
                                if (role == StaffRole.SUPER_ADMIN) {
                                    Box {
                                        FilledTonalButton(
                                            onClick = { showPanelSwitcher = true },
                                            modifier = Modifier
                                                .padding(end = 4.dp)
                                                .heightIn(min = 40.dp)
                                                .testTag("panel_switcher_button")
                                        ) {
                                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Panel")
                                        }
                                        DropdownMenu(
                                            expanded = showPanelSwitcher,
                                            onDismissRequest = { showPanelSwitcher = false }
                                        ) {
                                            PanelMode.entries.forEach { mode ->
                                                DropdownMenuItem(
                                                    text = { Text(mode.label) },
                                                    onClick = {
                                                        viewModel.selectPanelMode(mode)
                                                        showPanelSwitcher = false
                                                    },
                                                    leadingIcon = {
                                                        if (mode == activePanelMode) {
                                                            Icon(Icons.Default.Check, contentDescription = null)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = onSignOut,
                                    modifier = Modifier.size(48.dp).testTag("sign_out_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar {
                                tabs.forEach { tab ->
                                    NavigationBarItem(
                                        selected = selectedTab == tab,
                                        onClick = { selectedTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, maxLines = 1) },
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail {
                                tabs.forEach { tab ->
                                    NavigationRailItem(
                                        selected = selectedTab == tab,
                                        onClick = { selectedTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .widthIn(max = 840.dp)
                        ) {
                            SyncStatusBanner(
                                syncHealth = syncHealth,
                                offlineTestHold = settings.offlineHoldMode,
                                onSyncNow = { viewModel.triggerManualSync() },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                when (selectedTab) {
                                    JabTab.SHIFT -> EmployeeHomeAndShiftScreen(
                                        profile = profile,
                                        shifts = shifts,
                                        schedules = schedules,
                                        payslips = payslips,
                                        announcements = announcements,
                                        settings = settings,
                                        onStartShift = { sched, client, loc, unit, lat, lng, acc, devId, warn ->
                                            viewModel.startShift(profile, sched, client, loc, unit, lat, lng, acc, devId, warn)
                                        },
                                        onEndShift = { shift, lat, lng, acc, warn ->
                                            viewModel.endShift(shift, lat, lng, acc, warn)
                                        },
                                        onNavigateToPayroll = {
                                            if (JabTab.PAYROLL_DOCS in tabs) selectedTab = JabTab.PAYROLL_DOCS
                                        },
                                        onNavigateToSchedules = {
                                            if (JabTab.SCHEDULES in tabs) selectedTab = JabTab.SCHEDULES
                                        }
                                    )
                                    JabTab.SCHEDULES -> SchedulesAndHoursScreen(
                                        profile = profile,
                                        schedules = schedules,
                                        shifts = shifts,
                                        employees = employees,
                                        onPublishSchedule = { sched -> viewModel.publishSchedule(profile, sched) }
                                    )
                                    JabTab.PAYROLL_DOCS -> PayrollAndDocsScreen(
                                        profile = profile,
                                        payslips = payslips,
                                        documents = documents,
                                        onUploadDocument = { doc -> viewModel.uploadDocument(profile, doc) },
                                        onLogDocumentAccess = { doc -> viewModel.logDocumentAccess(profile, doc) },
                                        onShowMessage = { msg -> viewModel.showMessage(msg) }
                                    )
                                    JabTab.COMPLAINTS -> ComplaintsScreen(
                                        profile = profile,
                                        complaints = complaints,
                                        onSubmitComplaint = { c, p, u, cat, d, photos, lat, lng ->
                                            viewModel.submitComplaint(profile, c, p, u, cat, d, photos, lat, lng)
                                        },
                                        onUpdateComplaint = { id, status, comm, res ->
                                            viewModel.updateComplaint(profile, id, status, comm, res)
                                        }
                                    )
                                    JabTab.DRIVER -> DriverPanelScreen(
                                        profile = profile,
                                        vehicleLogs = vehicleLogs,
                                        vehicles = vehicles,
                                        schedules = schedules,
                                        onStartTrip = { reg, det, km, lat, lng ->
                                            viewModel.startVehicleTrip(profile, reg, det, km, lat, lng)
                                        },
                                        onEndTrip = { log, endKm, fuel, dmg, maint, lat, lng ->
                                            viewModel.endVehicleTrip(log, endKm, fuel, dmg, maint, lat, lng)
                                        },
                                        onApproveOverride = { logId, totalKm ->
                                            viewModel.approveOdometerOverride(profile, logId, totalKm)
                                        }
                                    )
                                    JabTab.SUPERVISOR -> SupervisorPanelScreen(
                                        profile = profile,
                                        teamMembers = employees,
                                        teamShifts = shifts,
                                        teamSchedules = schedules,
                                        teamComplaints = complaints,
                                        onReviewShift = { id, ot, st, reason ->
                                            viewModel.reviewShift(profile, id, ot, st, reason)
                                        },
                                        onPublishAnnouncement = { t, b, uids, wa ->
                                            viewModel.sendAnnouncement(profile, t, b, "TEAM", uids, wa)
                                        }
                                    )
                                    JabTab.ADMIN -> AdminDashboardScreen(
                                        profile = profile,
                                        employees = employees,
                                        shifts = shifts,
                                        schedules = schedules,
                                        payslips = payslips,
                                        complaints = complaints,
                                        vehicleLogs = vehicleLogs,
                                        clients = clients,
                                        properties = properties,
                                        vehicles = vehicles,
                                        auditLogs = auditLogs,
                                        syncQueue = syncQueue,
                                        settings = settings,
                                        onLoadStarterData = { viewModel.loadStarterWorkspace(profile) },
                                        onSaveEmployee = { emp -> viewModel.saveEmployee(profile, emp) },
                                        onReviewShift = { id, ot, st, reason ->
                                            viewModel.reviewShift(profile, id, ot, st, reason)
                                        },
                                        onGeneratePayslip = { slip -> viewModel.savePayslip(profile, slip) },
                                        onAddClient = { n, ph, area -> viewModel.addClient(profile, n, ph, area) },
                                        onAddProperty = { cid, cn, n, a, u, lat, lng, rad ->
                                            viewModel.addProperty(profile, cid, cn, n, a, u, lat, lng, rad)
                                        },
                                        onAddVehicle = { reg, mod, duid, dname, km ->
                                            viewModel.addVehicle(profile, reg, mod, duid, dname, km)
                                        },
                                        onSendAnnouncement = { t, b, aud, uids, wa ->
                                            viewModel.sendAnnouncement(profile, t, b, aud, uids, wa)
                                        },
                                        onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                                        onTriggerSync = { viewModel.triggerManualSync() },
                                        onShowMessage = { msg -> viewModel.showMessage(msg) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
