const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validAppPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId: uid,
    title: "Trip Architect",
    tagline: "Plan multi-city itineraries with Gemini",
    prompt: "Build a native travel itinerary planner with daily packing lists",
    category: "Travel",
    accentColorHex: "#1A73E8",
    iconKey: "explore",
    templateType: "planner",
    systemPrompt: "You are a concise travel itinerary planner.",
    sampleInputs: ["3 days in Kyoto", "Weekend in Lisbon"],
    features: ["Day-by-day schedule", "Budget estimator", "Packing list"],
    architectureNotes: "MVVM with Compose LazyColumn and Gemini streaming.",
    sampleCodeSnippet: "@Composable fun TripPlannerScreen() { Text(\"Trip\") }",
    pinned: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Unauthenticated user cannot read or write apps", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("apps").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("apps").doc("app_1").set(validAppPayload(ALICE_UID))
  );
});

test("Owner can create, list, pin-update, edit-update, and delete StudioApp", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const appsRef = aliceDb.collection("users").doc(ALICE_UID).collection("apps");

  await assertSucceeds(appsRef.doc("app_1").set(validAppPayload(ALICE_UID)));
  await assertSucceeds(appsRef.get());

  await assertSucceeds(
    appsRef.doc("app_1").update({
      pinned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    appsRef.doc("app_1").update({
      title: "Trip Architect Pro",
      tagline: "Updated tagline",
      prompt: "Updated prompt",
      category: "Travel",
      accentColorHex: "#00B8D9",
      iconKey: "flight",
      templateType: "planner",
      systemPrompt: "Updated system prompt",
      sampleInputs: ["4 days in Tokyo"],
      features: ["Schedule", "Packing"],
      architectureNotes: "Updated notes",
      sampleCodeSnippet: "@Composable fun ProTrip() {}",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(appsRef.doc("app_1").delete());
});

test("Rejects @DocumentId id field, invalid templateType, future timestamp, and immutable createdAt change", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const appsRef = aliceDb.collection("users").doc(ALICE_UID).collection("apps");

  await assertFails(appsRef.doc("app_bad_id").set(validAppPayload(ALICE_UID, { id: "app_bad_id" })));
  await assertFails(appsRef.doc("app_bad_type").set(validAppPayload(ALICE_UID, { templateType: "webview" })));
  await assertFails(appsRef.doc("app_future").set(validAppPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })));

  await assertSucceeds(appsRef.doc("app_1").set(validAppPayload(ALICE_UID)));
  await assertFails(
    appsRef.doc("app_1").update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    appsRef.doc("app_1").update({
      ghostField: "hacked",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Cross-user access to apps and revisions is denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(BOB_UID).collection("apps").doc("bob_app").set(validAppPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("apps").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("apps").doc("bob_app").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("apps").doc("bob_app").update({
      pinned: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("apps").doc("bob_app").delete()
  );
});

test("Revisions subcollection requires existing parent app and rejects updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const appRef = aliceDb.collection("users").doc(ALICE_UID).collection("apps").doc("app_1");
  const revRef = appRef.collection("revisions").doc("rev_1");

  // Orphan revision fails without parent app
  await assertFails(
    revRef.set({
      userId: ALICE_UID,
      instruction: "Add dark mode",
      summary: "Enabled dark mode",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(appRef.set(validAppPayload(ALICE_UID)));

  await assertSucceeds(
    revRef.set({
      userId: ALICE_UID,
      instruction: "Add dark mode",
      summary: "Enabled dark mode",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(appRef.collection("revisions").get());
  await assertFails(revRef.update({ summary: "Tampered" }));
});
