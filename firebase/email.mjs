// A client signs in with Firebase and sends the returned idToken as a Bearer token.
const host = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const project = process.env.FIREBASE_PROJECT_ID || "sound-hub-4436a";
if (Boolean(host) !== project.startsWith("demo-")) {
  throw new Error("Use a demo- project only with the Auth emulator");
}
const base = host ? `http://${host}/identitytoolkit.googleapis.com` : "https://identitytoolkit.googleapis.com";

async function emailRequest(action, email, password) {
  const key = host ? "demo-key" : process.env.FIREBASE_WEB_API_KEY;
  if (!key) throw new Error("Set FIREBASE_WEB_API_KEY");
  const response = await fetch(`${base}/v1/accounts:${action}?key=${encodeURIComponent(key)}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email, password, returnSecureToken: true })
  });
  if (!response.ok) throw new Error(`Firebase ${action} failed (HTTP ${response.status})`);
  return response.json();
}

export const signUp = (email, password) => emailRequest("signUp", email, password);
export const signIn = (email, password) => emailRequest("signInWithPassword", email, password);
