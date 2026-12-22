"""Opt-in live Firebase smoke test. Run python3 -Bu tests/e2e/cloud.py from the repository root."""
import os
import secrets
import shutil
import subprocess
import tempfile
from uuid import uuid4

from outbox_recovery import ROOT


def main():
    if any(value for key, value in os.environ.items() if key.endswith("_EMULATOR_HOST")):
        raise RuntimeError("Unset emulator variables before running a cloud check")
    project = "soundhub-cloud-check-" + uuid4().hex[:12]
    with tempfile.TemporaryDirectory() as folder:
        init = shutil.copy(ROOT / "infrastructure/postgres/01-create-databases.sql", folder)
        env = dict(os.environ, TEST_DB_INIT=init, TEST_AUTH_HOST="disabled", CLOUD_NOTIFICATIONS_ENABLED="true",
                   PAYMENT_SIMULATE_FAILURE="false", LICENSE_SIMULATE_FAILURE="false",
                   SOUNDHUB_INTERNAL_TOKEN=secrets.token_hex(32))
        # Only the disposable Order outbox can send events during this test.
        command = ["docker", "compose", "-p", project, "--env-file", ".env", "--env-file", ".env.cloud",
                   "-f", "docker-compose.yml", "-f", "tests/e2e/compose.outbox.yml",
                   "-f", "docker-compose.storage.yml", "-f", "docker-compose.notifications.yml",
                   "-f", "docker-compose.cloud.yml"]

        def compose(*args):
            return subprocess.check_output([*command, *args], cwd=ROOT, env=env, text=True).strip()

        try:
            compose("up", "-d", "--build", "--wait", "--wait-timeout", "240", "api-gateway")
            url = "http://" + compose("port", "api-gateway", "8080")
            subprocess.run(["node", "--env-file=.env", "--env-file=.env.cloud", "firebase/cloud-check.mjs", url],
                           cwd=ROOT, env=env, check=True)
        finally:
            compose("down", "--volumes", "--rmi", "local")


if __name__ == "__main__":
    main()
