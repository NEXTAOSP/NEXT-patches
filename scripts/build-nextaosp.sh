#!/usr/bin/env bash
# NEXTAOSP (VoltageOS 17) 通用：补丁自动同步（含自愈）+ 增量编译
#
# 用法：
#   bash scripts/build-nextaosp.sh [选项] [设备，默认 cerro] [变体，默认 user]
# 选项：
#   --patch-only   只同步补丁，不编译
#   --dry-run      只检查并报告每个补丁的状态，不改动任何文件、不编译
#   --force        补丁有无法自动修复的冲突时仍然继续编译（默认中止）
#   --no-swap      不检查/开启 swap
#   --reapply      忽略"已是最新"记录，强制重建所有仓库的补丁
#
# 每个仓库做"确定性重建"：把补丁涉及的文件恢复到基线（跳过我们自己推送的 ycrrongos 提交），
#   再按顺序整套应用全部补丁；输入（基线+补丁内容）没变就跳过，避免无谓的全量重编。
#   覆盖前的文件自动备份到 logs/patch-backup-*/。--reapply 可强制重建。
# 编译：mka bacon -j12，后台独立进程，不 clean，复用 out/。
set -u
ROOT=/data/AuroraAOSP
SRC=$ROOT/source-voltageos
PATCHES=$ROOT/patches/nextaosp
JOBS=12

DO_BUILD=1 DRY=0 FORCE=0 DO_SWAP=1 REAPPLY=0
ARGS=()
for a in "$@"; do
  case "$a" in
    --patch-only) DO_BUILD=0 ;;
    --dry-run) DRY=1; DO_BUILD=0 ;;
    --force) FORCE=1 ;;
    --no-swap) DO_SWAP=0 ;;
    --reapply) REAPPLY=1 ;;
    -h|--help) sed -n 2,19p "$0"; exit 0 ;;
    *) ARGS+=("$a") ;;
  esac
done
DEVICE=${ARGS[0]:-cerro}
VARIANT=${ARGS[1]:-user}

# ---- 补丁序列：<目标仓库目录>|<补丁相对路径>（顺序即应用顺序）----
SERIES=(
  "frameworks/base|0001-frameworks-base-cross-rom-upgrade-and-aod-fixes.patch"
  "bionic|env-hide/0001-bionic-per-app-env-hide-bitmask.patch"
  "device/voltage/sepolicy|env-hide/0002-sepolicy-custom-prop-prefix-and-adbroot-debug.patch"
  "frameworks/base|env-hide/0003-frameworks-base-env-hide-policy-and-hide-dev-status.patch"
  "packages/apps/Powerhub|env-hide/0004-powerhub-env-hide-and-dev-status-ui.patch"
  "frameworks/base|env-hide/0005-frameworks-base-clean-hide-applist.patch"
  "system/security|keybox/0003a-system-security-keystore2-postprocessor-fallback.patch"
  "system/security|keybox/0003b-system-security-keystore2-keep-keymint-error.patch"
  "system/security|keybox/0003c-system-security-keystore2-rkp-timing-sidechannel.patch"
  "system/security|keybox/0003d-system-security-keystore2-broken-tee-sw-fallback.patch"
  "device/voltage/sepolicy|keybox/0004-sepolicy-trickystore-cert-processor.patch"
  "frameworks/base|keybox/0001-frameworks-base-keybox-auto-update-service.patch"
  "frameworks/base|keybox/0005-frameworks-base-certprocessor-and-duck-rkp-wiring.patch"
  "packages/apps/Powerhub|keybox/0002-powerhub-community-keybox-and-auto-update-ui.patch"
  "packages/apps/Powerhub|keybox/0006-powerhub-duck-rkp-local-keybox-ui.patch"
  "external/rust/crates/openssl|keybox/0007-external-rust-openssl-visibility-for-keystore2.patch"
  "frameworks/base|zerotier/0001-frameworks-base-zerotier-route-bridge.patch"
  "packages/apps/Launcher3|pixel-motion-prism/0001-launcher3-prism-motion-studio-entries.patch"
  "packages/apps/Settings|pixel-motion-prism/0002-settings-prism-appearance-studio-entries.patch"
  "packages/apps/Powerhub|pixel-motion-prism/0003-powerhub-prism-motion-studio-entries.patch"
  "packages/apps/Launcher3|pixel-motion-prism/0004-launcher3-pixelmotion-v26-hooks-and-corners.patch"
  "frameworks/base|pixel-motion-prism/0005-frameworks-base-pixelmotion-v26-prism-consumers.patch"
  "frameworks/base|oled-burnin-care/0001-frameworks-base-oled-burnin-care.patch"
  "packages/apps/Settings|oled-burnin-care/0002-settings-oled-burnin-care.patch"
  "frameworks/base|thermal-runaway-guard/0001-frameworks-base-thermal-runaway-guard.patch"
  "packages/apps/Settings|thermal-runaway-guard/0002-settings-thermal-runaway-guard.patch"
  "frameworks/base|settings-compose-prism/0001-frameworks-base-spa-prism-search-footer.patch"
  "packages/apps/Settings|settings-compose-prism/0002-settings-compose-freeflow-homepage-and-prism-bridge.patch"
)

TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
FAILS=()
STATE=$SRC/.nextaosp-patch-state; mkdir -p "$STATE"
BACKUP=$ROOT/logs/patch-backup-$(date +%Y%m%d-%H%M%S)

# keybox 的 frameworks 补丁依赖 Evolution-X 固定提交的源文件，缺失时按校验和拉取
ensure_keybox_sources() {
  local marker="$SRC/frameworks/base/core/java/android/security/trickystore/KeyBoxManager.java"
  [ -f "$marker" ] && return 0
  echo "[info] 拉取 keybox 依赖源文件（SHA-256 校验）..."
  local s="$ROOT/scripts/apply-nextaosp-keybox-suite.sh" f="$TMP/fetch.sh"
  { echo 'set -euo pipefail'; echo "AOSP_ROOT=$SRC"
    sed -n '/^EVO_FWB_COMMIT/,/^}/p' "$s"
    grep '^fetch_verified "' "$s"; } > "$f"
  bash "$f" || { echo "[FAIL] keybox 依赖源文件拉取失败（网络或校验和不符）"; return 1; }
}

# 基线 = 从 HEAD 往回走，跳过所有 ycrrongos 提交（即我们自己推送过的补丁提交），取第一个上游提交
baseline_of() {
  local dir="$1" c
  c=$(git -C "$dir" rev-parse HEAD)
  while [ "$(git -C "$dir" log -1 --format=%an "$c")" = "ycrrongos" ]; do
    c=$(git -C "$dir" rev-parse -q --verify "$c^" 2>/dev/null) || { git -C "$dir" rev-parse HEAD; return; }
  done
  echo "$c"
}

# 确定性重建：对每个仓库，把补丁涉及的文件恢复到基线，再按顺序整套应用。
# 好处：补丁被更新、顺序变化、重叠修改、上次中断留下半成品，都不会造成"与树不匹配"。
process_repo() { # <repo> <patch rel>...
  local repo="$1"; shift
  local dir="$SRC/$repo" rels=("$@") base paths="" rel sig tag="$repo"
  { [ -d "$dir/.git" ] || [ -f "$dir/.git" ]; } || { echo "[FAIL] 仓库目录不存在  $repo"; FAILS+=("$repo"); return; }
  for rel in "${rels[@]}"; do
    [ -f "$PATCHES/$rel" ] || { echo "[FAIL] 补丁文件不存在 $rel"; FAILS+=("$repo:$rel"); return; }
  done
  base=$(baseline_of "$dir")
  sig=$( { echo "$base"; cat "${rels[@]/#/$PATCHES/}"; } | sha256sum | cut -d' ' -f1)
  local sf="$STATE/${repo//\//_}.sig"
  if [ "$REAPPLY" = 0 ] && [ -f "$sf" ] && [ "$(cat "$sf")" = "$sig" ]; then
    echo "[skip] 已是最新(${#rels[@]} 个补丁)  $repo"; return
  fi
  for rel in "${rels[@]}"; do
    paths+=$'\n'"$(git -C "$dir" apply --numstat "$PATCHES/$rel" | awk -F'\t' '{print $3}')"
  done
  paths=$(printf '%s\n' "$paths" | sed '/^$/d' | sort -u)
  if [ "$DRY" = 1 ]; then
    echo "[dry ] 将重建 $repo：基线 ${base:0:9}，恢复 $(printf '%s\n' "$paths" | wc -l) 个文件，应用 ${#rels[@]} 个补丁"; return
  fi
  # 备份当前工作区里这些文件（以便回滚/比对）
  mkdir -p "$BACKUP/${repo//\//_}"
  git -C "$dir" diff "$base" -- $paths > "$BACKUP/${repo//\//_}/tracked.diff" 2>/dev/null
  while IFS= read -r f; do
    if [ -e "$dir/$f" ] && ! git -C "$dir" cat-file -e "$base:$f" 2>/dev/null; then
      mkdir -p "$BACKUP/${repo//\//_}/untracked/$(dirname "$f")"; cp -a "$dir/$f" "$BACKUP/${repo//\//_}/untracked/$f"
    fi
  done <<< "$paths"
  # 恢复到基线
  while IFS= read -r f; do
    if git -C "$dir" cat-file -e "$base:$f" 2>/dev/null; then
      git -C "$dir" restore --source="$base" --worktree -- "$f"
    else
      rm -f "$dir/$f"
    fi
  done <<< "$paths"
  # 按顺序整套应用
  for rel in "${rels[@]}"; do
    case "$rel" in keybox/0001-*|keybox/0005-*) ensure_keybox_sources || { FAILS+=("$repo:$rel"); return; } ;; esac
    if git -C "$dir" apply "$PATCHES/$rel" 2>"$TMP/err"; then
      echo "[ok  ] $repo <- $rel"
    else
      echo "[FAIL] $repo <- $rel"; sed 's/^/        /' "$TMP/err" | head -6
      FAILS+=("$repo:$rel"); return
    fi
  done
  echo "$sig" > "$sf"
  echo "[done] $repo 已重建（基线 ${base:0:9}）"
}

echo "== 同步补丁 ($([ "$DRY" = 1 ] && echo dry-run || echo apply)) =="
# 按仓库分组，保持 SERIES 里的先后顺序
REPOS=()
for entry in "${SERIES[@]}"; do r="${entry%%|*}"; printf '%s\n' "${REPOS[@]:-}" | grep -qx "$r" || REPOS+=("$r"); done
for r in "${REPOS[@]}"; do
  rels=()
  for entry in "${SERIES[@]}"; do [ "${entry%%|*}" = "$r" ] && rels+=("${entry#*|}"); done
  process_repo "$r" "${rels[@]}"
done

# 同步自动扫描生成的 Lineage 痕迹隐藏头文件到 bionic，避免被 0001 补丁里的旧基线覆盖
if [ "$DRY" = 0 ] && [ -d "$SRC/bionic" ]; then
  if [ -f "$ROOT/scripts/scan-lineage-trace-leaks.py" ] && [ -d "$SRC/out/target/product/$DEVICE" ]; then
    python3 "$ROOT/scripts/scan-lineage-trace-leaks.py" --product-out "$SRC/out/target/product/$DEVICE" --bionic-dir "$SRC/bionic" --apply
  elif [ -f "$PATCHES/env-hide/custom_rom_hide_extra.h" ]; then
    cp -a "$PATCHES/env-hide/custom_rom_hide_extra.h" "$SRC/bionic/libc/bionic/custom_rom_hide_extra.h"
  fi
fi

for f in $(cd "$PATCHES" && find . -name '*.patch' | sed 's|^\./||' | sort); do
  printf '%s\n' "${SERIES[@]}" | grep -q "|$f\$" || echo "[warn] 补丁未登记到 SERIES（不会被应用）: $f"
done

if [ ${#FAILS[@]} -gt 0 ]; then
  echo; echo "!! ${#FAILS[@]} 项失败："; printf '   - %s\n' "${FAILS[@]}"
  echo "   被覆盖前的内容已备份在 $BACKUP"
  [ "$FORCE" = 1 ] || { echo "已中止，不编译。确认可忽略后加 --force。"; exit 1; }
  echo "--force：忽略失败，继续。"
fi
[ "$DO_BUILD" = 1 ] || { echo "完成（未编译）。"; exit 0; }

# ---- swap ----
if [ "$DO_SWAP" = 1 ]; then
  swapon --show | grep -q swapfile || sudo swapon /data/swapfile || echo "!! swapfile 未能启用，内存紧张时可能 OOM"
  swapon --show
fi

# ---- 增量编译 ----
STAMP=$(date +%Y%m%d-%H%M)
LOG=$ROOT/logs/nextaosp-build-$STAMP.log
mkdir -p "$ROOT/logs"
cd "$SRC" || exit 1
setsid bash -c "
  export LC_ALL=C _JAVA_OPTIONS='-Xmx8g'
  source build/envsetup.sh
  breakfast $DEVICE $VARIANT && mka bacon -j$JOBS
  echo \$? > '${LOG%.log}.exit'
" > "$LOG" 2>&1 < /dev/null &
echo "已在后台启动：PID $!"
echo "日志： $LOG"
echo "进度： tail -f $LOG | grep -E '^\[ *[0-9]+%'"
echo "结果： cat ${LOG%.log}.exit   (0 = 成功，产物在 $SRC/out/target/product/$DEVICE/)"
