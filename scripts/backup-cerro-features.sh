#!/usr/bin/env bash
# 备份 cerro 发布功能（AGC/字体/device 配置），便于 repo sync 后快速恢复
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/backups/portable/cerro-features"
DEVICE="$ROOT/devices/nubia/cerro"
FONTS="$ROOT/vendor/auroraos/fonts"

echo "[backup-cerro] -> $DEST"
rm -rf "$DEST"
mkdir -p "$DEST"/{agc,fonts,device,scripts,privacy-overlay}

# AGC
cp -a "$DEVICE/etc/sysconfig/preinstalled-packages-com.agc.gcam87.xml" "$DEST/agc/"
[[ -f "$DEVICE/prebuilts/apps/AGC/AGC8.7.250.apk" ]] && \
  cp -a "$DEVICE/prebuilts/apps/AGC/AGC8.7.250.apk" "$DEST/agc/" || \
  echo "[backup-cerro] WARN: AGC apk 未备份（体积大时可从 InfinityX 重新复制）"

# 字体
cp -a "$FONTS/." "$DEST/fonts/"
cp -a "$ROOT/scripts/apply-aurora-lunaris-fonts.sh" "$DEST/scripts/"

cp -a "$DEVICE/prebuilts/apps/Android.bp" "$DEST/device/Android.bp"
cp -a "$DEVICE/POLICY.md" "$DEST/device/" 2>/dev/null || true
cp -a "$DEVICE/device.mk" "$DEVICE/vendor.prop" "$DEVICE/BoardConfig.mk" "$DEVICE/lineage_cerro.mk" "$DEST/device/" 2>/dev/null || true
cp -a "$DEVICE/overlay/FrameworkResCerro" "$DEVICE/overlay/SettingsProviderResCerro" "$DEST/device/" 2>/dev/null || true

# 隐私指示器（单独目录，更新后 optional apply）
cp -a "$DEVICE/overlay/SystemUIResCerro/." "$DEST/privacy-overlay/"

# apply 脚本
cp -a "$ROOT/scripts/apply-cerro-features-to-source.sh" \
      "$ROOT/scripts/apply-cerro-privacy-overlay.sh" \
      "$DEST/scripts/"

cat > "$DEST/apply-all.sh" <<'EOF'
#!/usr/bin/env bash
# 从备份快速恢复到 source/ + devices/
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BACKUP="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEVICE="$ROOT/devices/nubia/cerro"

mkdir -p "$DEVICE/prebuilts/apps/AGC" "$DEVICE/etc/sysconfig"
[[ -f "$BACKUP/agc/preinstalled-packages-com.agc.gcam87.xml" ]] && \
  cp -a "$BACKUP/agc/preinstalled-packages-com.agc.gcam87.xml" "$DEVICE/etc/sysconfig/"
[[ -f "$BACKUP/agc/AGC8.7.250.apk" ]] && \
  cp -a "$BACKUP/agc/AGC8.7.250.apk" "$DEVICE/prebuilts/apps/AGC/"

cp -a "$BACKUP/device/Android.bp" "$DEVICE/prebuilts/apps/Android.bp"
cp -a "$BACKUP/device/device.mk" "$BACKUP/device/vendor.prop" "$DEVICE/" 2>/dev/null || true
cp -a "$BACKUP/privacy-overlay/." "$DEVICE/overlay/SystemUIResCerro/"

bash "$BACKUP/scripts/apply-cerro-features-to-source.sh"
bash "$BACKUP/scripts/apply-cerro-privacy-overlay.sh"
echo "[cerro-features-backup] 恢复完成"
EOF
chmod +x "$DEST/apply-all.sh" "$DEST/scripts/"*.sh

cat > "$DEST/README.md" <<'EOF'
# cerro 发布功能便携备份

AGC 相机、Minecraft AE / GNU Unifont、5G vendor.prop、Via 浏览器。输入法使用 Lunaris 默认 LatinIME。

详见 `devices/nubia/cerro/POLICY.md`。

**隐私指示器 8dp** 在 `privacy-overlay/`，与主功能分开，便于单独维护。

## 快速恢复（repo sync 后）

```bash
cd ~/AuroraOS
bash backups/portable/cerro-features/apply-all.sh
```

或分步：

```bash
bash scripts/apply-cerro-features-to-source.sh   # AGC/Via/字体 -> source/
bash scripts/apply-cerro-privacy-overlay.sh      # 仅隐私指示器 overlay
```

## 重新生成备份

```bash
bash scripts/backup-cerro-features.sh
```
EOF

echo "[backup-cerro] 完成: $DEST"
