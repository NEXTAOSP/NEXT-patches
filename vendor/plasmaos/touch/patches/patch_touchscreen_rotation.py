#!/usr/bin/env python3
"""Restart Goodix touch stack after unlock (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: unlock touch recovery"
SERVICE = Path(
    "device/nubia/sm8650-common/TouchscreenRotation/src/org/lineageos/touchscreenrotation/RotationService.kt"
)


def patch_rotation_service(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "fun scheduleTouchRecovery" in text:
        print(f"[artistos-touch] {path} already patched")
        return

    imports = """\
import android.os.Handler
import android.os.Looper
"""
    if "import android.os.Handler" not in text:
        text = text.replace("import android.os.IBinder\n", "import android.os.IBinder\n" + imports)

    receiver_field = """\
    private lateinit var unlockReceiver: BroadcastReceiver
    private val recoveryHandler = Handler(Looper.getMainLooper())
    private val recoveryRunnable = Runnable { performTouchRecovery("delayed") }

"""
    text = text.replace(
        "    private var rotation = 0\n\n    override fun onCreate()",
        "    private var rotation = 0\n\n" + receiver_field + "    override fun onCreate()",
        1,
    )

    register_block = """\
        val unlockFilter = IntentFilter(Intent.ACTION_USER_PRESENT)
        unlockReceiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (Intent.ACTION_USER_PRESENT == intent.action) {
                        scheduleTouchRecovery("user_present")
                    }
                }
            }
        registerReceiver(unlockReceiver, unlockFilter)

        writeRotation(getRotation(this))
        rotation = getRotation(this)
"""
    text = text.replace(
        "        registerReceiver(rotationReceiver, filter)\n    }\n",
        "        registerReceiver(rotationReceiver, filter)\n\n" + register_block + "    }\n",
        1,
    )

    destroy_patch = """\
        if (::unlockReceiver.isInitialized) {
            unregisterReceiver(unlockReceiver)
        }
        recoveryHandler.removeCallbacks(recoveryRunnable)
"""
    text = text.replace(
        "    override fun onDestroy() {\n        unregisterReceiver(rotationReceiver)\n",
        "    override fun onDestroy() {\n        unregisterReceiver(rotationReceiver)\n" + destroy_patch,
        1,
    )

    methods = """

    // """ + MARKER + """
    private fun scheduleTouchRecovery(reason: String) {
        Log.i(TAG, "Scheduling touch recovery ($reason)")
        recoveryHandler.removeCallbacks(recoveryRunnable)
        recoveryHandler.postDelayed(recoveryRunnable, 300)
    }

    private fun performTouchRecovery(reason: String) {
        Log.i(TAG, "Touch recovery ($reason)")
        val currentRotation = getRotation(this)
        rotation = currentRotation
        writeRotation(currentRotation)
        toggleRateBoost()
        restartTouchHal()
    }

    private fun toggleRateBoost() {
        try {
            FileWriter(RATE_BOOST_PATH).use { writer -> writer.write("0") }
            recoveryHandler.postDelayed({
                try {
                    FileWriter(RATE_BOOST_PATH).use { writer -> writer.write("1") }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to re-enable $RATE_BOOST_PATH", e)
                }
            }, 50)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to toggle $RATE_BOOST_PATH", e)
        }
    }

    private fun restartTouchHal() {
        try {
            Runtime.getRuntime()
                .exec(arrayOf("setprop", "ctl.restart", "vendor.touch-hal"))
                .waitFor()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to restart vendor.touch-hal", e)
        }
    }
"""
    text = text.replace(
        "    companion object {\n        private const val TAG = \"RotationService\"\n"
        "        private const val ROTATION_PATH = \"/sys/devices/platform/goodix_ts.0/rotation\"\n",
        methods
        + "\n    companion object {\n        private const val TAG = \"RotationService\"\n"
        "        private const val ROTATION_PATH = \"/sys/devices/platform/goodix_ts.0/rotation\"\n"
        "        private const val RATE_BOOST_PATH = \"/sys/devices/platform/goodix_ts.0/rate_boost\"\n",
        1,
    )

    path.write_text(text, encoding="utf-8")
    print(f"[artistos-touch] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    path = source / SERVICE
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    patch_rotation_service(path)


if __name__ == "__main__":
    main()
