# Firebase environments

## Cloud

Use the web app settings for `sound-hub-4436a` in `frontend/.env.local`. Keep all emulator hosts empty. Only public Firebase Web SDK fields belong in Vite. Start React with `npm --prefix frontend run dev`. The Vite proxy defaults to the local gateway on port 8090.

Keep existing database passwords in `.env`. Copy `.env.cloud.example` to `.env.cloud` and set absolute paths to Google credentials outside the checkout. Catalog needs access to track objects in the project bucket. Order needs permission to create and read purchase events in the default Firestore database. Use separate service identities for production. Reserve Firebase Auth administration for a trusted operator. The gateway verifies signed Firebase tokens using Google's public keys.

For managed ADC, omit both credential overlays as described in the template. For a Linux owner-only ADC file, set `CLOUD_ADC_UID` to its non-root owner UID (usually the output of `id -u`). This changes only the cloud Catalog and Order processes and preserves the file permissions. Never copy keys into the build context.

```sh
docker compose --env-file .env --env-file .env.cloud config --quiet
docker compose --env-file .env --env-file .env.cloud up -d --build --wait
```

Users without a role claim have listener access. After verifying the target UID, a trusted operator with Firebase Auth administration access can run the following command with their own ADC. The user must refresh access or sign in again.

```sh
node --env-file=.env.cloud firebase/roles.mjs UID ARTIST
```

## Release order

1. Check the target project and email/password sign-in. Review the Firestore rules and obtain deployment approval. Profile and notification access is scoped by UID. Client writes to purchase events are denied. Inbox ordering uses the built-in creation timestamp and document name indexes.
2. Confirm billing and provision the Firebase Storage bucket. Review origin access for browser avatar reads and deploy the approved Storage rules. Catalog serves protected audio through the gateway.
3. Enable the required Functions APIs and deploy the approved Node 22 `notifyPurchase` trigger in `europe-west1`. It listens to creates in `purchaseEvents` in the default database. It uses the runtime identity for Firestore access.
4. Verify the trigger before setting `CLOUD_NOTIFICATIONS_ENABLED=true` in `.env.cloud`. Review pending notification outbox entries for the correct project and user identities before restarting Order with the cloud Compose command. Events written before trigger installation do not automatically invoke it.

## Verification

`python3 -Bu tests/e2e/cloud.py` explicitly uses live cloud resources and an isolated local backend. It creates temporary email/password users with listener, artist and admin claims, tests checkout and writes a real Firestore event. It checks media access when the bucket exists. Set `CHECK_LIVE_FUNCTION=true` after deployment to require notification delivery. The test removes its temporary accounts, documents, media and local volumes on exit.

For local development use `npm --prefix frontend run dev:emulator` with a demo gateway and the Auth, Storage and Firestore emulators. Keep the demo database separate from cloud data. Run `python3 -Bu tests/e2e/soundhub.py` for the isolated local suite. It starts the emulators, including Functions, and uses generated test credentials.
