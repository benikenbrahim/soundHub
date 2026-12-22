"""firebase emulators:exec --only auth --project demo-soundhub "python3 -B tests/e2e/frontend_auth.py" """

import os
import subprocess

from outbox_recovery import ROOT, compose, gateway, isolated_project


if __name__ == "__main__":
    if not os.environ.get("FIREBASE_EMULATOR_HUB"):
        raise RuntimeError("Run inside firebase emulators:exec with the Auth emulator")
    with isolated_project():
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "180", "api-gateway")
        subprocess.run(["npm", "run", "test:auth"], check=True, cwd=ROOT / "frontend",
                       env=dict(os.environ, GATEWAY_TARGET=gateway()))
