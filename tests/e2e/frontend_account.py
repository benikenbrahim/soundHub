"""python3 -Bu tests/e2e/frontend_account.py (Docker, Firebase CLI, Chrome)."""
import os
import subprocess
import sys

from frontend_catalog import seed
from notifications import run
from outbox_recovery import ROOT, compose, gateway, isolated_project


def verify():
    store = os.environ["FIRESTORE_EMULATOR_HOST"]
    bucket = os.environ["FIREBASE_STORAGE_EMULATOR_HOST"]
    os.environ.update(TEST_NOTIFICATIONS_ENABLED="true", TEST_FIRESTORE_HOST=store,
                      TEST_STORAGE_HOST=bucket, FIREBASE_PROJECT_ID="demo-soundhub")
    subprocess.run(["node", "--test", "firebase/firestore.test.mjs"], cwd=ROOT, check=True)
    with isolated_project():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "240", "api-gateway")
        base = gateway()
        env = dict(os.environ, GATEWAY_TARGET=base, TEST_PAID_TRACK=seed(base), TEST_ACCOUNT="true",
                   VITE_FIRESTORE_EMULATOR_HOST=store, VITE_FIREBASE_STORAGE_EMULATOR_HOST=bucket,
                   VITE_FIREBASE_STORAGE_BUCKET="demo-soundhub.firebasestorage.app")
        subprocess.run(["npm", "run", "test:auth"], cwd=ROOT / "frontend", env=env, check=True)


if __name__ == "__main__":
    if "--verify" in sys.argv:
        verify()
    else:
        run(full=True, script="frontend_account")
