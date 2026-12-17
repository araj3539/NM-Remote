"""Offline checks for the Homebrew package helper and feed."""
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from homebrew import files_for, load_package


class HomebrewTest(unittest.TestCase):
    def test_local_feed(self):
        with tempfile.TemporaryDirectory() as folder:
            ipk = Path(folder) / "local.tv.nmremote_1.2.3_arm.ipk"
            ipk.write_bytes(b"example package")
            digest = hashlib.sha256(ipk.read_bytes()).hexdigest()
            checksum = ipk.with_suffix(".ipk.sha256")
            checksum.write_text(f"{digest}  {ipk.name}\n", encoding="ascii")
            package = load_package(ipk)
            routes = files_for("http://localhost:38062", package)
            self.assertEqual(set(routes), {"/", "/apps.json", "/manifest.json", "/app.ipk"})
            self.assertEqual(routes["/app.ipk"][1], ipk.read_bytes())
            entry = json.loads(routes["/apps.json"][1])["packages"][0]
            manifest = json.loads(routes["/manifest.json"][1])
            self.assertEqual(entry["manifest"], manifest)
            self.assertEqual(manifest["version"], "1.2.3")
            self.assertEqual(manifest["ipkHash"]["sha256"], digest)
            self.assertEqual(manifest["ipkUrl"], "http://localhost:38062/app.ipk")
            ipk.write_bytes(b"changed package")
            with self.assertRaises(ValueError):
                load_package(ipk)

    def test_published_feed(self):
        root = Path(__file__).resolve().parents[1]
        app = json.loads((root / "package/appinfo.json").read_bytes())
        manifest = json.loads((root / "manifest.json").read_bytes())
        listing = json.loads((root / "apps.json").read_bytes())
        self.assertEqual(listing["packages"][0]["manifest"], manifest)
        for field in ("id", "version", "title", "type"):
            self.assertEqual(app[field], manifest[field])
        version = app["version"]
        self.assertTrue(manifest["ipkUrl"].endswith(
            f"/v{version}/{app['id']}_{version}_arm.ipk"))
        self.assertRegex(manifest["ipkHash"]["sha256"], r"^[a-f0-9]{64}$")


if __name__ == "__main__":
    unittest.main()
