#!/usr/bin/env python3
"""Host-side unit tests and patch replay check for Aurora Display Optics."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
MATH_SRC = ROOT / "source/frameworks/base/services/core/java/com/android/server/display/color/AuroraDisplayOpticsMath.java"

JAVA_TEST = r"""
import com.android.server.display.color.AuroraDisplayOpticsMath;
import com.android.server.display.color.AuroraDisplayOpticsMath.BrightnessCurve;
import com.android.server.display.color.AuroraDisplayOpticsMath.RefreshProfile;
import java.util.Arrays;
import java.util.List;

public class AuroraDisplayOpticsMathTest {
    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertNear(float actual, float expected, float eps, String msg) {
        if (Math.abs(actual - expected) > eps) {
            throw new AssertionError("FAIL: " + msg + " expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Pseudo-DC backlight clamping
        assertNear(AuroraDisplayOpticsMath.computePseudoDcBacklight(0.10f, 0.35f), 0.35f, 1e-4f,
                "backlight below threshold must clamp to threshold");
        assertNear(AuroraDisplayOpticsMath.computePseudoDcBacklight(0.35f, 0.35f), 0.35f, 1e-4f,
                "backlight at threshold stays at threshold");
        assertNear(AuroraDisplayOpticsMath.computePseudoDcBacklight(0.75f, 0.35f), 0.75f, 1e-4f,
                "backlight above threshold passes through");
        assertNear(AuroraDisplayOpticsMath.computePseudoDcBacklight(-1.0f, 0.35f), -1.0f, 1e-4f,
                "off backlight passes through untouched");

        // 2. Pseudo-DC CTM scale continuity & monotonicity
        assertNear(AuroraDisplayOpticsMath.computePseudoDcScale(0.35f, 0.35f, 1.2f, 0.12f, true),
                1.0f, 1e-4f, "scale continuous at threshold");
        assertNear(AuroraDisplayOpticsMath.computePseudoDcScale(0.80f, 0.35f, 1.2f, 0.12f, true),
                1.0f, 1e-4f, "scale is 1.0 above threshold");
        float prev = 0.0f;
        for (int i = 1; i <= 35; i++) {
            float s = AuroraDisplayOpticsMath.computePseudoDcScale(i / 100f, 0.35f, 1.2f, 0.12f, true);
            assertTrue(s >= 0.12f && s <= 1.0f, "scale within [minScale, 1.0]");
            assertTrue(s >= prev, "scale monotonically increases with brightness");
            prev = s;
        }
        assertNear(prev, 1.0f, 1e-4f, "scale reaches 1.0 at threshold");

        // 3. Ultra Dim curve & anti-blackout floor
        assertNear(AuroraDisplayOpticsMath.computeExtraDimScale(0, 3), 1.0f, 1e-4f, "0% intensity -> 1.0");
        float ed50 = AuroraDisplayOpticsMath.computeExtraDimScale(50, 3);
        float ed95 = AuroraDisplayOpticsMath.computeExtraDimScale(95, 3);
        float ed100 = AuroraDisplayOpticsMath.computeExtraDimScale(100, 3);
        assertTrue(ed50 < 0.40f && ed50 > 0.20f, "50% intensity smooth perceptual dim");
        assertTrue(ed95 < ed50 && ed95 >= 0.03f, "95% darker than 50% and >= floor");
        assertNear(ed100, 0.03f, 1e-4f, "100% never goes below safety floor");

        // 4. Fritsch-Carlson Monotone Cubic Hermite Spline (PCHIP)
        float[] xs = new float[] {0.0f, 0.15f, 0.35f, 0.65f, 1.0f};
        float[] ys = new float[] {0.88f, 0.93f, 0.97f, 1.00f, 1.00f};
        for (int i = 0; i < xs.length; i++) {
            assertNear(AuroraDisplayOpticsMath.evaluateMonotoneCubicSpline(xs, ys, xs[i]),
                    ys[i], 1e-5f, "spline must interpolate knot " + i);
        }
        float lastVal = ys[0];
        for (int i = 0; i <= 100; i++) {
            float v = AuroraDisplayOpticsMath.evaluateMonotoneCubicSpline(xs, ys, i / 100f);
            assertTrue(v >= 0.88f - 1e-5f && v <= 1.00f + 1e-5f, "PCHIP must never overshoot bounds");
            assertTrue(v >= lastVal - 1e-5f, "PCHIP must remain monotone on monotone knots");
            lastVal = v;
        }

        // 5. Refresh-rate profile interpolation
        List<RefreshProfile> profiles = Arrays.asList(
                new RefreshProfile(60, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f),
                new RefreshProfile(120, 1.0f, 0.92f, 1.0f, 10.0f, -10.0f, 0.90f));
        RefreshProfile mid = AuroraDisplayOpticsMath.interpolateRefreshProfile(profiles, 90.0f);
        assertNear(mid.g, 0.96f, 1e-4f, "90Hz G midpoint");
        assertNear(mid.cctShift, 5.0f, 1e-4f, "90Hz CCT midpoint");
        assertNear(mid.tintShift, -5.0f, 1e-4f, "90Hz tint midpoint");
        assertNear(mid.saturation, 0.95f, 1e-4f, "90Hz saturation midpoint");

        // 6. 4x4 calibration matrix
        assertTrue(AuroraDisplayOpticsMath.buildCalibrationMatrix(1f, 1f, 1f, 0f, 0f, 1f) == null,
                "neutral calibration returns null matrix");
        float[] m = AuroraDisplayOpticsMath.buildCalibrationMatrix(1.0f, 0.90f, 0.95f, 10f, -8f, 1.1f);
        assertTrue(m != null && m.length == 16, "non-neutral calibration returns 4x4 matrix");
        assertNear(m[15], 1.0f, 1e-5f, "alpha diagonal must be 1.0");
        // Verify white (1,1,1) output never clips > 1.0
        float outR = m[0] + m[4] + m[8];
        float outG = m[1] + m[5] + m[9];
        float outB = m[2] + m[6] + m[10];
        assertTrue(outR <= 1.001f && outG <= 1.001f && outB <= 1.001f, "no highlight clipping");
        assertTrue(outG < outR, "anti-green + G<1 reduces green relative to red");

        // 7. Serialization round-trip & malformed input resilience
        BrightnessCurve c = new BrightnessCurve(xs, new float[]{1,1,1,1,1}, ys, new float[]{0.95f,0.97f,0.99f,1,1});
        BrightnessCurve parsed = AuroraDisplayOpticsMath.parseBrightnessCurve(
                AuroraDisplayOpticsMath.serializeBrightnessCurve(c));
        assertNear(parsed.g[0], 0.88f, 1e-3f, "curve serialization round-trip");
        assertTrue(AuroraDisplayOpticsMath.parseBrightnessCurve("corrupt|data").isNeutral(),
                "malformed curve falls back to neutral");

        String profStr = AuroraDisplayOpticsMath.serializeRefreshProfiles(profiles);
        List<RefreshProfile> parsedProfs = AuroraDisplayOpticsMath.parseRefreshProfiles(profStr);
        assertTrue(parsedProfs.size() == 2 && parsedProfs.get(1).hz == 120,
                "refresh profile serialization round-trip");
        assertNear(parsedProfs.get(1).tintShift, -10.0f, 1e-2f, "refresh profile tint round-trip");

        // 8. Pseudo-DC high threshold (100%) + depth-blended color compensation matrix
        assertNear(AuroraDisplayOpticsMath.computePseudoDcBacklight(0.20f, 1.00f), 1.00f, 1e-4f,
                "100% threshold clamps hardware backlight to 1.0");
        float[] dcColMat = AuroraDisplayOpticsMath.buildPseudoDcMatrix(
                0.25f, 1.0f, 0.90f, 0.95f, 5.0f, -8.0f, 1.05f, true);
        assertTrue(dcColMat != null && dcColMat.length == 16, "DC color matrix generated");
        float dcOutR = dcColMat[0] + dcColMat[4] + dcColMat[8];
        float dcOutG = dcColMat[1] + dcColMat[5] + dcColMat[9];
        assertTrue(dcOutG < dcOutR && dcOutR <= 0.251f, "DC color matrix scales luminance & trims green");
        assertTrue(AuroraDisplayOpticsMath.buildPseudoDcMatrix(
                1.0f, 1.0f, 0.85f, 0.90f, 10.0f, -10.0f, 1.1f, true) == null,
                "DC color matrix returns null when dcScale == 1.0");

        // 9. Scientific Weber-Fechner log-luminance brightness curve fitting
        List<AuroraDisplayOpticsMath.BrightnessSample> samples = Arrays.asList(
                new AuroraDisplayOpticsMath.BrightnessSample(0.05f, 1.0f, 0.86f, 0.96f),
                new AuroraDisplayOpticsMath.BrightnessSample(0.35f, 1.0f, 0.96f, 0.99f));
        BrightnessCurve fitted = AuroraDisplayOpticsMath.fitScientificBrightnessCurve(samples);
        assertTrue(fitted.g[0] <= 0.88f, "low-brightness fitted green reflects 5% sample");
        assertTrue(fitted.g[2] > fitted.g[0] && fitted.g[2] < 1.0f, "mid-brightness smoothly interpolated");
        assertNear(fitted.g[4], 1.0f, 1e-3f, "high-brightness anchored to neutral 1.0");

        System.out.println("AuroraDisplayOpticsMathTest: ALL PASSED");
    }
}
"""


def main():
    with tempfile.TemporaryDirectory(prefix="aurora-optics-test-") as td:
        tmp = Path(td)
        test_file = tmp / "AuroraDisplayOpticsMathTest.java"
        test_file.write_text(JAVA_TEST, encoding="utf-8")
        subprocess.run(
            ["javac", "-d", str(tmp), str(MATH_SRC), str(test_file)],
            check=True,
        )
        subprocess.run(
            ["java", "-cp", str(tmp), "AuroraDisplayOpticsMathTest"],
            check=True,
        )

    subprocess.run(
        ["python3", str(ROOT / "scripts/apply-uwu-display-optics.py"), "check"],
        check=True,
    )
    print("Patch replay check: PASSED")


if __name__ == "__main__":
    main()
