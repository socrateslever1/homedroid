"""Bind package integrity to the signed Android catalog, not a mutable remote checksum."""
import hashlib, json, pathlib, sys, re, os
p = pathlib.Path("app/src/main/assets/apps.json")
archive = pathlib.Path(sys.argv[1])
with archive.open("rb") as f:
    digest = hashlib.file_digest(f, "sha256").hexdigest()
data = json.loads(p.read_text())
app = next(a for a in data if a["id"] == "simplecapital")
assert app["install"].count("__SIMPLECAPITAL_SHA256__") == 1
brand = json.loads(pathlib.Path("app/src/main/assets/brand-release.json").read_text())
tag = "v" + brand["technicalVersion"]
assert re.fullmatch(r"v\d+\.\d+\.\d+", tag)
assert os.environ.get("TAG", tag) == tag, "Release tag does not match signed APK version"
assert app["install"].count("__SIMPLECAPITAL_RELEASE_TAG__") == 1
app["install"] = app["install"].replace("__SIMPLECAPITAL_SHA256__", digest).replace("__SIMPLECAPITAL_RELEASE_TAG__", tag)
assert f"/releases/download/{tag}/{archive.name}" in app["install"], "Package URL/name mismatch"
p.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")
print("SimpleCapital package SHA-256 bound to signed catalog:", digest)
