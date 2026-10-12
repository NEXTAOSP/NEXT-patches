#!/usr/bin/env bash
# AuroraOS session backup: snapshot files before/after each change batch for rollback.
#
# Usage:
#   bash scripts/aurora-backup.sh begin  <task-slug> [path1 path2 ...]
#   bash scripts/aurora-backup.sh finish <task-slug> [path1 path2 ...]
#   bash scripts/aurora-backup.sh list
#   bash scripts/aurora-backup.sh baseline save <name> [path1 ...]
#   bash scripts/aurora-backup.sh baseline list
#   bash scripts/aurora-backup.sh restore session [LATEST|<session-dir>|before|after]
#   bash scripts/aurora-backup.sh restore baseline <name>
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SESSIONS="$ROOT/backups/sessions"
BASELINES="$ROOT/backups/baselines"
STATE="$SESSIONS/.active"
LATEST="$SESSIONS/LATEST"

usage() {
  cat >&2 <<EOF
Usage:
  $0 begin|finish <task-slug> [paths...]
  $0 list
  $0 baseline save <name> [paths...]
  $0 baseline list
  $0 restore session [LATEST|<dir>|before|after]
  $0 restore baseline <name>
EOF
  exit 1
}

slugify() {
  echo "$1" | tr ' /\\:' '____' | tr -cd '[:alnum:]_-'
}

collect_paths() {
  local -a paths=("$@")
  if [[ ${#paths[@]} -eq 0 && -f "$STATE" ]]; then
    mapfile -t paths < "$STATE"
  fi
  printf '%s\n' "${paths[@]}"
}

copy_paths_to_dest() {
  local dest_root=$1
  while IFS= read -r rel; do
    [[ -z "$rel" ]] && continue
    rel="${rel#./}"
    src="$ROOT/$rel"
    if [[ -e "$src" ]]; then
      mkdir -p "$(dirname "$dest_root/$rel")"
      cp -a "$src" "$dest_root/$rel"
    else
      mkdir -p "$(dirname "$dest_root/$rel")"
      : > "$dest_root/$rel.__missing__"
    fi
  done
}

write_manifest() {
  local out=$1
  local task=$2
  local phase=$3
  local ts=$4
  local git_head=""
  if git -C "$ROOT" rev-parse HEAD >/dev/null 2>&1; then
    git_head=$(git -C "$ROOT" rev-parse HEAD)
  fi
  cat > "$out" <<EOF
{
  "task": "$task",
  "timestamp": "$ts",
  "phase": "$phase",
  "git_head": "$git_head",
  "root": "$ROOT"
}
EOF
}

restore_tree() {
  local tree_dir=$1
  [[ -d "$tree_dir" ]] || {
    echo "[aurora-backup] error: missing tree $tree_dir" >&2
    exit 1
  }
  echo "[aurora-backup] restore <- $tree_dir"
  cp -a "$tree_dir/." "$ROOT/"
}

[[ $# -ge 1 ]] || usage
ACTION=$1
shift

case "$ACTION" in
  list)
    ls -1dt "$SESSIONS"/*/ 2>/dev/null | sed 's|/$||' | grep -v '/LATEST$' | head -20 || true
    ;;

  baseline)
    [[ $# -ge 1 ]] || usage
    SUB=$1
    shift
    case "$SUB" in
      save)
        [[ $# -ge 1 ]] || usage
        NAME=$(slugify "$1")
        shift
        BASE="$BASELINES/$NAME"
        TS=$(date +%Y%m%d-%H%M%S)
        mapfile -t PATHS < <(collect_paths "$@")
        [[ ${#PATHS[@]} -gt 0 ]] || {
          echo "[aurora-backup] error: baseline save needs at least one path" >&2
          exit 1
        }
        mkdir -p "$BASE/tree"
        printf '%s\n' "${PATHS[@]}" > "$BASE/paths.txt"
        copy_paths_to_dest "$BASE/tree" < "$BASE/paths.txt"
        write_manifest "$BASE/MANIFEST.json" "$NAME" "baseline" "$TS"
        ln -sfn "$BASE" "$BASELINES/LATEST"
        echo "[aurora-backup] baseline saved -> $BASE (${#PATHS[@]} paths)"
        ;;
      list)
        ls -1 "$BASELINES" 2>/dev/null | grep -v '^LATEST$' || true
        ;;
      *)
        usage
        ;;
    esac
    ;;

  restore)
    [[ $# -ge 2 ]] || usage
    KIND=$1
    TARGET=$2
    case "$KIND" in
      session)
        PHASE="${3:-before}"
        case "$TARGET" in
          LATEST|latest)
            TARGET=$(readlink -f "$LATEST" 2>/dev/null || true)
            ;;
          before|after)
            PHASE=$TARGET
            TARGET=$(readlink -f "$LATEST" 2>/dev/null || true)
            ;;
        esac
        [[ -n "${TARGET:-}" && -d "$TARGET" ]] || {
          echo "[aurora-backup] error: session not found: $TARGET" >&2
          exit 1
        }
        restore_tree "$TARGET/$PHASE"
        ;;
      baseline)
        NAME=$(slugify "$TARGET")
        BASE="$BASELINES/$NAME"
        [[ -d "$BASE/tree" ]] || {
          echo "[aurora-backup] error: baseline not found: $NAME" >&2
          exit 1
        }
        restore_tree "$BASE/tree"
        ;;
      *)
        usage
        ;;
    esac
    ;;

  begin|finish)
    [[ $# -ge 1 ]] || usage
    TASK=$(slugify "$1")
    shift
    TS=$(date +%Y%m%d-%H%M%S)

    if [[ "$ACTION" == "begin" ]]; then
      SESSION_DIR="$SESSIONS/${TS}-${TASK}"
      mkdir -p "$SESSION_DIR"
      mapfile -t PATHS < <(collect_paths "$@")
      printf '%s\n' "${PATHS[@]}" > "$SESSION_DIR/paths.txt"
      printf '%s\n' "$SESSION_DIR" > "$STATE"
      mkdir -p "$SESSION_DIR/before"
      copy_paths_to_dest "$SESSION_DIR/before" < "$SESSION_DIR/paths.txt"
      write_manifest "$SESSION_DIR/MANIFEST.json" "$TASK" "before" "$TS"
      ln -sfn "$SESSION_DIR" "$LATEST"
      echo "[aurora-backup] begin -> $SESSION_DIR (before: ${#PATHS[@]} paths)"
    else
      if [[ -f "$STATE" ]]; then
        SESSION_DIR=$(cat "$STATE")
      else
        SESSION_DIR=$(ls -dt "$SESSIONS"/*-"$TASK" 2>/dev/null | head -1)
      fi
      [[ -n "${SESSION_DIR:-}" && -d "$SESSION_DIR" ]] || {
        echo "[aurora-backup] error: no active session for task $TASK" >&2
        exit 1
      }
      if [[ $# -gt 0 ]]; then
        mapfile -t PATHS < <(collect_paths "$@")
        printf '%s\n' "${PATHS[@]}" > "$SESSION_DIR/paths.txt"
      fi
      mkdir -p "$SESSION_DIR/after"
      copy_paths_to_dest "$SESSION_DIR/after" < "$SESSION_DIR/paths.txt"
      write_manifest "$SESSION_DIR/MANIFEST.json" "$TASK" "after" "$TS"
      rm -f "$STATE"
      ln -sfn "$SESSION_DIR" "$LATEST"
      echo "[aurora-backup] finish -> $SESSION_DIR (after snapshot saved)"
      echo "[aurora-backup] rollback: bash scripts/plasma-rollback.sh session"
    fi
    ;;

  *)
    usage
    ;;
esac
