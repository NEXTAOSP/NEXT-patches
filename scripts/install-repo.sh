#!/usr/bin/env bash
# Install Google repo launcher if missing (uses flclash proxy via proxy-env.sh)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"

mkdir -p "$HOME/bin"
if [[ ! -x "$HOME/bin/repo" ]]; then
  echo "[install-repo] 下载 repo -> $HOME/bin/repo"
  curl -fsSL --proxy "$http_proxy" \
    https://storage.googleapis.com/git-repo-downloads/repo \
    -o "$HOME/bin/repo"
  chmod +x "$HOME/bin/repo"
fi
export PATH="$HOME/bin:$PATH"
repo version
