#!/usr/bin/env bash
# 生成「仅补丁、无 source」便携包清单与校验
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="${1:-$ROOT/backups/portable/plasmaaosp-patch-only}"
MANIFEST="$DEST/MANIFEST.txt"

mkdir -p "$DEST"

cat > "$MANIFEST" <<EOF
AuroraAOSP 补丁便携包（无需 source/）
生成时间: $(date -Iseconds)

=== 必带目录（约 $(du -sh "$ROOT/devices" "$ROOT/vendor" "$ROOT/scripts" "$ROOT/.repo/local_manifests" "$ROOT/docs" 2>/dev/null | awk '{s+=$1} END{print s}') 需单独 du）===
devices/          cerro 设备树、overlay、NubiaParts 镜像、温控
vendor/auroraos/  补丁真相源（SystemUI/Settings/Launcher/Avium）
vendor/aviumui/   Avium 上游克隆
scripts/          init-source + apply-all + build
.repo/local_manifests/  cerro 设备 manifest
docs/             补丁开关说明
backups/migration-20260712/  功能归档 + 聊天记录

=== 不需要（换机后重新下载）===
source/           ASCP sixteen-qpr2 完整源码（~200GB+）
source/.repo/
source/out/
source-lunaris/   （可选）Lunaris 参考树，非主线

=== 换机后流程 ===
1. 拷贝本目录（AuroraAOSP 根，无 source/）
2. bash scripts/install-repo.sh
3. bash scripts/init-source.sh          # 重新 repo sync ASCP
4. bash scripts/clone-uwuaosp.sh        # Pop-Up View
5. 可选: 设置 INFINITYX_SRC 指向 InfinityX 源码（QS 同步用）
6. 放入 AGC APK: devices/nubia/cerro/prebuilts/apps/AGC/
7. bash scripts/apply-all.sh
8. bash scripts/build-cerro.sh va

=== 外部依赖（不在本仓库）===
~/uwuaosp/                    uwuAOSP fork（clone-uwuaosp.sh）
~/InfinityX_cerro_src/        InfinityX SystemUI 参考（可选，vendor 已含副本）
AGC8.7.250.apk                相机预装包

EOF

du -sh "$ROOT/devices" "$ROOT/vendor" "$ROOT/scripts" "$ROOT/.repo" "$ROOT/backups" 2>/dev/null | while read -r size path; do
  echo "$size  $path" >> "$MANIFEST"
done

echo "[portable-pack] 清单: $MANIFEST"
cat "$MANIFEST"
