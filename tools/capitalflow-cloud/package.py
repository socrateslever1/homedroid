"""Package only regular, public build outputs. No source, .env or credentials."""
import pathlib, sys, tarfile
src = pathlib.Path(sys.argv[1]).resolve()
out = pathlib.Path(sys.argv[2])
for name in ("index.html","version.json"):
    assert (src/name).is_file() and (src/name).stat().st_size > 0, name
for p in src.rglob("*"):
    assert not p.is_symlink(), f"Unexpected symlink {p}"
    assert p.is_file() or p.is_dir(), f"Unexpected file type {p}"
    assert not any(part.startswith(".env") or part == ".git" for part in p.relative_to(src).parts), p
assert sum(p.stat().st_size for p in src.rglob("*") if p.is_file()) < 512*1024*1024, "Uncompressed bundle exceeds 512 MiB"
with tarfile.open(out,"w:gz") as tar:
    for p in sorted(src.iterdir()):
        tar.add(p, arcname=p.name)
assert out.stat().st_size < 150*1024*1024, "Bundle exceeds 150 MiB"
print(f"Packaged public build: {out.stat().st_size} bytes")
