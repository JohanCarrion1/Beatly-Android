"""Verify the expected certificate, package and version before publishing an APK."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
from version import read_version


def verify_certificate(actual, expected):
    normalized = expected.strip().replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", normalized) or actual.lower() != normalized:
        raise ValueError("APK signing certificate changed: this build cannot update the installed Beatly app.")


def verify_schemes(output):
    for scheme in ("v1", "v2", "v3"):
        if not re.search(r"^Verified using " + scheme + r" scheme .*: true$", output, re.MULTILINE):
            raise ValueError("APK is missing required " + scheme + " signature; installer compatibility is not verified.")


def verify(apk, production=False):
    tools = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"]) / "build-tools" / "35.0.0"
    certs = subprocess.check_output([str(tools / "apksigner"), "verify", "--verbose", "--print-certs", str(apk)], text=True)
    # With minSdk >= 24 apksigner skips v1 if v2 succeeds. Verify JAR signing separately.
    legacy = subprocess.check_output([
        str(tools / "apksigner"), "verify", "--verbose", "--min-sdk-version", "21",
        "--max-sdk-version", "23", str(apk),
    ], text=True)
    verify_schemes(certs + "\n" + legacy)
    digest = re.search(r"certificate SHA-256 digest: ([0-9a-f]+)", certs)
    if not digest:
        raise ValueError("APK has no verifiable signing certificate.")
    compatibility_certificate = (ROOT / "ci" / "signing-certificate.sha256").read_text().strip()
    expected = os.environ.get("BEATLY_RELEASE_CERTIFICATE_SHA256", "") if production else compatibility_certificate
    verify_certificate(digest.group(1), expected)
    badging = subprocess.check_output([str(tools / "aapt"), "dump", "badging", str(apk)], text=True)
    if production and (digest.group(1).lower() == compatibility_certificate.lower() or "application-debuggable" in badging):
        raise ValueError("A production APK must use a private release key and disable debugging.")
    package = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging)
    name, code = read_version()
    if not package or package.groups() != ("com.beatly.app", str(code), name):
        raise ValueError("APK package/version does not match version.properties.")
    print("Verified Beatly " + name + ", versionCode " + str(code) + ", certificate " + digest.group(1))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--production", action="store_true")
    args = parser.parse_args()
    verify(args.apk, args.production)
