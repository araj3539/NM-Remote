"""Exercise the release checker with damaged packages, entirely in memory."""
from package_ipk import archive, assemble, member
from validate_ipk import files, members, validate


def check_rejection(parts, label, reason):
    raw = b"!<arch>\n" + b"".join(member(k, v) for k, v in parts.items())
    try:
        validate(raw)
    except ValueError as error:
        if reason not in str(error):
            raise
    else:
        raise AssertionError(f"Accepted {label}")


def main():
    parts = members(assemble())
    data = {k: b for k, (_, b) in files(parts["data.tar.gz"]).items()}
    exe = next(k for k in data if k.endswith("/nmremote"))
    missing = {k: b for k, b in data.items() if not k.endswith("/icon.png")}
    for label, payload, executable, reason in (
        ("missing icon", missing, exe, "Missing or unexpected"),
        ("extra file", {**data, "unexpected": b"x"}, exe, "Missing or unexpected"),
        ("missing executable bit", data, None, "Bad mode"),
        ("changed binary", {**data, exe: b"corrupt"}, exe, "Unexpected contents"),
    ):
        check_rejection({**parts, "data.tar.gz": archive(payload, executable)}, label, reason)
    print("Rejected all four damaged packages")


if __name__ == "__main__":
    main()
