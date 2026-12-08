#!/usr/bin/env python3
"""Fail closed: verify APK and compare exactly one signer with production DER certificate."""
import argparse, hashlib, pathlib, re, subprocess

def digest(apksigner, apk):
    result = subprocess.run([apksigner, "verify", "--print-certs", str(apk)],
                            check=True, capture_output=True, text=True)
    # Recent Android build-tools print "V2 Signer:" (older ones use "Signer #1").
    # The same signing identity may appear in several verified signature schemes.
    values = re.findall(
        r"(?im)^[ \t]*(?:V[1-4](?:\.\d+)?[ \t]+)?Signer(?:[ \t]+(?:#\d+|\([^)\r\n]+\)))?[ \t]*:?[ \t]*certificate[ \t]+SHA-256[ \t]+digest[ \t]*:[ \t]*([0-9a-f: ]+)[ \t]*\r?$",
        result.stdout,
    )
    normalized = {re.sub(r"[:\s]", "", value).lower() for value in values}
    if len(normalized) != 1 or not all(re.fullmatch(r"[a-f0-9]{64}", value) for value in normalized):
        raise SystemExit(f"{apk.name}: expected one verified signing identity; got {len(normalized)}\n{result.stdout}")
    return next(iter(normalized))

def verify_distinct_apks(apks):
    # ABI-specific and universal APKs must be independently packaged.
    seen = {}
    for apk in apks:
        fingerprint = hashlib.sha256()
        with apk.open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                fingerprint.update(chunk)
        value = fingerprint.hexdigest()
        if value in seen:
            raise SystemExit(f"{apk.name}: identical APK bytes to {seen[value]}; refusing publication")
        seen[value] = apk.name

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apksigner", required=True)
    parser.add_argument("--certificate", type=pathlib.Path, required=True)
    parser.add_argument("apks", type=pathlib.Path, nargs="+")
    args = parser.parse_args()
    expected = hashlib.sha256(args.certificate.read_bytes()).hexdigest()
    verify_distinct_apks(args.apks)
    for apk in args.apks:
        actual = digest(args.apksigner, apk)
        if actual != expected:
            raise SystemExit(f"{apk.name}: certificate mismatch; expected {expected}, got {actual}")
        print(f"{apk.name}: verified production signer {actual}")
if __name__ == "__main__":
    main()
