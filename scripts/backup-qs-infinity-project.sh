#!/usr/bin/env bash
# 备份 InfinityX QS 大工程可能改动的全部相关代码（vendor + source + scripts + settings）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
TS=$(date +%Y%m%d-%H%M%S)
BASELINE_NAME="qs-infinity-project-pre-${TS}"
DEST="$ROOT/backups/baselines/$BASELINE_NAME"
TREE="$DEST/tree"
MANIFEST="$DEST/MANIFEST.json"
PATHS_FILE="$DEST/paths.txt"
README="$DEST/README.md"

SYSUI="frameworks/base/packages/SystemUI"
FB="frameworks/base"

append_path() {
  local rel=$1
  if [[ -e "$ROOT/$rel" || -e "$SOURCE_DIR/$rel" ]]; then
    echo "$rel" >> "$PATHS_TMP"
  fi
}

PATHS_TMP=$(mktemp)
trap 'rm -f "$PATHS_TMP"' EXIT

# --- vendor: InfinityX QS staging + personalizations + framework patches ---
for rel in \
  vendor/auroraos/systemui \
  vendor/auroraos/personalizations \
  vendor/auroraos/frameworks/base/patches \
  vendor/auroraos/avium/patches \
  vendor/auroraos/bootanimation \
  ; do
  append_path "$rel"
done

# --- source: SystemUI QS / volume / brightness / scrim / lunaris / axion ---
for rel in \
  "$SYSUI/Android.bp" \
  "$SYSUI/LineageManifest.xml" \
  "$SYSUI/src/com/android/systemui/qs" \
  "$SYSUI/src/com/android/systemui/common/ringer" \
  "$SYSUI/src/com/android/systemui/flashlight/ui" \
  "$SYSUI/src/com/android/systemui/inputdevice/ui" \
  "$SYSUI/src/com/android/systemui/wallet/ui" \
  "$SYSUI/src/com/android/systemui/axion/volume" \
  "$SYSUI/src/com/android/systemui/lunaris" \
  "$SYSUI/src/com/android/systemui/brightness" \
  "$SYSUI/src/com/android/systemui/volume" \
  "$SYSUI/src/com/android/systemui/shade" \
  "$SYSUI/src/com/android/systemui/statusbar/notification" \
  "$SYSUI/src/org/avium/systemui" \
  "$SYSUI/src/com/android/systemui/statusbar/phone/ScrimController.java" \
  "$SYSUI/src/com/android/systemui/scrim" \
  "$SYSUI/src/com/android/systemui/util/ScrimUtils.kt" \
  "$SYSUI/src/com/android/systemui/util/WallpaperDepthUtils.java" \
  "$SYSUI/src/com/android/systemui/Dependency.java" \
  "$SYSUI/src/com/android/systemui/biometrics/UdfpsIconDrawable.java" \
  "$SYSUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt" \
  "$SYSUI/src/com/android/systemui/qs/footer" \
  "$SYSUI/compose/features/src/com/android/systemui/qs" \
  "$SYSUI/compose/core/src/com/android/compose/theme/typography/TypefaceTokens.kt" \
  "$SYSUI/compose/core/src/com/android/compose/animation/Expandable.kt" \
  "$SYSUI/res/values/aurora_strings.xml" \
  "$SYSUI/res/values-zh-rCN/aurora_strings.xml" \
  "$SYSUI/res/values/lunaris_strings.xml" \
  "$SYSUI/res/values/cr_config.xml" \
  "$SYSUI/res/values/cm_strings.xml" \
  "$SYSUI/res/values-zh-rCN/cm_strings.xml" \
  "$SYSUI/res/drawable/ic_wifi_24.xml" \
  "$SYSUI/res/drawable/ic_wifi_off_24.xml" \
  "$SYSUI/res/drawable/ic_signal_cellular_alt_24.xml" \
  "$SYSUI/res/drawable/ic_mobiledata_off_24.xml" \
  "$SYSUI/res/drawable/ic_qs_brightness_auto_on.xml" \
  "$SYSUI/res/drawable/ic_qs_brightness_auto_off.xml" \
  "$SYSUI/res/drawable/ic_qs_edit.xml" \
  "$SYSUI/res/drawable/ic_lock_onthego.xml" \
  "$SYSUI/res/drawable/ic_qs_onthego.xml" \
  "$SYSUI/res/layout/quick_settings_onthego_dialog.xml" \
  ; do
  append_path "source/$rel"
done

# Settings.java InfinityX constants + lineage
for rel in \
  "source/$FB/core/java/android/provider/Settings.java" \
  "source/lineage-sdk/sdk/src/java/lineageos/providers/LineageSettings.java" \
  ; do
  append_path "$rel"
done

# --- scripts ---
for rel in \
  scripts/apply-aurora-qs-infinity.sh \
  scripts/sync-infinityx-systemui.sh \
  scripts/restore-lunaris-systemui-build.sh \
  scripts/apply-aurora-system.sh \
  scripts/aurora-backup.sh \
  scripts/plasma-rollback.sh \
  scripts/backup-qs-infinity-project.sh \
  ; do
  append_path "$rel"
done

# --- portable reinstall-pack mirror (if present) ---
if [[ -d /home/rong/backups/portable/reinstall-pack/vendor/auroraos/systemui ]]; then
  echo "portable/reinstall-pack/vendor/auroraos/systemui" >> "$PATHS_TMP"
fi

mkdir -p "$DEST"
sort -u "$PATHS_TMP" > "$PATHS_FILE"
mkdir -p "$TREE"

copy_one() {
  local rel=$1
  rel="${rel#./}"
  if [[ "$rel" == portable/* ]]; then
    src="/home/rong/backups/portable/reinstall-pack/${rel#portable/}"
  elif [[ "$rel" == source/* ]]; then
    src="$SOURCE_DIR/${rel#source/}"
  else
    src="$ROOT/$rel"
  fi
  if [[ -e "$src" ]]; then
    mkdir -p "$(dirname "$TREE/$rel")"
    cp -a "$src" "$TREE/$rel"
  else
    mkdir -p "$(dirname "$TREE/$rel")"
    : > "$TREE/$rel.__missing__"
  fi
}

while IFS= read -r rel; do
  [[ -z "$rel" ]] && continue
  copy_one "$rel"
done < "$PATHS_FILE"

GIT_HEAD=""
if git -C "$ROOT" rev-parse HEAD >/dev/null 2>&1; then
  GIT_HEAD=$(git -C "$ROOT" rev-parse HEAD)
fi

FILE_COUNT=$(find "$TREE" -type f ! -name '*.__missing__' | wc -l)
BYTES=$(du -sb "$TREE" | cut -f1)

cat > "$DEST/MANIFEST.json" <<EOF
{
  "task": "qs-infinity-project-pre-backup",
  "timestamp": "$TS",
  "phase": "baseline",
  "git_head": "$GIT_HEAD",
  "root": "$ROOT",
  "source_dir": "$SOURCE_DIR",
  "file_count": $FILE_COUNT,
  "bytes": $BYTES,
  "paths_file": "paths.txt"
}
EOF

cat > "$README" <<'EOF'
# InfinityX QS 大工程 — 改动前备份

## 用途

在将 QS 小控件（音量/亮度/连接性等）全面换成 InfinityX 实现、
接入 QS 个性化与渐变色、以及后续 Evolution X 自定义功能之前，
对可能受影响代码做的完整快照。

## 恢复

```bash
# 从本 baseline 恢复（覆盖 AuroraAOSP 工作区）
bash scripts/aurora-backup.sh restore baseline qs-infinity-project-pre-YYYYMMDD-HHMMSS

# 或手动
cp -a backups/baselines/<name>/tree/. /home/rong/AuroraAOSP/
```

## 范围摘要

| 区域 | 内容 |
|------|------|
| `vendor/auroraos/systemui` | InfinityX QS 模块（144+ 文件） |
| `vendor/auroraos/personalizations` | QS 设置 UI、预设、渐变色键 |
| `source/.../SystemUI/qs/**` | 已应用的 QS / Infinity 源码 |
| `source/.../axion/volume` | Axion 音量对话框（与 QS 音量并存） |
| `source/.../lunaris/**` | Scrim、logo、brightness 等 Lunaris 保留项 |
| `Settings.java` | InfinityX QS System/Secure 常量 |
| `scripts/*qs*`, `*infinity*`, `restore-lunaris*` | 应用与同步脚本 |

## 后续工程阶段（计划）

1. **同步上游** — 恢复 `/home/rong/InfinityX_cerro_src` 并 `sync-infinityx-systemui.sh`
2. **小控件** — 确保音量/亮度/连接性/媒体全部走 InfinityX 模块
3. **个性化 UI** — Settings 增加渐变色、面板样式等（对接已有 `QS_TILE_GRADIENT` 等键）
4. **Evolution X** — 从 Evo 上游单独 port（本地无现成 QS 树）

## 已知缺口

- `InfinityQsStyle.kt` 仅识别样式 0–3；Settings 预设 4/5（Axion）未在 SystemUI 接线
- Settings 无用户可见渐变色选择器（逻辑在 SystemUI `Tile.kt`）
- Evolution X QS 源码不在本仓库
EOF

# Replace timestamp placeholder in README
sed -i "s/qs-infinity-project-pre-YYYYMMDD-HHMMSS/$BASELINE_NAME/" "$README"

ln -sfn "$DEST" "$ROOT/backups/baselines/LATEST-QS-INFINITY"
echo "[backup-qs-infinity] saved -> $DEST"
echo "[backup-qs-infinity] files=$FILE_COUNT bytes=$BYTES"
echo "[backup-qs-infinity] paths=$(wc -l < "$PATHS_FILE")"
echo "[backup-qs-infinity] restore: cp -a $DEST/tree/. $ROOT/  # 含 source/ 子树需再拷到 \$SOURCE_DIR"

# Tarball for portable copy
TARBALL="$ROOT/backups/baselines/${BASELINE_NAME}.tar.zst"
if command -v zstd >/dev/null 2>&1; then
  tar -C "$ROOT/backups/baselines" -cf - "$BASELINE_NAME" | zstd -19 -o "$TARBALL"
  echo "[backup-qs-infinity] tarball -> $TARBALL ($(du -h "$TARBALL" | cut -f1))"
fi
