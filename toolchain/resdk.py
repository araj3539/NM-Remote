from pathlib import Path
import tarfile,re,os,shutil
out=Path("sdk").resolve()
out.mkdir(exist_ok=True)
with tarfile.open('sdk.tar.bz2','r|bz2') as tar:
    for t in tar:
        if not t.isreg() or '/sysroot/' not in t.name: continue
        rel=t.name.split('/sysroot/',1)[1]
        if not re.match(r"(usr/include/(SDL2/|EGL/|GLES2/|KHR/|curl/|luna|.*ndl.*)|(?:usr/)?lib/[^/]+(?:\.so.*|\.a|\.o)$)",rel): continue
        target=(out/rel).resolve()
        if not target.is_relative_to(out): continue
        target.parent.mkdir(exist_ok=True,parents=True)
        with target.open('wb') as f: shutil.copyfileobj(tar.extractfile(t),f)
