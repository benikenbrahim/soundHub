"""Run with python3 -B tests/e2e/authorization.py after npm ci --prefix firebase."""

import json
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from outbox_recovery import compose, gateway, headers, isolated_project, sql


def check(base, path, user, expected, method="GET", body=None, extra=None):
    request = Request(base + "/api/v1/" + path, method=method,
                      headers={**(headers(user) if user else {}), **(extra or {})},
                      data=json.dumps(body).encode() if body else None)
    try:
        with urlopen(request, timeout=15) as response:
            status = response.status
            result = json.load(response)
    except HTTPError as error:
        status = error.code
        result = None
    assert status == expected, (user, method, path, status, expected)
    return result


def verify_access():
    base = gateway()
    spoof = {"X-SoundHub-Role": "ADMIN", "X-SoundHub-Uid": "fake", "X-SoundHub-Token": "fake"}
    check(base, "tracks", None, 401)
    check(base, "tracks", None, 401, extra={"Authorization": "Bearer invalid"})
    for service, port, path in [("catalog-service", "8081", "tracks"), ("order-service", "8082", "orders")]:
        direct = "http://" + compose("port", service, port)
        check(direct, path, "admin", 401, "POST", {}, spoof)
    print("PASS  Missing and malformed tokens, direct service access")

    metadata = {"title": "Test", "artist": "Test", "genre": "Jazz", "classification": "PREMIUM"}
    check(base, "tracks", "listener", 403, "POST", metadata, spoof)
    track = check(base, "tracks", "artist", 201, "POST", metadata, spoof)
    path = "tracks/" + track["id"]
    check(base, path, "artist", 200)
    check(base, path, "admin", 200)
    check(base, path, "listener", 403)
    check(base, path, "artist2", 403, extra=spoof)
    check(base, path, "artist2", 403, "PUT", metadata)
    check(base, path + "/publish", "artist2", 403, "POST")
    check(base, path, "artist", 200, "PUT", metadata)
    order = {"trackId": track["id"]}
    check(base, "orders", "listener", 409, "POST", order)
    check(base, path + "/publish", "artist", 200, "POST")
    check(base, path, "listener2", 200)
    check(base, path + "/archive", "artist2", 403, "POST")
    print("PASS  Draft privacy, track ownership, publication, internal Catalog validation")

    check(base, "orders", "artist", 403, "POST", order)
    purchase = check(base, "orders", "listener", 201, "POST", order)
    order_path = "orders/" + purchase["id"]
    check(base, order_path, "listener", 200)
    check(base, order_path, "admin", 200)
    check(base, order_path, "listener2", 403, extra=spoof)
    check(base, order_path + "/cancel", "listener2", 403, "POST")
    check(base, "orders", "listener2", 201, "POST", order)
    sql("catalog", "UPDATE tracks SET owner_uid = NULL")
    check(base, path + "/unpublish", "artist", 403, "POST")
    check(base, path + "/unpublish", "admin", 200, "POST")
    print("PASS  Order ownership, default listener, admin access to legacy tracks")


if __name__ == "__main__":
    with isolated_project():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
        verify_access()
