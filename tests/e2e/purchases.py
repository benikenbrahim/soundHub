"""Real gateway, PostgreSQL and RabbitMQ checks against a disposable Compose project."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from threading import Barrier
from urllib.request import Request, urlopen
from uuid import UUID

from outbox_recovery import compose, gateway, headers, isolated_project, post, sql, verify, wait_until


def create_track(base):
    track = post(base, "tracks", {"title": "After Midnight", "artist": "SoundHub",
                                  "genre": "Jazz", "classification": "PREMIUM"})
    assert post(base, "tracks/" + track["id"] + "/publish")["status"] == "PUBLISHED"
    return track["id"]


def reserve(base, track):
    order = post(base, "orders", {"trackId": track})
    assert order["trackId"] == track and order["status"] == "ACCEPTED", order
    return str(UUID(order["id"]))


def read(base, oid):
    with urlopen(Request(f"{base}/api/v1/orders/{oid}", headers=headers("listener")), timeout=10) as response:
        return json.load(response)


def outcome(base, oid, expected):
    wait_until(f"{oid} to reach {expected}", lambda: read(base, oid)["status"] == expected)
    return read(base, oid)


def history(oid):
    return sql("order", f"""SELECT event_type FROM order_saga_events
               WHERE order_id='{oid}' ORDER BY sequence_no""").splitlines()


def successful(base, oid):
    order = outcome(base, oid, "COMPLETED")
    assert history(oid) == ["ORDER_RESERVED", "PAYMENT_SUCCEEDED", "LICENSE_ISSUED"]
    payment = sql("payment", f"""SELECT id FROM payments WHERE order_id='{oid}'
                  AND status='SUCCEEDED' AND refunded_at IS NULL""")
    assert str(UUID(payment)) == payment
    assert sql("license", f"""SELECT license_id FROM license_issuances WHERE order_id='{oid}'
               AND payment_id='{payment}' AND revoked_at IS NULL""") == order["licenseId"]
    assert order["licenseId"]
    return order


def concurrent_orders(base, track):
    # Hold all four reservations open at once, then let Payment drain its queue.
    compose("stop", "payment-service")
    barrier = Barrier(4)

    def submit(_):
        barrier.wait(timeout=10)
        return reserve(base, track)

    with ThreadPoolExecutor(max_workers=4) as pool:
        ids = list(pool.map(submit, range(4)))
    assert len(set(ids)) == 4
    for oid in ids:
        assert history(oid) == ["ORDER_RESERVED"]
    compose("start", "payment-service")
    licenses = {successful(base, oid)["licenseId"] for oid in ids}
    assert len(licenses) == 4
    print("PASS  Four concurrent reservations on one track, four distinct licenses")
    return ids


def simulate(service, enabled):
    compose("up", "-d", "--no-build", "--no-deps", "--wait", "--wait-timeout", "120",
            service + "-service", **{"TEST_" + service.upper() + "_FAILURE": str(enabled).lower()})


def failed_purchase(base, track, service):
    try:
        simulate(service, True)
        return verify_failed_order(base, track, service)
    finally:
        simulate(service, False)


def verify_failed_order(base, track, service):
    oid = reserve(base, track)
    order = outcome(base, oid, "CANCELLED")
    assert order["licenseId"] is None
    expected = ["ORDER_RESERVED"]
    if service == "payment":
        expected += ["PAYMENT_FAILED"]
        assert sql("payment", f"""SELECT status FROM payments WHERE order_id='{oid}'
                   AND refunded_at IS NULL""") == "FAILED"
        assert sql("license", f"SELECT count(*) FROM license_issuances WHERE order_id='{oid}'") == "0"
    else:
        expected += ["PAYMENT_SUCCEEDED", "LICENSE_FAILED", "PAYMENT_REFUNDED"]
        assert sql("payment", f"""SELECT count(*) FROM payments WHERE order_id='{oid}'
                   AND status='SUCCEEDED' AND refunded_at IS NOT NULL""") == "1"
        assert sql("license", f"""SELECT count(*) FROM license_issuances WHERE order_id='{oid}'
                   AND license_id IS NULL AND failure_reason IS NOT NULL""") == "1"
    assert history(oid) == expected + ["RESERVATION_RELEASED"]
    assert sql("order", f"SELECT count(released_at) FROM orders WHERE id='{oid}'") == "1"
    print("PASS ", " -> ".join(history(oid)))
    return oid


def side_effects():
    # Compare every durable operation and message, including original IDs and timestamps.
    state = {}
    for service, tables in [("order", ["order_saga_events", "prepared_compensations"]),
                            ("payment", ["payments"]), ("license", ["license_issuances"])]:
        for table in tables + ["payment_outbox", "message_inbox"]:
            state[table, service] = sql(service, f"SELECT row_to_json(t)::text FROM {table} t ORDER BY 1")
    return state


def replay(base, ids):
    for service in ["order", "payment", "license"]:
        wait_until("confirmed messages", lambda: sql(service,
                   "SELECT count(*) FROM payment_outbox WHERE published_at IS NULL") == "0")
    before = {oid: read(base, oid) for oid in ids}
    rows = "SELECT row_to_json(t)::text FROM orders t ORDER BY id"
    original = sql("order", rows)
    effects = side_effects()

    # Only this disposable database is modified. Keep reservation facts and event history intact.
    sql("order", """UPDATE orders SET status='PAYMENT_FAILED', payment_id=NULL, owner_uid=NULL,
                    payment_request_id=NULL, payment_event_id=NULL, license_id=NULL""")
    assert sql("order", "SELECT count(owner_uid) FROM orders") == "0"
    for attempt in range(2):
        log = compose("run", "--rm", "--no-deps", "-T", "order-service", "--rebuild-orders")
        assert f"Rebuilt order projections: {len(ids)}" in log, log[-500:]
        assert sql("order", rows) == original, "order projection mismatch"
        assert {oid: read(base, oid) for oid in ids} == before
        assert side_effects() == effects, "replay changed the event stream, messages or business operations"
        print(f"PASS  Replay {attempt + 1}: {len(ids)} order projections match, no side effects")


def suite():
    cancelled = verify()
    base = gateway()
    track = create_track(base)
    oid = reserve(base, track)
    successful(base, oid)
    print("PASS  Completed purchase through the gateway", oid)
    ids = [cancelled, oid, *concurrent_orders(base, track)]
    for service in ["payment", "license"]:
        ids.append(failed_purchase(base, track, service))
    replay(base, ids)
    print("PASS  SoundHub purchase suite")


def demo():
    compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
    base = gateway()
    track = create_track(base)
    oid = reserve(base, track)
    print("Reserved order", oid, "for premium track", track)
    order = successful(base, oid)
    print(" -> ".join(history(oid)), "License", order["licenseId"])
    post(base, f"orders/{oid}/cancel")
    outcome(base, oid, "CANCELLED")
    assert history(oid)[-3:] == ["LICENSE_REVOKED", "PAYMENT_REFUNDED", "RESERVATION_RELEASED"]
    print(" -> ".join(history(oid)[3:]), "-> CANCELLED")
    replay(base, [oid])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--demo", action="store_true", help="show one purchase, cancellation and replay")
    with isolated_project():
        if parser.parse_args().demo:
            demo()
        else:
            suite()
