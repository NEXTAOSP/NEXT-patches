#!/usr/bin/env python3
"""Host math unit tests and patch replay idempotency tests for OLED Burn-In Care."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent
APPLY = ROOT / "scripts/apply-uwu-oled-burnin-care.py"
MATH_KT = (
    ROOT
    / "source/frameworks/base/packages/SystemUI/src/com/android/systemui/aurora/burnincare/OledStressMath.kt"
)
KOTLINC = ROOT / "source/external/kotlinc/bin/kotlinc"

TEST_HARNESS_KT = r'''
import com.android.systemui.aurora.burnincare.OledStressMath
import kotlin.math.abs

private fun assertTrue(cond: Boolean, msg: String) {
    if (!cond) throw AssertionError("FAILED: $msg")
}

fun main() {
    // 1. Blue subpixel accumulates 1.5x faster than red/green at equal brightness.
    run {
        val stress = FloatArray(OledStressMath.ARRAY_SIZE)
        val white = IntArray(OledStressMath.GRID_W * OledStressMath.GRID_H) { 0xFFFFFFFF.toInt() }
        OledStressMath.accumulateFrame(
            stress, white, OledStressMath.GRID_W, OledStressMath.GRID_H, 1.0f, 10.0f
        )
        val r = stress[0]
        val g = stress[1]
        val b = stress[2]
        assertTrue(abs(r - 10.0f) < 1e-3f, "expected R~10 got $r")
        assertTrue(abs(g - 10.0f) < 1e-3f, "expected G~10 got $g")
        assertTrue(abs(b - 15.0f) < 1e-3f, "expected B~15 got $b")
        // Uniform panel must skip compensation (returns null).
        val compUniform = OledStressMath.generateCompensationArgb(stress)
        assertTrue(compUniform == null, "uniform panel must return null compensation")
    }

    // 2. Static bright status bar hotspot vs dark body -> inverse compensation is dark at top, bright at body.
    run {
        val stress = FloatArray(OledStressMath.ARRAY_SIZE)
        val w = OledStressMath.GRID_W
        val h = OledStressMath.GRID_H
        val frame = IntArray(w * h) { idx ->
            val y = idx / w
            if (y < 12) 0xFFFFFFFF.toInt() else 0xFF202020.toInt()
        }
        repeat(10) {
            OledStressMath.accumulateFrame(stress, frame, w, h, 0.8f, 30.0f)
        }
        val before = OledStressMath.computeStats(stress)
        assertTrue(before.maxSpread > 0.5f, "expected large spread, got ${before.maxSpread}")

        val comp = OledStressMath.generateCompensationArgb(stress)
        assertTrue(comp != null, "non-uniform panel must generate compensation map")
        comp!!

        val topPixel = comp[2 * w + w / 2]
        val midPixel = comp[(h / 2) * w + w / 2]
        val topLuma = ((topPixel ushr 16) and 0xFF) + ((topPixel ushr 8) and 0xFF) + (topPixel and 0xFF)
        val midLuma = ((midPixel ushr 16) and 0xFF) + ((midPixel ushr 8) and 0xFF) + (midPixel and 0xFF)
        assertTrue(topLuma < 40, "hotspot top should be dark in inverse map, got sum=$topLuma")
        assertTrue(midLuma > 600, "less-worn body should be bright in inverse map, got sum=$midLuma")

        // 3. Closed-loop compensation feedback narrows spread without overshooting.
        OledStressMath.applyCompensationFeedback(stress, comp, 0.4f, 300.0f)
        val after = OledStressMath.computeStats(stress)
        assertTrue(
            after.maxSpread < before.maxSpread,
            "spread should decrease after feedback: before=${before.maxSpread} after=${after.maxSpread}"
        )

        // 4. Preview grid dimensions and hot/cold zone ordering.
        val preview = OledStressMath.encodePreviewGrid(stress)
        assertTrue(preview.size == OledStressMath.PREVIEW_BYTES, "preview size=${preview.size}")
        val topPreviewHeat = preview[(0 * OledStressMath.PREVIEW_W + 9) * 3 + 2].toInt() and 0xFF
        val midPreviewHeat = preview[(20 * OledStressMath.PREVIEW_W + 9) * 3 + 2].toInt() and 0xFF
        assertTrue(
            topPreviewHeat > midPreviewHeat,
            "preview hotspot top ($topPreviewHeat) should exceed mid ($midPreviewHeat)"
        )

        // 5. Binary serialize / deserialize lossless roundtrip + CRC corruption detection.
        val blob = OledStressMath.serialize(stress, dayKey = 20500L, todayRunSec = 300, totalSamples = 10L)
        val restored = OledStressMath.deserialize(blob)
        assertTrue(restored != null, "valid blob must deserialize")
        assertTrue(restored!!.dayKey == 20500L, "dayKey mismatch")
        assertTrue(restored.todayRunSec == 300, "todayRunSec mismatch")
        assertTrue(restored.totalSamples == 10L, "totalSamples mismatch")
        assertTrue(abs(restored.stress[0] - stress[0]) < 1e-6f, "stress[0] mismatch")

        val corrupted = blob.copyOf()
        corrupted[100] = (corrupted[100].toInt() xor 0xFF).toByte()
        assertTrue(OledStressMath.deserialize(corrupted) == null, "corrupted blob must fail CRC")
    }

    println("OledStressMathTest: all assertions passed")
}
'''


def run_apply(action: str) -> str:
    proc = subprocess.run(
        [sys.executable, str(APPLY), action],
        cwd=ROOT,
        capture_output=True,
        text=True,
        check=True,
    )
    return proc.stdout + proc.stderr


def run_math_tests() -> None:
    kotlinc = KOTLINC if KOTLINC.is_file() else Path(shutil.which("kotlinc") or "")
    if not kotlinc.is_file():
        raise SystemExit("kotlinc not found in source/external/kotlinc or PATH")
    java = shutil.which("java")
    if not java:
        raise SystemExit("java not found in PATH")

    with tempfile.TemporaryDirectory(prefix="oled-burnin-math-") as tmp:
        tmp_dir = Path(tmp)
        harness = tmp_dir / "OledStressMathTest.kt"
        harness.write_text(TEST_HARNESS_KT, encoding="utf-8")
        jar = tmp_dir / "oled_math_test.jar"
        subprocess.run(
            [str(kotlinc), str(MATH_KT), str(harness), "-include-runtime", "-d", str(jar)],
            check=True,
        )
        subprocess.run([java, "-jar", str(jar)], check=True)


def run_replay_tests() -> None:
    out = run_apply("check")
    if "applied" not in out and "ready" not in out:
        raise SystemExit(f"unexpected check output:\n{out}")
    if "ready" in out:
        run_apply("apply")
    run_apply("check")
    run_apply("revert")
    out = run_apply("check")
    if "ready" not in out or "applied" in out:
        raise SystemExit(f"expected ready after revert:\n{out}")
    run_apply("apply")
    out = run_apply("check")
    if "applied" not in out or "ready" in out:
        raise SystemExit(f"expected applied after apply:\n{out}")
    out = run_apply("apply")
    if "0 repositories changed" not in out:
        raise SystemExit(f"expected idempotent apply:\n{out}")
    print("test-uwu-oled-burnin-care replay: ok")


def main() -> None:
    run_math_tests()
    run_replay_tests()
    print("test-uwu-oled-burnin-care: ALL PASSED")


if __name__ == "__main__":
    main()
