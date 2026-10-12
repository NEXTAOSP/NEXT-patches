#!/usr/bin/env bash
# Rename PlasmaAOSP / PlasmaOS IDs → AuroraAOSP / AuroraOS.
#
# Usage:
#   bash scripts/rename-plasma-to-aurora.sh           # dry-run
#   RUN=1 bash scripts/rename-plasma-to-aurora.sh     # apply
#
# Skips: backups/ source-ascp/ source-lunaris/ reference/ neo-reference/
# .repo/ out/ SukiSU-Ultra/ ReSukiSU/ venv / this script / rename-artistos-to-plasma.sh
# source/out. Rewrites selected source/ copies so apply markers stay idempotent.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
RUN="${RUN:-0}"
DRY=1
[[ "$RUN" == "1" ]] && DRY=0
SELF="scripts/rename-plasma-to-aurora.sh"

log() { printf '[rename-aurora] %s\n' "$*"; }

should_skip() {
  local f=$1
  [[ "$f" == "$SELF" ]] && return 0
  [[ "$f" == "scripts/rename-artistos-to-plasma.sh" ]] && return 0
  [[ "$f" == "docs/features/20261005-auroraaosp-rename.md" ]] && return 0
  case "$f" in
    backups/*|source-ascp/*|source-lunaris/*|source-voltage/*|reference/*|neo-reference/*|.repo/*|*/out/*|*/.git/*)
      return 0 ;;
    source/out/*)
      return 0 ;;
    vendor/plasmaos/sukisu/SukiSU-Ultra/*|vendor/auroraos/sukisu/SukiSU-Ultra/*|vendor/plasmaos/sukisu/ReSukiSU/*|vendor/auroraos/sukisu/ReSukiSU/*)
      return 0 ;;
    vendor/plasmaos/alphadroid/vendor_addons/themes/*|vendor/auroraos/alphadroid/vendor_addons/themes/*)
      return 0 ;;
    vendor/plasmaos/disabled/*|vendor/auroraos/disabled/*)
      return 0 ;;
    edl-tools/venv/*|*/node_modules/*|.venv-plasma-assets/*|*/.venv/*)
      return 0 ;;
    .work/*)
      return 0 ;;
  esac
  return 1
}

# Longest first. Do not run this file through these exprs.
declare -a SED_EXPRS=(
  -e 's|org\.plasmaos\.privexec\.permission|org.auroraos.privexec.permission|g'
  -e 's|org\.plasmaos\.privexec\.intent\.extra\.BINDER|org.auroraos.privexec.intent.extra.BINDER|g'
  -e 's|org\.plasmaos\.privexec\.server|org.auroraos.privexec.server|g'
  -e 's|org\.plasmaos\.privexec\.binder|org.auroraos.privexec.binder|g'
  -e 's|org\.plasmaos\.privexec\.shizuku|org.auroraos.privexec.shizuku|g'
  -e 's|org\.plasmaos\.privexec|org.auroraos.privexec|g'
  -e 's|org\.plasmaos\.ksuloading|org.auroraos.ksuloading|g'
  -e 's|org\.plasmaos\.dolby|org.auroraos.dolby|g'
  -e 's|privapp_whitelist_org\.plasmaos\.ksuloading|privapp_whitelist_org.auroraos.ksuloading|g'
  -e 's|persist\.sys\.plasma\.|persist.sys.aurora.|g'
  -e 's|sys\.plasma\.|sys.aurora.|g'
  -e 's|ro\.plasmaaosp\.|ro.auroraaosp.|g'
  -e 's|ro\.plasma\.build\.|ro.aurora.build.|g'
  -e 's|/data/misc/plasmaos|/data/misc/auroraos|g'
  -e 's|/data/adb/plasma-hotpush|/data/adb/aurora-hotpush|g'
  -e 's|/data/system/users/0/plasma_ksu_|/data/system/users/0/aurora_ksu_|g'
  -e 's|/data/system/plasma_ksu_|/data/system/aurora_ksu_|g'
  -e 's|vendor/plasmaos|vendor/auroraos|g'
  -e 's|load-plasma-patch-toggles|load-aurora-patch-toggles|g'
  -e 's|plasma-patch-toggles|aurora-patch-toggles|g'
  -e 's|apply-plasma-|apply-aurora-|g'
  -e 's|unapply-plasma-|unapply-aurora-|g'
  -e 's|validate-plasmaaosp-tree|validate-auroraaosp-tree|g'
  -e 's|generate-plasma-assets|generate-aurora-assets|g'
  -e 's|hotpush-plasma-features|hotpush-aurora-features|g'
  -e 's|build-plasma-|build-aurora-|g'
  -e 's|prepare-plasma-|prepare-aurora-|g'
  -e 's|adb-cleanup-plasma-|adb-cleanup-aurora-|g'
  -e 's|plasma-backup|aurora-backup|g'
  -e 's|PlasmaOsNetworkStackOverlay|AuroraOsNetworkStackOverlay|g'
  -e 's|PlasmaNothingLauncher|AuroraNothingLauncher|g'
  -e 's|PlasmaThermalProfiles|AuroraThermalProfiles|g'
  -e 's|PlasmaKsuLoading|AuroraKsuLoading|g'
  -e 's|PlasmaKsuGrant|AuroraKsuGrant|g'
  -e 's|PlasmaKsuManager|AuroraKsuManager|g'
  -e 's|PlasmaPrivexec|AuroraPrivexec|g'
  -e 's|PlasmaNotificationBubbles|AuroraNotificationBubbles|g'
  -e 's|PlasmaIdleConstants|AuroraIdleConstants|g'
  -e 's|PlasmaQsStyle|AuroraQsStyle|g'
  -e 's|PlasmaOs|AuroraOs|g'
  -e 's|PLASMA_AOSP_VERSION|AURORA_AOSP_VERSION|g'
  -e 's|PLASMA_PATCH_TOGGLES|AURORA_PATCH_TOGGLES|g'
  -e 's|PLASMA_SYSTEM_SECTIONS|AURORA_SYSTEM_SECTIONS|g'
  -e 's|\$PLASMAOS\b|$AURORAOS|g'
  -e 's|\bPLASMAOS=|AURORAOS=|g'
  -e 's|PLASMAOS/|AURORAOS/|g'
  -e 's|ARTIST apply|Aurora apply|g'
  -e 's|PlasmaAOSP|AuroraAOSP|g'
  -e 's|PlasmaOS|AuroraOS|g'
  -e 's|PLASMA_|AURORA_|g'
  -e 's|any_plasma_|any_aurora_|g'
  -e 's|plasmaos_sukisu|auroraos_sukisu|g'
  -e 's|plasma_sukisu|aurora_sukisu|g'
  -e 's|plasma_branding|aurora_branding|g'
  -e 's|plasma_ksu_|aurora_ksu_|g'
  -e 's|plasma_privexec|aurora_privexec|g'
  -e 's|plasma_sync_adb_root|aurora_sync_adb_root|g'
  -e 's|product/plasmaos\.mk|product/auroraos.mk|g'
  -e 's|product/plasma_aosp\.mk|product/aurora_aosp.mk|g'
  -e 's|product/plasma_adb\.rc|product/aurora_adb.rc|g'
  -e 's|plasma_adb\.rc|aurora_adb.rc|g'
  -e 's|util\.plasmaos|util.auroraos|g'
  -e 's|util/plasmaos|util/auroraos|g'
  -e 's|infinityx-lunaris-plasmaos-layers|infinityx-lunaris-auroraos-layers|g'
  -e 's|docs/plasma-sync|docs/aurora-sync|g'
  -e 's|plasma_|aurora_|g'
)

collect_files() {
  local base
  for base in scripts docs devices vendor/plasmaos vendor/auroraos patches AGENTS.md README.md \
              artist-patches docs/features docs/TROUBLESHOOTING.md \
              source/packages/apps/Settings/Personalizations \
              source/device/nubia/cerro \
              source/vendor/plasmaos \
              source/packages/apps/PlasmaPrivexec \
              source/packages/apps/AuroraPrivexec \
              source/packages/apps/PlasmaKsuLoading \
              source/packages/apps/AuroraKsuLoading; do
    [[ -e "$base" ]] || continue
    if [[ -f "$base" ]]; then
      printf '%s\n' "$base"
      continue
    fi
    find "$base" -type f \( \
      -name '*.md' -o -name '*.sh' -o -name '*.py' -o -name '*.xml' -o -name '*.mk' \
      -o -name '*.bp' -o -name '*.java' -o -name '*.kt' -o -name '*.prop' -o -name '*.rc' \
      -o -name '*.txt' -o -name '*.json' -o -name '*.conf' -o -name '*.snippet' \
      -o -name '*.te' -o -name '*.cil' \
    \) ! -path '*/SukiSU-Ultra/*' ! -path '*/ReSukiSU/*' ! -path '*/venv/*' ! -path '*/.git/*' \
      ! -path '*/vendor_addons/themes/*' ! -path '*/disabled/*' \
      ! -name 'rename-artistos-to-plasma.sh' ! -name 'rename-plasma-to-aurora.sh' 2>/dev/null
  done
  if [[ -d source/frameworks/base ]]; then
    rg -l --glob '!**/out/**' 'PlasmaOS:|org\.plasmaos|PlasmaOs|plasma_ksu_|sys\.plasma' \
      source/frameworks/base 2>/dev/null || true
  fi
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
  [[ "$src" == "$dst" ]] && return 0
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
  # deepest paths first so dirs move after children files
  while IFS= read -r f; do
    base=$(basename "$f")
    dir=$(dirname "$f")
    new=$base
    new=${new//PlasmaOs/AuroraOs}
    new=${new//PlasmaKsu/AuroraKsu}
    new=${new//PlasmaPrivexec/AuroraPrivexec}
    new=${new//PlasmaNothing/AuroraNothing}
    new=${new//PlasmaThermal/AuroraThermal}
    new=${new//PlasmaNotification/AuroraNotification}
    new=${new//PlasmaIdle/AuroraIdle}
    new=${new//PlasmaQs/AuroraQs}
    new=${new//plasmaos_/auroraos_}
    new=${new//plasma_/aurora_}
    new=${new//plasma-/aurora-}
    new=${new//PlasmaOS/AuroraOS}
    [[ "$base" == "plasmaos.mk" ]] && new="auroraos.mk"
    [[ "$base" == "plasma_aosp.mk" ]] && new="aurora_aosp.mk"
    if [[ "$new" != "$base" ]]; then
      rename_path "$f" "$dir/$new"
    fi
  done < <(find "$root" -depth \( -type f -o -type d \) ! -path '*/SukiSU-Ultra/*' ! -path '*/ReSukiSU/*' 2>/dev/null)
}

log "ROOT=$ROOT DRY_RUN=$([[ $DRY == 1 ]] && echo yes || echo no)"

# 1) Content
while IFS= read -r f; do
  rewrite_file "$f"
done < <(collect_files | sort -u)

for f in AGENTS.md README.md PATCHES.txt; do
  [[ -f "$f" ]] && rewrite_file "$f"
done

# 2) Script / doc / vendor path moves
shopt -s nullglob
for s in scripts/apply-plasma-*.sh; do
  rename_path "$s" "${s/apply-plasma-/apply-aurora-}"
done
for s in scripts/unapply-plasma-*.sh; do
  rename_path "$s" "${s/unapply-plasma-/unapply-aurora-}"
done
for s in scripts/build-plasma-*.sh scripts/generate-plasma-assets.sh scripts/generate-plasma-assets.py \
         scripts/hotpush-plasma-features.sh scripts/validate-plasmaaosp-tree.sh \
         scripts/load-plasma-patch-toggles.sh scripts/plasma-backup.sh \
         scripts/prepare-plasma-resukisu-manager.sh scripts/adb-cleanup-plasma-resukisu-manager.sh; do
  [[ -e "$s" ]] || continue
  b=$(basename "$s")
  rename_path "$s" "scripts/${b//plasma/aurora}"
done

rename_path docs/plasma-patch-toggles.md docs/aurora-patch-toggles.md
rename_path docs/artistos-patch-toggles.md docs/artistos-patch-toggles.md
if [[ -L docs/artistos-patch-toggles.md ]]; then
  if [[ "$DRY" == "0" ]]; then
    ln -sfn aurora-patch-toggles.md docs/artistos-patch-toggles.md
    log "retarget docs/artistos-patch-toggles.md -> aurora-patch-toggles.md"
  fi
fi
rename_path docs/infinityx-lunaris-plasmaos-layers.md docs/infinityx-lunaris-auroraos-layers.md
rename_path docs/plasma-sync docs/aurora-sync

rename_path vendor/plasmaos vendor/auroraos
rename_path devices/nubia/cerro/plasma_branding.mk devices/nubia/cerro/aurora_branding.mk
rename_path devices/nubia/cerro/plasma_ksu_grant devices/nubia/cerro/aurora_ksu_grant
rename_path devices/nubia/cerro/plasma_privexec devices/nubia/cerro/aurora_privexec
rename_path devices/nubia/cerro/plasma_sukisu devices/nubia/cerro/aurora_sukisu
rename_path devices/nubia/cerro/PlasmaKsuLoading devices/nubia/cerro/AuroraKsuLoading
rename_path devices/nubia/cerro/sepolicy/private/plasma_ksu_grant.te \
  devices/nubia/cerro/sepolicy/private/aurora_ksu_grant.te

# 3) Inside vendor / devices
for tree in vendor/auroraos vendor/plasmaos devices/nubia/cerro \
            source/packages/apps/Settings/Personalizations \
            source/device/nubia/cerro source/vendor/plasmaos source/vendor/auroraos; do
  rename_basenames_under "$tree"
done

# Java package dirs
for tree in vendor/auroraos vendor/plasmaos devices/nubia/cerro; do
  while IFS= read -r d; do
    rename_path "$d" "${d/\/org\/plasmaos/\/org\/auroraos}"
  done < <(find "$tree" -type d -path '*/org/plasmaos' 2>/dev/null || true)
done

# 4) Second content pass
for tree in vendor/auroraos vendor/plasmaos scripts docs devices source/packages/apps/Settings/Personalizations source/device/nubia/cerro; do
  [[ -e "$tree" ]] || continue
  while IFS= read -r f; do
    rewrite_file "$f"
  done < <(find "$tree" -type f \( \
      -name '*.md' -o -name '*.sh' -o -name '*.py' -o -name '*.xml' -o -name '*.mk' \
      -o -name '*.java' -o -name '*.kt' -o -name '*.prop' -o -name '*.rc' -o -name '*.snippet' \
      -o -name '*.bp' -o -name '*.te' \
    \) ! -path '*/SukiSU-Ultra/*' ! -path '*/ReSukiSU/*' ! -path '*/vendor_addons/themes/*' \
      ! -name 'rename-artistos-to-plasma.sh' ! -name 'rename-plasma-to-aurora.sh' 2>/dev/null | sort -u)
done

# 5) Compat symlinks
if [[ "$DRY" == "0" ]]; then
  if [[ -d vendor/auroraos && ! -e vendor/plasmaos ]]; then
    ln -sfn auroraos vendor/plasmaos
    log "compat symlink vendor/plasmaos -> auroraos"
  fi
  if [[ -f docs/aurora-patch-toggles.md && ! -e docs/plasma-patch-toggles.md ]]; then
    ln -sfn aurora-patch-toggles.md docs/plasma-patch-toggles.md
    log "compat symlink docs/plasma-patch-toggles.md"
  fi
  if [[ -f scripts/load-aurora-patch-toggles.sh && ! -e scripts/load-plasma-patch-toggles.sh ]]; then
    ln -sfn load-aurora-patch-toggles.sh scripts/load-plasma-patch-toggles.sh
    log "compat symlink load-plasma-patch-toggles.sh"
  fi
  if [[ -f devices/nubia/cerro/aurora_branding.mk && ! -e devices/nubia/cerro/plasma_branding.mk ]]; then
    ln -sfn aurora_branding.mk devices/nubia/cerro/plasma_branding.mk
    log "compat symlink plasma_branding.mk"
  fi
fi

log "--- leftover sample ---"
rg -n 'org\.plasmaos|vendor/plasmaos[^/]|PLASMA_[A-Z]|apply-plasma-|PlasmaAOSP|PlasmaOs[A-Z]|plasma_ksu_grant' \
  scripts docs devices vendor/auroraos vendor/plasmaos AGENTS.md README.md \
  2>/dev/null | grep -vE 'rename-plasma-to-aurora|rename-artistos-to-plasma|compat symlink|SukiSU-Ultra|vendor_addons/themes|historical' | head -50 \
  || log '(no leftovers in sample)'

if [[ "$DRY" == "1" ]]; then
  log "Dry-run only. Re-run with: RUN=1 bash scripts/rename-plasma-to-aurora.sh"
else
  log "Done. Next: add persist fallbacks, apply-all, rebuild privexec/ksuloading/Settings."
fi
