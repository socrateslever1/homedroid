#!/usr/bin/env python3
"""Real signed Alpine package installation + local service checks in CI; not Android certification."""
import json, subprocess, tempfile, pathlib
apps = json.loads(pathlib.Path("app/src/main/assets/apps.json").read_text())
wanted = ("navidrome", "radicale", "ntfy", "mosquitto")
for app in (a for a in apps if a["id"] in wanted):
    name = app["id"]
    print(f"::group::{name}", flush=True)
    with tempfile.TemporaryDirectory() as tmp:
        root = pathlib.Path(tmp)
        (root / "install.sh").write_text(app["install"])
        (root / "run.json").write_text(json.dumps(app["run"]))
        # No network ports exposed on the CI host. The same recipes are used in the Android app.
        subprocess.run(["docker", "run", "--rm", "-v", f"{root}:/recipe:ro",
                        "-v", str(pathlib.Path("tests/store-smoke-guest.py").resolve())+":/smoke.py:ro",
                        "alpine:3.24", "sh", "-euc",
                        "apk add --no-cache python3 curl; python3 /smoke.py "+name+" "+str(app["port"])],
                       check=True, timeout=600)
    print("::endgroup::", flush=True)
