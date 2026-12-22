"""firebase emulators:exec --only auth --project demo-soundhub "python3 -Bu tests/e2e/studio.py" """

import os
import subprocess

from authorization import check
from frontend_catalog import seed
from outbox_recovery import ROOT, compose, gateway, isolated_project, post
from purchases import successful, reserve, outcome
from storage import storage_emulator, request


def verify(base, track):
    mine = 'tracks?scope=studio'
    sales = 'orders?scope=studio'
    for resource in (mine, sales):
        check(base, resource, None, 401)
        check(base, resource, "listener", 403, extra={"X-SoundHub-Role": "ARTIST"})
        check(base, resource, "admin", 403)
        assert check(base, resource, "artist2", 200, extra={"X-SoundHub-Uid": "forged"}) == []
    check(base, "orders", "artist", 403)
    assert len(check(base, mine, "artist", 200)) == 3
    path = "tracks/" + track
    offer = {"price": 50, "inventory": 1, "available": True}
    pricing = {"currency": "USD", "listening": 3.49, "standard": {**offer, "inventory": 5},
               "premium": offer, "exclusive": offer}
    data = {"title": "Horizon", "description": "Studio recording", "artist": "Orchid",
            "genre": "Ambient", "classification": "PREMIUM", "pricing": pricing}
    check(base, path, "artist2", 403, "PUT", data)
    check(base, path, "listener", 403, "PUT", data)
    check(base, path, "artist", 400, "PUT", {**data, "classification": "FREE"})
    for invalid in [{"price": -1}, {"price": 3.456}, {"inventory": 0}, {"inventory": 1.5}, {"inventory": 2}]:
        check(base, path, "artist", 400, "PUT", {**data, "pricing": {**pricing, "exclusive": {**offer, **invalid}}})
    check(base, path, "artist", 200, "PUT", data)
    saved = next(r for r in check(base, mine, "artist", 200) if r["track"]["id"] == track)
    assert saved["pricing"] == pricing and saved["audio"] and saved["cover"]
    assert "pricing" not in check(base, path, "listener", 200)
    check(base, "orders", "listener", 400, "POST", {"trackId": track, "offer": "EXCLUSIVE"})
    request(f"{base}/api/v1/{path}/cover", "artist2", 403, b"invalid", "image/png")
    print("PASS  Artist isolation, pricing, inventory, exclusive cap, private draft terms and prohibited checkout")
    oid = reserve(base, track)
    successful(base, oid)
    rows = check(base, sales, "artist", 200)
    assert len(rows) == 1 and set(rows[0]) == {"trackId", "soldAt", "refundedAt"}
    assert rows[0]["trackId"] == track and rows[0]["refundedAt"] is None
    assert check(base, sales, "artist2", 200) == []
    post(base, f"orders/{oid}/cancel")
    outcome(base, oid, "CANCELLED")
    assert check(base, sales, "artist", 200)[0]["refundedAt"]
    print("PASS  Owner-only sales history and refund events")


if __name__ == "__main__":
    if not os.environ.get("FIREBASE_EMULATOR_HUB"):
        raise RuntimeError("Use firebase emulators:exec with the Auth emulator")
    with isolated_project(), storage_emulator():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
        base = gateway()
        paid = seed(base)
        verify(base, paid)
        subprocess.run(["npm", "run", "test:auth"], check=True, cwd=ROOT / "frontend",
                       env=dict(os.environ, GATEWAY_TARGET=base, TEST_PAID_TRACK=paid, TEST_STUDIO="true"))
