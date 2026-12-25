#!/bin/sh
# All parameters have been authenticated against the APK signing certificate
# (see SignedWebUpdates.kt). Generic signed-channel updater for static web
# apps installed under /opt/<id> with a current -> .release.* symlink layout.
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
stage=$(mktemp -d "$base/.release.XXXXXX")
next="$base/.next.$$"
switched=0
success=0
cleanup() {
  if [ "$success" -ne 1 ]; then
    if [ "$switched" -eq 1 ]; then
      rm -f "$next"
      ln -s "$old" "$next" && mv -Tf "$next" "$base/current" || {
        echo "$SW_ID: rollback could not restore symlink" >&2
        return
      }
    fi
    rm -rf "$stage"
  fi
  rm -f "$next"
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
archive="$stage/bundle.tar.gz"
# Download with a host allowlist: follow redirects manually and refuse any
# hop that leaves GitHub release hosts (same set SignedWebUpdates.kt allows
# for the manifest), so a compromised redirect cannot send the phone
# elsewhere. The bundle is still verified by size + SHA-256 below.
url="https://github.com/socrateslever1/homedroid/releases/download/$SW_CHANNEL/$SW_BUNDLE-$SW_DIGEST.tar.gz"
hops=0
while :; do
  case "$url" in
    https://github.com/*|https://objects.githubusercontent.com/*|https://release-assets.githubusercontent.com/*|https://github-releases.githubusercontent.com/*) ;;
    *) echo "$SW_ID: refusing download from unexpected host" >&2; exit 1;;
  esac
  headers="$stage/headers"
  code=$(curl --silent --show-error --proto '=https' --retry 2 --connect-timeout 15 --max-time 600 --max-filesize "$SW_SIZE" -D "$headers" -o "$archive" -w '%{http_code}' "$url")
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
[ "$(wc -c < "$archive")" -eq "$SW_SIZE" ]
printf '%s  %s\n' "$SW_DIGEST" "$archive" | sha256sum -c -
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
[ -z "$SW_BUILD" ] || printf '%s\n' "$SW_BUILD" > "$stage/production-build"
ln -s "$(basename "$stage")" "$next"
switched=1
mv -Tf "$next" "$base/current"
# Verify that the running local server actually serves the newly installed marker.
ready=0
for attempt in 1 2 3 4 5; do
  if curl --fail --silent --show-error --noproxy '*' --connect-timeout 3 --max-time 5 -o "$stage/served-version" "http://127.0.0.1:$SW_PORT/version.json" &&
     cmp -s "$stage/served-version" "$stage/site/version.json" &&
     curl --fail --silent --show-error --noproxy '*' --connect-timeout 3 --max-time 5 -o "$stage/served-index" "http://127.0.0.1:$SW_PORT/" &&
     cmp -s "$stage/served-index" "$stage/site/index.html"; then ready=1; break; fi
  sleep 1
done
test "$ready" -eq 1
rm -f "$stage/served-version" "$stage/served-index"
success=1
# Keep the immediately preceding package; remove only obsolete release directories.
for dir in "$base"/.release.*; do
  [ "$dir" = "$stage" ] || [ "$dir" = "$base/$old" ] || rm -rf "$dir"
done
echo "$SW_ID: signed package installed; previous package retained."
