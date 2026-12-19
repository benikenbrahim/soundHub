import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { test, after } from "node:test";
import { initializeApp, deleteApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { signUp } from "../email.mjs";
import { firestoreFor } from "../firestore.mjs";
import { projectId, documents } from "../firestore-config.mjs";

if (projectId !== "demo-soundhub" || !process.env.FIRESTORE_EMULATOR_HOST) {
  throw new Error("Run with the Firebase emulators");
}
const app = initializeApp({ projectId });
const db = getFirestore(app);
after(() => deleteApp(app));
const session = await signUp(randomUUID() + "@example.test", randomUUID());
const client = firestoreFor(session);

function purchase(type) {
  const orderId = randomUUID();
  return { type, version: 1, orderId, correlationId: orderId, messageId: randomUUID(),
    ownerUid: session.localId, trackId: randomUUID() };
}

async function waitFor(check) {
  for (let i = 0; i < 100; i++) {
    if (await check()) return;
    await new Promise(resolve => setTimeout(resolve, 300));
  }
  assert.fail("Timed out waiting for the Cloud Function");
}

test("a signed-in client cannot inject events or read the private collection", async () => {
  const path = documents + "/purchaseEvents/" + randomUUID();
  for (const method of ["PATCH", "GET"]) {
    const response = await fetch(path, {
      method, headers: { Authorization: "Bearer " + session.idToken, "Content-Type": "application/json" },
      body: method === "PATCH" ? JSON.stringify({ fields: { ownerUid: { stringValue: session.localId } } }) : undefined
    });
    assert.equal(response.status, 403);
  }
});

test("all outcomes preserve correlation and duplicate triggers preserve read status", async () => {
  const events = ["LicenseIssued", "PaymentFailed", "PaymentRefunded"].map(purchase);
  const collection = db.collection("purchaseEvents");
  const [issued] = events;
  await Promise.all(events.map(data => collection.doc(data.messageId).create(data)));
  await waitFor(async () => (await client.listNotifications()).notifications.length === 4);
  const { notifications } = await client.listNotifications();
  assert.deepEqual(notifications.map(n => n.type).sort(),
    ["LicenseIssued", "PaymentFailed", "PaymentRefunded", "PurchaseCompleted"]);
  for (const n of notifications) {
    const source = events.find(e => e.messageId === n.messageId);
    assert.equal(n.correlationId, source.orderId);
    assert.equal(n.trackId, source.trackId);
    assert.equal(n.read, false);
  }
  const license = notifications.find(n => n.type === "LicenseIssued");
  await client.setRead(license.id, true);
  // Replay the same message, with a missing sibling proving the second trigger ran.
  await db.doc("profiles/" + session.localId + "/notifications/" +
    issued.messageId + "-PurchaseCompleted").delete();
  await collection.doc(issued.messageId).delete();
  await collection.doc(issued.messageId).create(issued);
  await waitFor(async () => (await client.listNotifications()).notifications.length === 4);
  const result = await client.listNotifications();
  assert.deepEqual(result.notifications.find(n => n.id === license.id), { ...license, read: true });
});
