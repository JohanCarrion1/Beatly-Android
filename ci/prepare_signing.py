"""Restore the permanent key and refuse to sign with an unrelated identity."""
import base64
import hashlib
import os
from pathlib import Path
import subprocess


def certificate_digest(keystore, alias, password, env=None):
    command_env = dict(os.environ if env is None else env)
    command_env["BEATLY_VERIFY_PASSWORD"] = password
    result = subprocess.run(
        ["keytool", "-exportcert", "-keystore", str(keystore), "-alias", alias,
         "-storepass:env", "BEATLY_VERIFY_PASSWORD"],
        env=command_env, capture_output=True, check=True,
    )
    return hashlib.sha256(result.stdout).hexdigest()


def verify_identity(keystore, alias, password, expected):
    actual = certificate_digest(keystore, alias, password)
    if actual != expected.strip().lower().replace(":", ""):
        raise ValueError("The signing certificate differs from the installed legacy APK. Refusing an incompatible update.")
    return actual


def prepare():
    destination = Path(os.environ["RUNNER_TEMP"]) / "beatly-signing.keystore"
    encoded = os.environ.get("BEATLY_KEYSTORE_BASE64", "")
    if encoded:
        destination.write_bytes(base64.b64decode("".join(encoded.split()), validate=True))
        password = os.environ.get("BEATLY_KEYSTORE_PASSWORD", "")
        alias = os.environ.get("BEATLY_KEY_ALIAS", "androiddebugkey") or "androiddebugkey"
        key_password = os.environ.get("BEATLY_KEY_PASSWORD") or password
    else:
        legacy = Path(os.environ.get("BEATLY_LEGACY_KEYSTORE", str(Path.home() / ".android/debug.keystore")))
        if not legacy.is_file():
            raise ValueError(
                "The original signing key is missing. Set BEATLY_KEYSTORE_BASE64, "
                "BEATLY_KEYSTORE_PASSWORD and BEATLY_KEY_ALIAS in Actions secrets. "
                "A fresh random key cannot update the installed app."
            )
        destination.write_bytes(legacy.read_bytes())
        password, alias, key_password = "android", "androiddebugkey", "android"
    destination.chmod(0o600)
    expected = (Path(__file__).parent / "signing.sha256").read_text().strip()
    digest = verify_identity(destination, alias, password, expected)
    with open(os.environ["GITHUB_ENV"], "a") as stream:
        stream.write("BEATLY_KEYSTORE_PATH=" + str(destination) + "\n")
        stream.write("BEATLY_KEY_ALIAS=" + alias + "\n")
        # Passwords remain secret environment variables; never print them.
        stream.write("BEATLY_KEYSTORE_PASSWORD=" + password + "\n")
        stream.write("BEATLY_KEY_PASSWORD=" + key_password + "\n")
    print("Verified original signing certificate: " + digest)


if __name__ == "__main__":
    try:
        prepare()
    except (ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error))
