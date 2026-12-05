#!/bin/sh
# CI qualification only. Do not register this recipe in the Android app store.
set -eu
[ "$(uname -m)" = aarch64 ] || { echo "ARM64 required"; exit 1; }
[ "$(cut -d. -f1-2 /etc/alpine-release)" = 3.24 ] || { echo "Expected Alpine 3.24"; exit 1; }
umask 077
export HERMES_HOME=/opt/hermes-qualification/state
export HOME=/opt/hermes-qualification/home
export PATH="$HOME/.local/bin:$PATH"
mkdir -p "$HOME" "$HERMES_HOME"
source_dir=$(mktemp -d)
trap 'rm -rf "$source_dir"' EXIT
repository=$(python3 -c 'import json; print(json.load(open("/qualification/upstream.json"))["repository"])')
tag=$(python3 -c 'import json; print(json.load(open("/qualification/upstream.json"))["tag"])')
commit=$(python3 -c 'import json; print(json.load(open("/qualification/upstream.json"))["commit"])')
[ "$repository" = https://github.com/NousResearch/hermes-agent.git ]
git init -q "$source_dir"
git -C "$source_dir" remote add origin "$repository"
git -C "$source_dir" fetch --depth 1 origin "refs/tags/$tag"
[ "$(git -C "$source_dir" rev-parse 'FETCH_HEAD^{commit}')" = "$commit" ] || { echo "Upstream tag mismatch"; exit 1; }
git -C "$source_dir" checkout --detach -q "$commit"
bash "$source_dir/scripts/install.sh" --commit "$commit" --dir /opt/hermes-qualification/agent --hermes-home "$HERMES_HOME" --non-interactive --skip-browser --skip-computer-use
[ "$(git -C /opt/hermes-qualification/agent rev-parse HEAD)" = "$commit" ]
command -v hermes
hermes --version
hermes chat --help
