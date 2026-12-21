"""Execute the store recipe and verify static serving in Alpine; no account or cloud writes."""
import hashlib, json, pathlib, re, shutil, subprocess, sys, tarfile, tempfile
archive = pathlib.Path(sys.argv[1]).resolve()
with archive.open("rb") as f:
    digest = hashlib.file_digest(f, "sha256").hexdigest()
# The stable channel packages the current SimpleCapital main head, which is
# newer than the commit pinned in the first-install recipe. Bind the smoke
# recipe to the commit actually inside this bundle (its version.json).
with tarfile.open(archive, "r:gz") as tar:
    marker = json.load(tar.extractfile("version.json"))
commit = marker["commit"]
assert re.fullmatch(r"[0-9a-f]{40}", commit)
app = next(a for a in json.loads(pathlib.Path("app/src/main/assets/apps.json").read_text()) if a["id"] == "simplecapital")
script = app["install"].replace("__SIMPLECAPITAL_SHA256__", digest)
pinned = set(re.findall(r"(?<![0-9a-f])[0-9a-f]{40}(?![0-9a-f])", script))
assert len(pinned) == 1, pinned
script = script.replace(pinned.pop(), commit)
lines = script.splitlines()
matches = [i for i, x in enumerate(lines) if x.startswith("curl --fail --location")]
assert len(matches) == 1
# Only the transport is replaced: installer, digest, extraction, atomic switch,
# configuration and the real Alpine daemon are exercised against the bundle.
lines[matches[0]] = 'cp /recipe/bundle.tar.gz "$archive"'
script = "\n".join(lines)
with tempfile.TemporaryDirectory() as tmp:
    root = pathlib.Path(tmp)
    shutil.copyfile(archive, root / "bundle.tar.gz")
    (root / "install.sh").write_text(script)
    (root / "corrupt.sh").write_text(script.replace(digest, "0" * 64, 1))
    (root / "run.json").write_text(json.dumps(app["run"]))
    (root / "guest.py").write_text('''import json, pathlib, subprocess, time, urllib.request
subprocess.run(["sh","-euc",pathlib.Path("/recipe/install.sh").read_text()],check=True)
base=pathlib.Path("/opt/simplecapital")
old=(base/"current").resolve()
assert (old/"site/index.html").is_file()
assert (base/"current").readlink().as_posix().startswith(".release.")
assert subprocess.run(["sh","-euc",pathlib.Path("/recipe/corrupt.sh").read_text()]).returncode != 0
assert (base/"current").resolve()==old
proc=subprocess.Popen(json.loads(pathlib.Path("/recipe/run.json").read_text()))
try:
    for _ in range(40):
        try:
            with urllib.request.urlopen("http://127.0.0.1:3006/version.json",timeout=2) as r:
                assert r.status==200 and json.load(r)["app"]=="simplecapital"
            break
        except OSError:
            if proc.poll() is not None: raise RuntimeError("Caddy exited")
            time.sleep(1)
    else: raise RuntimeError("Caddy not ready")
    with urllib.request.urlopen("http://127.0.0.1:3006/",timeout=3) as r:
        assert r.status==200 and b"<html" in r.read().lower()
        assert r.headers["Cache-Control"]=="no-store"
    print("SimpleCapital: bootstrap, package integrity and HTTP checks passed")
finally:
    proc.terminate()
    proc.wait(timeout=15)
''')
    subprocess.run(["docker", "run", "--rm", "-v", f"{root}:/recipe:ro", "alpine:3.24",
                    "sh", "-euc", "apk add --no-cache python3; python3 /recipe/guest.py"],
                   check=True, timeout=600)
