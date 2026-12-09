const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .set({
        userId: ALICE_UID,
        title: "Метро",
        amount: 65,
        categoryName: "TRANSPORT",
        timestamp: 1700000000000,
        yearMonth: 202612,
        savedAmount: 0,
        note: "",
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("bonus_states").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("monthly_budgets")
      .doc("202612")
      .get()
  );
});

test("Expenses: owner CRUD, filtered query, immutable fields, and ghost-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const expRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("expenses")
    .doc("exp_1");

  // Valid create (no @DocumentId `id` field, optional bonus omitted)
  await assertSucceeds(
    expRef.set({
      userId: ALICE_UID,
      title: "ВкусВилл",
      amount: 1450.5,
      categoryName: "GROCERIES",
      timestamp: 1733730000000,
      yearMonth: 202612,
      savedAmount: 145.05,
      note: "Молочка и фрукты",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Exact Kotlin query: where("yearMonth", "==", 202612)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .where("yearMonth", "==", 202612)
      .get()
  );

  // Valid partial update applying a Moscow bonus
  await assertSucceeds(
    expRef.update({
      appliedBonusId: "msk_vkusvill_fav",
      appliedBonusTitle: "ВкусВилл — «Любимый продукт» + скидка 10%",
      savedAmount: 217.5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    expRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating immutable userId
  await assertFails(
    expRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/ghost field on create (e.g. redundant @DocumentId `id`)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_2")
      .set({
        id: "exp_2",
        userId: ALICE_UID,
        title: "Кофе",
        amount: 250,
        categoryName: "CAFES",
        timestamp: 1733730000000,
        yearMonth: 202612,
        savedAmount: 0,
        note: "",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject invalid category or non-positive amount or tampered future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_bad_cat")
      .set({
        userId: ALICE_UID,
        title: "Test",
        amount: 100,
        categoryName: "INVALID_CAT",
        timestamp: 1733730000000,
        yearMonth: 202612,
        savedAmount: 0,
        note: "",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_future")
      .set({
        userId: ALICE_UID,
        title: "Future",
        amount: 100,
        categoryName: "OTHER",
        timestamp: 1733730000000,
        yearMonth: 202612,
        savedAmount: 0,
        note: "",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  await assertSucceeds(expRef.delete());
});

test("Bonus states & monthly budgets: owner create/update and bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  const bonusRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("bonus_states")
    .doc("msk_troika_biometry");

  await assertSucceeds(
    bonusRef.set({
      userId: ALICE_UID,
      enabled: true,
      custom: false,
      title: "",
      partner: "",
      categoryName: "",
      discountPercent: 0,
      monthlyFeeRub: 0,
      description: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    bonusRef.update({
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject modifying immutable `custom` flag on bonus update
  await assertFails(
    bonusRef.update({
      custom: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const customBonusRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("bonus_states")
    .doc("custom_1733730000000");

  await assertSucceeds(
    customBonusRef.set({
      userId: ALICE_UID,
      enabled: true,
      custom: true,
      title: "Альфа 7%",
      partner: "Альфа-Банк",
      categoryName: "GROCERIES",
      discountPercent: 7,
      maxMonthlySavingRub: 3000,
      monthlyFeeRub: 0,
      description: "Кешбэк на супермаркеты",
      createdAt: created,
      updatedAt: created,
    })
  );

  const budgetRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("monthly_budgets")
    .doc("202612");

  await assertSucceeds(
    budgetRef.set({
      userId: ALICE_UID,
      yearMonth: 202612,
      limitRub: 60000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    budgetRef.update({
      limitRub: 75000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field on monthly_budgets
  await assertFails(
    budgetRef.update({
      limitRub: 80000,
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read or write Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const created = new Date(Date.now() - 10000);
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("alice_exp")
      .set({
        userId: ALICE_UID,
        title: "Метро",
        amount: 100,
        categoryName: "TRANSPORT",
        timestamp: 1733730000000,
        yearMonth: 202612,
        savedAmount: 18,
        note: "",
        createdAt: created,
        updatedAt: created,
      });
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("monthly_budgets")
      .doc("202612")
      .set({
        userId: ALICE_UID,
        yearMonth: 202612,
        limitRub: 60000,
        createdAt: created,
        updatedAt: created,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("alice_exp")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("alice_exp")
      .update({
        amount: 1,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("alice_exp")
      .delete()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("monthly_budgets")
      .doc("202612")
      .get()
  );
});
