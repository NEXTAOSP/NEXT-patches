#!/usr/bin/env bash
# Prepare/sync the fixed uwuAOSP release; never apply legacy customizations.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ "${USE_PROXY:-1}" == 1 ]]; then
  source "$ROOT/scripts/proxy-env.sh"
fi
export PATH="$ROOT/.work/tools:$PATH"
export GIT_TERMINAL_PROMPT=0
if ! command -v repo >/dev/null || ! git lfs version >/dev/null 2>&1; then
  python3 "$ROOT/scripts/prepare-source-tools.py"
fi
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
MODE="${1:-sync}"
JOBS="${JOBS:-4}"
case "$MODE" in init|sync|verify) ;; *) echo "Usage: $0 [init|sync|verify]" >&2; exit 2;; esac
command -v repo >/dev/null || { echo "Install repo or place the launcher in .work/tools/repo" >&2; exit 1; }
git lfs version >/dev/null || { echo "Install git-lfs or place it in .work/tools/git-lfs" >&2; exit 1; }
mapfile -t SETTINGS < <(python3 - "$ROOT/config/sources.json" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))["baseline"]
for k in ("manifest_url","branch","manifest","repo_url","repo_branch"):
    print(d[k])
PY
)
[[ "${#SETTINGS[@]}" == 5 ]] || { echo "Invalid baseline config" >&2; exit 1; }
if [[ -d "$SOURCE_DIR/.repo/manifests.git" ]]; then
  actual="$(git --git-dir="$SOURCE_DIR/.repo/manifests.git" config --get remote.origin.url)"
  [[ "${actual%.git}" == "${SETTINGS[0]%.git}" ]] || {
    echo "Refusing to replace a different baseline in $SOURCE_DIR ($actual)" >&2; exit 1;
  }
elif [[ -d "$SOURCE_DIR" && -n "$(ls -A "$SOURCE_DIR")" ]]; then
  echo "Refusing to initialize into a nonempty directory: $SOURCE_DIR" >&2
  exit 1
fi
mkdir -p "$SOURCE_DIR" "$ROOT/logs/uwu" "$ROOT/.work/uwu"
cd "$SOURCE_DIR"
if [[ "$MODE" != verify ]]; then
  # The custom Repo fork and verification flag follow the uwuAOSP upstream instructions.
  repo init --repo-url="${SETTINGS[3]}" --repo-branch="${SETTINGS[4]}" --no-repo-verify \
    -u "${SETTINGS[0]}" -b "${SETTINGS[1]}" -m "${SETTINGS[2]}" \
    --depth=1 --partial-clone --clone-filter=blob:none --no-clone-bundle --git-lfs
  [[ "$MODE" == init ]] && exit 0
  repo sync -c --no-tags --optimized-fetch --no-clone-bundle --retry-fetches=3 \
    -j"$JOBS"
fi
for path in build/envsetup.sh frameworks/base/Android.bp packages/apps/Settings/Android.bp; do
  [[ -e "$path" ]] || { echo "Incomplete checkout: missing $path" >&2; exit 1; }
done
repo manifest -r -o "$ROOT/.work/uwu/resolved-manifest.xml"
python3 "$ROOT/scripts/verify-uwu-worktrees.py" "$SOURCE_DIR" \
    "$ROOT/.work/uwu/resolved-manifest.xml"
echo "uwuAOSP source synchronized and manifest recorded: $SOURCE_DIR"
