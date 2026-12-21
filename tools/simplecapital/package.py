"""Package the SimpleCapital web UI (app/src/main/assets of its repo) as a signed-channel bundle.

Usage: package.py <assets-dir> <commit> <out.tar.gz>
Only regular public files are packaged; a version.json marker with the exact
source commit is injected so the phone can verify what it is serving.
"""
import json, pathlib, re, sys, tarfile

src = pathlib.Path(sys.argv[1]).resolve()
commit = sys.argv[2]
out = pathlib.Path(sys.argv[3])
assert re.fullmatch(r"[0-9a-f]{40}", commit), "commit must be a full SHA"
assert (src / "index.html").is_file() and (src / "index.html").stat().st_size > 0, "index.html"
for p in src.rglob("*"):
    assert not p.is_symlink(), f"Unexpected symlink {p}"
    assert p.is_file() or p.is_dir(), f"Unexpected file type {p}"
    rel = p.relative_to(src)
    assert not any(part.startswith(".env") or part == ".git" for part in rel.parts), p
assert sum(p.stat().st_size for p in src.rglob("*") if p.is_file()) < 512 * 1024 * 1024
version = json.dumps({"app": "simplecapital", "commit": commit}).encode()
with tarfile.open(out, "w:gz") as tar:
    for p in sorted(src.iterdir()):
        if p.name == "version.json":
            continue
        tar.add(p, arcname=p.name)
    info = tarfile.TarInfo("version.json")
    info.size = len(version)
    info.mtime = 0
    import io
    tar.addfile(info, io.BytesIO(version))
assert out.stat().st_size < 150 * 1024 * 1024, "Bundle exceeds 150 MiB"
print(f"Packaged SimpleCapital web UI: {out.stat().st_size} bytes")
