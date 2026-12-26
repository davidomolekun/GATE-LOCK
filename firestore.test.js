const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_001";
const BOB = "bob_uid_002";
const CAROL = "carol_uid_003";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE).get());
  await assertFails(db.collection("friendCodes").doc("ABC234").get());
  await assertFails(
    db
      .collection("unlockRequests")
      .where("targetType", "==", "STRANGER_JURY")
      .where("status", "==", "PENDING")
      .get()
  );
});

test("User profile and appLimits are strictly owner-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      displayName: "Alice",
      friendCode: "ABC234",
      pairedGatekeeperIds: [],
      reputationScore: 0,
      dailyGoalMinutes: 180,
      antiBypassEnabled: false,
      cooldownUntilMillis: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE).update({ antiBypassEnabled: true, updatedAt: pastDate() })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("appLimits").doc("com.instagram.android").set({
      packageName: "com.instagram.android",
      appName: "Instagram",
      trackingEnabled: true,
      dailyLimitMinutes: 30,
      unlockMode: "STRANGER_JURY",
      locked: false,
      lockedUntilMillis: 0,
      graceUntilMillis: 0,
      usedMinutesToday: 12,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("appLimits").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE).collection("appLimits").doc("com.instagram.android").get()
  );
});

test("FriendCode lookup allows exact get only and denies listing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(4000);

  await assertSucceeds(
    aliceDb.collection("friendCodes").doc("K9M4P2").set({
      ownerId: ALICE,
      displayName: "Alice",
      createdAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("friendCodes").doc("K9M4P2").get());
  await assertFails(bobDb.collection("friendCodes").get());
  await assertFails(bobDb.collection("friendCodes").doc("K9M4P2").delete());
});

test("Stranger jury request enforces min 50 chars, prevents self-vote and double-vote, and resolves at 2 approvals", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const now = pastDate(5000);

  // Reject too-short reason for STRANGER_JURY
  await assertFails(
    aliceDb.collection("unlockRequests").doc("req_short").set({
      requesterId: ALICE,
      targetType: "STRANGER_JURY",
      targetFriendIds: [],
      appName: "WhatsApp",
      packageName: "com.whatsapp",
      usedMinutesToday: 35,
      reasonText: "Too short reason",
      status: "PENDING",
      approvalsCount: 0,
      denialsCount: 0,
      requiredApprovals: 2,
      graceMinutes: 15,
      voterIds: [],
      expiresAtMillis: Date.now() + 900000,
      createdAt: now,
      updatedAt: now,
    })
  );

  const reqRef = aliceDb.collection("unlockRequests").doc("req_1");
  await assertSucceeds(
    reqRef.set({
      requesterId: ALICE,
      targetType: "STRANGER_JURY",
      targetFriendIds: [],
      appName: "WhatsApp",
      packageName: "com.whatsapp",
      usedMinutesToday: 35,
      reasonText:
        "I need WhatsApp right now to confirm the delivery gate code with the courier waiting downstairs.",
      status: "PENDING",
      approvalsCount: 0,
      denialsCount: 0,
      requiredApprovals: 2,
      graceMinutes: 15,
      voterIds: [],
      expiresAtMillis: Date.now() + 900000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Query aligned with allow list
  await assertSucceeds(
    bobDb
      .collection("unlockRequests")
      .where("targetType", "==", "STRANGER_JURY")
      .where("status", "==", "PENDING")
      .get()
  );

  // Self-vote denied
  const selfBatch = aliceDb.batch();
  selfBatch.set(reqRef.collection("votes").doc(ALICE), {
    voterId: ALICE,
    decision: "APPROVE",
    reasonChip: "Legit need",
    createdAt: pastDate(),
  });
  selfBatch.update(reqRef, {
    approvalsCount: 1,
    voterIds: [ALICE],
    status: "PENDING",
    updatedAt: pastDate(),
  });
  await assertFails(selfBatch.commit());

  // First stranger vote (Bob) succeeds atomically
  const bobReqRef = bobDb.collection("unlockRequests").doc("req_1");
  const bobBatch = bobDb.batch();
  bobBatch.set(bobReqRef.collection("votes").doc(BOB), {
    voterId: BOB,
    decision: "APPROVE",
    reasonChip: "Urgent logistics",
    createdAt: pastDate(),
  });
  bobBatch.update(bobReqRef, {
    approvalsCount: 1,
    denialsCount: 0,
    voterIds: [BOB],
    status: "PENDING",
    updatedAt: pastDate(),
  });
  await assertSucceeds(bobBatch.commit());

  // Double vote by Bob denied
  const bobDup = bobDb.batch();
  bobDup.set(bobReqRef.collection("votes").doc(BOB), {
    voterId: BOB,
    decision: "APPROVE",
    createdAt: pastDate(),
  });
  bobDup.update(bobReqRef, {
    approvalsCount: 2,
    denialsCount: 0,
    voterIds: [BOB, BOB],
    status: "APPROVED",
    updatedAt: pastDate(),
  });
  await assertFails(bobDup.commit());

  // Second stranger vote (Carol) resolves to APPROVED
  const carolReqRef = carolDb.collection("unlockRequests").doc("req_1");
  const carolBatch = carolDb.batch();
  carolBatch.set(carolReqRef.collection("votes").doc(CAROL), {
    voterId: CAROL,
    decision: "APPROVE",
    reasonChip: "Clear reason",
    createdAt: pastDate(),
  });
  carolBatch.update(carolReqRef, {
    approvalsCount: 2,
    denialsCount: 0,
    voterIds: [BOB, CAROL],
    status: "APPROVED",
    updatedAt: pastDate(),
  });
  await assertSucceeds(carolBatch.commit());

  // Terminal state is locked against further updates
  await assertFails(
    aliceDb.collection("unlockRequests").doc("req_1").update({
      status: "PENDING",
      updatedAt: pastDate(),
    })
  );
});
