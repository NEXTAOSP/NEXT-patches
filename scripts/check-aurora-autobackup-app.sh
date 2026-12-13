#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Fast host-side check for the AuroraBackup app: aapt2 resource link, Kotlin
# compile and D8 dexing. It does not replace the Soong/ROM build.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP="$ROOT/vendor/auroraos/autobackup/app"
WORK="${WORK:-$ROOT/.work/autobackup-app-check}"
JAVA_HOME="${JAVA_HOME:-$ROOT/source/prebuilts/jdk/jdk21/linux-x86}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
AAPT2="$ROOT/source/prebuilts/sdk/tools/linux/bin/aapt2"
D8_JAR="$ROOT/source/prebuilts/r8/r8.jar"
ANDROID_JAR="$ROOT/source/prebuilts/sdk/current/public/android.jar"
KOTLINC="$ROOT/source/external/kotlinc/bin/kotlinc"
KOTLIN_STDLIB="$ROOT/source/external/kotlinc/lib/kotlin-stdlib.jar"

for tool in "$AAPT2" "$D8_JAR" "$ANDROID_JAR" "$KOTLINC" "$KOTLIN_STDLIB"; do
    [[ -e "$tool" ]] || { echo "missing $tool" >&2; exit 1; }
done

rm -rf "$WORK"
mkdir -p "$WORK/compiled" "$WORK/gen" "$WORK/classes" "$WORK/dex"

"$AAPT2" compile --dir "$APP/res" -o "$WORK/compiled.zip"
"$AAPT2" link -o "$WORK/base.apk" -I "$ANDROID_JAR" --manifest "$APP/AndroidManifest.xml" \
    --java "$WORK/gen" --min-sdk-version 33 --target-sdk-version 35 --version-code 1 --version-name 1.0.0 \
    "$WORK/compiled.zip"

javac -source 17 -target 17 -cp "$ANDROID_JAR" -d "$WORK/classes" $(find "$WORK/gen" -name '*.java')
"$KOTLINC" -jvm-target 17 -classpath "$ANDROID_JAR:$WORK/classes" -d "$WORK/classes" \
    $(find "$APP/src/main/kotlin" -name '*.kt')

mapfile -t CLASSES < <(find "$WORK/classes" -name '*.class')
java -cp "$D8_JAR" com.android.tools.r8.D8 --lib "$ANDROID_JAR" --min-api 33 \
    --output "$WORK/dex" "${CLASSES[@]}" "$KOTLIN_STDLIB"

cp "$WORK/base.apk" "$WORK/aurora-backup-unsigned.apk"
(cd "$WORK" && zip -q -j aurora-backup-unsigned.apk dex/classes.dex)
"$AAPT2" dump badging "$WORK/aurora-backup-unsigned.apk" | head -12

echo "PASS: resources, Kotlin and dex compiled ($(find "$WORK/classes" -name '*.class' | wc -l) classes)"
echo "APK (unsigned, inspection only): $WORK/aurora-backup-unsigned.apk"
