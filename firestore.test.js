const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_umar";
const MEMBER_UID = "member_ali";
const OUTSIDER_UID = "outsider_eve";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function baseGroupPayload(adminUid, now) {
  return {
    name: "Northern Trip 2026",
    description: "10 friends travelling together",
    tripStartMillis: 1700000000000,
    tripEndMillis: 1700600000000,
    baseCurrency: "USD",
    adminUid: adminUid,
    memberUids: [adminUid],
    inviteCode: "TRIP26",
    balanceCents: 0,
    totalContributionsCents: 0,
    totalExpensesCents: 0,
    lowBalanceThresholdCents: 10000,
    overdraftEnabled: false,
    membersCanAddContribution: true,
    membersCanSubmitExpense: true,
    activeMemberCount: 1,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("groups").get());
  await assertFails(unauthDb.collection("users").doc(ADMIN_UID).get());
  await assertFails(unauthDb.collection("invites").doc("TRIP26").get());
});

test("User profiles are strictly owner-isolated", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    adminDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      displayName: "Umar",
      email: "umar@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(outsiderDb.collection("users").doc(ADMIN_UID).get());
  await assertFails(outsiderDb.collection("users").doc(ADMIN_UID).update({ displayName: "Hack" }));
});

test("Group creation, member addition, contributions, expenses, and outsider isolation", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Create group
  await assertSucceeds(
    adminDb.collection("groups").doc("g1").set(baseGroupPayload(ADMIN_UID, now))
  );

  // Outsider cannot read or query groups
  await assertFails(outsiderDb.collection("groups").doc("g1").get());
  await assertFails(outsiderDb.collection("groups").get());
  await assertFails(outsiderDb.collection("groups").where("memberUids", "array-contains", ADMIN_UID).get());

  // Filtered query by own memberUids succeeds
  await assertSucceeds(
    adminDb.collection("groups").where("memberUids", "array-contains", ADMIN_UID).get()
  );

  // Add member
  await assertSucceeds(
    adminDb.collection("groups").doc("g1").collection("members").doc("m1").set({
      groupId: "g1",
      name: "Umar",
      phone: "",
      linkedUid: ADMIN_UID,
      role: "ADMIN",
      active: true,
      memberUids: [ADMIN_UID],
      totalContributedCents: 0,
      contributionCount: 0,
      totalAllocatedExpenseCents: 0,
      expenseCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Record contribution transaction and update group balance
  await assertSucceeds(
    adminDb.collection("groups").doc("g1").collection("transactions").doc("tx1").set({
      groupId: "g1",
      type: "CONTRIBUTION",
      status: "COMPLETED",
      title: "Contribution from Umar",
      category: "CONTRIBUTION",
      amountCents: 10000,
      originalCurrency: "USD",
      originalAmountCents: 10000,
      exchangeRate: "1.0",
      paymentMethod: "CASH",
      referenceNumber: "",
      notes: "",
      memberId: "m1",
      memberName: "Umar",
      paidByLabel: "Umar",
      allocationMode: "EVERYONE",
      allocations: {},
      receiptUri: "",
      transactionTimeMillis: 1700000100000,
      createdByUid: ADMIN_UID,
      memberUids: [ADMIN_UID],
      clientRequestId: "req_1",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("groups").doc("g1").update({
      balanceCents: 10000,
      totalContributionsCents: 10000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Negative test: Overdraft rejected by rule when overdraftEnabled == false
  await assertFails(
    adminDb.collection("groups").doc("g1").update({
      balanceCents: -5000,
      totalExpensesCents: 15000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Negative test: Deleting a permanent transaction or audit log is strictly forbidden
  await assertFails(
    adminDb.collection("groups").doc("g1").collection("transactions").doc("tx1").delete()
  );

  // Negative test: Ghost field injection fails
  await assertFails(
    adminDb.collection("groups").doc("g1").update({
      ghostField: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Filtered subcollection query succeeds for member; unfiltered fails
  await assertSucceeds(
    adminDb.collection("groups").doc("g1").collection("transactions")
      .where("memberUids", "array-contains", ADMIN_UID).get()
  );
  await assertFails(
    adminDb.collection("groups").doc("g1").collection("transactions").get()
  );
});

test("Invite code lookup and non-admin member permissions", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    adminDb.collection("groups").doc("g1").set(baseGroupPayload(ADMIN_UID, now))
  );
  await assertSucceeds(
    adminDb.collection("invites").doc("TRIP26").set({
      groupId: "g1",
      groupName: "Northern Trip 2026",
      baseCurrency: "USD",
      adminUid: ADMIN_UID,
      adminName: "Umar",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cannot list invites
  await assertFails(memberDb.collection("invites").get());
  // Can get specific invite by code
  await assertSucceeds(memberDb.collection("invites").doc("TRIP26").get());

  // Member joins via atomic 3-op batch (group update + member doc + audit log) without prior group.get()
  const memberBatch = memberDb.batch();
  const joinTime = new Date(Date.now() - 1000);
  memberBatch.update(memberDb.collection("groups").doc("g1"), {
    memberUids: [ADMIN_UID, MEMBER_UID],
    lastInviteCode: "TRIP26",
    activeMemberCount: 2,
    updatedAt: joinTime,
  });
  memberBatch.set(memberDb.collection("groups").doc("g1").collection("members").doc("mem_ali"), {
    groupId: "g1",
    name: "Ali",
    phone: "",
    linkedUid: MEMBER_UID,
    role: "MEMBER",
    active: true,
    memberUids: [MEMBER_UID, ADMIN_UID],
    totalContributedCents: 0,
    contributionCount: 0,
    totalAllocatedExpenseCents: 0,
    expenseCount: 0,
    createdAt: joinTime,
    updatedAt: joinTime,
  });
  memberBatch.set(memberDb.collection("groups").doc("g1").collection("auditLogs").doc("log_join_ali"), {
    groupId: "g1",
    transactionId: "",
    action: "MEMBER_JOINED",
    actorUid: MEMBER_UID,
    actorName: "Ali",
    summary: "Ali joined via invite TRIP26",
    previousSnapshot: "",
    newSnapshot: "Role: MEMBER",
    memberUids: [MEMBER_UID, ADMIN_UID],
    createdAt: joinTime,
  });
  await assertSucceeds(memberBatch.commit());

  // Second user joining with the same invite code also succeeds
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const secondBatch = outsiderDb.batch();
  const joinTime2 = new Date(Date.now() - 500);
  secondBatch.update(outsiderDb.collection("groups").doc("g1"), {
    memberUids: [ADMIN_UID, MEMBER_UID, OUTSIDER_UID],
    lastInviteCode: "TRIP26",
    activeMemberCount: 3,
    updatedAt: joinTime2,
  });
  secondBatch.set(outsiderDb.collection("groups").doc("g1").collection("members").doc("mem_eve"), {
    groupId: "g1",
    name: "Eve",
    phone: "",
    linkedUid: OUTSIDER_UID,
    role: "MEMBER",
    active: true,
    memberUids: [OUTSIDER_UID, ADMIN_UID],
    totalContributedCents: 0,
    contributionCount: 0,
    totalAllocatedExpenseCents: 0,
    expenseCount: 0,
    createdAt: joinTime2,
    updatedAt: joinTime2,
  });
  secondBatch.set(outsiderDb.collection("groups").doc("g1").collection("auditLogs").doc("log_join_eve"), {
    groupId: "g1",
    transactionId: "",
    action: "MEMBER_JOINED",
    actorUid: OUTSIDER_UID,
    actorName: "Eve",
    summary: "Eve joined via invite TRIP26",
    previousSnapshot: "",
    newSnapshot: "Role: MEMBER",
    memberUids: [OUTSIDER_UID, ADMIN_UID],
    createdAt: joinTime2,
  });
  await assertSucceeds(secondBatch.commit());

  // Non-admin member cannot escalate to ADMIN role or edit group settings
  await assertFails(
    memberDb.collection("groups").doc("g1").update({
      overdraftEnabled: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    memberDb.collection("groups").doc("g1").collection("members").doc("m_ali").set({
      groupId: "g1",
      name: "Ali",
      phone: "",
      linkedUid: MEMBER_UID,
      role: "ADMIN",
      active: true,
      memberUids: [ADMIN_UID, MEMBER_UID],
      totalContributedCents: 0,
      contributionCount: 0,
      totalAllocatedExpenseCents: 0,
      expenseCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Non-admin member CAN submit PENDING_APPROVAL expense when membersCanSubmitExpense == true
  await assertSucceeds(
    memberDb.collection("groups").doc("g1").collection("transactions").doc("tx_pending").set({
      groupId: "g1",
      type: "EXPENSE",
      status: "PENDING_APPROVAL",
      title: "Snacks",
      category: "FOOD",
      amountCents: 2000,
      originalCurrency: "USD",
      originalAmountCents: 2000,
      exchangeRate: "1.0",
      paymentMethod: "GROUP_WALLET",
      referenceNumber: "",
      notes: "",
      memberId: "m_ali",
      memberName: "Group Wallet",
      paidByLabel: "Group Wallet",
      allocationMode: "EVERYONE",
      allocations: { m1: 1000, m_ali: 1000 },
      receiptUri: "",
      transactionTimeMillis: 1700000200000,
      createdByUid: MEMBER_UID,
      memberUids: [ADMIN_UID, MEMBER_UID],
      clientRequestId: "req_2",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Non-admin member CANNOT directly create a COMPLETED expense
  await assertFails(
    memberDb.collection("groups").doc("g1").collection("transactions").doc("tx_bypass").set({
      groupId: "g1",
      type: "EXPENSE",
      status: "COMPLETED",
      title: "Bypass",
      category: "FOOD",
      amountCents: 2000,
      originalCurrency: "USD",
      originalAmountCents: 2000,
      exchangeRate: "1.0",
      paymentMethod: "GROUP_WALLET",
      referenceNumber: "",
      notes: "",
      memberId: "m_ali",
      memberName: "Group Wallet",
      paidByLabel: "Group Wallet",
      allocationMode: "EVERYONE",
      allocations: { m1: 1000, m_ali: 1000 },
      receiptUri: "",
      transactionTimeMillis: 1700000200000,
      createdByUid: MEMBER_UID,
      memberUids: [ADMIN_UID, MEMBER_UID],
      clientRequestId: "req_3",
      createdAt: now,
      updatedAt: now,
    })
  );
});
