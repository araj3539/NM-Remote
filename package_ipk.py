"""Build a webOS IPK using a fixed archive order, timestamps and file modes."""
import gzip
import io
import json
import sys
import tarfile
from pathlib import Path
from validate_ipk import ASSETS, ROOT, preflight, validate


def archive(files, executable=None):
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w", format=tarfile.GNU_FORMAT) as tar:
        dirs = {d.as_posix() for name in files for d in Path(name).parents if str(d) != "."}
        for name in sorted(dirs):
            item = tarfile.TarInfo(name)
            item.type = tarfile.DIRTYPE
            item.mode = 0o755
            tar.addfile(item)
        for name, data in sorted(files.items()):
            item = tarfile.TarInfo(name)
            item.mode = 0o755 if name == executable else 0o644
            item.size = len(data)
            tar.addfile(item, io.BytesIO(data))
    return gzip.compress(buf.getvalue(), compresslevel=9, mtime=0)


def member(name, blob):
    head = f"{name:<16}{0:<12}{0:<6}{0:<6}{'100644':<8}{len(blob):<10}`\n".encode()
    return head + blob + (b"\n" if len(blob) % 2 else b"")


def assemble():
    meta = preflight()
    app, version = meta["id"], meta["version"]
    base = f"usr/palm/applications/{app}/"
    files = {base + n: (ROOT / n).read_bytes() for n in ASSETS}
    info = {"id": app, "version": version, "app": app}
    files[f"usr/palm/packages/{app}/packageinfo.json"] = (json.dumps(info, indent=2) + "\n").encode()
    fields = {"Package": app, "Version": version, "Section": "misc", "Priority": "optional",
              "Architecture": "arm", "Installed-Size": sum(map(len, files.values())),
              "Maintainer": "NM Remote", "Description": meta["appDescription"],
              "webOS-Package-Format-Version": 2, "webOS-Packager-Version": "1.0.0"}
    control = "".join(f"{k}: {v}\n" for k, v in fields.items()).encode()
    return (b"!<arch>\n" + member("debian-binary", b"2.0\n") +
            member("control.tar.gz", archive({"control": control})) +
            member("data.tar.gz", archive(files, base + meta["main"])))


if __name__ == "__main__":
    raw = assemble()
    validate(raw)
    Path(sys.argv[1]).write_bytes(raw)
