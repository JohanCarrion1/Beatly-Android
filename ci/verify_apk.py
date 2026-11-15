"""Only publish APKs with the expected package, version and original signing certificate."""
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
from version import read_version


def verify(apk):
    tools = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"]) / "build-tools" / "35.0.0"
    certs = subprocess.check_output([str(tools / "apksigner"), "verify", "--print-certs", str(apk)], text=True)
    actual = re.search(r"certificate SHA-256 digest: ([0-9a-f]+)", certs).group(1)
    expected = (ROOT / "ci/signing.sha256").read_text().strip()
    if actual != expected:
        raise ValueError("APK signature changed; it cannot update the previous Beatly installation.")
    badging = subprocess.check_output([str(tools / "aapt"), "dump", "badging", str(apk)], text=True)
    package = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging)
    name, code = read_version()
    if not package or package.groups() != ("com.beatly.app", str(code), name):
        raise ValueError("APK package/version does not match version.properties.")
    print("Verified Beatly " + name + ", versionCode " + str(code) + ", original certificate " + actual)


if __name__ == "__main__":
    verify(Path(sys.argv[1]))
