#!/usr/bin/env bash
# AviumUI QS + Legacy Shade（AOSP Compose 磁贴 + Pixel 式下拉压缩动画）
# 替换 Evolution X MaterialControlPanel，与 Lunaris 音量/Scrim/Footer 共存
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AVIUM_SYSUI="$ROOT/vendor/aviumui/android_frameworks_base/packages/SystemUI"
AURORAOS="$ROOT/vendor/auroraos"
SYSUI_ROOT="$AURORAOS/systemui"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
FB="$SOURCE_DIR/frameworks/base"
BACKUP_TASK="apply-aurora-qs-avium"
BACKUP_PATHS=(
  vendor/auroraos/systemui
  vendor/auroraos/personalizations/src/com/custom/settings/utils/AuroraOsQsStylePreset.java
  scripts/apply-aurora-qs-avium.sh
  scripts/sync-avium-systemui-qs.sh
  scripts/apply-aurora-system.sh
)

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" begin "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-qs-avium] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

if [[ ! -d "$AVIUM_SYSUI/src" ]]; then
  echo "[artistos-qs-avium] 错误: 未找到 AviumUI SystemUI: $AVIUM_SYSUI" >&2
  exit 1
fi

bash "$ROOT/scripts/sync-avium-systemui-qs.sh"

# 从干净 Lunaris 基线开始，避免 Evo 残留
if [[ -d "$FB/.git" ]]; then
  bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
fi

AVIUM_REL="$AVIUM_SYSUI"

sync_avium_tree() {
  local rel="$1"
  local delete="${2:-}"
  local src="$AVIUM_REL/$rel"
  local dst="$SYSUI_SRC/$rel"
  if [[ ! -d "$src" ]]; then
    echo "[artistos-qs-avium] 警告: 跳过缺失目录 $rel" >&2
    return
  fi
  mkdir -p "$(dirname "$dst")"
  if [[ "$delete" == "--delete" ]]; then
    rsync -a --delete "$src/" "$dst/"
  else
    rsync -a "$src/" "$dst/"
  fi
  echo "[artistos-qs-avium] -> ${rel}/"
}

copy_avium_file() {
  local rel="$1"
  local src="$AVIUM_REL/$rel"
  local dst="$SYSUI_SRC/$rel"
  if [[ ! -f "$src" ]]; then
    echo "[artistos-qs-avium] 警告: 跳过缺失文件 $rel" >&2
    return
  fi
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[artistos-qs-avium] -> ${rel}"
}

apply_avium_qs_overlay() {
  echo "[artistos-qs-avium] 从 AviumUI 覆盖 Legacy Shade (QSC/NPVC) ..."
  for rel in "${SYNC_DIRS[@]}"; do
    sync_avium_tree "$rel" --delete
  done
  for rel in "${COMPOSE_SYNC_DIRS[@]}"; do
    sync_avium_tree "$rel" --delete
  done
  for rel in "${SHADE_SYNC_FILES[@]}"; do
    copy_avium_file "$rel"
  done
  for rel in "${AVIUM_SYNC_FILES[@]}"; do
    copy_avium_file "$rel"
  done
  for rel in "${AVIUM_SYNC_DIRS[@]}"; do
    sync_avium_tree "$rel"
  done
}

finalize_lunaris_extensions() {
  if [[ ! -d "$FB/.git" ]]; then
    return
  fi
  git -C "$FB" checkout HEAD -- \
    "${LUNARIS_PANELS_RESTORE_PATHS[@]}" \
    "${LUNARIS_COMPOSE_RESTORE_PATHS[@]}" \
    "${LUNARIS_FOOTER_MERGE_PATHS[@]}" \
    "${LUNARIS_QS_UI_RESTORE_PATHS[@]}" \
    "${LUNARIS_BLUETOOTH_RESTORE_PATHS[@]}" \
    "${LUNARIS_MEDIAPROJECTION_RESTORE_PATHS[@]}" \
    packages/SystemUI/src/com/android/systemui/shade/NotificationPanelViewController.java \
    packages/SystemUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java \
    packages/SystemUI/src/com/android/systemui/grid/ui/compose/SpannedGrids.kt \
    packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt \
    packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/MaterialControlPanel.kt \
    packages/SystemUI/src/com/android/systemui/qs/shared/ui/QuickSettings.kt
  echo "[artistos-qs-avium] 已恢复 Lunaris QS compose + MaterialControlPanel"

  # Avium 曾 rsync 的残留（git checkout 不会删多余文件）
  local stale=(
    "$SYSUI_SRC/compose/features/src/com/android/systemui/notifications/ui/composable/NotificationLockscreenScrim.kt"
    "$SYSUI_SRC/compose/features/src/com/android/systemui/media/controls/ui/composable"
    "$SYSUI_SRC/src/com/android/systemui/mediaprojection/permission/BaseMediaProjectionPermissionViewBinder.kt"
    "$SYSUI_SRC/src/com/android/systemui/screenrecord/ScreenRecordPermissionViewBinder.kt"
    "$SYSUI_SRC/src/com/android/systemui/bluetooth/qsdialog/AudioSharingButtonViewModel.kt"
    "$SYSUI_SRC/src/com/android/systemui/bluetooth/qsdialog/AudioSharingDialogViewModel.kt"
    "$SYSUI_SRC/src/com/android/systemui/bluetooth/qsdialog/BluetoothDetailsContentViewModel.kt"
    "$SYSUI_SRC/src/com/android/systemui/bluetooth/qsdialog/BluetoothDetailsViewModel.kt"
    "$SYSUI_SRC/src/com/android/systemui/util/AxColorScheme.kt"
    "$SYSUI_SRC/src/com/android/systemui/wallpapers/ui/viewmodel/WallpaperFocalAreaViewModel.kt"
    "$SYSUI_SRC/src/com/android/systemui/qs/tiles/dialog/ScreenRecordDetailsContent.kt"
    "$SYSUI_SRC/src/com/android/systemui/qs/shared/ui/ElementKeys.kt"
  )
  for p in "${stale[@]}"; do
    if [[ -e "$p" ]]; then
      rm -rf "$p"
      echo "[artistos-qs-avium] 已清理 Avium 残留 ${p#$SYSUI_SRC/}"
    fi
  done
}
LUNARIS_QS_SHADE_PATHS=(
  packages/SystemUI/src/com/android/systemui/shade
)

SYNC_DIRS=()

COMPOSE_SYNC_DIRS=()

# Lunaris compose qs/shade 与 keyguard 配套；Avium compose QS 与 Lunaris ShadeScene API 不兼容
LUNARIS_COMPOSE_RESTORE_PATHS=(
  packages/SystemUI/compose/features/src/com/android/systemui/notifications
  packages/SystemUI/compose/features/src/com/android/systemui/qs
)

SHADE_SYNC_FILES=()

# compose/features 除 qs/media 外保持 Lunaris
COMPOSE_RESTORE_PATHS=(
  packages/SystemUI/compose/features/src/com/android/systemui/shade
  packages/SystemUI/compose/features/src/com/android/systemui/keyguard
  packages/SystemUI/compose/features/src/com/android/systemui/occluded
  "${LUNARIS_COMPOSE_RESTORE_PATHS[@]}"
)

AVIUM_SYNC_DIRS=()

# Avium QS 额外依赖（不含蓝牙 qsdialog / 录屏，避免与 Lunaris 重复类）
AVIUM_SYNC_FILES=()

# Lunaris panels 扩展
LUNARIS_PANELS_RESTORE_PATHS=(
  packages/SystemUI/src/com/android/systemui/qs/panels/data/model/TextFeedbackRequestModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/data/repository/ToggleTextFeedbackRepository.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/data/repository/InFirstPageRepository.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/data/repository/QSPanelAppearanceRepository.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/domain/interactor/TextFeedbackInteractor.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/domain/interactor/InFirstPageInteractor.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/domain/interactor/QSPanelAppearanceInteractor.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/domain/model/TextFeedbackModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/toolbar/TextFeedback.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/TextFeedbackContentViewModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/TextFeedbackViewModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/AnimateQsTilesViewModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/InFirstPageViewModel.kt
  packages/SystemUI/src/com/android/systemui/qs/panels/shared
  packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AxTileStyle.kt
)

LUNARIS_QS_UI_RESTORE_PATHS=(
  packages/SystemUI/src/com/android/systemui/qs/ui
  packages/SystemUI/src/com/android/systemui/qs/composefragment
  packages/SystemUI/src/com/android/systemui/qs/flags
)

LUNARIS_BLUETOOTH_RESTORE_PATHS=(
  packages/SystemUI/src/com/android/systemui/bluetooth/qsdialog
  packages/SystemUI/src/com/android/systemui/bluetooth/ui/viewModel
)

LUNARIS_MEDIAPROJECTION_RESTORE_PATHS=(
  packages/SystemUI/src/com/android/systemui/mediaprojection/permission
  packages/SystemUI/src/com/android/systemui/screenrecord
)

# Avium footer 无 TextFeedback 用的接口（qs/footer 整体由 restore-lunaris 保留 Lunaris 版）
LUNARIS_FOOTER_MERGE_PATHS=(
  packages/SystemUI/src/com/android/systemui/qs/footer/ui/viewmodel/FooterTextButtonViewModel.kt
)

if [[ -d "$FB/.git" ]]; then
  git -C "$FB" checkout HEAD -- "${LUNARIS_QS_SHADE_PATHS[@]}" "${COMPOSE_RESTORE_PATHS[@]}"
  echo "[artistos-qs-avium] 已从 git 恢复 Lunaris qs/shade/compose 基线"
fi

apply_avium_qs_overlay

if [[ -d "$FB/.git" ]]; then
  bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
  git -C "$FB" checkout HEAD -- \
    packages/SystemUI/src/com/android/systemui/media/controls/ui/view/WaveformSeekBar.kt
  echo "[artistos-qs-avium] 已恢复 Lunaris WaveformSeekBar"
  apply_avium_qs_overlay
fi

finalize_lunaris_extensions

python3 "$SYSUI_ROOT/patches/avium_qs_ui_refactor_flag.py" \
  "$SYSUI_SRC/aconfig/systemui.aconfig"

# Avium shade/qs 同步后仍需 Lunaris 包名（QSSceneAdapter 等）
python3 "$SYSUI_ROOT/patches/avium_shade_lunaris_compat.py" "$SYSUI_SRC"

QSC="$SYSUI_SRC/src/com/android/systemui/shade/QuickSettingsControllerImpl.java"
NPVC="$SYSUI_SRC/src/com/android/systemui/shade/NotificationPanelViewController.java"
if [[ -f "$QSC" ]]; then
  python3 "$SYSUI_ROOT/patches/pixel_shade_animation.py" "$QSC"
  python3 "$SYSUI_ROOT/patches/qsc_applocker_hook.py" "$QSC"
fi
if [[ -f "$NPVC" ]]; then
  python3 "$SYSUI_ROOT/patches/npvc_keyguard_touch_factory.py" "$NPVC"
fi

# AuroraOS UDFPS
MODES_UI_STUB="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/modes/shared/ModesUi.java"
if [[ -f "$MODES_UI_STUB" ]]; then
  mkdir -p "$SYSUI_SRC/src/com/android/systemui/modes/shared"
  cp -a "$MODES_UI_STUB" "$SYSUI_SRC/src/com/android/systemui/modes/shared/ModesUi.java"
fi

python3 "$SYSUI_ROOT/patches/lunaris_qs_tiles_compat.py" "$SYSUI_SRC"

UDFPS_KT="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
if [[ -f "$UDFPS_KT" ]]; then
  mkdir -p "$(dirname "$SYSUI_SRC/src/com/android/systemui/biometrics")"
  cp -a "$UDFPS_KT" "$SYSUI_SRC/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
fi

python3 "$SYSUI_ROOT/patches/dependency_internet_providers.py" \
  "$SYSUI_SRC/src/com/android/systemui/Dependency.java" 2>/dev/null || true
python3 "$SYSUI_ROOT/patches/dependency_ax_ambient_state.py" \
  "$SYSUI_SRC/src/com/android/systemui/Dependency.java" 2>/dev/null || true
python3 "$SYSUI_ROOT/patches/udfps_icon_drawable_scale.py" \
  "$SYSUI_SRC/src/com/android/systemui/biometrics/UdfpsIconDrawable.java" 2>/dev/null || true

# 清理 Evo / Infinity 残留（保留 Lunaris MaterialControlPanel 音量/连接条）
SOURCE_OBSOLETE=(
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityQSModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityQsStyle.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityBrightnessModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityVolumeModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityConnectivityModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityMediaPanel.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsQsCompositionLocals.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsTileColors.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/InfinityQsStyleHelper.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/tiles/VolumeQSTile.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/tiles/WifiTile.java"
  "$SYSUI_SRC/src/com/android/systemui/qs/tiles/CellularTile.java"
  "$SYSUI_SRC/src/com/android/systemui/evolution/batterybar"
  "$SYSUI_SRC/src/com/android/systemui/evolution/header"
  "$SYSUI_SRC/compose/features/src/com/android/systemui/qs/footer/ui/compose/SystemSettingHelpers.kt"
)
for p in "${SOURCE_OBSOLETE[@]}"; do
  if [[ -e "$p" ]]; then
    rm -rf "$p"
    echo "[artistos-qs-avium] 已清理 ${p#$SOURCE_DIR/}"
  fi
done

# 去掉 Evo 专用 QS 资源
SYSUI_RES="$SYSUI_SRC/res"
rm -f "$SYSUI_RES"/values/evolution_*.xml \
      "$SYSUI_RES"/values-zh-rCN/evolution_strings.xml \
      "$SYSUI_RES"/layout/qs_volume_dialog.xml 2>/dev/null || true

# AuroraOS 网络图标（Lunaris 保留项）
mkdir -p "$SYSUI_RES/drawable"
for f in ic_wifi_24.xml ic_wifi_off_24.xml ic_signal_cellular_alt_24.xml ic_mobiledata_off_24.xml; do
  if [[ -f "$SYSUI_ROOT/res/drawable/$f" ]]; then
    cp -a "$SYSUI_ROOT/res/drawable/$f" "$SYSUI_RES/drawable/$f"
  fi
done
if [[ -f "$SYSUI_ROOT/res/values/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values/aurora_strings.xml" "$SYSUI_RES/values/"
fi
if [[ -f "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" "$SYSUI_RES/values-zh-rCN/"
fi

# Lineage 磁贴：用 Lunaris 完整 LineageModule + tiles，避免 Avium 精简版缺依赖
if [[ -d "$FB/.git" ]]; then
  git -C "$FB" checkout HEAD -- \
    packages/SystemUI/src/com/android/systemui/lineage/LineageModule.kt \
    packages/SystemUI/src/com/android/systemui/qs/tiles/
  rm -f "$SYSUI_SRC/src/com/android/systemui/qs/tiles/WifiTile.java" \
        "$SYSUI_SRC/src/com/android/systemui/qs/tiles/CellularTile.java" \
        "$SYSUI_SRC/src/com/android/systemui/qs/tiles/VolumeQSTile.kt" 2>/dev/null || true
  python3 "$SYSUI_ROOT/patches/lineage_module_remove_volume_qs.py" \
    "$SYSUI_SRC/src/com/android/systemui/lineage/LineageModule.kt" 2>/dev/null || true
  python3 "$SYSUI_ROOT/patches/evo_metrics_event.py" "$SYSUI_SRC/src" 2>/dev/null || true
  echo "[artistos-qs-avium] 已恢复 Lunaris Lineage 磁贴 + 清理重复/不可用 tile"
fi

LINEAGE_MODULE="$SYSUI_SRC/src/com/android/systemui/lineage/LineageModule.kt"
if [[ -f "$LINEAGE_MODULE" ]]; then
  python3 "$SYSUI_ROOT/patches/lineage_module_remove_volume_qs.py" "$LINEAGE_MODULE" 2>/dev/null || true
  python3 "$SYSUI_ROOT/patches/lineage_module_dedupe_connectivity.py" "$LINEAGE_MODULE" 2>/dev/null || true
fi

if [[ -d "$SOURCE_DIR/lineage-sdk/.git" ]]; then
  git -C "$SOURCE_DIR/lineage-sdk" checkout HEAD -- \
    sdk/src/java/lineageos/providers/LineageSettings.java
  echo "[artistos-qs-avium] 已恢复 lineage-sdk LineageSettings.java (Lunaris)"
fi

echo "[artistos-qs-avium] AviumUI QS + Pixel 下拉动画已应用到 source"
echo "[artistos-qs-avium] 提示: apply-cerro-lunaris-build.sh 会在 restore 后运行 apply-aurora-avium.sh 打锁屏/歌词补丁"

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" finish "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi
