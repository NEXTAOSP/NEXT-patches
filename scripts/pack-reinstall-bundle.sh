#!/usr/bin/env bash
# 将 MC 字体 + 系统补丁打包到 backups/portable/reinstall-pack
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PACK="$ROOT/backups/portable/reinstall-pack"
TMP_README="$PACK/README.md"
TMP_APPLY="$PACK/apply-all.sh"

# 保留入口文件内容
README_CONTENT="$(cat "$TMP_README" 2>/dev/null || true)"
APPLY_CONTENT="$(cat "$TMP_APPLY" 2>/dev/null || true)"

echo "[pack-reinstall] -> $PACK"
rm -rf "$PACK"
mkdir -p "$PACK"/{vendor,scripts,devices/nubia/cerro,docs}

rsync -a \
  --exclude 'prebuilt/' \
  --exclude 'disabled/' \
  --exclude '_restore_from_transcript/' \
  --exclude 'fonts/.cache/' \
  "$ROOT/vendor/auroraos/" "$PACK/vendor/auroraos/"

rsync -a \
  --exclude 'prebuilts/apps/AGC/*.apk' \
  "$ROOT/devices/nubia/cerro/" "$PACK/devices/nubia/cerro/"

APPLY_SCRIPTS=(
  apply-aurora-disable-axthemestore.sh
  apply-aurora-framework-min.sh
  apply-aurora-lunaris-fonts.sh
  apply-aurora-lunaris-framework-merge.sh
  apply-aurora-qs-infinity.sh
  apply-aurora-qs-style.sh
  apply-aurora-settings-wiring.sh
  apply-aurora-system.sh
  apply-aurora-udfps.sh
  apply-aurora-appjump.sh
  restore-lunaris-after-uwu.sh
  apply-cerro-fcitx5-default.sh
  apply-cerro-features-to-source.sh
  apply-cerro-lunaris-build.sh
  apply-cerro-privacy-overlay.sh
  apply-cerro-patches.sh
  restore-lunaris-systemui-build.sh
  sync-infinityx-systemui.sh
  build-cerro.sh
  validate-cerro-prebuilts.sh
  backup-cerro-features.sh
  pack-reinstall-bundle.sh
)
for s in "${APPLY_SCRIPTS[@]}"; do
  cp -a "$ROOT/scripts/$s" "$PACK/scripts/"
done

[[ -d "$ROOT/docs/aurora-sync" ]] && cp -a "$ROOT/docs/aurora-sync" "$PACK/docs/"

if [[ -n "$README_CONTENT" ]]; then
  printf '%s\n' "$README_CONTENT" > "$PACK/README.md"
fi
if [[ -n "$APPLY_CONTENT" ]]; then
  printf '%s\n' "$APPLY_CONTENT" > "$PACK/apply-all.sh"
  chmod +x "$PACK/apply-all.sh"
fi

chmod +x "$PACK/scripts/"*.sh 2>/dev/null || true

du -sh "$PACK"
echo "[pack-reinstall] 完成: $PACK ($(find "$PACK" -type f | wc -l) 个文件)"
