"""Checks that open_backup.py opens the backup in the tests of the app, and one that the app has written just now."""

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from open_backup import decrypt, extract

CORE = Path(__file__).parent.parent / "core"
FIRST = (CORE / "src/test/resources/backup-v1.vault").read_bytes()
NOW = CORE / "build/backup-now.vault"


class OpenBackupTest(unittest.TestCase):
    def files(self, backup: bytes) -> dict[str, bytes]:
        with tempfile.TemporaryDirectory() as parent:
            folder = Path(parent) / "backup"
            extract(decrypt(backup, "correct horse"), folder)
            return {path.name: path.read_bytes() for path in folder.iterdir()}

    def test_a_backup_from_the_first_version(self):
        files = self.files(FIRST)
        items = json.loads(files.pop("items.json"))["items"]
        self.assertEqual(["Passport", "Everyday card", "Car", "Fridge", "Locker"], [item["title"] for item in items])
        self.assertIn({"key": "number", "label": "Number", "value": "Z1234567", "secret": True}, items[0]["fields"])
        self.assertEqual({"Passport - Front.jpg", "Passport - Back.jpg", "Car - Insurance.pdf", "Fridge - Receipt.jpg"}, set(files))
        self.assertTrue(files["Passport - Front.jpg"].startswith(b"\xff\xd8\xff"))
        self.assertTrue(files["Car - Insurance.pdf"].startswith(b"%PDF"))

    @unittest.skipUnless(NOW.exists(), "Run ./gradlew :core:test first")
    def test_a_backup_from_today_with_more_than_a_megabyte(self):
        files = self.files(NOW.read_bytes())
        self.assertEqual({"items.json", "Passport - Front.jpg", "Health - Policy.pdf", "Health - Page 2.png"}, set(files))
        self.assertEqual(1_600_000, len(files["Passport - Front.jpg"]))
        self.assertEqual("Zürich ₹ 保険", json.loads(files["items.json"])["items"][1]["fields"][0]["value"])

    def test_what_is_wrong_with_a_file_is_said(self):
        def changed(at: int) -> bytes:
            return FIRST[:at] + bytes([FIRST[at] ^ 1]) + FIRST[at + 1 :]

        for backup, password, problem in [
            (b"PK and so on", "correct horse", "not a backup"),
            (FIRST[:70], "correct horse", "damaged"),
            (changed(11), "correct horse", "format 0"),
            (changed(8), "correct horse", "format 16777217"),
            (changed(30), "correct horse", "password"),
            (FIRST, "correct horsf", "password"),
        ]:
            with self.subTest(problem), self.assertRaisesRegex(ValueError, problem):
                decrypt(backup, password)


if __name__ == "__main__":
    unittest.main()
