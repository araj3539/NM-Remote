"""Serve the verified release to a single TV on a trusted home network."""
import argparse
import hashlib
import ipaddress
import json
import re
import socket
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit


def load_package(ipk):
    match = re.fullmatch(r"local\.tv\.nmremote_(\d+\.\d+\.\d+)_arm\.ipk", ipk.name)
    if not match:
        raise ValueError("Keep the original release IPK filename")
    checksum = ipk.with_suffix(".ipk.sha256")
    expected = checksum.read_text(encoding="ascii").strip().split()
    data = ipk.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if expected != [digest, ipk.name]:
        raise ValueError("IPK and checksum do not match")
    return match[1], data, digest


def files_for(base, package):
    version, data, digest = package
    icon = f"https://raw.githubusercontent.com/araj3539/NM-Remote/v{version}/package/large.png"
    app = {"id": "local.tv.nmremote", "title": "NM Remote", "type": "native",
           "version": version, "appDescription": "Unofficial native NetMirror TV client for webOS 4.x",
           "rootRequired": False, "iconUri": icon, "ipkUrl": base + "/app.ipk", "ipkHash": {"sha256": digest}}
    entry = {"id": app["id"], "title": app["title"], "shortDescription": app["appDescription"],
             "iconUri": icon, "manifestUrl": base + "/manifest.json", "manifest": app}
    page = {"page": 1, "count": 1, "maxPage": 1, "itemsTotal": 1, "prevUrl": None, "nextUrl": None}
    listing = json.dumps({"paging": page, "packages": [entry]}).encode()
    return {"/": ("application/json", listing), "/apps.json": ("application/json", listing),
            "/manifest.json": ("application/json", json.dumps(app).encode()),
            "/app.ipk": ("application/octet-stream", data)}


class Feed(BaseHTTPRequestHandler):
    def do_GET(self):
        item = self.server.files.get(urlsplit(self.path).path)
        if not item:
            self.send_error(404)
            return
        mime, data = item
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        if self.command == "GET":
            self.wfile.write(data)

    do_HEAD = do_OPTIONS = do_GET


class TVServer(ThreadingHTTPServer):
    def verify_request(self, request, address):
        request.settimeout(15)
        return address[0] == self.tv


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ipk", type=Path, help="Release IPK with its .sha256 file beside it")
    args = parser.parse_args()
    try:
        package = load_package(args.ipk)
        tv = ipaddress.IPv4Address(input("TV local IPv4 address > ").strip())
        if not tv.is_private or tv.is_loopback or tv.is_unspecified or tv.is_reserved:
            raise ValueError("Use the TV's private LAN address")
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as route:
            route.connect((str(tv), 80))
            host = route.getsockname()[0]
        with TVServer((host, 38062), Feed) as server:
            server.tv = str(tv)
            base = f"http://{host}:38062"
            server.files = files_for(base, package)
            print(f"Add this repository in Homebrew Channel for NM Remote {package[0]}\n{base}/apps.json", flush=True)
            print("Stops in 10 minutes. Press Ctrl+C to stop sooner.", flush=True)
            server.timeout = 1
            deadline = time.monotonic() + 600
            while time.monotonic() < deadline:
                server.handle_request()
    except KeyboardInterrupt:
        pass
    except (ValueError, OSError, EOFError) as exc:
        parser.error(str(exc))


if __name__ == "__main__":
    main()
