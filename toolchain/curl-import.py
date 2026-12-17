from pathlib import Path
import json,re
base=Path(__file__).resolve().parent
common=set.intersection(*(set(json.loads(f.read_text())['symbols']) for f in (base/'fw').glob('*libcurl.so*.json')))
assert 'curl_easy_init' in common
# A link-only import library. The app must use the TV's libcurl.so.5 at runtime.
with (base/'curl-import.s').open('w') as f:
    print('.text\n.arm',file=f)
    for name in sorted(common):
        if re.fullmatch('curl_[a-z0-9_]+',name):
            print(f'.global {name}\n.type {name}, %function\n{name}:\n udf #0\n.size {name}, .-{name}',file=f)
