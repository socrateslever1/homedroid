#!/usr/bin/env python3
"""Fail closed: verify APK and compare exactly one signer with production DER certificate."""
import argparse, hashlib, pathlib, re, subprocess

def digest(apksigner, apk):
    result = subprocess.run([apksigner, "verify", "--print-certs", str(apk)],
                            check=True, capture_output=True, text=True)
    values = re.findall(r"(?im)^\s*Signer\s+(?:#\d+|\([^)\r\n]+\))\s+certificate\s+SHA-256\s+digest\s*:\s*([0-9a-f: ]+)\s*$", result.stdout)
    if len(values) != 1:
        raise SystemExit(f"{apk.name}: expected exactly one verified signer, got {len(values)}\n{result.stdout}")
    value = re.sub(r"[:\s]", "", values[0]).lower()
    if not re.fullmatch(r"[a-f0-9]{64}", value):
        raise SystemExit(f"{apk.name}: malformed signer fingerprint")
    return value

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apksigner", required=True)
    parser.add_argument("--certificate", type=pathlib.Path, required=True)
    parser.add_argument("apks", type=pathlib.Path, nargs="+")
    args = parser.parse_args()
    expected = hashlib.sha256(args.certificate.read_bytes()).hexdigest()
    for apk in args.apks:
        actual = digest(args.apksigner, apk)
        if actual != expected:
            raise SystemExit(f"{apk.name}: certificate mismatch; expected {expected}, got {actual}")
        print(f"{apk.name}: verified production signer {actual}")
if __name__ == "__main__":
    main()
