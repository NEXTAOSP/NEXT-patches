#!/usr/bin/env python3
"""Verify Aurora Alive patches, AOD brightness math JVM tests, and AOSP typecheck."""
import json
from pathlib import Path
import shlex
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
SERIES = ROOT / "patches/uwu/alive-wallpaper"

AOD_BRIGHTNESS_TEST_JAVA = """\
package com.android.systemui.doze;

public final class AuroraAodBrightnessMathTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void approx(float actual, float expected, float eps, String msg) {
        if (!Float.isFinite(actual) || Math.abs(actual - expected) > eps) {
            throw new AssertionError(msg + ": expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        testClamps();
        testSanitizeNaNAndInfinity();
        testCurveInterpolationEdgeCases();
        testNitsToNormalizedEdgeCases();
        testNormalToActiveAndRestingBrightness();
        testLerpSafety();
        testRampDuration();
        System.out.println("PASS: AuroraAodBrightnessMath JVM safety & accuracy (7 suites)");
    }

    private static void testClamps() {
        check(AuroraAodBrightnessMath.clampDimPercent(-50) == 10, "dim clamp negative");
        check(AuroraAodBrightnessMath.clampDimPercent(0) == 10, "dim clamp zero");
        check(AuroraAodBrightnessMath.clampDimPercent(33) == 33, "dim default 33");
        check(AuroraAodBrightnessMath.clampDimPercent(80) == 80, "dim max 80");
        check(AuroraAodBrightnessMath.clampDimPercent(500) == 80, "dim clamp over");

        check(AuroraAodBrightnessMath.clampTimeoutSec(-5) == 3, "timeout clamp negative");
        check(AuroraAodBrightnessMath.clampTimeoutSec(0) == 3, "timeout clamp zero");
        check(AuroraAodBrightnessMath.clampTimeoutSec(10) == 10, "timeout default 10");
        check(AuroraAodBrightnessMath.clampTimeoutSec(60) == 60, "timeout max 60");
        check(AuroraAodBrightnessMath.clampTimeoutSec(999) == 60, "timeout clamp over");
    }

    private static void testSanitizeNaNAndInfinity() {
        approx(AuroraAodBrightnessMath.sanitizeBrightness(Float.NaN, 0.3f), 0.3f, 1e-6f, "NaN uses fallback");
        approx(AuroraAodBrightnessMath.sanitizeBrightness(Float.POSITIVE_INFINITY, 0.3f), 0.3f, 1e-6f, "+Inf uses fallback");
        approx(AuroraAodBrightnessMath.sanitizeBrightness(Float.NEGATIVE_INFINITY, 0.3f), 0.3f, 1e-6f, "-Inf uses fallback");
        approx(AuroraAodBrightnessMath.sanitizeBrightness(Float.NaN, Float.NaN), 0.25f, 1e-6f, "NaN fallback sanitized");
        approx(AuroraAodBrightnessMath.sanitizeBrightness(-0.5f, 0.3f), 0.0f, 1e-6f, "clamp min");
        approx(AuroraAodBrightnessMath.sanitizeBrightness(2.5f, 0.3f), 1.0f, 1e-6f, "clamp max");
    }

    private static void testCurveInterpolationEdgeCases() {
        float[] lux = {0f, 10f, 100f, 1000f};
        float[] nits = {5f, 50f, 200f, 800f};

        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(Float.NaN, lux, nits)), "NaN lux -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(Float.POSITIVE_INFINITY, lux, nits)), "+Inf lux -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(Float.NEGATIVE_INFINITY, lux, nits)), "-Inf lux -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(10f, null, nits)), "null lux array -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(10f, new float[0], new float[0])), "empty array -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(10f, new float[]{0f}, nits)), "mismatched array -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.interpolateCurveNits(10f, new float[]{0f, Float.NaN}, new float[]{5f, 50f})), "NaN in curve -> NaN");

        approx(AuroraAodBrightnessMath.interpolateCurveNits(-5f, lux, nits), 5f, 1e-5f, "negative lux clamps to first");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(0f, lux, nits), 5f, 1e-5f, "zero lux");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(5f, lux, nits), 27.5f, 1e-5f, "midpoint lux");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(1e7f, lux, nits), 800f, 1e-5f, "extreme lux clamps to last");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(5f, new float[]{10f, 10f}, new float[]{20f, 40f}), 20f, 1e-5f, "duplicate lux no div-by-zero");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(5f, new float[]{20f, 10f}, new float[]{40f, 20f}), 40f, 1e-5f, "non-monotonic lux safe");
        approx(AuroraAodBrightnessMath.interpolateCurveNits(50f, new float[]{10f}, new float[]{42f}), 42f, 1e-5f, "single point safe");
    }

    private static void testNitsToNormalizedEdgeCases() {
        check(Float.isNaN(AuroraAodBrightnessMath.nitsToNormalizedBrightness(50f, 0f, 500f)), "minNits=0 -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.nitsToNormalizedBrightness(50f, 500f, 500f)), "max==min -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.nitsToNormalizedBrightness(50f, 500f, 100f)), "max<min -> NaN");
        check(Float.isNaN(AuroraAodBrightnessMath.nitsToNormalizedBrightness(Float.NaN, 5f, 500f)), "NaN nits -> NaN");
        approx(AuroraAodBrightnessMath.nitsToNormalizedBrightness(5f, 5f, 500f), 0.02f, 1e-5f, "min nits -> 0.02");
        approx(AuroraAodBrightnessMath.nitsToNormalizedBrightness(50f, 5f, 500f), 0.51f, 1e-4f, "geometric mid nits -> 0.51");
        approx(AuroraAodBrightnessMath.nitsToNormalizedBrightness(500f, 5f, 500f), 1.0f, 1e-5f, "max nits -> 1.0");
    }

    private static void testNormalToActiveAndRestingBrightness() {
        float[] lux = {0f, 100f, 10000f};
        float[] nits = {5f, 100f, 1000f};
        float normInvalid = AuroraAodBrightnessMath.computeNormalDesktopBrightness(Float.NaN, lux, nits, 0.48f);
        approx(normInvalid, 0.48f, 1e-5f, "NaN lux falls back safely to desktop brightness");

        float aodOneThird = AuroraAodBrightnessMath.computeActiveAodBrightness(0.60f, 33);
        approx(aodOneThird, 0.198f, 1e-4f, "33% of 0.60 ~= 1/3 brightness");

        float lowClamp = AuroraAodBrightnessMath.computeActiveAodBrightness(0.01f, 10);
        check(lowClamp >= AuroraAodBrightnessMath.MIN_AOD_BRIGHTNESS && Float.isFinite(lowClamp), "min AOD clamp");

        float rest = AuroraAodBrightnessMath.computeRestingAodBrightness(aodOneThird, 0.2f);
        check(rest <= aodOneThird && rest >= AuroraAodBrightnessMath.MIN_AOD_BRIGHTNESS && Float.isFinite(rest),
                "resting brightness bounded by [MIN, active]");

        float restNaN = AuroraAodBrightnessMath.computeRestingAodBrightness(Float.NaN, Float.NaN);
        check(Float.isFinite(restNaN) && restNaN >= AuroraAodBrightnessMath.MIN_AOD_BRIGHTNESS, "resting NaN safe");
    }

    private static void testRampDuration() {
        long defaultDrop = AuroraAodBrightnessMath.rampDurationMs(1.0f, 0.33f);
        check(defaultDrop >= 1000 && defaultDrop <= 1300, "1.0 -> 0.33 ramps over ~1.1s, got " + defaultDrop);

        long fullDrop = AuroraAodBrightnessMath.rampDurationMs(1.0f, 0.0f);
        check(fullDrop >= 1500 && fullDrop <= AuroraAodBrightnessMath.MAX_DIM_RAMP_MS, "full drop bounded, got " + fullDrop);

        check(AuroraAodBrightnessMath.rampDurationMs(0.5f, 0.5f) == AuroraAodBrightnessMath.MIN_DIM_RAMP_MS, "no change -> min duration");
        check(AuroraAodBrightnessMath.rampDurationMs(1.0f, 0.999f) == AuroraAodBrightnessMath.MIN_DIM_RAMP_MS, "tiny change -> min duration");
        check(AuroraAodBrightnessMath.rampDurationMs(0.2f, 0.01f) == AuroraAodBrightnessMath.MIN_DIM_RAMP_MS, "small drop -> min duration");

        long nanSafe = AuroraAodBrightnessMath.rampDurationMs(Float.NaN, Float.NaN);
        check(nanSafe == AuroraAodBrightnessMath.MIN_DIM_RAMP_MS, "NaN both -> min duration");

        long infSafe = AuroraAodBrightnessMath.rampDurationMs(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
        check(infSafe >= AuroraAodBrightnessMath.MIN_DIM_RAMP_MS
                && infSafe <= AuroraAodBrightnessMath.MAX_DIM_RAMP_MS, "infinite input stays bounded, got " + infSafe);

        float[] samples = {0f, 0.01f, 0.33f, 0.6f, 1f};
        for (float a : samples) {
            for (float b : samples) {
                long ms = AuroraAodBrightnessMath.rampDurationMs(a, b);
                check(ms >= AuroraAodBrightnessMath.MIN_DIM_RAMP_MS
                        && ms <= AuroraAodBrightnessMath.MAX_DIM_RAMP_MS,
                        "duration always bounded for " + a + " -> " + b + ": " + ms);
            }
        }
    }

    private static void testLerpSafety() {
        approx(AuroraAodBrightnessMath.lerpBrightness(0.6f, 0.2f, 0.5f), 0.4f, 1e-5f, "midpoint lerp");
        approx(AuroraAodBrightnessMath.lerpBrightness(0.6f, 0.2f, Float.NaN), 0.2f, 1e-5f, "NaN fraction -> target");
        approx(AuroraAodBrightnessMath.lerpBrightness(0.6f, 0.2f, -3f), 0.6f, 1e-5f, "negative fraction clamped to 0");
        approx(AuroraAodBrightnessMath.lerpBrightness(0.6f, 0.2f, 3f), 0.2f, 1e-5f, "over-1 fraction clamped to 1");
        check(Float.isFinite(AuroraAodBrightnessMath.lerpBrightness(Float.NaN, Float.POSITIVE_INFINITY, 0.4f)), "non-finite endpoints safe");
    }
}
"""


def test_patch_replay():
    projects = json.loads((SERIES / "series.json").read_text())["projects"]
    (ROOT / ".work").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="alive-replay-", dir=ROOT / ".work") as temporary:
        tree = Path(temporary)
        for project in projects:
            original = SOURCE / project["path"]
            repo = tree / project["path"]
            repo.mkdir(parents=True)
            subprocess.run(["git", "init", "-q", str(repo)], check=True)
            objects = subprocess.check_output(
                ["git", "-C", str(original), "rev-parse", "--git-path", "objects"], text=True
            ).strip()
            objects_path = Path(objects)
            if not objects_path.is_absolute():
                objects_path = (original / objects_path).resolve()
            (repo / ".git/objects/info/alternates").write_text(str(objects_path) + "\n")
            (repo / ".git/HEAD").write_text(project["revision"] + "\n")
            subprocess.run(["git", "-C", str(repo), "read-tree", "HEAD"], check=True)
            stats = subprocess.check_output(
                ["git", "apply", "--numstat", "-z", str(SERIES / project["patch"])]
            )
            paths = [entry.split(b"\t", 2)[2] for entry in stats.split(b"\0") if entry]
            existing = [
                path for path in paths
                if subprocess.run(
                    ["git", "-C", str(repo), "cat-file", "-e", "HEAD:" + path.decode()],
                    stderr=subprocess.DEVNULL,
                ).returncode == 0
            ]
            subprocess.run(
                ["git", "-C", str(repo), "checkout-index", "--stdin", "-z"],
                input=b"\0".join(existing) + b"\0",
                check=True,
            )

        def run(action: str, *extra: str, success: bool = True):
            res = subprocess.run(
                [
                    "python3",
                    str(ROOT / "scripts/apply-uwu-alive-wallpaper.py"),
                    action,
                    "--source-dir",
                    str(tree),
                    *extra,
                ],
                capture_output=True,
                text=True,
            )
            assert (res.returncode == 0) == success, res.stdout + res.stderr

        conflict = tree / "packages/apps/Settings/res/values/aurora_alive_wallpaper.xml"
        conflict.parent.mkdir(parents=True, exist_ok=True)
        conflict.write_text("user work\n")
        run("apply", success=False)
        assert conflict.read_text() == "user work\n"
        conflict.unlink()

        sentinel = tree / "frameworks/base/unrelated-user-work.txt"
        sentinel.write_text("keep me\n")
        run("check")
        run("apply")
        run("apply")
        run("check", "--require-applied")
        run("revert")
        run("revert")
        run("check")
        assert sentinel.read_text() == "keep me\n"
        sentinel.unlink()
        for project in projects:
            repo = tree / project["path"]
            status = subprocess.check_output(
                ["git", "-C", str(repo), "status", "--porcelain", "--untracked-files=all"],
                text=True,
            )
            dirty = [
                line for line in status.splitlines()
                if not line.startswith(" D ")
            ]
            assert not dirty, f"{project['path']} dirty after revert: {dirty}"

        (tree / "frameworks/base/.git/HEAD").write_text("0" * 40 + "\n")
        run("apply", success=False)
    print("PASS: patch replay, idempotence, conflict preflight, clean revert, baseline check")


def test_resources_consistency():
    en_root = ET.parse(SOURCE / "packages/apps/Settings/res/values/aurora_alive_wallpaper.xml").getroot()
    zh_root = ET.parse(SOURCE / "packages/apps/Settings/res/values-zh-rCN/aurora_alive_wallpaper.xml").getroot()

    def keys_of(name):
        root = ET.parse(SOURCE / "packages/apps/Settings/res/xml" / name).getroot()
        return {el.attrib.get("{http://schemas.android.com/apk/res/android}key") for el in root.iter()}

    assert "aurora_alive_settings_entry" in keys_of("display_settings.xml")
    page = keys_of("aurora_alive_settings.xml")
    assert "aurora_alive_wallpaper_style" not in page, "Legacy style pref should be removed from active XML"
    for required in (
        "aurora_alive_aod_wallpaper",
        "aurora_aod_auto_brightness",
        "aurora_aod_dim_percent",
        "aurora_aod_active_timeout_sec",
        "aurora_aod_lift_to_show",
        "aurora_alive_notification_effects",
        "aurora_alive_openalive_studio",
        "aurora_alive_flyme_library",
        "aurora_alive_flyme_editor",
        "aurora_alive_vivo_library",
        "aurora_alive_xiaomi_library",
        "aurora_alive_xiaomi_desktop",
    ):
        assert required in page, f"Missing preference key in aurora_alive_settings.xml: {required}"
    for root in (en_root, zh_root):
        names = {el.attrib.get("name") for el in root.findall("string")}
        assert {
            "aurora_alive_settings_title",
            "aurora_alive_aod_wallpaper_title",
            "aurora_aod_auto_brightness_title",
            "aurora_aod_dim_percent_title",
            "aurora_aod_active_timeout_title",
            "aurora_aod_lift_to_show_title",
            "aurora_alive_xiaomi_desktop_summary",
        } <= names
    print("PASS: EN/ZH AOD & OpenAlive strings and Settings preference keys verified")


def run_jvm_and_aosp_typecheck():
    jdk = SOURCE / "prebuilts/jdk/jdk25/linux-x86/bin"
    intermediates = Path("out/soong/.intermediates")
    systemui = intermediates / "frameworks/base/packages/SystemUI/SystemUI-core/android_common"
    services = intermediates / "frameworks/base/services/core/services.core.unboosted/android_common"
    settings = intermediates / "packages/apps/Settings/Settings-core/android_common"

    with tempfile.TemporaryDirectory(prefix="alive-compile-") as tmp:
        out = Path(tmp)
        test_src_dir = out / "testsrc/com/android/systemui/doze"
        test_src_dir.mkdir(parents=True)
        test_file = test_src_dir / "AuroraAodBrightnessMathTest.java"
        test_file.write_text(AOD_BRIGHTNESS_TEST_JAVA)

        doze_src = SOURCE / "frameworks/base/packages/SystemUI/src/com/android/systemui/doze"
        wp_src = SOURCE / "frameworks/base/packages/SystemUI/src/com/android/systemui/wallpapers"

        def classpath(module: Path, rsp: Path) -> str:
            args = shlex.split((SOURCE / rsp).read_text())
            paths = args[args.index("-classpath") + 1].split(":")
            paths += [
                str(p) for p in (SOURCE / module / "javac").glob("*.jar") if ".tmp" not in p.name
            ]
            paths += [str(p) for p in (SOURCE / module / "kotlin").glob("*.jar")]
            paths.insert(0, str(aosp_classes))
            return ":".join(p for p in paths if Path(p).is_absolute() or (SOURCE / p).exists())

        aosp_classes = out / "aosp"
        aosp_classes.mkdir()
        ui_cp = classpath(systemui, systemui / "javac/SystemUI-core.jar.classpath")
        settings_cp = classpath(settings, settings / "javac/Settings-core.jar0.classpath")

        # 1. Compile AuroraAodBrightnessMath (with Android classpath for LiftRegistry inner class)
        #    and run AuroraAodBrightnessMathTest on host JVM (inner class stays lazy).
        subprocess.run(
            [
                str(jdk / "javac"),
                "-J-Xmx2g",
                "-proc:none",
                "-cp",
                ui_cp,
                "-d",
                str(aosp_classes),
                str(doze_src / "AuroraAodBrightnessMath.java"),
                str(test_file),
            ],
            cwd=SOURCE,
            check=True,
        )
        subprocess.run(
            [
                str(jdk / "java"),
                "-cp",
                str(aosp_classes),
                "com.android.systemui.doze.AuroraAodBrightnessMathTest",
            ],
            check=True,
        )

        # 2. AOSP kotlinc + javac typecheck of SystemUI & services
        subprocess.run(
            [
                str(jdk / "java"),
                "-Xmx2g",
                "-cp",
                str(SOURCE / "external/kotlinc/lib/*"),
                "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                "-no-stdlib",
                "-no-reflect",
                "-jvm-target",
                "21",
                "-classpath",
                ui_cp,
                "-d",
                str(aosp_classes),
                str(wp_src / "AuroraAliveScene.kt"),
                str(wp_src / "data/repository/WallpaperRepository.kt"),
                str(wp_src.parent / "keyguard/domain/interactor/WindowManagerLockscreenVisibilityInteractor.kt"),
            ],
            cwd=SOURCE,
            check=True,
        )
        subprocess.run(
            [
                str(jdk / "javac"),
                "-J-Xmx2g",
                "-proc:none",
                "-cp",
                ui_cp,
                "-d",
                str(aosp_classes),
                str(doze_src / "AuroraAodBrightnessMath.java"),
                str(doze_src / "DozeScreenBrightness.java"),
                str(doze_src / "DozeSensors.java"),
                str(doze_src / "DozeTriggers.java"),
                str(wp_src / "AuroraAliveSystemBridge.java"),
            ],
            cwd=SOURCE,
            check=True,
        )

        # 3. Synthesize minimal R stub for Settings controllers
        r_stub = out / "rstub/com/android/settings/R.java"
        r_stub.parent.mkdir(parents=True)
        r_stub.write_text(
            "package com.android.settings;\n"
            "public final class R {\n"
            "  public static final class string {\n"
            "    public static final int menu_key_display = 1;\n"
            "    public static final int aurora_alive_aod_wallpaper_summary = 2;\n"
            "    public static final int aurora_alive_aod_wallpaper_needs_aod = 3;\n"
            "    public static final int aurora_aod_dim_percent_summary = 4;\n"
            "    public static final int aurora_aod_dim_percent_disabled = 5;\n"
            "    public static final int aurora_aod_active_timeout_value = 6;\n"
            "  }\n"
            "}\n"
        )
        r_classes = out / "rclasses"
        r_classes.mkdir()
        subprocess.run([str(jdk / "javac"), "-d", str(r_classes), str(r_stub)], check=True)

        settings_disp = SOURCE / "packages/apps/Settings/src/com/android/settings/display"
        subprocess.run(
            [
                str(jdk / "javac"),
                "-J-Xmx2g",
                "-proc:none",
                "-cp",
                f"{r_classes}:{settings_cp}",
                "-d",
                str(aosp_classes),
                str(settings_disp / "AuroraAliveSettingsObserver.java"),
                str(settings_disp / "AuroraAliveAodWallpaperPreferenceController.java"),
                str(settings_disp / "AuroraAodAutoBrightnessPreferenceController.java"),
                str(settings_disp / "AuroraAodDimPercentPreferenceController.java"),
                str(settings_disp / "AuroraAodActiveTimeoutPreferenceController.java"),
                str(settings_disp / "AuroraAodLiftToShowPreferenceController.java"),
            ],
            cwd=SOURCE,
            check=True,
        )

        services_cp = ":".join(
            [
                *((SOURCE / services / "turbine/classpath.rsp").read_text().split()),
                str(services / "turbine-combined/services.core.unboosted.jar"),
                "out/soong/.intermediates/libcore/core-libart/android_common_apex31/javac/core-libart.jar",
                ui_cp,
            ]
        )
        services_args = out / "services.args"
        services_args.write_text(
            "\n".join(
                [
                    "-proc:none",
                    "-cp",
                    services_cp,
                    "-d",
                    str(aosp_classes),
                    str(
                        SOURCE
                        / "frameworks/base/services/core/java/com/android/server/wallpaper/WallpaperManagerService.java"
                    ),
                ]
            )
        )
        subprocess.run(
            [str(jdk / "javac"), "-J-Xmx2g", f"@{services_args}"], cwd=SOURCE, check=True
        )

        res_out = out / "res"
        res_out.mkdir()
        aapt2 = SOURCE / "out/host/linux-x86/bin/aapt2"
        for rel in (
            "values/aurora_alive_wallpaper.xml",
            "values-zh-rCN/aurora_alive_wallpaper.xml",
            "xml/aurora_alive_settings.xml",
            "xml/display_settings.xml",
        ):
            subprocess.run(
                [
                    str(aapt2),
                    "compile",
                    "-o",
                    str(res_out),
                    str(SOURCE / "packages/apps/Settings/res" / rel),
                ],
                check=True,
            )
    print("PASS: AOSP javac, kotlinc, and aapt2 resource compilation succeeded")


if __name__ == "__main__":
    test_patch_replay()
    test_resources_consistency()
    run_jvm_and_aosp_typecheck()
