"""Plan and publish a phone release. Run from a full checkout of NM-Remote."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ANDROID = Path(__file__).resolve().parent
ROOT = ANDROID.parent
FEED = ANDROID / "update.json"
TRACKED = ("android/app/src/main", "android/app/build.gradle", "android/build.gradle",
           "android/settings.gradle", "android/gradle.properties", "android/gradle",
           "android/gradlew", "android/gradlew.bat")


def run(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True, encoding="utf-8").strip()


def bump(current):
    major, minor, patch = map(int, current["versionName"].split("."))
    return current["versionCode"] + 1, f"{major}.{minor}.{patch + 1}"


def plan():
    head = run("git", "rev-parse", "HEAD")
    main = run("git", "rev-parse", "origin/main")
    current = json.loads(run("git", "show", f"{main}:android/update.json"))
    previous = current.get("sourceCommit")
    if previous == head or run("git", "diff", "--name-only", head, main, "--", *TRACKED):
        print("Already published or superseded by another Android push.")
        return
    if previous and subprocess.call(["git", "merge-base", "--is-ancestor", previous, head], cwd=ROOT):
        print("A more recent Android build is already live.")
        return
    code, version = bump(current)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as stream:
        print(f"version={version}\ncode={code}", file=stream)
    print(f"Building Android {version} ({code}) from {head}")


def update_links(text, version):
    # Change the download links, leaving historical minimum-version notes intact.
    lines = text.splitlines(keepends=True)
    for i, line in enumerate(lines):
        if "/releases/download/android-v" in line:
            lines[i] = re.sub(r"(?<!\d)\d+\.\d+\.\d+(?!\d)", version, line)
    return "".join(lines)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def publish(signed, version, code):
    head = run("git", "rev-parse", "HEAD")
    if not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise ValueError("Invalid Android version")
    tag = "android-v" + version
    name = f"NM-Remote-Android-{version}.apk"
    if signed.name != name or not signed.is_file():
        raise ValueError("Expected " + name)

    # A later documentation or webOS push must not be overwritten.
    run("git", "fetch", "origin", "main")
    main = run("git", "rev-parse", "origin/main")
    current = json.loads(run("git", "show", f"{main}:android/update.json"))
    if current.get("sourceCommit") == head:
        print("Already published.")
        return
    if bump(current) != (code, version):
        raise ValueError("Published version changed during the build. Run the workflow again.")
    subject = run("git", "log", "-1", "--format=%s", head)[:400]
    notes = subject or f"NM Remote for Android {version}"
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"
    run(sys.executable, ANDROID / "prepare_update.py", signed, "--tools", tools, "--notes=" + notes)
    data = json.loads(FEED.read_text(encoding="utf-8"))
    if (data["versionCode"], data["versionName"]) != (code, version):
        raise ValueError("Unexpected version in signed APK")
    data["sourceCommit"] = head
    checksum = signed.with_suffix(".apk.sha256")
    checksum.write_text(f"{data['sha256']}  {name}\n", encoding="ascii")

    # Never replace an already published APK. Resume an interrupted feed push
    # only when the release tag points to the very same tested commit.
    remote_tag = run("git", "ls-remote", "--tags", "origin", "refs/tags/" + tag)
    if remote_tag:
        if remote_tag.split()[0] != head:
            raise ValueError(f"{tag} belongs to another commit")
    else:
        run("gh", "release", "create", tag, signed, checksum, "--target", head,
            "--latest=false", "--title", f"NM Remote {version} for Android phones",
            "--notes", f"{notes}\n\nInstall the APK on Android 8.0 or newer, or use ⋯ → Check for updates in NM Remote 1.0.2 or later.")
    with tempfile.TemporaryDirectory() as d:
        run("gh", "release", "download", tag, "--pattern", name, "--pattern", checksum.name, "--dir", d)
        downloaded = Path(d) / name
        if sha(downloaded) != data["sha256"] or (Path(d) / checksum.name).read_bytes() != checksum.read_bytes():
            raise ValueError("GitHub download does not match the signed APK")
    # Base the feed commit on the newest main, pushing without force.
    run("git", "restore", "--", "android/update.json")
    run("git", "switch", "--detach", main)
    FEED.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for path in (ROOT / "README.md", ANDROID / "README.md"):
        text = path.read_text(encoding="utf-8")
        path.write_text(update_links(text, version), encoding="utf-8")
    run("git", "add", "android/update.json", "android/README.md", "README.md")
    run("git", "-c", "user.name=github-actions[bot]", "-c",
        "user.email=41898282+github-actions[bot]@users.noreply.github.com",
        "commit", "-m", f"Publish Android {version} update feed")
    for attempt in range(3):
        if not subprocess.call(["git", "push", "origin", "HEAD:main"], cwd=ROOT):
            print(f"Published {tag} and verified {name}")
            return
        run("git", "fetch", "origin", "main")
        run("git", "rebase", "origin/main")
    raise RuntimeError("Could not push the verified Android feed")


if __name__ == "__main__":
    if sys.argv[1:] == ["plan"]:
        plan()
    elif len(sys.argv) == 5 and sys.argv[1] == "publish":
        publish(Path(sys.argv[2]).resolve(), sys.argv[3], int(sys.argv[4]))
    else:
        raise SystemExit("usage: release.py plan | publish APK VERSION CODE")
