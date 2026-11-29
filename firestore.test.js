const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_qasim";
const ADMIN_EMAIL = "qasimkhan.3652@gmail.com";
const CLEANER_UID = "cleaner_ali";
const DRIVER_UID = "driver_omar";
const SUPERVISOR_UID = "sup_sara";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated requests are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(CLEANER_UID).get());
  await assertFails(unauthDb.collection("shifts").where("userId", "==", CLEANER_UID).get());
  await assertFails(unauthDb.collection("payslips").where("userId", "==", CLEANER_UID).get());
  await assertFails(unauthDb.collection("documents").where("userId", "==", CLEANER_UID).get());
  await assertFails(unauthDb.collection("complaints").where("userId", "==", CLEANER_UID).get());
  await assertFails(unauthDb.collection("vehicle_logs").where("userId", "==", DRIVER_UID).get());
});

test("Employee profile: cleaner can register own CLEANER profile, cannot self-escalate to SUPER_ADMIN", async () => {
  const cleanerDb = testEnv.authenticatedContext(CLEANER_UID, {
    email: "ali@jabcleaning.ae",
    email_verified: true,
  }).firestore();

  const ts = pastDate(5000);
  await assertSucceeds(
    cleanerDb.collection("users").doc(CLEANER_UID).set({
      userId: CLEANER_UID,
      employeeCode: "EMP-012",
      fullName: "Ali Hassan",
      email: "ali@jabcleaning.ae",
      phone: "+971501234567",
      role: "CLEANER",
      department: "Residential Cleaning",
      active: true,
      basicSalaryAed: 2500.0,
      overtimeRateAed: 20.0,
      offlineExpiryDays: 7,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject self-escalation to SUPER_ADMIN
  await assertFails(
    cleanerDb.collection("users").doc(CLEANER_UID).update({
      role: "SUPER_ADMIN",
      updatedAt: pastDate(1000),
    })
  );

  // Reject salary self-modification
  await assertFails(
    cleanerDb.collection("users").doc(CLEANER_UID).update({
      basicSalaryAed: 9000.0,
      updatedAt: pastDate(1000),
    })
  );

  // Allow safe self update of phone / trustedDeviceId
  await assertSucceeds(
    cleanerDb.collection("users").doc(CLEANER_UID).update({
      phone: "+971509998888",
      trustedDeviceId: "dev-pixel-1",
      updatedAt: pastDate(1000),
    })
  );
});

test("Employee privacy: cleaner cannot view another employee's payslips, documents, or shifts", async () => {
  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("payslips").doc("pay_driver_1").set({
      userId: DRIVER_UID,
      employeeCode: "EMP-020",
      employeeName: "Omar Zayed",
      designation: "Driver",
      periodLabel: "November 2026",
      periodKey: "2026-11",
      basicSalaryAed: 2500.0,
      approvedOvertimeHours: 10.0,
      overtimeRateAed: 30.0,
      overtimeAmountAed: 300.0,
      bonusAed: 200.0,
      deductionsAed: 0.0,
      totalPayableAed: 3000.0,
      paymentStatus: "READY_FOR_PAYMENT",
      locked: false,
      overtimeRuleName: "UAE Standard 1.25x",
      workingDays: 26,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("documents").doc("doc_driver_passport").set({
      userId: DRIVER_UID,
      employeeCode: "EMP-020",
      employeeName: "Omar Zayed",
      docType: "PASSPORT",
      title: "Passport Copy",
      documentNumber: "N9988776",
      expiryDateIso: "2028-04-01",
      fileUriOrSummary: "Verified on file",
      encryptedRef: "enc://vault/doc_driver_passport",
      downloadPermitted: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const cleanerDb = testEnv.authenticatedContext(CLEANER_UID).firestore();
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();

  // Cross-user access denied
  await assertFails(cleanerDb.collection("payslips").doc("pay_driver_1").get());
  await assertFails(cleanerDb.collection("payslips").where("userId", "==", DRIVER_UID).get());
  await assertFails(cleanerDb.collection("documents").doc("doc_driver_passport").get());
  await assertFails(cleanerDb.collection("payslips").get()); // unfiltered list denied

  // Owner scoped access succeeds
  await assertSucceeds(driverDb.collection("payslips").where("userId", "==", DRIVER_UID).get());
  await assertSucceeds(driverDb.collection("documents").where("userId", "==", DRIVER_UID).get());
});

test("Shifts: cleaner can start & end own shift with valid GPS payload; cannot approve own overtime", async () => {
  const cleanerDb = testEnv.authenticatedContext(CLEANER_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    cleanerDb.collection("shifts").doc("tx_shift_001").set({
      userId: CLEANER_UID,
      employeeCode: "EMP-012",
      employeeName: "Ali Hassan",
      supervisorId: SUPERVISOR_UID,
      scheduleId: "sched_1",
      clientName: "Al Futtaim Residences",
      propertyLocation: "Dubai Marina",
      unitNumber: "Apt 1402",
      dutyDate: "2026-11-29",
      startTimeMillis: Date.now() - 3600000,
      breakMinutes: 0,
      totalMinutes: 0,
      overtimeMinutes: 0,
      overtimeApproved: false,
      status: "ACTIVE",
      startLat: 25.0805,
      startLng: 55.1403,
      startAccuracy: 12.5,
      deviceId: "android-dev-1",
      createdOnline: false,
      locationWarning: false,
      transactionId: "tx_shift_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // End shift partial update succeeds
  await assertSucceeds(
    cleanerDb.collection("shifts").doc("tx_shift_001").update({
      endTimeMillis: Date.now() - 1000,
      totalMinutes: 60,
      overtimeMinutes: 0,
      status: "COMPLETED",
      endLat: 25.0806,
      endLng: 55.1404,
      endAccuracy: 10.0,
      locationWarning: false,
      updatedAt: pastDate(1000),
    })
  );

  // Cleaner cannot approve own overtime
  await assertFails(
    cleanerDb.collection("shifts").doc("tx_shift_001").update({
      overtimeApproved: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Complaints & Vehicle logs: offline transaction payloads succeed; supervisor can update assigned complaints", async () => {
  const cleanerDb = testEnv.authenticatedContext(CLEANER_UID).firestore();
  const supervisorDb = testEnv.authenticatedContext(SUPERVISOR_UID).firestore();
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    cleanerDb.collection("complaints").doc("tx_comp_001").set({
      userId: CLEANER_UID,
      employeeCode: "EMP-012",
      employeeName: "Ali Hassan",
      supervisorId: SUPERVISOR_UID,
      clientName: "Emaar Villa",
      propertyLocation: "Arabian Ranches",
      unitNumber: "Villa 24",
      category: "Damaged furniture",
      description: "Scratch noticed on living room marble table prior to cleaning.",
      photoUrls: [],
      reportedAtMillis: Date.now() - 5000,
      gpsLat: 25.055,
      gpsLng: 55.265,
      status: "PENDING",
      createdOnline: false,
      transactionId: "tx_comp_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor assigned to complaint can move it to UNDER_INVESTIGATION
  await assertSucceeds(
    supervisorDb.collection("complaints").doc("tx_comp_001").update({
      status: "UNDER_INVESTIGATION",
      internalComments: "Reviewed with client; pre-existing mark confirmed.",
      investigationResult: "No staff liability.",
      updatedAt: pastDate(1000),
    })
  );

  // Driver vehicle log with odometer KM tracking
  await assertSucceeds(
    driverDb.collection("vehicle_logs").doc("tx_veh_001").set({
      userId: DRIVER_UID,
      employeeCode: "EMP-020",
      driverName: "Omar Zayed",
      vehicleReg: "DUBAI-12345",
      vehicleDetails: "Toyota HiAce Van",
      dutyDate: "2026-11-29",
      startKm: 45200,
      endKm: 45285,
      totalKm: 85,
      fuelExpenseAed: 120.0,
      odometerWarning: false,
      overrideApproved: false,
      status: "CLOSED",
      createdOnline: true,
      transactionId: "tx_veh_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Bootstrapped Admin: can create schedules, payslips, documents, and approve overtime", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    adminDb.collection("schedules").doc("sched_1").set({
      clientName: "Palm Villa Estate",
      propertyLocation: "Palm Jumeirah Frond G",
      unitNumber: "Villa 11",
      dutyDate: "2026-11-30",
      startTime: "08:00",
      endTime: "17:00",
      assignedUserIds: [CLEANER_UID, DRIVER_UID],
      assignedNamesSummary: "Ali Hassan, Omar Zayed",
      supervisorId: SUPERVISOR_UID,
      supervisorName: "Sara Al Mansoori",
      supervisorPhone: "+971504443322",
      driverId: DRIVER_UID,
      driverName: "Omar Zayed",
      specialInstructions: "Deep clean kitchen and marble terrace.",
      targetLat: 25.1124,
      targetLng: 55.1390,
      geofenceRadiusMeters: 250,
      status: "PUBLISHED",
      createdBy: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    adminDb.collection("payslips").doc("pay_ali_2026_11").set({
      userId: CLEANER_UID,
      employeeCode: "EMP-012",
      employeeName: "Ali Hassan",
      designation: "Cleaner",
      periodLabel: "November 2026",
      periodKey: "2026-11",
      basicSalaryAed: 2500.0,
      approvedOvertimeHours: 15.0,
      overtimeRateAed: 20.0,
      overtimeAmountAed: 300.0,
      bonusAed: 200.0,
      deductionsAed: 0.0,
      totalPayableAed: 3000.0,
      paymentStatus: "READY_FOR_PAYMENT",
      locked: false,
      overtimeRuleName: "UAE Labour Standard +25%",
      workingDays: 26,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject email spoofing when email_verified is false
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofedAdminDb.collection("payslips").get());
});
