import assert from "node:assert/strict";
import { randomBytes } from "node:crypto";
import { writeFileSync } from "node:fs";
import { signIn, signUp } from "./email.mjs";
import { setRole } from "./roles.mjs";

if (process.env.FIREBASE_PROJECT_ID !== "demo-soundhub" || !process.env.FIREBASE_AUTH_EMULATOR_HOST) {
  throw new Error("Test users require the local demo-soundhub Auth emulator");
}

const users = {};
for (const name of ["listener", "listener2", "artist", "artist2", "admin"]) {
  const email = name + "@example.test";
  const password = randomBytes(24).toString("hex");
  const { localId } = await signUp(email, password);
  if (name === "listener") {
    await assert.rejects(signIn(email, "wrong-password"), /HTTP 400/);
    await assert.rejects(setRole(localId, "ORDER_SERVICE"), /Usage/);
  }
  // Leave one account without custom claims to exercise the default.
  if (name !== "listener2") await setRole(localId, name.replace("2", "").toUpperCase());
  const { idToken } = await signIn(email, password);
  users[name] = idToken;
}
// Only unsigned, disposable demo tokens are passed to the test runner.
writeFileSync(process.env.TEST_TOKENS, JSON.stringify(users), { mode: 0o600, flag: "wx" });
