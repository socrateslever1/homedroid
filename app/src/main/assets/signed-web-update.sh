#!/bin/sh
# All parameters have been authenticated against the APK signing certificate
# (see SignedWebUpdates.kt). Generic signed-channel updater for static web
# apps installed under /opt/<id> with a current -> .release.* symlink layout.
#
# Modes (SW_MODE):
#   prepare  download + verify + extract BESIDE the running version; prints
#            SD_STAGE=<dir>. A complete stage from an interrupted attempt with
#            the same signed stamps is reused (retomada); incomplete stages
#            (marked .incomplete) are discarded. Never touches `current`.
#   switch   atomically point `current` at SW_STAGE (service already paused
#            by the caller); prints SD_OLD=<previous dir> for rollback.
#   rollback atomically point `current` back at SW_TARGET.
#   cleanup  keep current + SW_KEEP, remove other release dirs.
# Phase markers (SD_PHASE=<name>) drive the store progress UI.
set -eu
umask 077
case "$SW_ID" in ''|*[!a-z0-9-]*) exit 1;; esac
case "$SW_CHANNEL" in ''|*[!a-z0-9-]*) exit 1;; esac
case "$SW_DIGEST" in ''|*[!0-9a-f]*) exit 1;; esac
case "$SW_COMMIT" in ''|*[!0-9a-f]*) exit 1;; esac
case "$SW_SIZE" in ''|*[!0-9]*) exit 1;; esac
case "$SW_PORT" in ''|*[!0-9]*) exit 1;; esac
case "$SW_SEQUENCE" in ''|*[!0-9]*) exit 1;; esac
case "$SW_BUNDLE" in ''|*[!a-z0-9-]*) exit 1;; esac
case "$SW_BUILD" in *[!0-9a-z-]*) exit 1;; esac
mode="${SW_MODE:-prepare}"
case "$mode" in prepare|switch|rollback|cleanup) ;; *) exit 1;; esac
[ "${#SW_DIGEST}" -eq 64 ] && [ "${#SW_COMMIT}" -eq 40 ]
[ "$SW_SIZE" -gt 0 ] && [ "$SW_SIZE" -le 157286400 ]
[ "$SW_PORT" -ge 1024 ] && [ "$SW_PORT" -le 65535 ]
[ "$SW_SEQUENCE" -ge 1 ] && [ "${#SW_SEQUENCE}" -le 13 ]
base="/opt/$SW_ID"
old=$(readlink "$base/current")
case "$old" in .release.*) ;; *) exit 1;; esac
case "$old" in */*) exit 1;; esac
test -s "$base/$old/site/index.html"
test -s "$base/$old/Caddyfile"

valid_release() {
  case "$1" in .release.*) ;; *) return 1;; esac
  case "$1" in */*|*..*) return 1;; esac
  test -s "$base/$1/site/index.html" && test -s "$base/$1/site/version.json" &&
    test -s "$base/$1/Caddyfile"
}

atomic_switch() {
  # $1 = release dir name; symlink swap via rename is atomic on the same fs.
  next="$base/.next.$$"
  rm -f "$next"
  ln -s "$1" "$next"
  mv -Tf "$next" "$base/current"
}

if [ "$mode" = rollback ]; then
  echo "SD_PHASE=rollback"
  valid_release "$SW_TARGET"
  atomic_switch "$SW_TARGET"
  echo "SD_CURRENT=$SW_TARGET"
  exit 0
fi

if [ "$mode" = cleanup ]; then
  for dir in "$base"/.release.*; do
    [ -e "$dir" ] || continue
    name=$(basename "$dir")
    [ "$name" = "$old" ] || [ "$name" = "${SW_KEEP:-}" ] || rm -rf "$dir"
  done
  rm -f "$base"/.next.*
  exit 0
fi

if [ "$mode" = switch ]; then
  echo "SD_PHASE=switch"
  valid_release "$SW_STAGE"
  # The staged stamps must still match the signed manifest exactly.
  [ "$(cat "$base/$SW_STAGE/source-digest")" = "$SW_DIGEST" ]
  [ "$(cat "$base/$SW_STAGE/source-commit")" = "$SW_COMMIT" ]
  [ "$(cat "$base/$SW_STAGE/source-sequence")" = "$SW_SEQUENCE" ]
  [ ! -e "$base/$SW_STAGE/.incomplete" ]
  echo "SD_OLD=$old"
  if [ "$SW_STAGE" = "$old" ]; then exit 0; fi
  atomic_switch "$SW_STAGE"
  # Best-effort record only: the swap already happened, never fail after it.
  printf '%s\n' "$old" > "$base/.previous.tmp.$$" 2>/dev/null &&
    mv -Tf "$base/.previous.tmp.$$" "$base/.previous" 2>/dev/null || rm -f "$base/.previous.tmp.$$"
  exit 0
fi

# ---- prepare ----
# Discard incomplete stages from interrupted attempts (never `current`).
for dir in "$base"/.release.*; do
  [ -e "$dir" ] || continue
  name=$(basename "$dir")
  if [ "$name" != "$old" ] && [ -e "$dir/.incomplete" ]; then rm -rf "$dir"; fi
done
rm -f "$base"/.next.*
# Retomada: reuse a complete stage whose signed stamps match this manifest.
for dir in "$base"/.release.*; do
  [ -e "$dir" ] || continue
  name=$(basename "$dir")
  [ "$name" != "$old" ] || continue
  [ ! -e "$dir/.incomplete" ] || continue
  if valid_release "$name" &&
     [ "$(cat "$dir/source-digest" 2>/dev/null)" = "$SW_DIGEST" ] &&
     [ "$(cat "$dir/source-commit" 2>/dev/null)" = "$SW_COMMIT" ] &&
     [ "$(cat "$dir/source-sequence" 2>/dev/null)" = "$SW_SEQUENCE" ]; then
    echo "SD_PHASE=prepare"
    echo "SD_REUSED=1"
    echo "SD_STAGE=$name"
    exit 0
  fi
done

stage=$(mktemp -d "$base/.release.XXXXXX")
next="$base/.next.$$"
cleanup() { rm -rf "$stage"; rm -f "$next"; }
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
: > "$stage/.incomplete"
echo "SD_PHASE=download"
archive="$stage/bundle.tar.gz"
# Download with a host allowlist: follow redirects manually and refuse any
# hop that leaves GitHub release hosts (same set SignedWebUpdates.kt allows
# for the manifest), so a compromised redirect cannot send the phone
# elsewhere. The bundle is still verified by size + SHA-256 below.
# --speed-limit/--speed-time abort a trickling connection instead of
# hanging the store; the caller also enforces a total deadline.
url="https://github.com/socrateslever1/homedroid/releases/download/$SW_CHANNEL/$SW_BUNDLE-$SW_DIGEST.tar.gz"
hops=0
while :; do
  case "$url" in
    https://github.com/*|https://objects.githubusercontent.com/*|https://release-assets.githubusercontent.com/*|https://github-releases.githubusercontent.com/*) ;;
    *) echo "$SW_ID: refusing download from unexpected host" >&2; exit 1;;
  esac
  headers="$stage/headers"
  code=$(curl --silent --show-error --proto '=https' --retry 2 --connect-timeout 15 --max-time 600 --speed-limit 1024 --speed-time 30 --max-filesize "$SW_SIZE" -D "$headers" -o "$archive" -w '%{http_code}' "$url")
  case "$code" in
    200) break;;
    301|302|303|307|308)
      hops=$((hops + 1)); [ "$hops" -le 5 ] || { echo "$SW_ID: too many download redirects" >&2; exit 1; }
      url=$(sed -n 's/^[Ll]ocation:[[:space:]]*//p' "$headers" | tr -d '\r' | tail -n 1)
      [ -n "$url" ] || { echo "$SW_ID: redirect without Location" >&2; exit 1; }
      ;;
    *) echo "$SW_ID: download failed (HTTP $code)" >&2; exit 1;;
  esac
done
rm -f "$headers"
echo "SD_PHASE=verify"
[ "$(wc -c < "$archive")" -eq "$SW_SIZE" ]
printf '%s  %s\n' "$SW_DIGEST" "$archive" | sha256sum -c -
echo "SD_PHASE=prepare"
mkdir "$stage/site"
tar -xzf "$archive" -C "$stage/site"
rm -f "$archive"
test -s "$stage/site/index.html"
test -s "$stage/site/version.json"
# Legacy production-build packages carry the commit prefix in version.json,
# not the full commit; the signed build marker below pins the exact build.
if [ -n "$SW_BUILD" ]; then grep -q "$SW_BUILD" "$stage/site/version.json"; else grep -q "$SW_COMMIT" "$stage/site/version.json"; fi
cp "$base/$old/Caddyfile" "$stage/Caddyfile"
/usr/sbin/caddy validate --config "$stage/Caddyfile" --adapter caddyfile
printf '%s\n' "$SW_COMMIT" > "$stage/source-commit"
printf '%s\n' "$SW_SEQUENCE" > "$stage/source-sequence"
printf '%s\n' "$SW_DIGEST" > "$stage/source-digest"
[ -z "$SW_BUILD" ] || printf '%s\n' "$SW_BUILD" > "$stage/production-build"
rm -f "$stage/.incomplete"
trap - EXIT
echo "SD_STAGE=$(basename "$stage")"
