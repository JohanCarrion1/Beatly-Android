from pathlib import Path
import tempfile
import unittest
import version
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "ci"))
from verify_apk import verify_certificate, verify_schemes


class ReleaseTests(unittest.TestCase):
    def test_v2_only_apks_are_rejected_for_installer_compatibility(self):
        output = "Verified using v1 scheme (JAR signing): false\nVerified using v2 scheme (APK Signature Scheme v2): true\nVerified using v3 scheme (APK Signature Scheme v3): false\n"
        with self.assertRaises(ValueError):
            verify_schemes(output)
        verify_schemes(output.replace(": false", ": true"))
        with self.assertRaises(ValueError):
            verify_schemes(output.replace("v1", "v4").replace(": false", ": true"))

    def test_previous_installation_certificate_is_required(self):
        pinned = (Path(__file__).resolve().parents[1] / "ci" / "signing-certificate.sha256").read_text().strip()
        verify_certificate(pinned, pinned)
        with self.assertRaises(ValueError):
            verify_certificate("0" * 64, pinned)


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

if __name__ == "__main__":
    unittest.main()
