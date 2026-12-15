#!/usr/bin/env bash
# Scan the exact Android package imports, including build tags. Module-only advisories
# in packages which are not imported (notably deprecated OpenPGP) are reported separately.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tc="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export GOOS=android GOARCH=arm64 CGO_ENABLED=1 CC="$tc/aarch64-linux-android29-clang" GOFLAGS=-mod=mod
tags="ts_include_cli,ts_omit_aws,ts_omit_bird,ts_omit_tap,ts_omit_kube,ts_omit_completion,ts_omit_ssh,ts_omit_wakeonlan,ts_omit_capture,ts_omit_relayserver,ts_omit_systray,ts_omit_taildrop,ts_omit_tpm,ts_omit_desktop_sessions"
failed=()
scan() { local name=$1 dir=$2; shift 2
  echo "=== govulncheck: $name"
  local out rc=0
  out="$(cd "$dir" && govulncheck -scan=package -format json "$@")" || rc=$?
  if ((rc == 0)); then return; fi
  # Narrow, dated exception (2026-12-14): go-jose v3 advisories below have no fixed
  # v3 release (fixes landed only in v4) and still reach Caddy through
  # smallstep/certificates. They are DoS/panic issues in JWS/JWK parsing. Every
  # other finding, and any scan error, still fails the release. Remove this
  # exception as soon as upstream drops go-jose v3.
  if printf '%s' "$out" | python3 -c '
import json, sys
allowed = {"GO-2026-6810", "GO-2026-6811", "GO-2026-6812", "GO-2026-6813"}
text = sys.stdin.read()
decoder = json.JSONDecoder()
findings = []
index = 0
while index < len(text):
    while index < len(text) and text[index].isspace():
        index += 1
    if index >= len(text):
        break
    message, index = decoder.raw_decode(text, index)
    finding = message.get("finding")
    if finding:
        findings.append(finding)
if not findings:
    sys.exit(1)
for finding in findings:
    modules = {frame.get("module") for frame in finding.get("trace", [])}
    if finding.get("osv") not in allowed or modules != {"github.com/go-jose/go-jose/v3"}:
        sys.exit(1)
print("Only allowlisted go-jose v3 advisories (no upstream fix yet):",
      ", ".join(sorted({f["osv"] for f in findings})))
'; then
    return
  fi
  (cd "$dir" && govulncheck -scan=package "$@") || true
  failed+=("$name")
}
scan sshd "$here/sshd" ./...
scan caddy "$here/.work/caddy-v2.11.4" ./cmd/caddy
scan cloudflared "$here/.work/cloudflared-2026.9.3" ./cmd/cloudflared
scan tailscaled "$here/.work/tailscale-v1.102.5" -tags="$tags" ./cmd/tailscaled
if ((${#failed[@]})); then echo "Vulnerable: ${failed[*]}" >&2; exit 1; fi
