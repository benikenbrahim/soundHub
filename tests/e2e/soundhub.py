"""Run python3 -Bu tests/e2e/soundhub.py from the repository root.

Requires the local Docker bridge, Chrome, Firebase CLI, Java 21+, Node 22+,
ffmpeg and npm ci in frontend, firebase and firebase/functions.
"""
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
import traceback

import checkout
import studio
from authorization import check
from firebase_integration import firebase
from frontend_catalog import seed
from notifications import run
from outbox_recovery import ROOT, TOKENS, compose, gateway, isolated_project, wait_until
from purchases import concurrent_orders


def exclusive(base, track):
    buyers = ["listener", "listener2"]
    before = [check(base, "orders", buyer, 200) for buyer in buyers]
    start = Barrier(len(buyers))

    def submit(buyer):
        start.wait(timeout=10)
        check(base, "orders", buyer, 400, "POST", {"trackId": track, "offer": "EXCLUSIVE"})

    with ThreadPoolExecutor(max_workers=len(buyers)) as pool:
        list(pool.map(submit, buyers))
    assert before == [check(base, "orders", buyer, 200) for buyer in buyers]


def security(base):
    forged = {"X-SoundHub-Role": "ADMIN", "X-SoundHub-Uid": "admin", "X-SoundHub-Token": "fake"}
    check(base, "tracks", None, 401, extra=forged)
    check(base, "tracks", None, 401, extra={"Authorization": "Bearer invalid"})
    for user in ("listener", "artist"):
        check(base, "analytics", user, 403, extra=forged)
    for service, port, path in [("catalog", "8081", "tracks"), ("order", "8082", "orders")]:
        address = compose("port", service + "-service", port)
        check("http://" + address, path, "admin", 401, "POST", {}, forged)


def compensation(base, track, service):
    oid = checkout.verify_failure(base, track, service)
    auth = os.environ["FIREBASE_AUTH_EMULATOR_HOST"]
    buyer = firebase(f"http://{auth}/identitytoolkit.googleapis.com/v1/accounts:lookup?key=demo-key",
                     None, body={"idToken": TOKENS["listener"]}, method="POST")
    uid = buyer["users"][0]["localId"]
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    root = f"http://{host}/v1/projects/demo-soundhub/databases/(default)/documents"
    expected = "PaymentFailed" if service == "payment" else "PaymentRefunded"

    def delivered():
        inbox = firebase(f"{root}/profiles/{uid}/notifications", "listener")
        notices = [doc["fields"] for doc in inbox.get("documents", [])
                   if doc["fields"]["orderId"]["stringValue"] == oid]
        if not notices:
            return False
        assert len(notices) == 1
        assert notices[0]["type"]["stringValue"] == expected
        assert notices[0]["correlationId"]["stringValue"] == oid
        assert notices[0]["trackId"]["stringValue"] == track
        return True

    wait_until(expected, delivered)


class Results:
    def __init__(self):
        self.passed = self.failed = self.skipped = 0

    def record(self, name, passed, failed, skipped):
        self.passed += passed
        self.failed += failed
        self.skipped += skipped
        print(f"{name} — {passed} passed, {failed} failed, {skipped} skipped")

    def case(self, name, action, *args):
        try:
            action(*args)
        except Exception:
            traceback.print_exc()
            self.record(name, 0, 1, 0)
        else:
            self.record(name, 1, 0, 0)

    def node(self, name, *args):
        result = subprocess.run(["node", "--experimental-strip-types", *args], cwd=ROOT,
                                text=True, stdout=subprocess.PIPE)
        print(result.stdout)
        counts = dict(re.findall(r"^# (pass|fail|skipped|cancelled) (\d+)$", result.stdout, re.M))
        if not counts:
            raise RuntimeError(f"{name} did not produce a TAP summary")
        failed = int(counts["fail"]) + int(counts["cancelled"])
        self.record(name, int(counts["pass"]), failed or int(result.returncode != 0), int(counts["skipped"]))

    def browser(self, base, track):
        with tempfile.TemporaryDirectory() as tmp:
            report = Path(tmp) / "playwright.json"
            env = dict(os.environ, GATEWAY_TARGET=base, TEST_PAID_TRACK=track, TEST_ACCOUNT="true",
                       TEST_STUDIO="true", VITE_FIRESTORE_EMULATOR_HOST=os.environ["TEST_FIRESTORE_HOST"],
                       VITE_FIREBASE_STORAGE_EMULATOR_HOST=os.environ["TEST_STORAGE_HOST"],
                       VITE_FIREBASE_STORAGE_BUCKET="demo-soundhub.firebasestorage.app",
                       SOUNDHUB_RESULTS=tmp + "/results", PLAYWRIGHT_JSON_OUTPUT_FILE=str(report))
            result = subprocess.run(["npm", "run", "test:auth", "--", "--reporter=list,json"],
                                    cwd=ROOT / "frontend", env=env)
            stats = json.loads(report.read_text())["stats"]
            failed = stats["unexpected"] + stats["flaky"]
            self.record("Playwright", stats["expected"], failed or int(result.returncode != 0), stats["skipped"])


def verify():
    if not os.environ.get("FIREBASE_EMULATOR_HUB") or os.environ.get("GCLOUD_PROJECT") != "demo-soundhub":
        raise RuntimeError("Requires the isolated demo-soundhub Firebase emulator suite")
    os.environ.update(TEST_NOTIFICATIONS_ENABLED="true", TEST_FIRESTORE_HOST=os.environ["FIRESTORE_EMULATOR_HOST"],
                      TEST_STORAGE_HOST=os.environ["FIREBASE_STORAGE_EMULATOR_HOST"], FIREBASE_PROJECT_ID="demo-soundhub")
    # Never reuse development database or broker credentials in disposable containers.
    os.environ.update(COMPOSE_DISABLE_ENV_FILE="1", POSTGRES_USER="soundhub_admin", POSTGRES_DB="postgres",
                      POSTGRES_PASSWORD=secrets.token_hex(24), RABBITMQ_DEFAULT_USER="soundhub",
                      RABBITMQ_DEFAULT_PASS=secrets.token_hex(24), RABBITMQ_DEFAULT_VHOST="soundhub")
    for service in ("CATALOG", "ORDER", "PAYMENT", "LICENSE", "ANALYTICS"):
        os.environ[service + "_DB_PASSWORD"] = secrets.token_hex(24)
    results = Results()
    results.node("Frontend unit", "frontend/tests/unit.mjs")
    results.node("Firestore rules", "firebase/firestore.test.mjs")
    with isolated_project():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "240", "api-gateway")
        base = gateway()
        track = seed(base)
        results.case("Gateway and direct service authorization", security, base)
        results.case("Artist pricing, availability, sales and refund", studio.verify, base, track)
        results.case("Two simultaneous exclusive requests rejected without orders", exclusive, base, track)
        results.record("SKIP Exclusive allocation requires commercial checkout", 0, 0, 1)
        results.record("SKIP Business analytics requires Analytics Service read models", 0, 0, 1)
        results.browser(base, track)
        results.case("Idempotent checkout, ownership, revocation and refund", checkout.verify_checkout, base, track)
        results.case("Reservation expiry", checkout.verify_expiry, base, track)
        for service in ("payment", "license"):
            results.case(service.title() + " failure compensation and notification", compensation, base, track, service)
        results.case("Concurrent personal purchases", concurrent_orders, base, track)
    print(f"SoundHub — {results.passed} passed, {results.failed} failed, {results.skipped} skipped")
    if results.failed:
        sys.exit(1)


if __name__ == "__main__":
    if "--verify" in sys.argv:
        verify()
    else:
        run(full=True, script="soundhub")
