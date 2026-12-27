"""Write the public Android feed from an already signed, verified release APK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent
PACKAGE = "local.tv.nmremote.phone"
CERT = "c50c65135c701434c7c30aa398bb761cbe10808db207896e0582beab46ab80bb"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--tools", type=Path, required=True, help="Android SDK build-tools directory")
    parser.add_argument("--notes", required=True)
    args = parser.parse_args()
    apk = args.apk.resolve()
    if not 0 < apk.stat().st_size <= 64 * 1024 * 1024 or not 0 < len(args.notes) <= 1200:
        parser.error("Check APK size and release notes (1–1200 characters)")
    aapt = args.tools / ("aapt.exe" if os.name == "nt" else "aapt")
    info = subprocess.check_output([aapt, "dump", "badging", apk], encoding="utf-8")
    match = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='(\d+\.\d+\.\d+)'", info, re.M)
    if not match or match[1] != PACKAGE or "application-debuggable" in info:
        parser.error("Expected the NM Remote phone release package")
    code, name = int(match[2]), match[3]
    if apk.name != f"NM-Remote-Android-{name}.apk":
        parser.error(f"Expected NM-Remote-Android-{name}.apk")
    details = subprocess.check_output(
        ["java", "-jar", args.tools / "lib" / "apksigner.jar", "verify", "--print-certs", apk],
        encoding="utf-8",
    )
    if re.findall(r"certificate SHA-256 digest: (\w+)", details) != [CERT]:
        parser.error("Unexpected APK signing certificate")
    data = dict(versionCode=code, versionName=name, size=apk.stat().st_size,
                sha256=hashlib.sha256(apk.read_bytes()).hexdigest(), notes=args.notes)
    path = ROOT / "update.json"
    if path.exists():
        previous = json.loads(path.read_text(encoding="utf-8"))
        if code <= previous["versionCode"] and data != previous:
            parser.error("Increment versionCode for each new release")
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Prepared {path.name} for android-v{name} ({code}). Publish the APK before pushing the feed.")


if __name__ == "__main__":
    main()
