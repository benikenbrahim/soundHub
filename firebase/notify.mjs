import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { pathToFileURL } from "node:url";
import { documentId, projectId } from "./firestore-config.mjs";

// Trusted processes only. Never ship Admin credentials to clients.
export async function sendNotification(uid, title, message) {
  documentId(uid);
  if (!title?.trim() || title.length > 120 || !message?.trim() || message.length > 1000) {
    throw new TypeError("Provide a title (1–120 characters) and message (1–1000 characters)");
  }
  const app = initializeApp({ projectId });
  await getAuth(app).getUser(uid);
  const inbox = getFirestore(app).collection("profiles").doc(uid).collection("notifications");
  const notification = await inbox.add({
    title: title.trim(), message: message.trim(), read: false, createdAt: FieldValue.serverTimestamp()
  });
  return notification.id;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const id = await sendNotification(...process.argv.slice(2));
  console.log("Notification created", id);
}
