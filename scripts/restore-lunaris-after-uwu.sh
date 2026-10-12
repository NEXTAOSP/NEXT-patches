#!/usr/bin/env bash
# 恢复被 uwuAOSP Plus 整包 rsync 覆盖的 Lunaris 源码树（repo sync + 清理 uwu 残留）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
JOBS="${JOBS:-4}"

SYNC_PATHS=(
  frameworks/base
  frameworks/native
  frameworks/opt/telephony
  packages/apps/Launcher3
  packages/apps/ThemePicker
  packages/apps/WallpaperPicker2
  system/core
  system/security
  system/sepolicy
)

if [[ ! -d "$SOURCE_DIR/.repo" ]]; then
  echo "[restore-lunaris] 错误: 未找到 repo 树 $SOURCE_DIR" >&2
  exit 1
fi

echo "[restore-lunaris] 清理 uwu rsync 破坏的 .git 链接..."
for relpath in "${SYNC_PATHS[@]}"; do
  dst="$SOURCE_DIR/$relpath"
  gitdir="$SOURCE_DIR/.repo/projects/${relpath//\//_}.git"
  alt_gitdir="$SOURCE_DIR/.repo/projects/${relpath}.git"
  if [[ -d "$dst" ]]; then
    rm -rf "$dst"
    echo "[restore-lunaris] 已删除待重建: $relpath"
  fi
done

# frameworks/base 常被 uwu 整包覆盖，单独强制重建
if [[ -d "$SOURCE_DIR/frameworks/base" ]]; then
  rm -rf "$SOURCE_DIR/frameworks/base"
  echo "[restore-lunaris] 已删除待重建: frameworks/base"
fi

echo "[restore-lunaris] repo sync Lunaris 项目（frameworks/base + ${#SYNC_PATHS[@]} 个路径）..."
cd "$SOURCE_DIR"
if ! repo sync frameworks/base "${SYNC_PATHS[@]}" -j"$JOBS"; then
  echo "[restore-lunaris] 错误: repo sync 失败，源码树可能处于半删状态。" >&2
  echo "[restore-lunaris] 请检查网络/磁盘后重试本脚本。" >&2
  exit 1
fi

SYNC_MISSING=()
for relpath in frameworks/base "${SYNC_PATHS[@]}"; do
  [[ -d "$SOURCE_DIR/$relpath" ]] || SYNC_MISSING+=("$relpath")
done
if ((${#SYNC_MISSING[@]} > 0)); then
  echo "[restore-lunaris] 错误: sync 后仍缺失: ${SYNC_MISSING[*]}" >&2
  exit 1
fi
echo "[restore-lunaris] repo sync 校验通过。"

# uwu 扩展包不在 manifest 中，需手动删除
for extra in \
  packages/apps/uwuSettingsExt \
  packages/apps/LyricFetchExt \
  packages/apps/uwuClocks \
  vendor/custom \
  vendor/custom-preference \
  vendor/pixel/clocks \
  device/custom; do
  if [[ -d "$SOURCE_DIR/$extra" ]]; then
    rm -rf "$SOURCE_DIR/$extra"
    echo "[restore-lunaris] 已删除 uwu 残留: $extra"
  fi
done

# 清理 vendor/extras|addons config.mk 中的 uwu 产品包块
python3 - <<'PY'
import re
from pathlib import Path

marker = "# AuroraOS: uwuAOSP Plus"
root = Path("/home/rong/AuroraAOSP/source")
for rel in ("vendor/extras/config.mk", "vendor/addons/config.mk"):
    path = root / rel
    if not path.exists():
        continue
    text = path.read_text(encoding="utf-8")
    if marker not in text:
        print(f"[restore-lunaris] {rel}: 无 uwu 块")
        continue
    text = text.split(marker, 1)[0].rstrip() + "\n"
    path.write_text(text, encoding="utf-8")
    print(f"[restore-lunaris] 已从 {rel} 移除 uwu 产品包")
PY

# 撤销 Settings 首页 uwu 入口
SETTINGS="$SOURCE_DIR/packages/apps/Settings/res"
python3 - <<PY
import re
from pathlib import Path

settings = Path("$SETTINGS")
marker = 'android:key="top_level_uwu_settings_ext"'
for name in ("top_level_settings.xml", "top_level_settings_expressive.xml"):
    path = settings / "xml" / name
    if not path.exists():
        continue
    text = path.read_text(encoding="utf-8")
    if marker not in text:
        print(f"[restore-lunaris] {name}: 无 uwu 入口")
        continue
    # 删除整个 uwu PreferenceCategory 块
    text = re.sub(
        r'\s*<PreferenceCategory[^>]*android:key="top_level_uwu_category"[\s\S]*?</PreferenceCategory>\s*',
        '\n',
        text,
        count=1,
    )
    text = re.sub(
        r'\s*<com\.android\.settingslib\.widget\.UntitledPreferenceCategory[^>]*android:key="top_level_uwu_category"[\s\S]*?</com\.android\.settingslib\.widget\.UntitledPreferenceCategory>\s*',
        '\n',
        text,
        count=1,
    )
    path.write_text(text, encoding="utf-8")
    print(f"[restore-lunaris] 已从 {name} 移除 uwu 入口")

for path in (settings / "values/strings.xml", settings / "values-zh-rCN/strings.xml"):
    if not path.exists():
        continue
    text = path.read_text(encoding="utf-8")
    text2 = re.sub(r'\s*<string name="uwu_settings_ext_[^"]*">[^<]*</string>\s*', '\n', text)
    if text2 != text:
        path.write_text(text2, encoding="utf-8")
        print(f"[restore-lunaris] 已从 {path.name} 移除 uwu 字符串")

colors = settings / "values/colors.xml"
if colors.exists():
    text = colors.read_text(encoding="utf-8")
    text2 = re.sub(r'\s*<color name="homepage_uwu_settings_ext_[^"]*">[^<]*</color>\s*', '\n', text)
    if text2 != text:
        colors.write_text(text2, encoding="utf-8")
        print("[restore-lunaris] 已从 colors.xml 移除 uwu 颜色")

drawable = settings / "drawable"
if drawable.is_dir():
    for f in drawable.glob("*uwu*"):
        f.unlink()
        print(f"[restore-lunaris] 已删除 {f.name}")
PY

# 撤销 uwu sepolicy workaround（若曾写入）
LINEAGE_SS="$SOURCE_DIR/device/lineage/sepolicy/common/private/system_server.te"
if [[ -f "$LINEAGE_SS" ]] && grep -q "AuroraOS: uwu sepolicy neverallow workaround" "$LINEAGE_SS"; then
  sed -i \
    -e 's/^# AuroraOS: uwu sepolicy neverallow workaround$//' \
    -e 's/^# allow system_server vndbinder_device:chr_file write;$/allow system_server vndbinder_device:chr_file write;/' \
    -e 's/^# set_prop(system_server, bootloader_prop)$/set_prop(system_server, bootloader_prop)/' \
    "$LINEAGE_SS"
  echo "[restore-lunaris] 已恢复 system_server.te sepolicy 行"
fi

echo "[restore-lunaris] 完成。请运行: bash scripts/apply-aurora-appjump.sh && bash scripts/apply-all.sh"
