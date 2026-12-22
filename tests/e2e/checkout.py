"""Run with firebase emulators:exec --only auth --project demo-soundhub "python3 -Bu tests/e2e/checkout.py"."""

import os
import subprocess
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

from authorization import check
from frontend_catalog import seed
from outbox_recovery import ROOT, compose, gateway, isolated_project, sql, wait_until
from purchases import failed_purchase, outcome, reserve, successful
from storage import request, storage_emulator


def events(base, oid):
    history = check(base, "orders", "listener", 200)
    return next(item["events"] for item in history if item["order"]["id"] == oid)


def verify_checkout(base, track):
    def mine():
        return check(base, "orders", "listener", 200)

    check(base, "orders", None, 401)
    check(base, "orders", "artist", 403)
    check(base, "orders", "listener", 400, "POST", {"trackId": track, "offer": "EXCLUSIVE"})
    before = len(mine())
    key = {"Idempotency-Key": str(uuid4())}

    def submit(_):
        return check(base, "orders", "listener", 201, "POST", {"trackId": track, "offer": "PERSONAL"}, key)["id"]

    with ThreadPoolExecutor(max_workers=4) as pool:
        ids = list(pool.map(submit, range(4)))
    assert len(set(ids)) == 1 and len(mine()) == before + 1
    oid = ids[0]
    successful(base, oid)
    assert "LICENSE_ISSUED" in events(base, oid)
    assert check(base, "orders", "listener2", 200, extra={"X-SoundHub-Uid": "forged"}) == []
    check(base, f"orders/{oid}", "listener2", 403)
    check(base, f"orders/{oid}/cancel", "listener2", 403, "POST")
    audio = f"{base}/api/v1/tracks/{track}/audio"
    request(audio, "listener", 200)
    request(audio, "listener2", 403)
    check(base, f"orders/{oid}/cancel", "listener", 202, "POST")
    outcome(base, oid, "CANCELLED")
    assert "LICENSE_REVOKED" in events(base, oid) and "PAYMENT_REFUNDED" in events(base, oid)
    request(audio, "listener", 403)
    print("PASS  Concurrent checkout retries, private history, owner access, cancellation, revocation and refund")


def verify_expiry(base, track):
    compose("stop", "payment-service")
    try:
        expired = reserve(base, track)
        sql("order", f"UPDATE orders SET expires_at = CURRENT_TIMESTAMP WHERE id = '{expired}'")
        wait_until("reservation expiry", lambda: "RESERVATION_EXPIRED" in events(base, expired))
    finally:
        compose("start", "payment-service")
    outcome(base, expired, "CANCELLED")
    assert "LICENSE_ISSUED" not in events(base, expired)
    print("PASS  Expired reservation cancelled without license")


def verify_failure(base, track, service):
    failed = failed_purchase(base, track, service)
    recorded = events(base, failed)
    assert service.upper() + "_FAILED" in recorded
    assert ("PAYMENT_REFUNDED" in recorded) == (service == "license")
    return failed


def verify(base, track):
    verify_checkout(base, track)
    verify_expiry(base, track)
    for service in ("payment", "license"):
        verify_failure(base, track, service)


if __name__ == "__main__":
    if not os.environ.get("FIREBASE_EMULATOR_HUB"):
        raise RuntimeError("Use firebase emulators:exec with the Auth emulator")
    with isolated_project(), storage_emulator():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
        base = gateway()
        paid = seed(base)
        verify(base, paid)
        subprocess.run(["npm", "run", "test:auth"], check=True, cwd=ROOT / "frontend",
                       env=dict(os.environ, GATEWAY_TARGET=base, TEST_PAID_TRACK=paid))
