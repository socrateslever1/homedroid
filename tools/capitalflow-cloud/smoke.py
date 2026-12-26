"""Execute the store recipe and verify static serving; no financial account or cloud writes."""
import hashlib,io,json,pathlib,shutil,subprocess,sys,tarfile,tempfile
archive=pathlib.Path(sys.argv[1]).resolve()
with archive.open("rb") as f:
    digest=hashlib.file_digest(f,"sha256").hexdigest()
app=next(a for a in json.loads(pathlib.Path("app/src/main/assets/apps.json").read_text()) if a["id"]=="capitalflow-cloud")
script=app["install"].replace("__CAPITALFLOW_SHA256__",digest)
lines=script.splitlines()
matches=[i for i,x in enumerate(lines) if x.startswith("curl --fail --location")]
assert len(matches)==1
# Only the transport is replaced: the exact installer, digest, extraction, atomic switch,
# configuration and real Alpine daemon are exercised against the generated bundle.
lines[matches[0]]='cp /recipe/bundle.tar.gz "$archive"'
script="\n".join(lines)
with tempfile.TemporaryDirectory() as tmp:
    root=pathlib.Path(tmp)
    shutil.copyfile(archive, root / "bundle.tar.gz")
    (root/"install.sh").write_text(script)
    (root/"corrupt.sh").write_text(script.replace(digest,"0"*64,1))
    (root/"run.json").write_text(json.dumps(app["run"]))
    # Exercise the independent updater with a distinct, valid package. Replace only transport;
    # the production script still verifies size, digest, Caddy config and the live HTTP response.
    update = pathlib.Path("app/src/main/assets/signed-web-update.sh").read_text()
    update_lines = update.splitlines()
    download = [i for i,line in enumerate(update_lines) if line.startswith("  code=$(curl --silent")]
    assert len(download) == 1
    update_lines[download[0]] = '  cp /recipe/update.tar.gz "$archive"; code=200'
    update = "\n".join(update_lines)
    (root/"update.sh").write_text(update)
    version = json.dumps({"buildId":"aaaaaaaaaaaa-test-12345678"}).encode()
    with tarfile.open(archive, "r:gz") as src, tarfile.open(root/"update.tar.gz", "w:gz") as dst:
        for member in src:
            if member.name == "version.json":
                member.size = len(version)
                dst.addfile(member, io.BytesIO(version))
            else:
                dst.addfile(member, src.extractfile(member) if member.isfile() else None)
    with (root/"update.tar.gz").open("rb") as f:
        update_digest = hashlib.file_digest(f, "sha256").hexdigest()
    (root/"update-env.json").write_text(json.dumps({"SW_ID":"capitalflow-cloud","SW_CHANNEL":"capitalflow-cloud-stable","SW_BUNDLE":"capitalflow","SW_DIGEST":update_digest, "SW_SIZE":str((root/"update.tar.gz").stat().st_size), "SW_COMMIT":"a"*40, "SW_BUILD":"aaaaaaaaaaaa-test-12345678","SW_PORT":"3005","SW_SEQUENCE":"12345"}))
    (root/"guest.py").write_text('''import json, os, pathlib, subprocess, time, urllib.request, urllib.error
subprocess.run(["sh","-euc",pathlib.Path("/recipe/install.sh").read_text()],check=True)
base=pathlib.Path("/opt/capitalflow-cloud")
old=(base/"current").resolve()
assert (old/"site/index.html").is_file()
assert (base/"current").readlink().as_posix().startswith(".release.")
assert subprocess.run(["sh","-euc",pathlib.Path("/recipe/corrupt.sh").read_text()]).returncode != 0
assert (base/"current").resolve()==old
subprocess.run(["sh","-euc",pathlib.Path("/recipe/install.sh").read_text()],check=True)
assert (base/"current").resolve()!=old
proc=subprocess.Popen(json.loads(pathlib.Path("/recipe/run.json").read_text()))
try:
    for _ in range(40):
        try:
            with urllib.request.urlopen("http://127.0.0.1:3005/version.json",timeout=2) as r:
                assert r.status==200 and json.load(r)["buildId"]
            break
        except OSError:
            if proc.poll() is not None: raise RuntimeError("Caddy exited")
            time.sleep(1)
    else: raise RuntimeError("Caddy not ready")
    # The HTTPS reverse proxy can preserve the tailnet Host header.
    req=urllib.request.Request("http://127.0.0.1:3005/version.json",headers={"Host":"phone.tail1234.ts.net:8443"})
    with urllib.request.urlopen(req,timeout=3) as response:
        assert response.status==200 and json.load(response)["buildId"]
    for route in ("/","/test-spa-route"):
        with urllib.request.urlopen("http://127.0.0.1:3005"+route,timeout=3) as r:
            assert r.status==200 and b"<html" in r.read().lower()
            assert r.headers["Cache-Control"]=="no-store"
    try:
        urllib.request.urlopen("http://127.0.0.1:3005/api/infinitepay/checkout",timeout=3)
        raise AssertionError("Unexpected local financial API")
    except urllib.error.HTTPError as e:
        assert e.code==404
    current=(base/"current").resolve()
    env={**os.environ,**json.loads(pathlib.Path("/recipe/update-env.json").read_text())}
    script=pathlib.Path("/recipe/update.sh").read_text()
    def run_mode(mode,extra=None):
        return subprocess.run(["sh","-euc",script],env={**env,"SW_MODE":mode,**(extra or {})},
                              capture_output=True,text=True)
    corrupt={**env,"SW_DIGEST":"0"*64,"SW_MODE":"prepare"}
    assert subprocess.run(["sh","-euc",script],env=corrupt).returncode != 0
    assert (base/"current").resolve()==current
    # Prepare beside the running version; current must not move yet.
    prep=run_mode("prepare"); assert prep.returncode==0, prep.stderr
    stage=[l.split("=",1)[1] for l in prep.stdout.splitlines() if l.startswith("SD_STAGE=")][0]
    assert (base/"current").resolve()==current
    # Retry reuses the prepared package (retomada).
    again=run_mode("prepare"); assert "SD_REUSED=1" in again.stdout
    # Switch atomically, then roll back and switch again.
    sw=run_mode("switch",{"SW_STAGE":stage}); assert sw.returncode==0, sw.stderr
    old=[l.split("=",1)[1] for l in sw.stdout.splitlines() if l.startswith("SD_OLD=")][0]
    assert (base/"current").resolve()!=current and current.is_dir()
    rb=run_mode("rollback",{"SW_TARGET":old}); assert rb.returncode==0, rb.stderr
    assert (base/"current").resolve()==current
    sw=run_mode("switch",{"SW_STAGE":stage}); assert sw.returncode==0, sw.stderr
    assert (base/"current/production-build").read_text().strip()==env["SW_BUILD"]
    with urllib.request.urlopen("http://127.0.0.1:3005/version.json",timeout=3) as response:
        assert json.load(response)["buildId"]==env["SW_BUILD"]
    print("CapitalFlow Cloud: bootstrap, signed-channel package integrity, live update, rollback and HTTP checks passed")
finally:
    proc.terminate()
    proc.wait(timeout=15)
''')
    subprocess.run(["docker","run","--rm","-v",f"{root}:/recipe:ro","alpine:3.24","sh","-euc","apk add --no-cache python3; python3 /recipe/guest.py"],check=True,timeout=600)
