#!/usr/bin/env bash
# 已弃用：会 patch sm8650-common 与 packages/apps/GameSpace
# 请改用: ./scripts/apply-device-overlay.sh cerro
echo "[deprecated] apply-cerro-patches.sh 已弃用，改用设备层覆盖（不改通用源码）"
exec "$(dirname "$0")/apply-device-overlay.sh" cerro
