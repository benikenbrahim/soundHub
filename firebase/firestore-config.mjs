export const projectId = process.env.FIREBASE_PROJECT_ID || "sound-hub-4436a";
const host = process.env.FIRESTORE_EMULATOR_HOST;
const demo = projectId.startsWith("demo-");

if (Boolean(host) !== demo || Boolean(process.env.FIREBASE_AUTH_EMULATOR_HOST) !== demo) {
  throw new Error("Use both Auth and Firestore emulators with a demo- project, or neither with real Firebase");
}
if (host && !/^[a-zA-Z0-9.-]+:\d+$/.test(host)) {
  throw new Error("FIRESTORE_EMULATOR_HOST must be host:port");
}

const origin = host ? `http://${host}` : "https://firestore.googleapis.com";
export const documentRoot = `projects/${projectId}/databases/(default)/documents`;
export const documents = `${origin}/v1/${documentRoot}`;

export function documentId(value) {
  if (typeof value !== "string" || !value || value.includes("/") || value === "." || value === ".." || /^__.*__$/.test(value)) {
    throw new TypeError("Expected a single Firestore document ID");
  }
  return value;
}
