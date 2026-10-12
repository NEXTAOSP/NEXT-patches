#!/usr/bin/env bash
# Wire ReSukiSU into SOURCE_DIR kernel + Settings Root page + SetupWizard.
# Preinstalls ksud + libadbroot only (no Manager APK). User installs official Manager from GitHub.
# Does NOT flip the product to userdebug and does NOT spoof build props.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
SUKI_VENDOR="$ROOT/vendor/auroraos/sukisu"
SUKI_UPSTREAM="$SUKI_VENDOR/ReSukiSU"
MARKER="// AuroraOS: sukisu builtin root"

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

unapply_aurora_sukisu() {
  echo "[sukisu] OFF AURORA_SUKISU_ROOT — unapply kernel fragment, ksud, Root settings"

  local KERNEL_ROOT=""
  for cand in \
    "$SOURCE_DIR/kernel/nubia/sm8650" \
    "$SOURCE_DIR/kernel/xiaomi/sm8650" \
    "$SOURCE_DIR/common"; do
    if [[ -d "$cand/drivers" ]]; then
      KERNEL_ROOT="$cand"
      break
    fi
  done

  if [[ -n "$KERNEL_ROOT" ]]; then
    local DRIVER_DIR="$KERNEL_ROOT/drivers"
    if [[ -L "$DRIVER_DIR/kernelsu" || -d "$DRIVER_DIR/kernelsu" ]]; then
      rm -rf "$DRIVER_DIR/kernelsu"
      echo "[sukisu] removed $DRIVER_DIR/kernelsu"
    fi
    if [[ -f "$DRIVER_DIR/Makefile" ]]; then
      sed -i '/obj-\$(CONFIG_KSU) += kernelsu\//d' "$DRIVER_DIR/Makefile"
    fi
    if [[ -f "$DRIVER_DIR/Kconfig" ]]; then
      sed -i '/source "drivers\/kernelsu\/Kconfig"/d' "$DRIVER_DIR/Kconfig"
    fi
    rm -f "$KERNEL_ROOT/arch/arm64/configs/vendor/auroraos_sukisu.config"
  fi

  local BOARD="$SOURCE_DIR/device/nubia/sm8650-common/BoardConfigCommon.mk"
  if [[ -f "$BOARD" ]]; then
    sed -i '/vendor\/auroraos_sukisu\.config/d' "$BOARD"
    sed -i '/vendor\/artistos_sukisu\.config/d' "$BOARD"
    echo "[sukisu] stripped sukisu config from BoardConfigCommon.mk"
  fi

  strip_sukisu_mk() {
    local mk="$1"
    [[ -f "$mk" ]] || return 0
    python3 - "$mk" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
orig = text
# Surgical: never swallow unrelated PRODUCT_PACKAGES (e.g. PowerLayers).
text = re.sub(r"^# AuroraOS ReSukiSU.*\n", "", text, flags=re.M)
text = re.sub(r"^# AuroraOS: ReSukiSU.*\n", "", text, flags=re.M)
text = re.sub(r"^    \$\((?:LOCAL_PATH|DEVICE_PATH)\)/aurora_sukisu/.*\n", "", text, flags=re.M)
text = re.sub(r"^    persist\.plasma\.(?:adb_root|root_enabled)=1 *\\\n", "", text, flags=re.M)
text = re.sub(r"^    persist\.plasma\.(?:adb_root|root_enabled)=1\n", "", text, flags=re.M)
text = re.sub(r"^    ksud \\\n", "", text, flags=re.M)
text = re.sub(r"^    libadbroot \\\n", "", text, flags=re.M)
text = re.sub(r"^    libadbroot\n", "", text, flags=re.M)
# Drop now-empty make blocks (+= \ followed only by whitespace)
text = re.sub(
    r"\nPRODUCT_COPY_FILES \+= \\(?:\n[ \t]*)*(?=# |PRODUCT_|\Z)",
    "\n",
    text,
)
text = re.sub(
    r"\nPRODUCT_PROPERTY_OVERRIDES \+= \\(?:\n[ \t]*)*(?=# |PRODUCT_|\Z)",
    "\n",
    text,
)
text = re.sub(
    r"\nPRODUCT_PACKAGES \+= \\(?:\n[ \t]*)*(?=# |PRODUCT_|\Z)",
    "\n",
    text,
)
text = re.sub(r"\n{3,}", "\n\n", text)
if text != orig:
    p.write_text(text, encoding="utf-8")
    print(f"[sukisu] stripped ksud block from {p}")
PY
  }

  strip_sukisu_mk "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
  strip_sukisu_mk "$SOURCE_DIR/device/nubia/cerro/device.mk"
  strip_sukisu_mk "$ROOT/devices/nubia/cerro/voltage_cerro.mk"

  local SETTINGS="$SOURCE_DIR/packages/apps/Settings"
  if [[ -d "$SETTINGS" ]]; then
    rm -f "$SETTINGS/src/com/custom/settings/fragments/AuroraOsRootSettingsFragment.java"
    rm -f "$SETTINGS/src/com/custom/settings/fragments/ArtistOsRootSettingsFragment.java"
    rm -f "$SETTINGS/src/com/custom/settings/utils/AuroraOsRootHelper.java"
    rm -f "$SETTINGS/res/xml/aurora_root_settings.xml"
    rm -f "$SETTINGS/res/values/aurora_root_strings.xml"
    rm -f "$SETTINGS/res/values-zh-rCN/aurora_root_strings.xml"
    python3 - "$SETTINGS/res/xml/system_dashboard_fragment.xml" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
if not p.exists():
    raise SystemExit(0)
text = p.read_text(encoding="utf-8")
text2 = re.sub(
    r"\s*<Preference\s*\n\s*android:key=\"aurora_root_settings\"[\s\S]*?AuroraOsRootSettingsFragment\"/>\s*",
    "\n",
    text,
    count=1,
)
text2 = re.sub(
    r"\s*<Preference\s*\n\s*android:key=\"artistos_root_settings\"[\s\S]*?ArtistOsRootSettingsFragment\"/>\s*",
    "\n",
    text2,
    count=1,
)
if text2 != text:
    p.write_text(text2, encoding="utf-8")
    print(f"[sukisu] removed Root dashboard entry {p}")
PY
    python3 - "$SETTINGS" <<'PY'
from pathlib import Path
import re, sys
root = Path(sys.argv[1])
for p in root.glob("**/aurora_strings.xml"):
    text = p.read_text(encoding="utf-8")
    text2 = re.sub(r"\n<!-- AuroraOS root BEGIN -->.*?<!-- AuroraOS root END -->\n", "\n", text, flags=re.S)
    if text2 != text:
        p.write_text(text2, encoding="utf-8")
        print(f"[sukisu] stripped root strings {p}")
PY
  fi

  local SUW="$SOURCE_DIR/packages/apps/SetupWizard"
  if [[ -d "$SUW" ]]; then
    python3 - "$SUW" <<'PY'
from pathlib import Path
import re, sys
suw = Path(sys.argv[1])
for layout in suw.glob("res/**/welcome_activity.xml"):
    text = layout.read_text(encoding="utf-8")
    text2 = re.sub(
        r"\n\s*<!-- AuroraOS: sukisu adb root welcome -->[\s\S]*?</LinearLayout>\n",
        "\n",
        text,
        count=1,
    )
    text2 = re.sub(
        r"\n\s*<!-- ArtistOS: sukisu adb root welcome -->[\s\S]*?</LinearLayout>\n",
        "\n",
        text2,
        count=1,
    )
    if text2 != text:
        layout.write_text(text2, encoding="utf-8")
        print(f"[sukisu] removed welcome checkbox {layout}")
java = suw / "src/org/lineageos/setupwizard/WelcomeActivity.java"
if java.exists():
    t = java.read_text(encoding="utf-8")
    t2 = re.sub(r"\n    // AuroraOS: sukisu adb root welcome[\s\S]*?    \}\n\n", "\n", t, count=1)
    t2 = re.sub(r"\n    // ArtistOS: sukisu adb root welcome[\s\S]*?    \}\n\n", "\n", t2, count=1)
    t2 = t2.replace("            persistAuroraOsAdbRootFromWelcome();\n            onNextPressed();\n", "            onNextPressed();\n")
    t2 = t2.replace("            persistArtistOsAdbRootFromWelcome();\n            onNextPressed();\n", "            onNextPressed();\n")
    if t2 != t:
        java.write_text(t2, encoding="utf-8")
        print("[sukisu] stripped SetupWizard welcome hook")
PY
  fi

  echo "[sukisu] unapply done"
}

if ! patch_enabled AURORA_SUKISU_ROOT; then
  unapply_aurora_sukisu
  exit 0
fi

if [[ ! -d "$SOURCE_DIR" ]]; then
  echo "[sukisu] missing SOURCE_DIR=$SOURCE_DIR" >&2
  exit 1
fi

if [[ ! -d "$SUKI_UPSTREAM/kernel" ]]; then
  echo "[sukisu] missing $SUKI_UPSTREAM — clone first:" >&2
  echo "  git clone --depth 1 --branch v4.2.0-rc1 https://github.com/ReSukiSU/ReSukiSU.git $SUKI_UPSTREAM" >&2
  exit 1
fi

# libadbroot only (official Manager + its libksud; no system ksud)
bash "$ROOT/scripts/fetch-resukisu-prebuilt.sh"
if [[ ! -f "$SUKI_VENDOR/prebuilt/libadbroot.so" ]]; then
  echo "[sukisu] missing libadbroot under $SUKI_VENDOR/prebuilt" >&2
  exit 1
fi

# Kernel KSU_VERSION must match official release Manager versionCode (shallow ReSukiSU clone breaks rev-list)
AAPT2="${AAPT2:-$SOURCE_DIR/out/host/linux-x86/bin/aapt2}"
MANAGER_VER=""
if [[ -f "$SUKI_VENDOR/prebuilt/manager_version_code" ]]; then
  MANAGER_VER="$(tr -d '[:space:]' < "$SUKI_VENDOR/prebuilt/manager_version_code")"
fi
if [[ -z "$MANAGER_VER" && -x "$AAPT2" && -f "$SUKI_VENDOR/prebuilt/ReSukiSU-official.apk" ]]; then
  MANAGER_VER="$("$AAPT2" dump badging "$SUKI_VENDOR/prebuilt/ReSukiSU-official.apk" 2>/dev/null \
    | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1)"
fi
if [[ -n "$MANAGER_VER" ]]; then
  printf '%s\n' "$MANAGER_VER" > "$SUKI_VENDOR/prebuilt/manager_version_code"
  python3 "$SUKI_VENDOR/patches/patch_resukisu_manager_version.py" \
    "$SUKI_UPSTREAM/kernel/Kbuild" "$MANAGER_VER"
fi

# --- Kernel: symlink drivers/kernelsu → vendored ReSukiSU kernel ---
KERNEL_ROOT=""
for cand in \
  "$SOURCE_DIR/kernel/nubia/sm8650" \
  "$SOURCE_DIR/kernel/xiaomi/sm8650" \
  "$SOURCE_DIR/common"; do
  if [[ -d "$cand/drivers" ]]; then
    KERNEL_ROOT="$cand"
    break
  fi
done

if [[ -z "$KERNEL_ROOT" ]]; then
  echo "[sukisu] no kernel drivers/ found under $SOURCE_DIR" >&2
  exit 1
fi

DRIVER_DIR="$KERNEL_ROOT/drivers"
echo "[sukisu] KERNEL_ROOT=$KERNEL_ROOT (ReSukiSU)"

# Refresh Plasma patch on vendored kernel tree (idempotent): ADB root default ON
ADB_C="$SUKI_UPSTREAM/kernel/feature/adb_root.c"
if [[ -f "$ADB_C" ]] && ! grep -q 'AuroraOS: default ADB root ON' "$ADB_C"; then
  if grep -q 'DEFINE_STATIC_KEY_FALSE(ksu_adb_root)' "$ADB_C"; then
    sed -i 's/DEFINE_STATIC_KEY_FALSE(ksu_adb_root);/\/\/ AuroraOS: default ADB root ON for recovery\/debug without userdebug.\nDEFINE_STATIC_KEY_TRUE(ksu_adb_root);/' "$ADB_C"
    echo "[sukisu] patched adb_root default ON in vendored ReSukiSU tree"
  else
    echo "[sukisu] WARN: cannot find DEFINE_STATIC_KEY_FALSE(ksu_adb_root) to flip" >&2
  fi
fi

# Symlink (relative)
REL_KSU="$(realpath --relative-to="$DRIVER_DIR" "$SUKI_UPSTREAM/kernel")"
ln -sfn "$REL_KSU" "$DRIVER_DIR/kernelsu"
echo "[sukisu] linked $DRIVER_DIR/kernelsu -> $REL_KSU"

KSU_LINK="$DRIVER_DIR/kernelsu"
if [[ -f "$SUKI_UPSTREAM/kernel/aurora_manager_version" ]]; then
  VER_SRC="$SUKI_UPSTREAM/kernel/aurora_manager_version"
  VER_DST="$KSU_LINK/aurora_manager_version"
  if [[ ! -e "$VER_DST" ]] || ! cmp -s "$VER_SRC" "$VER_DST"; then
    cp -a "$VER_SRC" "$VER_DST"
  fi
  if [[ -f "$KSU_LINK/core/init.c" ]]; then
    touch "$KSU_LINK/core/init.c"
    echo "[sukisu] synced aurora_manager_version; touched init.c to rebuild kernelsu"
  fi
fi

MAKEFILE="$DRIVER_DIR/Makefile"
KCONFIG="$DRIVER_DIR/Kconfig"
grep -q 'kernelsu' "$MAKEFILE" || printf '\nobj-$(CONFIG_KSU) += kernelsu/\n' >> "$MAKEFILE"
if ! grep -q 'drivers/kernelsu/Kconfig' "$KCONFIG"; then
  if grep -q '^endmenu' "$KCONFIG"; then
    sed -i '/^endmenu/i source "drivers/kernelsu/Kconfig"' "$KCONFIG"
  else
    printf '\nsource "drivers/kernelsu/Kconfig"\n' >> "$KCONFIG"
  fi
fi

# GKI config fragment
CFG_DST="$KERNEL_ROOT/arch/arm64/configs/vendor/auroraos_sukisu.config"
mkdir -p "$(dirname "$CFG_DST")"
cp -a "$SUKI_VENDOR/kernel/aurora_sukisu.config" "$CFG_DST"

BOARD="$SOURCE_DIR/device/nubia/sm8650-common/BoardConfigCommon.mk"
if [[ -f "$BOARD" ]]; then
  # Drop legacy artistos fragment + duplicate plasmaos lines, then ensure one plasmaos line.
  if grep -qE 'artistos_sukisu\.config|auroraos_sukisu\.config' "$BOARD"; then
    python3 - "$BOARD" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
lines = p.read_text(encoding="utf-8").splitlines(True)
out, seen = [], False
for line in lines:
    if re.search(r"vendor/(artistos|plasmaos)_sukisu\.config", line):
        if seen:
            continue
        out.append("    vendor/auroraos_sukisu.config \\\n")
        seen = True
        continue
    out.append(line)
text = "".join(out)
if not seen and "vendor/pineapple_GKI.config" in text:
    text = text.replace(
        "    vendor/pineapple_GKI.config \\\n",
        "    vendor/pineapple_GKI.config \\\n    vendor/auroraos_sukisu.config \\\n",
        1,
    )
    seen = True
p.write_text(text, encoding="utf-8")
print(f"[sukisu] BoardConfigCommon: auroraos_sukisu.config ensured ({p})")
PY
  elif grep -q 'vendor/pineapple_GKI.config' "$BOARD"; then
    sed -i '/vendor\/pineapple_GKI.config/a\    vendor/auroraos_sukisu.config \\' "$BOARD"
    echo "[sukisu] BoardConfigCommon: added aurora_sukisu.config"
  else
    echo "[sukisu] WARN: pineapple_GKI.config not found in BoardConfigCommon.mk — add fragment manually" >&2
  fi
fi

# --- Product props / init / prebuilt packages (no build-type spoof) ---
PROP_DIR="$SOURCE_DIR/device/nubia/cerro"
if [[ -d "$PROP_DIR" ]]; then
  INIT_DST="$PROP_DIR/aurora_sukisu"
  mkdir -p "$INIT_DST"
  cp -a "$SUKI_VENDOR/init/." "$INIT_DST/"

  PRE="$SUKI_VENDOR/prebuilt"
  PRE_DST="$INIT_DST/prebuilt"
  mkdir -p "$PRE_DST"
  cp -a "$PRE/Android.bp" "$PRE_DST/"
  cp -a "$PRE/libadbroot.so" "$PRE_DST/libadbroot.so"
  rm -f "$PRE_DST/ksud"

  if [[ -d "$ROOT/devices/nubia/cerro" ]]; then
    mkdir -p "$ROOT/devices/nubia/cerro/aurora_sukisu/prebuilt"
    cp -a "$SUKI_VENDOR/init/." "$ROOT/devices/nubia/cerro/aurora_sukisu/"
    cp -a "$PRE/Android.bp" "$ROOT/devices/nubia/cerro/aurora_sukisu/prebuilt/"
  fi

  strip_builtin_manager_package() {
    local mk="$1"
    [[ -f "$mk" ]] || return 0
    if grep -qE '^\s*ReSukiSU\s*\\?\s*$' "$mk"; then
      sed -i '/^\s*ReSukiSU\s*\\/d' "$mk"
      sed -i 's/Manager=com\.android\.settings\.manager[^$]*/ksud + libadbroot; user installs Manager/' "$mk"
      echo "[sukisu] removed ReSukiSU from PRODUCT_PACKAGES in $(basename "$mk")"
    fi
  }

  ensure_mk_block() {
    local mk="$1"
    [[ -f "$mk" ]] || return 0
    local path_var='$(LOCAL_PATH)'
    if grep -q 'DEVICE_PATH :=' "$mk" && ! grep -q 'LOCAL_PATH :=' "$mk" && ! grep -q '$(LOCAL_PATH)/aurora_sukisu' "$mk"; then
      if grep -q 'DEVICE_PATH :=' "$mk"; then
        path_var='$(DEVICE_PATH)'
      fi
    fi
    if grep -q 'DEVICE_PATH :=' "$mk" && ! grep -q '\$(LOCAL_PATH)' "$mk"; then
      path_var='$(DEVICE_PATH)'
    fi
    if ! grep -q 'aurora_sukisu.rc' "$mk"; then
      cat >> "$mk" <<EOF

# AuroraOS ReSukiSU (libadbroot; Manager supplies ksud)
PRODUCT_COPY_FILES += \\
    ${path_var}/aurora_sukisu/aurora_sukisu.rc:\$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_sukisu.rc \\
    ${path_var}/aurora_sukisu/aurora_sukisu_sync.sh:\$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_sukisu_sync.sh

PRODUCT_PROPERTY_OVERRIDES += \\
    persist.plasma.adb_root=1

PRODUCT_PACKAGES += \\
    libadbroot
EOF
      echo "[sukisu] appended PRODUCT_COPY_FILES/PACKAGES to $(basename "$mk")"
    else
      strip_builtin_manager_package "$mk"
      python3 - "$mk" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
t = p.read_text(encoding="utf-8")
orig = t
t = re.sub(r"^    ksud \\\n", "", t, flags=re.M)
t = re.sub(r"^PRODUCT_PACKAGES \+= ksud\n", "", t, flags=re.M)
if t != orig:
    p.write_text(t, encoding="utf-8")
    print(f"[sukisu] stripped PRODUCT_PACKAGES ksud from {p.name}")
PY
      if ! grep -qE '^\s*libadbroot\s*\\?\s*$' "$mk"; then
        cat >> "$mk" <<'EOF'

PRODUCT_PACKAGES += \
    libadbroot
EOF
        echo "[sukisu] appended PRODUCT_PACKAGES (libadbroot) to $(basename "$mk")"
      fi
    fi
  }

  strip_builtin_manager_package "$PROP_DIR/voltage_cerro.mk"
  strip_builtin_manager_package "$PROP_DIR/device.mk"
  ensure_mk_block "$PROP_DIR/voltage_cerro.mk"
  ensure_mk_block "$PROP_DIR/device.mk"
  if [[ -f "$ROOT/devices/nubia/cerro/voltage_cerro.mk" ]]; then
    strip_builtin_manager_package "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
    ensure_mk_block "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
  fi
fi

# --- Settings: System → Root ---
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  mkdir -p "$SETTINGS/src/com/custom/settings/fragments" \
           "$SETTINGS/src/com/custom/settings/utils" \
           "$SETTINGS/res/xml" \
           "$SETTINGS/res/values" \
           "$SETTINGS/res/values-zh-rCN"
  cp -a "$SUKI_VENDOR/settings/src/com/custom/settings/fragments/AuroraOsRootSettingsFragment.java" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$SUKI_VENDOR/settings/src/com/custom/settings/utils/AuroraOsRootHelper.java" \
        "$SETTINGS/src/com/custom/settings/utils/"
  cp -a "$SUKI_VENDOR/settings/res/xml/aurora_root_settings.xml" "$SETTINGS/res/xml/"
  # Merge strings into aurora_strings if Personalizations present, else local values
  if [[ -d "$SETTINGS/Personalizations/res/values" ]]; then
    python3 - "$SETTINGS/Personalizations/res/values/aurora_strings.xml" \
              "$SUKI_VENDOR/settings/res/values/aurora_root_strings.xml" <<'PY'
import re, sys
from pathlib import Path
dst, src = Path(sys.argv[1]), Path(sys.argv[2])
text = dst.read_text(encoding="utf-8")
chunk = Path(src).read_text(encoding="utf-8")
m = re.search(r"<!-- AuroraOS root BEGIN -->(.*)<!-- AuroraOS root END -->", chunk, re.S)
if not m:
    raise SystemExit("missing root string markers")
block = m.group(0)
if "aurora_root_settings_title" in text:
    text = re.sub(
        r"<!-- AuroraOS root BEGIN -->.*?<!-- AuroraOS root END -->",
        block,
        text,
        flags=re.S,
    )
else:
    text = text.replace("</resources>", block + "\n</resources>")
dst.write_text(text, encoding="utf-8")
print(f"[sukisu] merged root strings into {dst}")
PY
    python3 - "$SETTINGS/Personalizations/res/values-zh-rCN/aurora_strings.xml" \
              "$SUKI_VENDOR/settings/res/values-zh-rCN/aurora_root_strings.xml" <<'PY'
import re, sys
from pathlib import Path
dst, src = Path(sys.argv[1]), Path(sys.argv[2])
if not dst.exists():
    raise SystemExit(0)
text = dst.read_text(encoding="utf-8")
chunk = Path(src).read_text(encoding="utf-8")
m = re.search(r"<!-- AuroraOS root BEGIN -->(.*)<!-- AuroraOS root END -->", chunk, re.S)
if not m:
    raise SystemExit("missing root string markers zh")
block = m.group(0)
if "aurora_root_settings_title" in text:
    text = re.sub(
        r"<!-- AuroraOS root BEGIN -->.*?<!-- AuroraOS root END -->",
        block,
        text,
        flags=re.S,
    )
else:
    text = text.replace("</resources>", block + "\n</resources>")
dst.write_text(text, encoding="utf-8")
print(f"[sukisu] merged zh root strings into {dst}")
PY
  else
    cp -a "$SUKI_VENDOR/settings/res/values/aurora_root_strings.xml" \
          "$SETTINGS/res/values/"
    cp -a "$SUKI_VENDOR/settings/res/values-zh-rCN/aurora_root_strings.xml" \
          "$SETTINGS/res/values-zh-rCN/" 2>/dev/null || true
  fi

  DASH="$SETTINGS/res/xml/system_dashboard_fragment.xml"
  if [[ -f "$DASH" ]]; then
    python3 - "$DASH" <<'PY'
import re
from pathlib import Path
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
# Remove legacy ArtistOS / old SukiSU dashboard entry (ReSukiSU uses aurora_root_settings).
text = re.sub(
    r"\n\s*<Preference\s*\n\s*android:key=\"artistos_root_settings\"[\s\S]*?"
    r"ArtistOsRootSettingsFragment\"/>\s*",
    "\n",
    text,
    count=1,
)
if 'aurora_root_settings' not in text:
    needle = '''        <Preference
            android:key="reset_dashboard"'''
    insert = '''        <Preference
            android:key="aurora_root_settings"
            android:title="@string/aurora_root_settings_title"
            android:summary="@string/aurora_root_settings_summary"
            android:icon="@drawable/ic_settings_development"
            android:fragment="com.custom.settings.fragments.AuroraOsRootSettingsFragment"/>

'''
    if needle not in text:
        raise SystemExit(f"[sukisu] anchor not found in {p}")
    text = text.replace(needle, insert + needle, 1)
p.write_text(text, encoding="utf-8")
print(f"[sukisu] patched {p} (removed artistos_root, ensured aurora_root)")
PY
  fi
fi

# --- SetupWizard: Welcome ADB root checkbox + optional page ---
SUW="$SOURCE_DIR/packages/apps/SetupWizard"
if [[ -d "$SUW" ]]; then
  python3 "$SUKI_VENDOR/setupwizard/patch_setupwizard.py" "$SUW"
fi

echo "[sukisu] apply done ($MARKER) ksud/libadbroot only; official Manager user-installed + hidden"
