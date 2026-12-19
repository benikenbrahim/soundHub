"""Run with Python 3 from a checkout configured for Docker Compose."""

import json
import os
from pathlib import Path
import secrets
import socket
import shutil
import subprocess
import tempfile
import time
from urllib.request import Request, urlopen
import uuid
from contextlib import contextmanager


ROOT = Path(__file__).resolve().parents[2]
PROJECT = "soundhub-recovery-" + uuid.uuid4().hex[:12]
PARTICIPANTS = ["order-service", "payment-service", "license-service"]


def compose(*args, **settings):
    command = ["docker", "compose", "-p", PROJECT, "-f", "docker-compose.yml",
               "-f", "tests/e2e/compose.outbox.yml", *args]
    return subprocess.check_output(command, cwd=ROOT, text=True, env={**os.environ, **settings}).strip()


def sql(service, query):
    return compose("exec", "-T", "postgres", "psql", "-Xw", "-Atq", "-v", "ON_ERROR_STOP=1",
                   "-U", service + "_user", "-d", service + "_db", "-c", query)


def wait_until(description, check, seconds=90):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if check():
            return
        time.sleep(1)
    raise TimeoutError(description)


TOKENS = {}


def prepare_users(folder):
    config = json.loads((ROOT / "firebase.json").read_text())
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    config["emulators"]["auth"]["port"] = port
    (folder / "firebase.json").write_text(json.dumps(config))
    output = folder / "tokens.json"
    env = dict(os.environ, FIREBASE_PROJECT_ID="demo-soundhub", TEST_TOKENS=str(output))
    if os.environ.get("FIREBASE_EMULATOR_HUB") and env.get("FIREBASE_AUTH_EMULATOR_HOST"):
        subprocess.run(["node", ROOT / "firebase/test-users.mjs"], cwd=folder, env=env, check=True)
        os.environ["TEST_AUTH_HOST"] = env["FIREBASE_AUTH_EMULATOR_HOST"]
    else:
        env.pop("FIREBASE_AUTH_EMULATOR_HOST", None)
        subprocess.run(["firebase", "emulators:exec", "--only", "auth", "--project", "demo-soundhub",
                        "--non-interactive", 'node "' + str(ROOT / "firebase/test-users.mjs") + '"'],
                       cwd=folder, env=env, check=True)
        os.environ["TEST_AUTH_HOST"] = f"127.0.0.1:{port}"
    TOKENS.update(json.loads(output.read_text()))
    output.unlink()


def headers(user):
    return {"Content-Type": "application/json", "Authorization": "Bearer " + TOKENS[user]}


def post(base, path, payload=None):
    data = json.dumps(payload).encode() if payload else None
    request = Request(base + "/api/v1/" + path, method="POST", data=data,
                      headers=headers("artist" if path.startswith("tracks") else "listener"))
    with urlopen(request, timeout=15) as response:
        return json.load(response)


def snapshot():
    # Compare the persisted IDs and operation timestamps, even after redelivery.
    state = {}
    for service, expected in [("order", 6), ("payment", 2), ("license", 2)]:
        for table in ["message_inbox", "payment_outbox"]:
            ids = sql(service, f"SELECT message_id FROM {table} ORDER BY message_id").splitlines()
            assert len(ids) == expected, (service, table, ids)
            state[service, table] = ids
    state["history"] = sql("order", "SELECT event_id FROM order_saga_events ORDER BY sequence_no")
    assert len(state["history"].splitlines()) == 7
    for service, query in [
        ("order", "SELECT released_at FROM orders WHERE status='CANCELLED'"),
        ("payment", "SELECT refunded_at FROM payments"),
        ("license", "SELECT revoked_at FROM license_issuances"),
    ]:
        timestamp = sql(service, query)
        assert timestamp and len(timestamp.splitlines()) == 1
        state[service] = timestamp
    return state


def gateway():
    return "http://" + compose("port", "api-gateway", "8080")


def verify():
    compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
    catalog = gateway()
    orders = gateway()
    track = post(catalog, "tracks", {"title": "Recovery", "artist": "Test", "genre": "Jazz",
                                     "classification": "PREMIUM"})
    post(catalog, "tracks/" + track["id"] + "/publish")

    compose("stop", "rabbitmq")
    order = post(orders, "orders", {"trackId": track["id"]})
    assert order["status"] == "ACCEPTED"
    pending = "SELECT attempts FROM payment_outbox WHERE published_at IS NULL"
    wait_until("publish failure", lambda: int(sql("order", pending) or 0) > 0)
    original = sql("order", "SELECT message_id FROM payment_outbox")
    attempts = int(sql("order", pending))
    compose("restart", "--no-deps", "order-service")
    wait_until("retry after restart", lambda: int(sql("order", pending) or 0) > attempts)
    assert sql("order", "SELECT message_id FROM payment_outbox") == original
    print("Broker offline, original command retried after restart:", original, flush=True)

    compose("start", "rabbitmq")
    status = "SELECT status FROM orders"
    wait_until("purchase recovery", lambda: sql("order", status) == "COMPLETED")
    assert sql("payment", "SELECT request_id FROM payments") == original
    # Docker can allocate another ephemeral host port when a container restarts.
    orders = gateway()
    post(orders, "orders/" + order["id"] + "/cancel")
    wait_until("compensation", lambda: sql("order", status) == "CANCELLED")
    before = snapshot()
    print("Recovered purchase and confirmed all three compensations", flush=True)

    # Simulate the publisher crashing after broker acceptance but before recording confirmation.
    compose("restart", "--no-deps", *PARTICIPANTS)
    compose("up", "-d", "--no-build", "--wait", "--wait-timeout", "120", *PARTICIPANTS)
    for service in ["payment", "license", "order"]:
        sql(service, "UPDATE payment_outbox SET published_at=NULL, next_attempt_at=CURRENT_TIMESTAMP")
    def all_confirmed():
        return all(sql(service, "SELECT COUNT(*) FROM payment_outbox WHERE published_at IS NULL") == "0"
                   for service in ["order", "payment", "license"])

    wait_until("outbox drain", all_confirmed)

    def queues_empty():
        queues = compose("exec", "-T", "rabbitmq", "sh", "-c",
                         'rabbitmqctl -q list_queues -p "$RABBITMQ_DEFAULT_VHOST" name messages consumers')
        rows = [line.split() for line in queues.splitlines() if ".v1" in line]
        return len(rows) == 16 and all(count == "0" and int(consumers) == int(not name.endswith(".dlq"))
                                       for name, count, consumers in rows)

    wait_until("all consumers active and all queues including dead letters empty", queues_empty)
    wait_until("replayed results confirmed", all_confirmed)
    assert snapshot() == before
    print("Replayed ten messages after restarting all consumers. IDs, events and timestamps unchanged.", flush=True)
    return order["id"]


@contextmanager
def isolated_project():
    if not __debug__:
        raise RuntimeError("Run without Python optimization so assertions are enabled")
    os.environ["TEST_PAYMENT_FAILURE"] = os.environ["TEST_LICENSE_FAILURE"] = "false"
    with tempfile.TemporaryDirectory() as folder:
        prepare_users(Path(folder))
        os.environ["SOUNDHUB_INTERNAL_TOKEN"] = secrets.token_hex(32)
        # Give the disposable database its own init file and SELinux label.
        os.environ["TEST_DB_INIT"] = shutil.copy(ROOT / "infrastructure/postgres/01-create-databases.sql", folder)
        try:
            yield
        except Exception:
            print(compose("logs", "--tail=40", "api-gateway", "order-service"), flush=True)
            raise
        finally:
            compose("down", "--volumes", "--rmi", "local")


if __name__ == "__main__":
    with isolated_project():
        verify()
