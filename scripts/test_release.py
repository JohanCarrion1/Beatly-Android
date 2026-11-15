import importlib.util
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import version

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("signing", ROOT / "ci/prepare_signing.py")
signing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signing)


class ReleaseTests(unittest.TestCase):
    def test_missing_original_key_does_not_generate_an_incompatible_replacement(self):
        with tempfile.TemporaryDirectory() as folder:
            with patch.dict("os.environ", {
                "RUNNER_TEMP": folder,
                "BEATLY_LEGACY_KEYSTORE": str(Path(folder) / "missing.keystore"),
            }, clear=True):
                with self.assertRaisesRegex(ValueError, "original signing key is missing"):
                    signing.prepare()
            self.assertFalse((Path(folder) / "beatly-signing.keystore").exists())

    def test_sequence_increments_patch_and_android_code_together(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "version.properties"
            path.write_text("versionName=1.1.1\nversionCode=2\n")
            self.assertEqual(version.bump(path), ("1.1.2", 3))
            self.assertEqual(version.bump(path), ("1.1.3", 4))
            self.assertEqual(version.read_version(path), ("1.1.3", 4))

    def test_patch_does_not_become_a_minor_version(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "version.properties"
            path.write_text("versionName=1.1.9\nversionCode=10\n")
            self.assertEqual(version.bump(path), ("1.1.10", 11))

    def test_legacy_android_code_is_not_reused(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "version.properties"
            path.write_text("versionName=1.1.1\nversionCode=1\n")
            with self.assertRaises(ValueError):
                version.read_version(path)

    def test_only_the_matching_signing_key_is_accepted(self):
        with tempfile.TemporaryDirectory() as folder:
            key = Path(folder) / "test.keystore"
            subprocess.run([
                "keytool", "-genkeypair", "-keystore", str(key), "-alias", "test",
                "-storepass", "test-password", "-keypass", "test-password", "-keyalg", "RSA",
                "-dname", "CN=Beatly Test", "-validity", "1",
            ], check=True, capture_output=True)
            digest = signing.certificate_digest(key, "test", "test-password")
            self.assertEqual(signing.verify_identity(key, "test", "test-password", digest), digest)
            with self.assertRaises(ValueError):
                signing.verify_identity(key, "test", "test-password", "0" * 64)


if __name__ == "__main__":
    unittest.main()
