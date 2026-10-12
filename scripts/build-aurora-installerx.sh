#!/usr/bin/env bash
# Clone InstallerX-Revived, point Shizuku API at org.auroraos.privexec, assemble APK.
# Output: vendor/auroraos/privexec/prebuilt/InstallerX.apk
# GPL-3: keep corresponding source at $INSTALLERX_SRC (default /home/rong/src/InstallerX-Revived).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true

INSTALLERX_SRC="${INSTALLERX_SRC:-$HOME/src/InstallerX-Revived}"
OUT_APK="$ROOT/vendor/auroraos/privexec/prebuilt/InstallerX.apk"
REPO="${INSTALLERX_REPO:-https://github.com/wxxsfxyzm/InstallerX-Revived.git}"

mkdir -p "$(dirname "$OUT_APK")" "$HOME/src"

if [[ ! -d "$INSTALLERX_SRC/.git" ]]; then
  git clone --depth 1 "$REPO" "$INSTALLERX_SRC"
fi

echo "[installerx] patching Shizuku manager id -> org.auroraos.privexec in $INSTALLERX_SRC"
find "$INSTALLERX_SRC" -type f \( -name '*.kt' -o -name '*.java' -o -name '*.xml' -o -name '*.gradle*' -o -name '*.kts' \) \
  ! -path '*/.git/*' ! -path '*/build/*' -print0 \
  | xargs -0 sed -i \
    -e 's/moe\.shizuku\.privileged\.api/org.auroraos.privexec/g' \
    -e 's/moe\.shizuku\.manager\.permission/org.auroraos.privexec.permission/g'

# Must not claim ACTION_INSTALL_PACKAGE as a system app — PMS requires exactly one installer.
python3 "$ROOT/vendor/auroraos/privexec/patches/patch_installerx_not_system_installer.py" \
  "$INSTALLERX_SRC/app/src/main/AndroidManifest.xml"

# Preinstall is FLAG_SYSTEM; force Shizuku/privexec instead of Authorizer.None.
python3 "$ROOT/vendor/auroraos/privexec/patches/patch_installerx_force_shizuku.py" \
  "$INSTALLERX_SRC"

# Voltage-style INTERNET special runtime permission checkbox on install confirm.
python3 "$ROOT/vendor/auroraos/privexec/patches/patch_installerx_internet_permission.py" \
  "$INSTALLERX_SRC"

mkdir -p "$INSTALLERX_SRC/docs"
cat > "$INSTALLERX_SRC/docs/AURORA_PRIVEXEC.md" <<'EOF'
AuroraAOSP builds this tree with Shizuku manager package org.auroraos.privexec.
Corresponding GPL source for the APK shipped in the ROM is this directory.
EOF
if [[ -f "$INSTALLERX_SRC/LICENSE" ]]; then
  mkdir -p "$ROOT/vendor/auroraos/privexec/installerx"
  cp -a "$INSTALLERX_SRC/LICENSE" "$ROOT/vendor/auroraos/privexec/installerx/LICENSE"
fi

# Composite-build miuix from $HOME/src/miuix so SNAPSHOT GitHub Packages is not required.
MIUIX_SRC="${MIUIX_SRC:-$HOME/src/miuix}"
if [[ ! -d "$MIUIX_SRC/.git" ]]; then
  git clone --depth 1 https://github.com/compose-miuix-ui/miuix.git "$MIUIX_SRC" || true
fi
if [[ -d "$MIUIX_SRC" && -f "$INSTALLERX_SRC/settings.gradle.kts" ]] \
   && ! grep -q 'src/miuix' "$INSTALLERX_SRC/settings.gradle.kts"; then
  python3 - "$INSTALLERX_SRC/settings.gradle.kts" "$MIUIX_SRC" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
miuix = sys.argv[2]
text = p.read_text(encoding="utf-8")
needle = '/*includeBuild("D:/code/miuix") {'
block = f'''includeBuild("{miuix}") {{
    dependencySubstitution {{
        substitute(module("top.yukonga.miuix.kmp:miuix-core-android")).using(project(":miuix-core"))
        substitute(module("top.yukonga.miuix.kmp:miuix-ui-android")).using(project(":miuix-ui"))
        substitute(module("top.yukonga.miuix.kmp:miuix-shader-android")).using(project(":miuix-shader"))
        substitute(module("top.yukonga.miuix.kmp:miuix-blur-android")).using(project(":miuix-blur"))
        substitute(module("top.yukonga.miuix.kmp:miuix-preference-android")).using(project(":miuix-preference"))
        substitute(module("top.yukonga.miuix.kmp:miuix-icons-android")).using(project(":miuix-icons"))
        substitute(module("top.yukonga.miuix.kmp:miuix-navigation3-ui-android")).using(project(":miuix-nav"))
        substitute(module("top.yukonga.miuix.kmp:miuix-nav-android")).using(project(":miuix-nav"))
    }}
}}

'''
if needle in text:
    p.write_text(text.replace(needle, block + needle, 1), encoding="utf-8")
    print("[installerx] includeBuild miuix", miuix)
PY
fi

# JDK must exist before sdkmanager / Gradle.
JAVA17="${JAVA17_HOME:-/usr/lib/jvm/java-17-openjdk}"
if [[ -x "$JAVA17/bin/java" ]]; then
  export JAVA_HOME="$JAVA17"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
# $HOME/Android/Sdk is a symlink to /mnt/data/Zflip.../.android-sdk (often 100% full).
# Build a small overlay on /home with complete packages + build-tools 36 (AGP 9.3 min).
ZFLIP_SDK="$(readlink -f "$SDK_DIR" 2>/dev/null || true)"
AURORA_SDK="${AURORA_ANDROID_SDK:-$HOME/android-sdk-plasma}"
ensure_aurora_sdk() {
  mkdir -p "$AURORA_SDK"/{platforms,build-tools}
  local src="${ZFLIP_SDK:-$SDK_DIR}"
  [[ -d "$src" ]] || return 1
  if [[ -d "$src/licenses" ]]; then
    rm -rf "$AURORA_SDK/licenses"
    cp -a "$src/licenses" "$AURORA_SDK/licenses"
  fi
  for p in android-35 android-36 android-37.0; do
    [[ -d "$src/platforms/$p" ]] || continue
    [[ -e "$AURORA_SDK/platforms/$p" ]] || ln -s "$src/platforms/$p" "$AURORA_SDK/platforms/$p"
  done
  # Keep android-37.0 only. An extra android-37 symlink makes AGP report inconsistent location.
  for b in 34.0.0 35.0.0; do
    [[ -d "$src/build-tools/$b" && -f "$src/build-tools/$b/source.properties" ]] || continue
    [[ -e "$AURORA_SDK/build-tools/$b" ]] || ln -s "$src/build-tools/$b" "$AURORA_SDK/build-tools/$b"
  done
  for extra in platform-tools cmdline-tools; do
    [[ -d "$src/$extra" ]] || continue
    [[ -e "$AURORA_SDK/$extra" ]] || ln -s "$src/$extra" "$AURORA_SDK/$extra"
  done
  if [[ ! -f "$AURORA_SDK/build-tools/36.0.0/source.properties" ]]; then
    echo "[installerx] fetching build-tools_r36_linux.zip into $AURORA_SDK (not /mnt/data)"
    local zip="$AURORA_SDK/build-tools_r36_linux.zip"
    if curl -fL --max-time 300 -o "$zip" \
         'https://dl.google.com/android/repository/build-tools_r36_linux.zip'; then
      rm -rf "$AURORA_SDK/.bt36-unpack"
      mkdir -p "$AURORA_SDK/.bt36-unpack"
      unzip -q "$zip" -d "$AURORA_SDK/.bt36-unpack"
      # zip root is android-16/; source.properties Pkg.Revision=36.0.0
      local unpacked
      unpacked="$(find "$AURORA_SDK/.bt36-unpack" -name source.properties -printf '%h\n' | head -1)"
      if [[ -n "$unpacked" ]]; then
        rm -rf "$AURORA_SDK/build-tools/36.0.0"
        mv "$unpacked" "$AURORA_SDK/build-tools/36.0.0"
      fi
      rm -rf "$zip" "$AURORA_SDK/.bt36-unpack"
    fi
  fi
  [[ -f "$AURORA_SDK/build-tools/36.0.0/source.properties" ]]
}
if ensure_aurora_sdk; then
  SDK_DIR="$AURORA_SDK"
  echo "[installerx] using overlay SDK $SDK_DIR"
else
  echo "[installerx] WARN: overlay SDK incomplete; falling back to $SDK_DIR"
fi
# Never let AGP/sdkmanager fall back to a full /mnt/data SDK (cerro tree disk is often 100%).
export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
unset ANDROID_SDK_HOME || true
PATH="$(printf '%s' "$PATH" | tr ':' '\n' | grep -v '/mnt/data/Zflip' | grep -v '/.android-sdk' | paste -sd:)"
export PATH

if [[ -d "$SDK_DIR" ]]; then
  printf 'sdk.dir=%s\n' "$SDK_DIR" > "$INSTALLERX_SRC/local.properties"
  if [[ -d "$MIUIX_SRC" ]]; then
    printf 'sdk.dir=%s\n' "$SDK_DIR" > "$MIUIX_SRC/local.properties"
  fi
  echo "[installerx] ANDROID_HOME=$SDK_DIR"
else
  echo "[installerx] WARN: no Android SDK at $SDK_DIR (set ANDROID_HOME)"
fi

# Overlay SDK already has build-tools 36 on /home; do not auto-install into Zflip.
JAVA17="${JAVA17_HOME:-/usr/lib/jvm/java-17-openjdk}"
JDK25="${JDK25_HOME:-$HOME/.gradle/jdks/eclipse_adoptium-25-amd64-linux.2}"
if [[ -x "$JAVA17/bin/java" ]]; then
  export JAVA_HOME="$JAVA17"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
GRADLE_JAVA_PATHS="$JAVA17"
[[ -x "$JDK25/bin/javac" ]] && GRADLE_JAVA_PATHS="$GRADLE_JAVA_PATHS,$JDK25"
[[ -x /usr/lib/jvm/java-21-zulu/bin/java ]] && GRADLE_JAVA_PATHS="$GRADLE_JAVA_PATHS,/usr/lib/jvm/java-21-zulu"

pin_gradle_props() {
  local gp="$1"
  [[ -f "$gp" ]] || return 0
  grep -q 'android.builder.sdkDownload=' "$gp" 2>/dev/null \
    || printf '\nandroid.builder.sdkDownload=false\n' >> "$gp"
  grep -q 'org.gradle.java.installations.auto-download=' "$gp" 2>/dev/null \
    || printf 'org.gradle.java.installations.auto-download=false\n' >> "$gp"
  grep -q 'org.gradle.java.installations.paths=' "$gp" 2>/dev/null \
    || printf 'org.gradle.java.installations.paths=%s\n' "$GRADLE_JAVA_PATHS" >> "$gp"
  # KMP includeBuild cannot use configuration-on-demand.
  sed -i 's/^org.gradle.configureondemand=true/org.gradle.configureondemand=false/' "$gp"
}

pin_gradle_props "$INSTALLERX_SRC/gradle.properties"
[[ -f "$MIUIX_SRC/gradle.properties" ]] && pin_gradle_props "$MIUIX_SRC/gradle.properties"
# miuix defaults to JDK 21; distro zulu-21 is JRE-only. Reuse the already-downloaded JDK 25 toolchain.
if [[ -f "$MIUIX_SRC/build-plugins/src/main/kotlin/BuildConfig.kt" ]]; then
  sed -i 's/const val JDK_VERSION = 21/const val JDK_VERSION = 25/' \
    "$MIUIX_SRC/build-plugins/src/main/kotlin/BuildConfig.kt"
fi

# AGP 9.3.2 ignores build-tools below 36. Overlay SDK installs 36.0.0 on /home.
python3 - "$INSTALLERX_SRC" <<'PY'
from pathlib import Path
import sys
root = Path(sys.argv[1])
bc = root / "build-plugins/src/main/kotlin/BuildConfig.kt"
text = bc.read_text(encoding="utf-8")
if "BUILD_TOOLS_VERSION" not in text:
    text = text.replace(
        "const val JDK_VERSION = 25",
        'const val JDK_VERSION = 25\n    const val BUILD_TOOLS_VERSION = "36.0.0"',
        1,
    )
else:
    text = text.replace('const val BUILD_TOOLS_VERSION = "37.0.0"',
                        'const val BUILD_TOOLS_VERSION = "36.0.0"')
    text = text.replace('const val BUILD_TOOLS_VERSION = "35.0.0"',
                        'const val BUILD_TOOLS_VERSION = "36.0.0"')
bc.write_text(text, encoding="utf-8")
print("[installerx] BUILD_TOOLS_VERSION=36.0.0")
needle = "    compileSdk = BuildConfig.COMPILE_SDK\n"
insert = "    compileSdk = BuildConfig.COMPILE_SDK\n    buildToolsVersion = BuildConfig.BUILD_TOOLS_VERSION\n"
for rel in (
    "build-plugins/src/main/kotlin/installerx.android.application.gradle.kts",
    "build-plugins/src/main/kotlin/installerx.android.library.gradle.kts",
    "build-plugins/src/main/kotlin/installerx.android.test.gradle.kts",
):
    p = root / rel
    t = p.read_text(encoding="utf-8")
    if "buildToolsVersion" not in t and needle in t:
        p.write_text(t.replace(needle, insert, 1), encoding="utf-8")
        print("[installerx] buildToolsVersion ->", rel)
PY

if [[ -f "$MIUIX_SRC/build-plugins/src/main/kotlin/BuildConfig.kt" ]]; then
  sed -i 's/const val BUILD_TOOLS_VERSION = "37.0.0"/const val BUILD_TOOLS_VERSION = "36.0.0"/' \
    "$MIUIX_SRC/build-plugins/src/main/kotlin/BuildConfig.kt"
  sed -i 's/const val BUILD_TOOLS_VERSION = "35.0.0"/const val BUILD_TOOLS_VERSION = "36.0.0"/' \
    "$MIUIX_SRC/build-plugins/src/main/kotlin/BuildConfig.kt"
fi

# Drop miuix baselineprofile (it needs :example:android). Keep pre-generated baseline-prof.txt.
if [[ -f "$MIUIX_SRC/settings.gradle.kts" ]]; then
  sed -i 's|^include(":baselineprofile")|// AuroraOS: libs only include(":baselineprofile")|' \
    "$MIUIX_SRC/settings.gradle.kts"
fi
python3 - "$MIUIX_SRC/miuix-ui/build.gradle.kts" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
if "AuroraOS: skip baselineprofile" in text:
    raise SystemExit(0)
text = text.replace(
    "    alias(libs.plugins.baselineprofile)\n",
    "    // AuroraOS: skip baselineprofile\n",
    1,
)
# Keep convertBaselineProfile task (uses checked-in profiles); drop plugin DSL + project dep.
old_dep = """dependencies {
    baselineProfile(project(":baselineprofile"))
}
"""
if old_dep in text:
    text = text.replace(old_dep, "// AuroraOS: skip baselineprofile\n")
# baselineProfile { filter { ... } } block after kotlin { }
start = text.find("\nbaselineProfile {")
if start != -1:
    # first baselineProfile block only (plugin config), not convert task
    end = text.find("\n}", start)
    # this is a nested block; find matching close
    i = start + 1
    depth = 0
    end = None
    while i < len(text):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                end = i + 1
                break
        i += 1
    if end:
        text = text[:start] + "\n// AuroraOS: skip baselineprofile\n" + text[end:]
p.write_text(text, encoding="utf-8")
print("[installerx] miuix-ui: skipped baselineprofile plugin")
PY

# includeBuild of the full miuix tree would configure example/docs (extra SDK + native).
if [[ -f "$MIUIX_SRC/settings.gradle.kts" ]] \
   && ! grep -q 'AuroraOS: libs only' "$MIUIX_SRC/settings.gradle.kts"; then
  python3 - "$MIUIX_SRC/settings.gradle.kts" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
skip = (
    'include(":baselineprofile")',
    'include(":example:shared")',
    'include(":example:android")',
    'include(":example:desktop")',
    'include(":example:web")',
    'include(":example:macos")',
    'include(":docs:demo")',
    'include(":docs:iconGen")',
)
out = []
for line in text.splitlines(True):
    stripped = line.strip()
    if stripped in skip:
        out.append("// AuroraOS: libs only " + line if not line.lstrip().startswith("//") else line)
    else:
        out.append(line)
p.write_text("".join(out), encoding="utf-8")
print("[installerx] slimmed miuix settings (no example/docs/baselineprofile)")
PY
fi

if [[ -f "$INSTALLERX_SRC/gradle/libs.versions.toml" ]]; then
  # Composite miuix uses AGP 9.3.2; keep InstallerX on the same plugin.
  sed -i 's/^agp = "9\.3\.1"/agp = "9.3.2"/' "$INSTALLERX_SRC/gradle/libs.versions.toml"
  sed -i 's/^apksig = "9\.3\.1"/apksig = "9.3.2"/' "$INSTALLERX_SRC/gradle/libs.versions.toml"
fi

cd "$INSTALLERX_SRC"
if [[ ! -x ./gradlew ]]; then
  echo "[installerx] no gradlew" >&2
  exit 1
fi

./gradlew --stop >/dev/null 2>&1 || true
# Keep upstream applicationId (com.rosan.installer.x.revived) so users can
# sideload official InstallerX-Revived updates over the preinstall.
# --no-configuration-cache: a previous daemon may have baked in another SDK root.
./gradlew --no-configuration-cache --no-daemon \
  -Dorg.gradle.java.home="$JAVA_HOME" \
  :app:assembleUnstableDebug \
  || ./gradlew --no-configuration-cache --no-daemon \
       -Dorg.gradle.java.home="$JAVA_HOME" \
       :app:assembleRelease \
  || true

FOUND="$(find "$INSTALLERX_SRC" -name '*.apk' -path '*/outputs/apk/*' | head -1 || true)"
if [[ -n "$FOUND" ]]; then
  mkdir -p "$(dirname "$OUT_APK")"
  cp -a "$FOUND" "$OUT_APK"
  echo "[installerx] copied $FOUND -> $OUT_APK"
else
  echo "[installerx] WARN: gradle did not produce an APK"
  echo "[installerx] Prefer includeBuild \$HOME/src/miuix (already wired). GitHub Packages PAT is optional:"
  echo "[installerx]   GITHUB_ACTOR=… GITHUB_TOKEN=ghp_… (scope read:packages)"
  echo "[installerx] source patched at $INSTALLERX_SRC — rebuild later and copy to $OUT_APK"
fi
