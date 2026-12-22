"""Run with python3 -Bu tests/e2e/notifications.py on a Linux Docker host."""

import json
import os
import socket
import subprocess
import tempfile
from urllib.request import Request, urlopen

from outbox_recovery import ROOT, compose, gateway, headers, isolated_project, post, sql, wait_until
from purchases import create_track, reserve, successful, outcome, failed_purchase


def verify(host):
    # Start with a disconnected bridge to prove Firebase cannot block purchases.
    os.environ.update(TEST_NOTIFICATIONS_ENABLED="true", TEST_FIRESTORE_HOST="127.0.0.1:1")
    compose("up", "-d", "--build", "--wait", "--wait-timeout", "240", "api-gateway")
    base = gateway()
    track = create_track(base)
    order = reserve(base, track)
    successful(base, order)
    wait_until("offline retry", lambda: int(sql("order", "SELECT attempts FROM notification_outbox")) > 0)
    uid = sql("order", "SELECT owner_uid FROM orders")
    root = f"http://{host}/v1/projects/demo-soundhub/databases/(default)/documents"

    def notices():
        request = Request(f"{root}/profiles/{uid}/notifications", headers=headers("listener"))
        with urlopen(request, timeout=10) as response:
            docs = json.load(response).get("documents", [])
        return {doc["name"]: doc["fields"] for doc in docs}

    def drained():
        return sql("order", "SELECT COUNT(*) FROM notification_outbox WHERE delivered_at IS NULL") == "0"

    os.environ["TEST_FIRESTORE_HOST"] = host
    compose("up", "-d", "--no-build", "--no-deps", "--wait", "order-service")
    wait_until("notifications after recovery", lambda: drained() and len(notices()) == 2)
    original = notices()
    print("PASS  Offline purchase delivered after Order restart")

    # Simulate a crash between successful Firestore creation and the delivery receipt.
    sql("order", "UPDATE notification_outbox SET delivered_at=NULL, next_attempt_at=CURRENT_TIMESTAMP")
    wait_until("duplicate delivery confirmation", drained)
    assert notices() == original
    print("PASS  Duplicate publication preserved notification IDs and timestamps")

    post(base, f"orders/{order}/cancel")
    outcome(base, order, "CANCELLED")
    failed = failed_purchase(base, track, "payment")
    wait_until("refund and failure notifications", lambda: drained() and len(notices()) == 4)
    expected = {"LicenseIssued": order, "PurchaseCompleted": order,
                "PaymentRefunded": order, "PaymentFailed": failed}
    results = notices()
    assert {item["type"]["stringValue"] for item in results.values()} == set(expected)
    for item in results.values():
        oid = expected[item["type"]["stringValue"]]
        assert item["correlationId"]["stringValue"] == oid
        assert item["trackId"]["stringValue"] == track
        assert item["read"]["booleanValue"] is False
        assert item["messageId"]["stringValue"] in sql("order",
            f"SELECT event_id FROM order_saga_events WHERE order_id='{oid}'").splitlines()
    print("PASS  All four notifications match the buyer, RabbitMQ message IDs and order correlation IDs")


def run(full=False, script=None):
    subprocess.run(["npm", "--prefix", "firebase/functions", "run", "build"], cwd=ROOT, check=True)
    address = subprocess.check_output(["docker", "network", "inspect", "bridge", "--format",
                                       "{{(index .IPAM.Config 0).Gateway}}"], text=True).strip()
    config = json.loads((ROOT / "firebase.json").read_text())
    services = ["auth", "firestore", "functions"]
    if full:
        services.append("storage")
    for name in services:
        host = address if name in ("firestore", "storage") else "127.0.0.1"
        with socket.socket() as sock:
            sock.bind((host, 0))
            config["emulators"][name] = {"host": host, "port": sock.getsockname()[1]}
    if script is None:
        script = "firebase_integration" if full else "notifications"
    if script not in {"firebase_integration", "notifications", "frontend_account", "soundhub"}:
        raise ValueError("Unknown Firebase test script")
    # Keep the config beside firebase.json so rules and the Functions source resolve correctly.
    with tempfile.NamedTemporaryFile(mode="w", dir=ROOT, suffix=".json") as tmp:
        json.dump(config, tmp)
        tmp.flush()
        subprocess.run(["firebase", "emulators:exec", "--only", ",".join(services),
                        "--project", "demo-soundhub", "--config", tmp.name, "--non-interactive",
                        f"python3 -Bu tests/e2e/{script}.py --verify"], cwd=ROOT, check=True)


if __name__ == "__main__":
    import sys
    if "--verify" in sys.argv:
        with isolated_project():
            verify(os.environ["FIRESTORE_EMULATOR_HOST"])
    else:
        run()
