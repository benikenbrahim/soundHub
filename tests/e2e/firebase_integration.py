"""Full purchase test with a disposable Linux Docker Compose stack and Firebase CLI.

From the repository root with Node 22+, Java 21+ and Docker running:
    npm ci --prefix firebase
    npm ci --prefix firebase/functions
    python3 -Bu tests/e2e/firebase_integration.py
"""

import json
import os
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen

from authorization import check
from notifications import run
from outbox_recovery import TOKENS, compose, gateway, headers, isolated_project, post, sql, wait_until
from purchases import successful, outcome, failed_purchase
from storage import request, upload_premium


def firebase(url, user, expected=200, body=None, method="GET"):
    req = Request(url, method=method, headers=headers(user) if user else {"Content-Type": "application/json"},
                  data=json.dumps(body).encode() if body is not None else None)
    try:
        with urlopen(req, timeout=10) as response:
            assert response.status == expected, (method, response.status, expected)
            return json.load(response)
    except HTTPError as error:
        assert error.code == expected, (method, error.code, expected)


def verify():
    auth = os.environ["FIREBASE_AUTH_EMULATOR_HOST"]
    store = os.environ["FIRESTORE_EMULATOR_HOST"]
    storage = os.environ["FIREBASE_STORAGE_EMULATOR_HOST"]
    os.environ.update(TEST_NOTIFICATIONS_ENABLED="true", TEST_FIRESTORE_HOST=store, TEST_STORAGE_HOST=storage)
    buyer, other = "listener", "listener2"
    # Auth lookup accepts the ID token in its JSON body. Bearer headers select admin authentication.
    identity = firebase(f"http://{auth}/identitytoolkit.googleapis.com/v1/accounts:lookup?key=demo-key",
                        None, body={"idToken": TOKENS[buyer]}, method="POST")
    uid = identity["users"][0]["localId"]
    root = f"http://{store}/v1/projects/demo-soundhub/databases/(default)/documents"
    profile = f"{root}/profiles/{uid}"
    inbox = profile + "/notifications"
    firebase(profile, buyer, body={"fields": {"displayName": {"stringValue": "Buyer"}}}, method="PATCH")
    firebase(profile, other, 403)
    firebase(profile + "?updateMask.fieldPaths=role", buyer, 403,
             {"fields": {"role": {"stringValue": "ADMIN"}}}, "PATCH")
    compose("up", "-d", "--build", "--wait", "--wait-timeout", "240", "api-gateway")
    base = gateway()
    check(base, "tracks", None, 401)
    check(base, "tracks", None, 401, extra={"Authorization": "Bearer invalid"})
    print("PASS  Authenticated buyer, profile privacy and role protection")

    track, audio, sound = upload_premium(base)
    key = sql("catalog", "SELECT object_key FROM track_media WHERE kind='audio'")
    direct = f"http://{storage}/v0/b/demo-soundhub.firebasestorage.app/o/{quote(key, safe='')}?alt=media"
    firebase(direct, buyer, 403)
    spoof = {"X-SoundHub-Uid": "forged", "X-SoundHub-Role": "ADMIN"}
    order = check(base, "orders", buyer, 201, "POST", {"trackId": track}, spoof)["id"]
    successful(base, order)
    assert sql("order", "SELECT owner_uid FROM orders") == uid
    assert sql("license", "SELECT owner_uid FROM license_issuances") == uid
    assert request(audio, buyer, 200) == sound
    request(audio, other, 403, extra={"X-SoundHub-Uid": uid, "X-SoundHub-Role": "ADMIN"})
    check(base, "orders/" + order, other, 403)
    firebase(direct, buyer, 403)
    print("PASS  License belongs to Auth UID, exact audio bytes, direct and cross-account access denied")

    def notices():
        return {doc["name"].split("/")[-1]: doc["fields"]
                for doc in firebase(inbox, buyer).get("documents", [])}

    def delivered(count):
        pending = sql("order", "SELECT count(*) FROM notification_outbox WHERE delivered_at IS NULL")
        return pending == "0" and len(notices()) == count

    wait_until("automatic purchase notifications", lambda: delivered(2))
    issued = sql("order", "SELECT event_id FROM order_saga_events WHERE event_type='LICENSE_ISSUED'")
    expected = {issued + "-LicenseIssued", issued + "-PurchaseCompleted"}
    assert set(notices()) == expected
    assert all(not item["read"]["booleanValue"] for item in notices().values())
    private_event = f"{root}/purchaseEvents/{issued}"
    firebase(private_event, buyer, 403)
    firebase(private_event, buyer, 403, {"fields": {"ownerUid": {"stringValue": uid}}}, "PATCH")
    firebase(inbox, other, 403)
    notice = inbox + "/" + issued + "-PurchaseCompleted"
    update = notice + "?updateMask.fieldPaths=read"
    mark_read = {"fields": {"read": {"booleanValue": True}}}
    firebase(update, other, 403, mark_read, "PATCH")
    firebase(update, buyer, body=mark_read, method="PATCH")
    original = notices()
    assert original[issued + "-PurchaseCompleted"]["read"]["booleanValue"]
    print("PASS  Automatic Cloud Function delivery, private event collection and owner-only read status")

    # Redeliver the original LicenseIssued through RabbitMQ, then retry the Firestore write.
    sql("license", "UPDATE payment_outbox SET published_at=NULL, next_attempt_at=CURRENT_TIMESTAMP")
    wait_until("broker confirmation", lambda: sql("license",
               "SELECT count(*) FROM payment_outbox WHERE published_at IS NULL") == "0")
    sql("order", "UPDATE notification_outbox SET delivered_at=NULL, next_attempt_at=CURRENT_TIMESTAMP")
    wait_until("duplicate Firestore delivery", lambda: delivered(2))
    assert notices() == original
    assert sql("order", "SELECT count(*) FROM order_saga_events WHERE event_type='LICENSE_ISSUED'") == "1"
    print("PASS  Redelivery preserved license history, notification IDs, timestamps and read state")

    compose("stop", "license-service")
    request(audio, buyer, 503)
    compose("up", "-d", "--no-build", "--no-deps", "--wait", "license-service")
    assert request(audio, buyer, 200) == sound
    post(base, f"orders/{order}/cancel")
    outcome(base, order, "CANCELLED")
    request(audio, buyer, 403)
    wait_until("refund notification", lambda: delivered(3))
    failed = failed_purchase(base, track, "payment")
    request(audio, buyer, 403)
    wait_until("payment failure notification", lambda: delivered(4))
    expected = {"LicenseIssued": order, "PurchaseCompleted": order,
                "PaymentRefunded": order, "PaymentFailed": failed}
    results = notices()
    assert {f["type"]["stringValue"] for f in results.values()} == set(expected)
    for fields in results.values():
        oid = expected[fields["type"]["stringValue"]]
        assert fields["orderId"]["stringValue"] == fields["correlationId"]["stringValue"] == oid
        assert fields["trackId"]["stringValue"] == track
        assert fields["messageId"]["stringValue"] in sql("order",
            f"SELECT event_id FROM order_saga_events WHERE order_id='{oid}'").splitlines()
    print("PASS  License outage, recovery, revocation, refund and failed payment with correlated notices")


if __name__ == "__main__":
    import sys
    if "--verify" in sys.argv:
        with isolated_project():
            verify()
    else:
        run(full=True)
