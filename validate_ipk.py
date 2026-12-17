"""Validate the complete application and both layers of webOS metadata."""
from email.parser import BytesParser
from pathlib import Path
import io
import json
import sys
import tarfile

ROOT = Path(__file__).resolve().parent / "package"
ASSETS = set("""appinfo.json bars.ts Body.ttf cacert.pem cJSON-LICENSE.txt Display.ttf
dusk.jpg font.ttf icon.png large.png LICENSE.txt Manrope-OFL.txt nmremote OFL.txt switch1080.ts
switch720.ts""".split())


def require(condition, message):
    if not condition:
        raise ValueError(message)


def preflight():
    files = list(ROOT.iterdir())
    require({p.name for p in files} == ASSETS, "Unexpected or missing package files")
    for p in files:
        require(p.is_file() and not p.is_symlink() and p.stat().st_size, f"Invalid asset {p.name}")
    require((ROOT / "LICENSE.txt").read_bytes() == (ROOT.parent / "LICENSE").read_bytes(),
            "Package license differs from repository license")
    meta = json.loads((ROOT / "appinfo.json").read_bytes())
    require(meta["id"] == "local.tv.nmremote" and meta["main"] == "nmremote" and
            meta["type"] == "native", "Bad native app descriptor")
    return meta


def members(raw):
    stream = io.BytesIO(raw)
    require(stream.read(8) == b"!<arch>\n", "Invalid ar signature")
    parts = {}
    while header := stream.read(60):
        require(len(header) == 60 and header[58:] == b"`\n", "Broken ar header")
        name = header[:16].decode("ascii").strip().rstrip("/")
        size = int(header[48:58])
        require(name not in parts and size >= 0, "Duplicate or invalid ar member")
        data = stream.read(size)
        require(len(data) == size, "Truncated ar member")
        if size % 2:
            require(len(stream.read(1)) == 1, "Missing padding")
        parts[name] = data
    require(set(parts) == {"debian-binary", "control.tar.gz", "data.tar.gz"} and
            parts["debian-binary"].strip() == b"2.0", "Invalid package structure")
    return parts


def files(blob):
    result = {}
    with tarfile.open(fileobj=io.BytesIO(blob), mode="r:gz") as tar:
        for item in tar:
            if item.isdir():
                continue
            require(item.isfile() and item.name not in result, f"Invalid entry {item.name}")
            result[item.name] = (item.mode, tar.extractfile(item).read())
    return result


def validate(raw):
    meta = preflight()
    app, version = meta["id"], meta["version"]
    parts = members(raw)
    control = files(parts["control.tar.gz"])
    require(set(control) == {"control"}, "Unexpected control entries")
    fields = BytesParser().parsebytes(control["control"][1])
    for field, value in [("Package", app), ("Version", version), ("Architecture", "arm")]:
        require(fields.get_all(field) == [value], f"Unexpected {field}")
    payload = files(parts["data.tar.gz"])
    info = json.loads(payload.pop(f"usr/palm/packages/{app}/packageinfo.json")[1])
    require((info["id"], info["app"], info["version"]) == (app, app, version),
            "Mismatched package metadata")
    base = f"usr/palm/applications/{app}/"
    require(set(payload) == {base + n for n in ASSETS}, "Missing or unexpected payload entries")
    for name in ASSETS:
        mode, data = payload[base + name]
        require(mode == (0o755 if name == "nmremote" else 0o644), f"Bad mode on {name}")
        require(data == (ROOT / name).read_bytes(), f"Unexpected contents for {name}")
    print(f"Verified {len(ASSETS)} assets, file modes and metadata for {app} {version}")


if __name__ == "__main__":
    if sys.argv[1:] == ["--preflight"]:
        preflight()
    else:
        validate(Path(sys.argv[1]).read_bytes())
