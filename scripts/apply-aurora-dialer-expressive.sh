#!/usr/bin/env bash
# AURORA_DIALER_EXPRESSIVE — 电话 M3 Expressive 悬浮毛玻璃底栏
# 幂等：MARKER packages/apps/Dialer/.aurora-dialer-expressive
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
DIALER="$SOURCE_DIR/packages/apps/Dialer"
VENDOR="$ROOT/vendor/plasmaos/dialer-expressive"
MARKER="$DIALER/.aurora-dialer-expressive"

if [[ ! -d "$DIALER" ]]; then
  echo "[dialer-expressive] $DIALER 不存在（未 sync？）" >&2; exit 1
fi

if [[ -f "$MARKER" ]]; then
  echo "[dialer-expressive] 已应用，跳过（rm $MARKER 可重来）"
  exit 0
fi

# 1) 新源文件：Kotlin 底栏 + 模糊底衬；删除旧 Java 底栏
cp "$VENDOR/BottomNavBar.kt"  "$DIALER/java/com/android/dialer/main/impl/bottomnav/"
cp "$VENDOR/AuroraBlurView.java" "$DIALER/java/com/android/dialer/main/impl/bottomnav/"
rm -f "$DIALER/java/com/android/dialer/main/impl/bottomnav/BottomNavBar.java"

# 2) 布局：内容全屏 + 底栏悬浮（左右/下边距，内容从玻璃后滚过）
python3 - "$DIALER/java/com/android/dialer/main/impl/res/layout/main_activity.xml" <<'PYEOF'
import sys
from pathlib import Path
p = Path(sys.argv[1]); t = p.read_text()
old1 = '''      android:layout_height="match_parent"
      android:layout_below="@+id/toolbar"
      android:layout_above="@+id/bottom_nav_bar">'''
new1 = '''      android:layout_height="match_parent"
      android:layout_below="@+id/toolbar">'''
assert old1 in t, "coordinator anchor"
t = t.replace(old1, new1, 1)
old2 = '''  <include
      android:id="@+id/bottom_nav_bar"
      layout="@layout/bottom_nav_bar_layout"
      android:layout_width="match_parent"
      android:layout_height="wrap_content"
      android:layout_alignParentBottom="true"/>'''
new2 = '''  <!-- AuroraOS: floating frosted bottom bar -->
  <include
      android:id="@+id/bottom_nav_bar"
      layout="@layout/bottom_nav_bar_layout"
      android:layout_width="match_parent"
      android:layout_height="wrap_content"
      android:layout_marginStart="14dp"
      android:layout_marginEnd="14dp"
      android:layout_marginBottom="12dp"
      android:elevation="12dp"
      android:layout_alignParentBottom="true"/>'''
assert old2 in t, "bar include"
t = t.replace(old2, new2, 1)
# 根布局允许子 view 越界画阴影
t = t.replace('android:id="@+id/root_layout"\n    android:layout_width="match_parent"',
              'android:id="@+id/root_layout"\n    android:clipChildren="false"\n    android:clipToPadding="false"\n    android:layout_width="match_parent"', 1)
# AuroraOS: FAB 抬高到悬浮底栏之上
old_fab = '''        android:layout_margin="16dp"
        android:layout_gravity="end|bottom"'''
new_fab = '''        android:layout_marginStart="16dp"
        android:layout_marginEnd="16dp"
        android:layout_marginBottom="88dp"
        android:layout_gravity="end|bottom"'''
assert old_fab in t, "fab margin anchor"
t = t.replace(old_fab, new_fab, 1)
p.write_text(t)
print("[dialer-expressive] main_activity.xml ok")
PYEOF

# 3) Soong：kt 源 + Compose 依赖（Settings 同款树内模块名）
python3 - "$DIALER/Android.bp" <<'PYEOF'
import sys
from pathlib import Path
p = Path(sys.argv[1]); t = p.read_text()
old = '''    srcs: [
        "java/**/I*.aidl",
        "java/**/*.java",
    ],'''
new = '''    srcs: [
        "java/**/I*.aidl",
        "java/**/*.java",
        "java/**/*.kt", // AuroraOS: Compose M3E bottom bar
    ],'''
old_libs = '''    static_libs: [
        "android-common",'''
new_libs = '''    static_libs: [
        // AuroraOS: Compose Material3 Expressive (in-tree prebuilts, same as Settings)
        "androidx.activity_activity-compose",
        "androidx.compose.foundation_foundation",
        "androidx.compose.material3_material3",
        "androidx.compose.runtime_runtime",
        "androidx.compose.ui_ui",
        "androidx.lifecycle_lifecycle-runtime-compose",
        "kotlin-stdlib",
        "android-common",'''
assert old_libs in t, "static_libs anchor"
t = t.replace(old_libs, new_libs, 1)
assert old in t, "srcs block"
t = t.replace(old, new, 1)
p.write_text(t)
print("[dialer-expressive] Android.bp ok")
PYEOF

# 4) 设置页：显示选项里加毛玻璃四滑杆
python3 - "$DIALER/java/com/android/dialer/app/res/xml/display_options_settings.xml" <<'PYEOF'
import sys
from pathlib import Path
p = Path(sys.argv[1]); t = p.read_text()
add = '''
    <!-- AuroraOS: frosted glass bottom bar tuning -->
    <PreferenceCategory android:title="@string/aurora_glass_category">
        <SeekBarPreference
            android:key="glass_blur"
            android:title="@string/aurora_glass_blur"
            android:max="48"
            android:defaultValue="28"
            app:min="0"
            app:showSeekBarValue="true" />
        <SeekBarPreference
            android:key="glass_transparency"
            android:title="@string/aurora_glass_transparency"
            android:max="100"
            android:defaultValue="40"
            app:min="0"
            app:showSeekBarValue="true" />
        <SeekBarPreference
            android:key="glass_brightness"
            android:title="@string/aurora_glass_brightness"
            android:max="50"
            android:defaultValue="5"
            app:min="-50"
            app:showSeekBarValue="true" />
        <SeekBarPreference
            android:key="glass_monet"
            android:title="@string/aurora_glass_monet"
            android:max="100"
            android:defaultValue="65"
            app:min="0"
            app:showSeekBarValue="true" />
    </PreferenceCategory>
'''
idx = t.rfind("</PreferenceScreen>")
assert idx != -1, "screen close"
t = t[:idx] + add + t[idx:]
p.write_text(t)
print("[dialer-expressive] settings xml ok")
PYEOF

# 5) 字符串（主 values + zh）
python3 - "$DIALER" <<'PYEOF'
import sys
from pathlib import Path
d = Path(sys.argv[1])
strings = {
 "values": ("Aurora frosted glass","Blur radius","Transparency","Brightness","Monet tint"),
 "values-zh-rCN": ("Aurora 毛玻璃底栏","模糊半径","透明度","亮度","莫奈取色"),
}
keys = ["aurora_glass_category","aurora_glass_blur","aurora_glass_transparency","aurora_glass_brightness","aurora_glass_monet"]
for folder, vals in strings.items():
    f = d / f"java/com/android/dialer/main/impl/res/values{'' if folder=='values' else '-zh-rCN'}/strings.xml"
    if not f.exists():
        f = d / f"java/com/android/dialer/app/res/{folder}/strings.xml"
    assert f.exists(), f
    t = f.read_text()
    if "aurora_glass_category" in t:
        continue
    block = "\n".join(f'    <string name="{k}">{v}</string>' for k, v in zip(keys, vals))
    t = t.replace("</resources>", block + "\n</resources>", 1)
    f.write_text(t)
    print(f"[dialer-expressive] strings {folder} ok")
PYEOF

touch "$MARKER"
echo "[dialer-expressive] 完成（重编: mka Dialer）"
