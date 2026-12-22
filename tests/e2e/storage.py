"""python3 -Bu tests/e2e/storage.py (Linux Docker bridge, Firebase CLI and Java 21)."""

import base64
from contextlib import contextmanager
import io
import json
import os
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import tempfile
from urllib.error import HTTPError
from urllib.request import Request, urlopen
import wave

from authorization import check
from outbox_recovery import ROOT, compose, gateway, headers, isolated_project, post, sql, wait_until
from purchases import successful, outcome


@contextmanager
def storage_emulator():
    # Bind only to the local Docker bridge, never the LAN.
    host = subprocess.check_output(["docker", "network", "inspect", "bridge", "--format",
                                    "{{(index .IPAM.Config 0).Gateway}}"], text=True).strip()
    with socket.socket() as sock:
        sock.bind((host, 0))
        port = sock.getsockname()[1]
    os.environ["TEST_STORAGE_HOST"] = f"{host}:{port}"
    with tempfile.TemporaryDirectory() as tmp:
        config = json.loads((ROOT / "firebase.json").read_text())
        config["emulators"]["storage"] = {"host": host, "port": port}
        (Path(tmp) / "firebase.json").write_text(json.dumps(config))
        (Path(tmp) / "firebase").mkdir()
        shutil.copy(ROOT / "firebase/storage.rules", Path(tmp) / "firebase")
        server = subprocess.Popen(["firebase", "emulators:start", "--only", "storage",
                                   "--project", "demo-soundhub", "--non-interactive"], cwd=tmp)

        def ready():
            if server.poll() is not None:
                raise RuntimeError("Storage emulator exited")
            with socket.socket() as probe:
                return probe.connect_ex((host, port)) == 0

        try:
            wait_until("storage emulator", ready)
            yield
        finally:
            if server.poll() is None:
                server.send_signal(signal.SIGINT)
                server.wait(timeout=30)


def request(url, user, expected, data=None, content_type=None, extra=None):
    auth = headers(user)
    auth.update(extra or {})
    if data is not None:
        auth["Content-Type"] = "multipart/form-data; boundary=soundhub"
        data = (b'--soundhub\r\nContent-Disposition: form-data; name="file"; filename="file"\r\n'
                + b"Content-Type: " + content_type.encode() + b"\r\n\r\n" + data + b"\r\n--soundhub--\r\n")
    try:
        with urlopen(Request(url, data=data, headers=auth), timeout=30) as response:
            assert response.status == expected, (user, url, response.status, expected)
            if data is None:
                assert "no-store" in response.headers["Cache-Control"]
            return response.read()
    except HTTPError as e:
        assert e.code == expected, (user, url, e.code, expected)


def upload_premium(base):
    metadata = {"title": "Test", "artist": "Mia", "genre": "Jazz", "classification": "PREMIUM"}
    track = post(base, "tracks", metadata)["id"]
    path = f"{base}/api/v1/tracks/{track}"
    audio, cover = path + "/audio", path + "/cover"
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as wav:
        wav.setparams((1, 2, 8000, 0, "NONE", "NONE"))
        wav.writeframes(bytes(1600))
    sound = buffer.getvalue()
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
    request(audio, "listener", 403, sound, "audio/wav")
    request(audio, "artist2", 403, sound, "audio/wav")
    request(audio, "artist", 415, png, "audio/wav")
    request(cover, "artist", 415, sound, "image/png")
    request(audio, "artist", 204, sound, "audio/wav")
    request(cover, "artist", 204, png, "image/png")
    request(cover, "artist", 204, png, "image/png")
    assert sql("catalog", "SELECT count(*) FROM track_media") == "2"
    request(audio, "artist", 409)
    post(base, f"tracks/{track}/publish")
    request(audio, "artist", 409, sound, "audio/wav")
    assert request(cover, "listener", 200) == png
    request(audio, "listener", 403)
    print("PASS  Storage upload, replacement, media validation, ownership and publication")
    return track, audio, sound


def verify():
    compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
    base = gateway()
    track, audio, sound = upload_premium(base)
    spoof = {"X-SoundHub-Uid": "forged", "X-SoundHub-Role": "ADMIN"}
    order = check(base, "orders", "listener", 201, "POST", {"trackId": track}, spoof)["id"]
    successful(base, order)
    uid = sql("order", "SELECT owner_uid FROM orders")
    assert uid and uid != "forged" and sql("license", "SELECT owner_uid FROM license_issuances") == uid
    assert request(audio, "listener", 200) == sound
    request(audio, "listener2", 403, extra={"X-SoundHub-Uid": uid})
    post(base, f"orders/{order}/cancel")
    outcome(base, order, "CANCELLED")
    request(audio, "listener", 403)
    print("PASS  Verified buyer, premium download, forged identity denied and revocation")

    post(base, f"tracks/{track}/unpublish")
    check(base, "tracks/" + track, "artist", 200, "PUT", {**metadata, "classification": "FREE"})
    post(base, f"tracks/{track}/publish")
    assert request(audio, "listener2", 200) == sound
    post(base, f"tracks/{track}/archive")
    request(audio, "listener2", 403)
    print("PASS  Free audio and archived track restrictions")


if __name__ == "__main__":
    with isolated_project(), storage_emulator():
        verify()
