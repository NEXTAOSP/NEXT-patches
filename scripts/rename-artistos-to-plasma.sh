#!/usr/bin/env bash
# Rename internal ArtistOS IDs → PlasmaOS / PlasmaAOSP.
#
# Usage:
#   bash scripts/rename-artistos-to-plasma.sh           # dry-run (default)
#   RUN=1 bash scripts/rename-artistos-to-plasma.sh     # apply changes
#
# Idempotent-ish once already renamed (most renames no-op).
# Does NOT rewrite: source/ source-ascp/ source-lunaris/ reference/ neo-reference/
# .repo/ out/ SukiSU-Ultra/ edl-tools/venv/
# Never rewrites this script itself.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
RUN="${RUN:-0}"
DRY=1
[[ "$RUN" == "1" ]] && DRY=0
SELF="scripts/rename-artistos-to-plasma.sh"

log() { printf '[rename-plasma] %s\n' "$*"; }

should_skip() {
  local f=$1
  [[ "$f" == "$SELF" ]] && return 0
  # Keep historical wording in the troubleshooting log.
  [[ "$f" == "docs/TROUBLESHOOTING.md" ]] && return 0
  case "$f" in
    source/*|source-ascp/*|source-lunaris/*|source-voltage/*|reference/*|neo-reference/*|.repo/*|*/out/*|*/.git/*)
      return 0 ;;
    vendor/artistos/sukisu/SukiSU-Ultra/*|vendor/plasmaos/sukisu/SukiSU-Ultra/*|vendor/plasmaos/sukisu/ReSukiSU/*)
      return 0 ;;
    edl-tools/venv/*|*/node_modules/*)
      return 0 ;;
  esac
  return 1
}

# --- text replacements (longest / most specific first) ---
# Keep OLD→NEW literals here; never run this script through its own sed.
declare -a SED_EXPRS=(
  -e 's|vendor/artistos|vendor/plasmaos|g'
  -e 's|load-artistos-patch-toggles|load-plasma-patch-toggles|g'
  -e 's|artistos-patch-toggles|plasma-patch-toggles|g'
  -e 's|apply-artistos-|apply-plasma-|g'
  -e 's|validate-artistaosp-tree|validate-plasmaaosp-tree|g'
  -e 's|artistos-backup|plasma-backup|g'
  -e 's|ArtistOsNetworkStackOverlay|PlasmaOsNetworkStackOverlay|g'
  -e 's|artistos_sukisu|plasma_sukisu|g'
  -e 's|persist\.artistos\.|persist.plasma.|g'
  -e 's|artistos_adb_root|plasma_adb_root|g'
  -e 's|ARTISTOS_|PLASMA_|g'
  -e 's|any_artistos_|any_plasma_|g'
  -e 's|ArtistOs|PlasmaOs|g'
  -e 's|\$ARTISTOS\b|$PLASMAOS|g'
  -e 's|\bARTISTOS=|PLASMAOS=|g'
  -e 's|ARTISTOS/|PLASMAOS/|g'
  -e 's|artistos_|plasma_|g'
  -e 's|ArtistOS:|PlasmaOS:|g'
  -e 's|limits-artistos-|limits-plasma-|g'
  -e 's|zram-generator-artistos|zram-generator-plasma|g'
  -e 's|artistos-bootanim|plasma-bootanim|g'
  -e 's|fonts_customization_artistos|fonts_customization_plasma|g'
  -e 's|special_features_dashboard_artistos|special_features_dashboard_plasma|g'
  -e 's|product/artistos\.mk|product/plasmaos.mk|g'
  -e 's|rebrand_lunaris_to_artistos|rebrand_lunaris_to_plasma|g'
  -e 's|settings_gateway_artistos|settings_gateway_plasma|g'
  -e 's|util\.artistos|util.plasmaos|g'
  -e 's|util/artistos|util/plasmaos|g'
)

collect_files() {
  local base
  for base in scripts docs devices vendor/artistos vendor/plasmaos patches AGENTS.md README.md \
              artist-patches edl-tools; do
    [[ -e "$base" ]] || continue
    if [[ -f "$base" ]]; then
      printf '%s\n' "$base"
      continue
    fi
    find "$base" -type f \( \
      -name '*.md' -o -name '*.sh' -o -name '*.py' -o -name '*.xml' -o -name '*.mk' \
      -o -name '*.bp' -o -name '*.java' -o -name '*.kt' -o -name '*.prop' -o -name '*.rc' \
      -o -name '*.txt' -o -name '*.json' -o -name '*.artist' -o -name '*.conf' \
      -o -name '*.snippet' \
    \) ! -path '*/SukiSU-Ultra/*' ! -path '*/venv/*' ! -path '*/.git/*' \
      ! -name 'rename-artistos-to-plasma.sh' 2>/dev/null
  done
}

rewrite_file() {
  local f=$1
  should_skip "$f" && return 0
  [[ -f "$f" ]] || return 0
  if file -b --mime-encoding "$f" 2>/dev/null | grep -qi 'binary'; then
    return 0
  fi
  local tmp
  tmp="$(mktemp)"
  if sed "${SED_EXPRS[@]}" "$f" >"$tmp" 2>/dev/null; then
    if ! cmp -s "$f" "$tmp"; then
      log "edit: $f"
      if [[ "$DRY" == "0" ]]; then
        mv "$tmp" "$f"
      else
        rm -f "$tmp"
      fi
      return 0
    fi
  fi
  rm -f "$tmp"
}

rename_path() {
  local src=$1 dst=$2
  [[ -e "$src" ]] || return 0
  if [[ "$src" == "$dst" ]]; then
    return 0
  fi
  if [[ -e "$dst" ]]; then
    log "SKIP rename (exists): $src -> $dst"
    return 0
  fi
  log "rename: $src -> $dst"
  if [[ "$DRY" == "0" ]]; then
    mkdir -p "$(dirname "$dst")"
    mv "$src" "$dst"
  fi
}

rename_basenames_under() {
  local root=$1
  [[ -d "$root" ]] || return 0
  local f base dir new
  while IFS= read -r f; do
    base=$(basename "$f")
    dir=$(dirname "$f")
    new=$base
    new=${new//ArtistOs/PlasmaOs}
    new=${new//artistos_/plasma_}
    new=${new//artistos-/plasma-}
    new=${new//limits-artistos-/limits-plasma-}
    new=${new//zram-generator-artistos/zram-generator-plasma}
    new=${new//fonts_customization_artistos/fonts_customization_plasma}
    new=${new//special_features_dashboard_artistos/special_features_dashboard_plasma}
    [[ "$base" == "artistos.mk" ]] && new="plasmaos.mk"
    [[ "$base" == "artist_aosp.mk" ]] && new="plasma_aosp.mk"
    [[ "$base" == "rebrand_lunaris_to_artistos.py" ]] && new="rebrand_lunaris_to_plasma.py"
    [[ "$base" == "settings_gateway_artistos.py" ]] && new="settings_gateway_plasma.py"
    if [[ "$new" != "$base" ]]; then
      rename_path "$f" "$dir/$new"
    fi
  done < <(find "$root" -type f ! -path '*/SukiSU-Ultra/*' 2>/dev/null)
  # package dir util/artistos
  if [[ -d "$root/frameworks/base/core/java/com/android/internal/util/artistos" ]]; then
    rename_path \
      "$root/frameworks/base/core/java/com/android/internal/util/artistos" \
      "$root/frameworks/base/core/java/com/android/internal/util/plasmaos"
  fi
  if [[ -d "$root/overlays/ArtistOsNetworkStackOverlay" ]]; then
    rename_path \
      "$root/overlays/ArtistOsNetworkStackOverlay" \
      "$root/overlays/PlasmaOsNetworkStackOverlay"
  fi
}

log "ROOT=$ROOT DRY_RUN=$([[ $DRY == 1 ]] && echo yes || echo no)"

# 1) Content rewrite
while IFS= read -r f; do
  rewrite_file "$f"
done < <(collect_files | sort -u)

for f in AGENTS.md README.md PATCHES.txt; do
  [[ -f "$f" ]] && rewrite_file "$f"
done

# 2) Rename scripts
shopt -s nullglob
for s in scripts/apply-artistos-*.sh; do
  rename_path "$s" "${s/apply-artistos-/apply-plasma-}"
done
rename_path scripts/load-artistos-patch-toggles.sh scripts/load-plasma-patch-toggles.sh
rename_path scripts/validate-artistaosp-tree.sh scripts/validate-plasmaaosp-tree.sh
rename_path scripts/artistos-backup.sh scripts/plasma-backup.sh
rename_path scripts/artistos-rollback.sh scripts/plasma-rollback.sh

# 3) Docs
rename_path docs/artistos-patch-toggles.md docs/plasma-patch-toggles.md
rename_path docs/infinityx-lunaris-artistos-layers.md docs/infinityx-lunaris-plasmaos-layers.md
rename_path docs/artistos-sync docs/plasma-sync

# 4) Vendor tree
rename_path vendor/artistos vendor/plasmaos

# 5) Inside vendor
if [[ -d vendor/plasmaos ]]; then
  rename_basenames_under vendor/plasmaos
elif [[ -d vendor/artistos ]]; then
  rename_basenames_under vendor/artistos
fi

# 6) devices sukisu
rename_path devices/nubia/cerro/artistos_sukisu devices/nubia/cerro/plasma_sukisu
if [[ -d devices/nubia/cerro/plasma_sukisu ]]; then
  rename_basenames_under devices/nubia/cerro/plasma_sukisu
elif [[ -d devices/nubia/cerro/artistos_sukisu ]]; then
  rename_basenames_under devices/nubia/cerro/artistos_sukisu
fi

# 7) Second content pass (exclude this script via should_skip / find -name)
if [[ -d vendor/plasmaos ]]; then
  while IFS= read -r f; do
    rewrite_file "$f"
  done < <(find vendor/plasmaos scripts docs devices -type f \( \
      -name '*.md' -o -name '*.sh' -o -name '*.py' -o -name '*.xml' -o -name '*.mk' \
      -o -name '*.java' -o -name '*.kt' -o -name '*.prop' -o -name '*.rc' -o -name '*.snippet' \
    \) ! -path '*/SukiSU-Ultra/*' ! -name 'rename-artistos-to-plasma.sh' 2>/dev/null | sort -u)
fi

# 8) Compat symlinks
if [[ "$DRY" == "0" ]]; then
  if [[ -d vendor/plasmaos && ! -e vendor/artistos ]]; then
    ln -sfn plasmaos vendor/artistos
    log "compat symlink vendor/artistos -> plasmaos"
  fi
  if [[ -f docs/plasma-patch-toggles.md && ! -e docs/artistos-patch-toggles.md ]]; then
    ln -sfn plasma-patch-toggles.md docs/artistos-patch-toggles.md
    log "compat symlink docs/artistos-patch-toggles.md"
  fi
  if [[ -f scripts/load-plasma-patch-toggles.sh && ! -e scripts/load-artistos-patch-toggles.sh ]]; then
    ln -sfn load-plasma-patch-toggles.sh scripts/load-artistos-patch-toggles.sh
    log "compat symlink load-artistos-patch-toggles.sh"
  fi
fi

# 9) Leftover report (old names)
log "--- leftover check (old artistos IDs) ---"
rg -n 'vendor/artistos[^/]|ARTISTOS_|apply-artistos-|ArtistOs[A-Z]|artistos_sukisu|load-artistos-patch-toggles\.sh' \
  scripts docs devices vendor/plasmaos AGENTS.md README.md \
  2>/dev/null | grep -v 'SukiSU-Ultra\|rename-artistos-to-plasma\|compat symlink\|historical\|兼容\|→ plasmaos\|-> plasmaos' | head -40 \
  || log '(no leftovers in sample)'

if [[ "$DRY" == "1" ]]; then
  log "Dry-run only. Re-run with: RUN=1 bash scripts/rename-artistos-to-plasma.sh"
else
  log "Done. Re-apply into source if needed: bash scripts/apply-all.sh && bash scripts/apply-plasma-branding.sh"
fi
