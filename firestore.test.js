const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const BOB_UID = "bob_other_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validShopConfig(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    shopName: "PrintDesk Studio",
    shopAddress: "MG Road, Counter 1",
    currencySymbol: "₹",
    bwSingleRate: 2.0,
    bwDuplexRate: 3.0,
    colorSingleRate: 10.0,
    colorDuplexRate: 18.0,
    a3Multiplier: 2.0,
    bindingFee: 30.0,
    laminationFee: 25.0,
    githubPortalUrl: "https://myshop.github.io/printdesk/",
    appsScriptUrl: "https://script.google.com/macros/s/demo/exec",
    githubRepo: "myshop/printdesk",
    bridgeSecret: "pd_sec_9921",
    autoDeleteHours: 24,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPrinter(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    name: "Canon imageRUNNER 2425",
    systemQueueName: "Canon_iR2425_PCL6",
    printerType: "XEROX_COPIER",
    supportsColor: false,
    supportsDuplex: true,
    supportedSizes: ["A4", "A3", "LEGAL"],
    online: true,
    defaultPrinter: true,
    hostComputer: "Counter-PC-01",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPrintJob(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    ticketCode: "PD-4082",
    customerName: "Aarav Sharma",
    customerPhone: "9876543210",
    fileName: "Semester_Project_Final.pdf",
    fileMimeType: "application/pdf",
    fileSizeBytes: 2450000,
    fileSource: "QR_DRIVE",
    fileUrl: "https://drive.google.com/file/d/abc123/view",
    driveFileId: "abc123",
    pageCount: 12,
    copies: 2,
    colorMode: "COLOR",
    paperSize: "A4",
    sideMode: "DOUBLE",
    orientation: "PORTRAIT",
    pageRange: "All",
    bindingNeeded: true,
    laminationNeeded: false,
    notes: "Spiral bind with clear cover",
    estimatedPrice: 276.0,
    status: "PENDING",
    assignedPrinterId: "",
    assignedPrinterName: "",
    expiresAtMillis: Date.now() + 86400000,
    createdAt: ts,
    updatedAt: ts,
  };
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

test("Unauthenticated users cannot read or write any PrintDesk collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("config").doc("shop").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("printers").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("print_jobs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("config").doc("shop").set(validShopConfig(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("print_jobs").doc("job_1").set(validPrintJob(ALICE_UID))
  );
});

test("ShopConfig: owner create, partial update, shadow field & cross-user checks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("config").doc("shop");

  await assertSucceeds(ref.set(validShopConfig(ALICE_UID)));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      shopName: "Express Xerox Hub",
      bwSingleRate: 1.5,
      autoDeleteHours: 24,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    ref.update({
      shopName: "Hacked",
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    ref.update({
      shopName: "Future Shop",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("config").doc("shop").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("config").doc("shop").update({
      shopName: "Stolen",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("ShopPrinter: owner CRUD, actions, list query, and invalid ID/extra id field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const printersCol = aliceDb.collection("users").doc(ALICE_UID).collection("printers");

  await assertSucceeds(printersCol.doc("printer_1").set(validPrinter(ALICE_UID)));
  await assertSucceeds(printersCol.orderBy("createdAt", "asc").get());

  // Action: toggle online
  await assertSucceeds(
    printersCol.doc("printer_1").update({
      online: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action: set default
  await assertSucceeds(
    printersCol.doc("printer_1").update({
      defaultPrinter: false,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Reject @DocumentId 'id' inside payload
  await assertFails(
    printersCol.doc("printer_2").set({
      ...validPrinter(ALICE_UID),
      id: "printer_2",
    })
  );

  // Reject invalid printerType
  await assertFails(
    printersCol.doc("printer_3").set({
      ...validPrinter(ALICE_UID),
      printerType: "UNKNOWN_TYPE",
    })
  );

  // Cross-user list blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("printers").get());

  // Owner delete succeeds
  await assertSucceeds(printersCol.doc("printer_1").delete());
});

test("PrintJob: create, approve & assign printer, status updates, terminal lock, and 24h delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const jobsCol = aliceDb.collection("users").doc(ALICE_UID).collection("print_jobs");

  // Create job
  await assertSucceeds(jobsCol.doc("job_1").set(validPrintJob(ALICE_UID)));
  // Kotlin repository query: orderBy("createdAt", DESC)
  await assertSucceeds(jobsCol.orderBy("createdAt", "desc").get());

  // Approve & assign to computer printer
  await assertSucceeds(
    jobsCol.doc("job_1").update({
      status: "APPROVED",
      assignedPrinterId: "printer_1",
      assignedPrinterName: "Canon_iR2425_PCL6",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Transition to PRINTING
  await assertSucceeds(
    jobsCol.doc("job_1").update({
      status: "PRINTING",
      updatedAt: new Date(Date.now() - 600),
    })
  );

  // Transition to COMPLETED (terminal)
  await assertSucceeds(
    jobsCol.doc("job_1").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Terminal state lock: cannot update once COMPLETED
  await assertFails(
    jobsCol.doc("job_1").update({
      status: "PENDING",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject ticketCode tampering on an active job
  await assertSucceeds(jobsCol.doc("job_2").set(validPrintJob(ALICE_UID)));
  await assertFails(
    jobsCol.doc("job_2").update({
      ticketCode: "PD-9999",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject approving without assignedPrinterName
  await assertFails(
    jobsCol.doc("job_2").update({
      status: "APPROVED",
      assignedPrinterId: "",
      assignedPrinterName: "",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Cross-user read/delete blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("print_jobs").doc("job_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("print_jobs").doc("job_1").delete());

  // Owner 24-hour auto-cleanup delete succeeds even on COMPLETED job
  await assertSucceeds(jobsCol.doc("job_1").delete());
});
