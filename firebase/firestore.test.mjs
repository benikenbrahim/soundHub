import assert from "node:assert/strict";
import { randomBytes } from "node:crypto";
import { test, before, after } from "node:test";
import { getApps, deleteApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { signUp, signIn } from "./email.mjs";
import { setRole } from "./roles.mjs";
import { documents, projectId } from "./firestore-config.mjs";
import { firestoreFor } from "./firestore.mjs";
import { sendNotification } from "./notify.mjs";

if (projectId !== "demo-soundhub" || !process.env.FIRESTORE_EMULATOR_HOST) {
  throw new Error("Tests require the demo-soundhub emulators");
}

let owner, other, client, profile, inbox, notice;

before(async () => {
  const password = randomBytes(24).toString("hex");
  const suffix = randomBytes(6).toString("hex") + "@example.test";
  owner = await signUp("owner-" + suffix, password);
  const email = "other-" + suffix;
  const account = await signUp(email, password);
  await setRole(account.localId, "ADMIN");
  other = await signIn(email, password);
  client = firestoreFor(owner);
  profile = "/profiles/" + owner.localId;
  inbox = profile + "/notifications";
  notice = await sendNotification(owner.localId, "Welcome", "Enjoy SoundHub");
});

after(async () => {
  await Promise.all(getApps().map(deleteApp));
});

// Exercise rules directly without relying on client-side validation.
async function denied(session, path, method = "GET", fields) {
  const headers = { "Content-Type": "application/json" };
  if (session) headers.Authorization = "Bearer " + session.idToken;
  const response = await fetch(documents + path, {
    method, headers, body: fields ? JSON.stringify({ fields }) : undefined
  });
  assert.equal(response.status, 403, method + " " + path);
}

test("create a profile and update one field without losing the other", async () => {
  assert.equal(await client.getProfile(), null);
  await client.saveProfile({ displayName: " Mia ", bio: "Artist" });
  await client.saveProfile({ bio: "Jazz" });
  assert.deepEqual(await client.getProfile(), { displayName: "Mia", bio: "Jazz" });
});

test("reject role changes, forged ownership and invalid profile fields", async () => {
  const name = { displayName: { stringValue: "Mia" } };
  await denied(owner, profile, "PATCH", { ...name, role: { stringValue: "ADMIN" } });
  await denied(owner, profile, "PATCH", { ...name, uid: { stringValue: other.localId } });
  await denied(owner, profile, "PATCH", { displayName: { stringValue: "   " } });
  await denied(owner, profile, "PATCH", { ...name, bio: { stringValue: "x".repeat(501) } });
  await denied(other, "/profiles/" + other.localId, "PATCH", { ...name, role: { stringValue: "ADMIN" } });
  await denied(owner, profile, "PATCH", { ...name, showBadge: { stringValue: "true" } });
  await denied(owner, profile, "PATCH", { ...name, unreadFirst: { integerValue: 1 } });
  await denied(owner, profile, "PATCH", { ...name, avatarVersion: { stringValue: "x".repeat(65) } });
  await denied(owner, profile, "DELETE");
});

test("anonymous users and other accounts including admins cannot access private data", async () => {
  for (const caller of [null, other]) {
    await denied(caller, profile);
    await denied(caller, profile, "PATCH", { displayName: { stringValue: "Changed" } });
    await denied(caller, inbox);
    await denied(caller, inbox + "/" + notice);
    await denied(caller, inbox + "/" + notice + "?updateMask.fieldPaths=read", "PATCH",
      { read: { booleanValue: true } });
  }
  await denied(owner, "/profiles");
  const forged = firestoreFor({ ...other, localId: owner.localId });
  await assert.rejects(forged.getProfile(), { status: 403 });
  await assert.rejects(forged.listNotifications(), { status: 403 });
});

test("notification content is server-owned, including when the caller has an admin claim", async () => {
  const fake = { title: { stringValue: "Forged" }, read: { booleanValue: false } };
  await denied(owner, inbox + "/fake", "PATCH", fake);
  await denied(other, "/profiles/" + other.localId + "/notifications/fake", "PATCH", fake);
  await denied(owner, inbox + "/" + notice, "PATCH", fake);
  await denied(owner, inbox + "/" + notice + "?updateMask.fieldPaths=read", "PATCH",
    { read: { stringValue: "true" } });
  await denied(owner, inbox + "/" + notice, "DELETE");
});

test("list newest first, paginate and toggle only read status", async () => {
  const second = await sendNotification(owner.localId, "New", "Second message");
  const first = await client.listNotifications({ pageSize: 1 });
  assert.equal(first.notifications[0].id, second);
  assert.ok(first.next);
  const page = await client.listNotifications({ after: first.next });
  const original = page.notifications[0];
  assert.equal(original.id, notice);
  assert.equal(original.read, false);
  assert.equal(original.message, "Enjoy SoundHub");
  for (const read of [true, false]) {
    await client.setRead(notice, read);
    const { notifications } = await client.listNotifications();
    assert.deepEqual(notifications.find(n => n.id === notice), { ...original, read });
  }
  assert.deepEqual((await firestoreFor(other).listNotifications()).notifications, []);
});

test("reject invalid IDs and unknown recipients", async () => {
  for (const localId of ["profiles/other", ".", "..", "__reserved__"]) {
    assert.throws(() => firestoreFor({ ...owner, localId }), TypeError);
  }
  await assert.rejects(client.setRead("../another", true), TypeError);
  await assert.rejects(sendNotification("unknown-user", "Title", "Body"), { code: "auth/user-not-found" });
});

test("a profile replacement cannot remove server-owned fields", async () => {
  const ref = getFirestore().collection("profiles").doc(other.localId);
  await ref.set({ displayName: "Other", serverOnly: true });
  await denied(other, "/profiles/" + other.localId, "PATCH",
    { displayName: { stringValue: "Replacement" } });
  await firestoreFor(other).saveProfile({ bio: "Updated" });
  assert.equal((await ref.get()).get("serverOnly"), true);
});

test("notifications with the same timestamp appear exactly once across pages", async () => {
  const ref = getFirestore().collection("profiles").doc(other.localId).collection("notifications");
  const data = { title: "Title", message: "Message", createdAt: new Date(), read: false };
  await Promise.all(["one", "two"].map(id => ref.doc(id).set(data)));
  const account = firestoreFor(other);
  const first = await account.listNotifications({ pageSize: 1 });
  const second = await account.listNotifications({ pageSize: 1, after: first.next });
  assert.deepEqual([first.notifications[0].id, second.notifications[0].id], ["two", "one"]);
  assert.equal(second.next, undefined);
});
