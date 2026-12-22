"""firebase emulators:exec --only auth --project demo-soundhub "python3 -Bu tests/e2e/frontend_catalog.py" """

import base64
import io
import os
import subprocess
import wave
from outbox_recovery import ROOT, compose, gateway, isolated_project, post
from storage import request, storage_emulator


def publish(base, title, classification, sound, content_type):
    track = post(base, "tracks", {"title": title, "artist": "Orchid", "genre": "Ambient",
                                 "description": "Studio recording", "classification": classification})
    path = f"{base}/api/v1/tracks/{track['id']}"
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
    request(path + "/audio", "artist", 204, sound, content_type)
    request(path + "/cover", "artist", 204, png, "image/png")
    post(base, f"tracks/{track['id']}/publish")
    audio = path + "/audio"
    if classification == "PREMIUM":
        request(audio, "listener", 403)
        clip = request(audio, "listener", 200, extra={"Prefer": "preview-if-locked"})
        with wave.open(io.BytesIO(clip)) as preview:
            assert preview.getnframes() == 30 * preview.getframerate()
            assert len(clip) == 44 + preview.getnframes() * preview.getsampwidth() * preview.getnchannels()
    else:
        assert request(audio, "listener", 200) == sound
    return track["id"]


def seed(base):
    source = ["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=330:duration=36"]
    mp3 = subprocess.check_output([*source, "-f", "mp3", "pipe:1"])
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as wav:
        wav.setparams((1, 2, 16000, 0, "NONE", "NONE"))
        wav.writeframes(subprocess.check_output([*source, "-ar", "16000", "-f", "s16le", "pipe:1"]))
    publish(base, "Echo", "PREMIUM", mp3, "audio/mpeg")
    paid = publish(base, "Horizon", "PREMIUM", buffer.getvalue(), "audio/wav")
    publish(base, "Orbit", "FREE", buffer.getvalue(), "audio/wav")
    print("PASS  Free audio, denied full audio and bounded WAV and MP3 previews")
    return paid


if __name__ == "__main__":
    if not os.environ.get("FIREBASE_EMULATOR_HUB"):
        raise RuntimeError("Run inside firebase emulators:exec with the Auth emulator")
    with isolated_project(), storage_emulator():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
        base = gateway()
        paid = seed(base)
        subprocess.run(["npm", "run", "test:auth"], check=True, cwd=ROOT / "frontend",
                       env=dict(os.environ, GATEWAY_TARGET=base, TEST_PAID_TRACK=paid))
