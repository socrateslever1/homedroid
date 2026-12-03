"""Bind package integrity to the signed Android catalog, not a mutable remote checksum."""
import hashlib, json, pathlib, sys
p = pathlib.Path("app/src/main/assets/apps.json")
archive = pathlib.Path(sys.argv[1])
with archive.open("rb") as f:
    digest = hashlib.file_digest(f, "sha256").hexdigest()
data = json.loads(p.read_text())
app = next(a for a in data if a["id"] == "capitalflow-cloud")
assert app["install"].count("__CAPITALFLOW_SHA256__") == 1
app["install"] = app["install"].replace("__CAPITALFLOW_SHA256__",digest)
p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n")
print("CapitalFlow package SHA-256 bound to signed catalog:", digest)
