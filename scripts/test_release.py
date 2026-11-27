from pathlib import Path
import tempfile
import unittest
import version
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "ci"))
from verify_apk import verify_certificate


class ReleaseTests(unittest.TestCase):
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
