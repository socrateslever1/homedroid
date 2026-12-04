#!/bin/sh
# All four parameters have been authenticated against the APK signing certificate.
set -eu
umask 077
base=/opt/capitalflow-cloud
case "$CF_DIGEST" in ''|*[!0-9a-f]*) exit 1;; esac
case "$CF_COMMIT" in ''|*[!0-9a-f]*) exit 1;; esac
case "$CF_BUILD" in ''|*[!0-9a-z-]*) exit 1;; esac
case "$CF_SIZE" in ''|*[!0-9]*) exit 1;; esac
[ "${#CF_DIGEST}" -eq 64 ] && [ "${#CF_COMMIT}" -eq 40 ]
[ "$CF_SIZE" -gt 0 ] && [ "$CF_SIZE" -le 157286400 ]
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
        echo "CapitalFlow: rollback could not restore symlink" >&2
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
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --retry 2 --connect-timeout 15 --max-time 600 --max-filesize "$CF_SIZE" -o "$archive" "https://github.com/socrateslever1/homedroid/releases/download/capitalflow-cloud-stable/capitalflow-$CF_DIGEST.tar.gz"
[ "$(wc -c < "$archive")" -eq "$CF_SIZE" ]
printf '%s  %s\n' "$CF_DIGEST" "$archive" | sha256sum -c -
mkdir "$stage/site"
tar -xzf "$archive" -C "$stage/site"
rm -f "$archive"
test -s "$stage/site/index.html"
test -s "$stage/site/version.json"
test -d "$stage/site/assets"
cp "$base/$old/Caddyfile" "$stage/Caddyfile"
/usr/sbin/caddy validate --config "$stage/Caddyfile" --adapter caddyfile
printf '%s\n' "$CF_COMMIT" > "$stage/source-commit"
printf '%s\n' "$CF_BUILD" > "$stage/production-build"
ln -s "$(basename "$stage")" "$next"
switched=1
mv -Tf "$next" "$base/current"
# Verify that the running local server actually serves the newly installed marker.
ready=0
for attempt in 1 2 3 4 5; do
  if curl --fail --silent --show-error --noproxy '*' --connect-timeout 3 --max-time 5 -o "$stage/served-version" http://127.0.0.1:3005/version.json &&
     cmp -s "$stage/served-version" "$stage/site/version.json" &&
     curl --fail --silent --show-error --noproxy '*' --connect-timeout 3 --max-time 5 -o "$stage/served-index" http://127.0.0.1:3005/ &&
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
echo "CapitalFlow: signed production build installed; previous package retained."
