import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { pathToFileURL } from "node:url";

const projectId = process.env.FIREBASE_PROJECT_ID || "sound-hub-4436a";
if (Boolean(process.env.FIREBASE_AUTH_EMULATOR_HOST) !== projectId.startsWith("demo-")) {
  throw new Error("Use a demo- project only with the Auth emulator");
}

// Trusted operator only. Real Firebase uses Application Default Credentials.
export async function setRole(uid, role) {
  if (!uid || !["LISTENER", "ARTIST", "ADMIN"].includes(role)) {
    throw new Error("Usage: node firebase/roles.mjs UID LISTENER|ARTIST|ADMIN");
  }
  const auth = getAuth(initializeApp({ projectId }));
  const user = await auth.getUser(uid);
  await auth.setCustomUserClaims(uid, { ...user.customClaims, role });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await setRole(process.argv[2], process.argv[3]);
  console.log("Role saved. Sign in again to refresh the ID token.");
}
