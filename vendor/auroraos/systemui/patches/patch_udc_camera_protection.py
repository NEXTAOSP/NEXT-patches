#!/usr/bin/env python3
"""AuroraOS: UDC camera black-dot via software overlay (keep landscape gap gone).

Gated by SystemUI bool config_plasmaUdcCameraProtect (default false). Only the
cerro RRO SystemUIResCerro sets it true, so other devices compiling this tree
keep stock HWC camera protection.

Landscape fix stays: empty RectApproximation (no app/status-bar side inset)
in the nubia sm8650 overlay — not in generic SystemUI.

The black camera hole cannot use HWC A8 or DisplayCutoutView sized WRAP_CONTENT with
empty bounding rects (window height 0). Use a MATCH_PARENT RGB overlay (not the
rounded-corners overlay flag). Pin the dot to the *physical UDC* (natural top):
portrait TOP, ROTATION_90 LEFT, 180 BOTTOM, 270 RIGHT.

Show the overlay only while the front camera is in use (showCameraProtection /
hideCameraProtection). Do not create it at SystemUI start.

Face-scanning rim animation stays on FaceScanningOverlay; measure via protectionRect
when cutout bounds are empty (still gated by the bool).
"""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

MARKER = "AuroraOS: UDC software camera protection overlay"
OLD_MARKER = "AuroraOS: UDC camera protection without cutout rect"


def revert_old_display_cutout_view(text: str) -> str:
    old_hack = """            if (shouldDrawCutout(getContext()) && hasCutout()) {
                mBounds.addAll(displayInfo.displayCutout.getBoundingRects());
                localBounds(mBoundingRect);
                updateGravity();
                updateBoundingPath();
                invalidate();
                newVisible = VISIBLE;
            } else if (
                    shouldDrawCutout(getContext())
                            && mPosition == BOUNDS_POSITION_TOP
                            && getContext().getResources().getBoolean(
                                    com.android.systemui.res.R.bool
                                            .config_enableDisplayCutoutProtection)) {
                // AuroraOS: UDC camera protection without cutout rect
                mBounds.clear();
                mBoundingRect.setEmpty();
                cutoutPath.reset();
                updateGravity();
                invalidate();
                newVisible = VISIBLE;
            } else {
                newVisible = GONE;
            }"""
    stock = """            if (shouldDrawCutout(getContext()) && hasCutout()) {
                mBounds.addAll(displayInfo.displayCutout.getBoundingRects());
                localBounds(mBoundingRect);
                updateGravity();
                updateBoundingPath();
                invalidate();
                newVisible = VISIBLE;
            } else {
                newVisible = GONE;
            }"""
    if old_hack in text:
        return text.replace(old_hack, stock, 1)
    return text


def revert_old_on_draw(text: str) -> str:
    old = """        if (displayInfo.displayCutout?.cutoutPath != null) {
            drawCutouts(canvas)
        }
        // AuroraOS: UDC camera protection without cutout rect
        drawCutoutProtection(canvas)"""
    stock = """        drawCutouts(canvas)
        drawCutoutProtection(canvas)"""
    if old in text:
        return text.replace(old, stock, 1)
    return text


UDC_GATE_FN = """    private boolean isPlasmaUdcProtectEnabled() {
        // """ + MARKER + """
        return mContext.getResources().getBoolean(R.bool.config_plasmaUdcCameraProtect);
    }

"""

OVERLAY_IMPL = """    private void ensurePlasmaUdcProtectOverlay() {
        if (!isPlasmaUdcProtectEnabled()) {
            return;
        }
        if (mPlasmaUdcProtectWindow != null) {
            relayoutPlasmaUdcProtect();
            return;
        }
        PlasmaUdcDotView view = new PlasmaUdcDotView(mContext);
        FrameLayout root = new FrameLayout(mContext);
        root.addView(view, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        // Do NOT use rounded-corners overlay flag — that hides RGB fill.
        WindowManager.LayoutParams lp = getWindowLayoutBaseParams(/* excludeFromScreenshots= */ false);
        lp.setTitle("PlasmaUdcCameraProtect");
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        applyPlasmaUdcVisualTopLayout(lp);
        mWindowManager.addView(root, lp);
        mPlasmaUdcProtectWindow = root;
        mPlasmaUdcProtectView = view;
    }

    /**
     * TYPE_NAVIGATION_BAR_PANEL gravity is *logical*. Pin the chip to the UDC
     * (natural top): 0=TOP, 90=LEFT, 180=BOTTOM, 270=RIGHT.
     */
    private void applyPlasmaUdcVisualTopLayout(WindowManager.LayoutParams lp) {
        mContext.getDisplay().getDisplayInfo(mDisplayInfo);
        int rot = mDisplayInfo.rotation;
        int natW = mDisplayInfo.getNaturalWidth();
        if (natW <= 0) {
            natW = 1116;
        }
        float scale = natW / 1116f;
        int r = Math.max(1, Math.round(34f * scale));
        int inset = Math.round(57f * scale);
        int size = r * 2 + 8;
        int edge = Math.max(0, inset - r);
        lp.width = size;
        lp.height = size;
        lp.x = 0;
        lp.y = 0;
        // WM gravity is logical. Natural top (UDC) maps to: 0=TOP, 90=LEFT, 180=BOTTOM, 270=RIGHT.
        // The previous 90=RIGHT / 270=LEFT pair put both landscapes on the USB short edge.
        switch (rot) {
            case Surface.ROTATION_90:
                lp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
                lp.x = edge;
                break;
            case Surface.ROTATION_180:
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.y = edge;
                break;
            case Surface.ROTATION_270:
                lp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
                lp.x = edge;
                break;
            case Surface.ROTATION_0:
            default:
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = edge;
                break;
        }
    }

    private void relayoutPlasmaUdcProtect() {
        if (mPlasmaUdcProtectWindow == null) {
            return;
        }
        WindowManager.LayoutParams lp =
                (WindowManager.LayoutParams) mPlasmaUdcProtectWindow.getLayoutParams();
        applyPlasmaUdcVisualTopLayout(lp);
        mWindowManager.updateViewLayout(mPlasmaUdcProtectWindow, lp);
        mPlasmaUdcProtectView.requestLayout();
        mPlasmaUdcProtectView.invalidate();
    }

    /** Black circle; window gravity already pin it to visual top-center. */
    private static final class PlasmaUdcDotView extends View {
        private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PlasmaUdcDotView(Context context) {
            super(context);
            mDotPaint.setColor(Color.BLACK);
            mDotPaint.setStyle(Paint.Style.FILL);
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int vw = getWidth();
            int vh = getHeight();
            if (vw <= 0 || vh <= 0) {
                return;
            }
            canvas.drawCircle(vw * 0.5f, vh * 0.5f, Math.min(vw, vh) * 0.42f, mDotPaint);
        }
    }

    private void showPlasmaUdcProtect(@NonNull Path protectionPath, @NonNull Rect bounds) {
        ensurePlasmaUdcProtectOverlay();
    }

    private void hidePlasmaUdcProtect() {
        if (mPlasmaUdcProtectWindow == null) {
            return;
        }
        try {
            mWindowManager.removeView(mPlasmaUdcProtectWindow);
        } catch (RuntimeException ignored) {
        }
        mPlasmaUdcProtectWindow = null;
        mPlasmaUdcProtectView = null;
    }

"""


def ensure_udc_imports(text: str) -> str:
    if "import android.view.Surface;" not in text:
        text = text.replace(
            "import android.view.LayoutInflater;\n",
            "import android.view.LayoutInflater;\nimport android.view.Surface;\n",
            1,
        )
    if "import android.graphics.Canvas;" not in text:
        text = text.replace(
            "import android.graphics.Color;\n",
            "import android.graphics.Canvas;\nimport android.graphics.Color;\n",
            1,
        )
    return text


def replace_overlay_impl(text: str) -> str:
    start = text.find("    private void ensurePlasmaUdcProtectOverlay()")
    if start < 0:
        return text
    end = text.find("    protected void showCameraProtection(")
    if end < 0:
        raise SystemExit("[plasma-udc-cam] showCameraProtection missing while replacing overlay")
    return text[:start] + OVERLAY_IMPL + text[end:]


def rewrite_udc_gate(text: str) -> str:
    old_fn = """    @VisibleForTesting
    private boolean isUdcNoBoundingCutout() {
        DisplayCutout dc = mDisplayInfo.displayCutout;
        if (dc == null) {
            return true;
        }
        java.util.List<Rect> rects = dc.getBoundingRects();
        if (rects == null || rects.isEmpty()) {
            return true;
        }
        for (Rect r : rects) {
            if (r != null && !r.isEmpty()) {
                return false;
            }
        }
        return true;
    }

"""
    if old_fn in text:
        text = text.replace(old_fn, UDC_GATE_FN, 1)
    text = text.replace("isUdcNoBoundingCutout()", "isPlasmaUdcProtectEnabled()")
    old_ensure = """    private void ensurePlasmaUdcProtectOverlay() {
        if (mPlasmaUdcProtectWindow != null) {
            relayoutPlasmaUdcProtect();
            return;
        }
"""
    new_ensure = """    private void ensurePlasmaUdcProtectOverlay() {
        if (!isPlasmaUdcProtectEnabled()) {
            return;
        }
        if (mPlasmaUdcProtectWindow != null) {
            relayoutPlasmaUdcProtect();
            return;
        }
"""
    if old_ensure in text:
        text = text.replace(old_ensure, new_ensure, 1)
    return text


def patch_config_xml(path: Path) -> None:
    if not path.is_file():
        raise SystemExit(f"[plasma-udc-cam] SystemUI config.xml missing: {path}")
    text = path.read_text(encoding="utf-8")
    if "config_plasmaUdcCameraProtect" in text:
        print(f"[plasma-udc-cam] config bool already in {path.name}")
        return
    needle = '    <bool name="config_enableDisplayCutoutProtection">false</bool>\n'
    insert = (
        needle
        + """
    <!-- AuroraOS: software UDC front-camera hole. Default off; cerro SystemUIResCerro sets true. -->
    <bool name="config_plasmaUdcCameraProtect">false</bool>
"""
    )
    if needle not in text:
        needle = '    <bool name="config_enableDisplayCutoutProtection">true</bool>\n'
        insert = (
            needle
            + """
    <!-- AuroraOS: software UDC front-camera hole. Default off; cerro SystemUIResCerro sets true. -->
    <bool name="config_plasmaUdcCameraProtect">false</bool>
"""
        )
    if needle not in text:
        raise SystemExit("[plasma-udc-cam] config_enableDisplayCutoutProtection anchor missing")
    path.write_text(text.replace(needle, insert, 1), encoding="utf-8")
    print(f"[plasma-udc-cam] added config_plasmaUdcCameraProtect=false to {path}")


def install_cerro_overlay(source_root: Path) -> None:
    src = Path(__file__).resolve().parents[2] / "device/cerro-opt/overlays/SystemUIResCerro"
    if not src.is_dir():
        raise SystemExit(f"[plasma-udc-cam] overlay template missing: {src}")
    cerro = source_root / "device/nubia/cerro"
    if not cerro.is_dir():
        print("[plasma-udc-cam] skip SystemUIResCerro (no device/nubia/cerro)")
        return
    dst = cerro / "overlay" / "SystemUIResCerro"
    dst.mkdir(parents=True, exist_ok=True)
    (dst / "res" / "values").mkdir(parents=True, exist_ok=True)
    for name in ("Android.bp", "AndroidManifest.xml"):
        shutil.copy2(src / name, dst / name)
    bools_src = (src / "res" / "values" / "bools.xml").read_text(encoding="utf-8")
    bools_dst = dst / "res" / "values" / "bools.xml"
    if bools_dst.is_file():
        text = bools_dst.read_text(encoding="utf-8")
        if 'name="config_plasmaUdcCameraProtect">true' in text:
            print(f"[plasma-udc-cam] overlay bool already true {bools_dst}")
        elif "config_plasmaUdcCameraProtect" in text:
            text = text.replace(
                'name="config_plasmaUdcCameraProtect">false',
                'name="config_plasmaUdcCameraProtect">true',
                1,
            )
            bools_dst.write_text(text, encoding="utf-8")
            print(f"[plasma-udc-cam] overlay bool forced true {bools_dst}")
        else:
            text = text.replace(
                "</resources>",
                '    <bool name="config_plasmaUdcCameraProtect">true</bool>\n</resources>',
                1,
            )
            bools_dst.write_text(text, encoding="utf-8")
            print(f"[plasma-udc-cam] overlay bool merged {bools_dst}")
    else:
        bools_dst.write_text(bools_src, encoding="utf-8")
        print(f"[plasma-udc-cam] -> {dst}")
    mk = cerro / "device.mk"
    if not mk.is_file():
        return
    text = mk.read_text(encoding="utf-8")
    if "SystemUIResCerro" in text:
        return
    old = """PRODUCT_PACKAGES += \\
    SettingsProviderResCerro
"""
    new = """PRODUCT_PACKAGES += \\
    SettingsProviderResCerro \\
    SystemUIResCerro
"""
    if old not in text:
        print(f"[plasma-udc-cam] WARN: device.mk overlay packages anchor missing: {mk}")
        return
    mk.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[plasma-udc-cam] PRODUCT_PACKAGES SystemUIResCerro in {mk}")


def patch_screen_decorations(java: Path) -> None:
    text = java.read_text(encoding="utf-8")
    text = revert_old_display_cutout_view(text)
    text = ensure_udc_imports(text)

    field_anchor = "    ScreenDecorHwcLayer mScreenDecorHwcLayer;\n"
    fields = field_anchor + (
        f"    // {MARKER} (front camera only)\n"
        "    private ViewGroup mPlasmaUdcProtectWindow;\n"
        "    private View mPlasmaUdcProtectView;\n"
    )
    if "mPlasmaUdcProtectWindow" not in text:
        if field_anchor not in text:
            raise SystemExit("[plasma-udc-cam] HWC field anchor missing")
        text = text.replace(field_anchor, fields, 1)
    else:
        text = text.replace(
            "    private DisplayCutoutBaseView mPlasmaUdcProtectView;\n",
            "    private View mPlasmaUdcProtectView;\n",
            1,
        )

    # Field comments already contain MARKER. Only skip first-apply when the
    # overlay methods exist — otherwise fields+call sites land without impl.
    overlay_ready = "private void ensurePlasmaUdcProtectOverlay()" in text
    if overlay_ready:
        text = replace_overlay_impl(text)
        text = text.replace(
            "        ensurePlasmaUdcProtectOverlay(); // AuroraOS: always-on UDC black dot\n",
            "",
        )
        text = text.replace(
            "    // AuroraOS: UDC software camera protection overlay (always-on for debug)\n",
            "    // AuroraOS: UDC software camera protection overlay (front camera only)\n",
        )
        if "relayoutPlasmaUdcProtect(); // AuroraOS: UDC visual-top" not in text:
            text = text.replace(
                """            public void onDisplayChanged(int displayId) {
                mContext.getDisplay().getDisplayInfo(mDisplayInfo);
                final int newRotation = mDisplayInfo.rotation;""",
                """            public void onDisplayChanged(int displayId) {
                mContext.getDisplay().getDisplayInfo(mDisplayInfo);
                relayoutPlasmaUdcProtect(); // AuroraOS: UDC visual-top
                final int newRotation = mDisplayInfo.rotation;""",
                1,
            )
        if "relayoutPlasmaUdcProtect();\n            if (mOverlays != null)" not in text:
            text = text.replace(
                "            setupDecorations();\n            if (mOverlays != null) {",
                "            setupDecorations();\n            relayoutPlasmaUdcProtect();\n"
                "            if (mOverlays != null) {",
                1,
            )
        text = rewrite_udc_gate(text)
        java.write_text(text, encoding="utf-8")
        print("[plasma-udc-cam] ScreenDecorations overlay upgraded (UDC overlay bool)")
        return


    show_old = """    protected void showCameraProtection(@NonNull Path protectionPath, @NonNull Rect bounds) {
        if (mDebug || mFaceScanningFactory.shouldShowFaceScanningAnim()) {
            DisplayCutoutView overlay = (DisplayCutoutView) getOverlayView(
                    mFaceScanningViewId);
            if (overlay != null) {
                mLogger.cameraProtectionBoundsForScanningOverlay(bounds);
                overlay.setProtection(protectionPath, bounds);
                overlay.enableShowProtection(true);
                updateOverlayWindowVisibilityIfViewExists(
                        overlay.findViewById(mFaceScanningViewId));
                // immediately return, bc FaceScanningOverlay also renders the camera
                // protection, so we don't need to show the camera protection in
                // mScreenDecorHwcLayer or mCutoutViews
                return;
            }
        }

        if (mScreenDecorHwcLayer != null) {
            mLogger.hwcLayerCameraProtectionBounds(bounds);
            mScreenDecorHwcLayer.setProtection(protectionPath, bounds);
            mScreenDecorHwcLayer.enableShowProtection(true);
            return;
        }"""

    show_new = (
        UDC_GATE_FN
        + OVERLAY_IMPL
        + f"""    protected void showCameraProtection(@NonNull Path protectionPath, @NonNull Rect bounds) {{
        boolean udc = isPlasmaUdcProtectEnabled(); // {MARKER}
        if (mDebug || mFaceScanningFactory.shouldShowFaceScanningAnim()) {{
            DisplayCutoutView overlay = (DisplayCutoutView) getOverlayView(
                    mFaceScanningViewId);
            if (overlay != null) {{
                mLogger.cameraProtectionBoundsForScanningOverlay(bounds);
                overlay.setProtection(protectionPath, bounds);
                overlay.enableShowProtection(true);
                updateOverlayWindowVisibilityIfViewExists(
                        overlay.findViewById(mFaceScanningViewId));
                if (udc) {{
                    showPlasmaUdcProtect(protectionPath, bounds);
                }}
                if (!udc) {{
                    return;
                }}
            }}
        }}

        if (udc) {{
            showPlasmaUdcProtect(protectionPath, bounds);
            return;
        }}

        if (mScreenDecorHwcLayer != null) {{
            mLogger.hwcLayerCameraProtectionBounds(bounds);
            mScreenDecorHwcLayer.setProtection(protectionPath, bounds);
            mScreenDecorHwcLayer.enableShowProtection(true);
            return;
        }}"""
    )

    if show_old not in text:
        raise SystemExit("[plasma-udc-cam] showCameraProtection anchor missing")
    text = text.replace(show_old, show_new, 1)

    hide_old = """    protected void hideCameraProtection() {
        FaceScanningOverlay faceScanningOverlay ="""
    hide_new = """    protected void hideCameraProtection() {
        hidePlasmaUdcProtect(); // """ + MARKER + """
        FaceScanningOverlay faceScanningOverlay ="""
    if hide_old not in text:
        raise SystemExit("[plasma-udc-cam] hideCameraProtection anchor missing")
    text = text.replace(hide_old, hide_new, 1)

    height_old = """        return rotatedPos == BOUNDS_POSITION_TOP || rotatedPos == BOUNDS_POSITION_BOTTOM
                ? WRAP_CONTENT : MATCH_PARENT;"""
    height_new = f"""        // {MARKER}: face-scanning rim needs height when UDC has no cutout bounds
        if (isPlasmaUdcProtectEnabled()
                && (rotatedPos == BOUNDS_POSITION_TOP || rotatedPos == BOUNDS_POSITION_BOTTOM)) {{
            return MATCH_PARENT;
        }}
        return rotatedPos == BOUNDS_POSITION_TOP || rotatedPos == BOUNDS_POSITION_BOTTOM
                ? WRAP_CONTENT : MATCH_PARENT;"""
    if height_old not in text:
        print("[plasma-udc-cam] WARN: height layout param not patched")
    else:
        text = text.replace(height_old, height_new, 1)

    # Do not create the overlay at boot — only showCameraProtection (front cam).
    text = text.replace(
        """            public void onDisplayChanged(int displayId) {
                mContext.getDisplay().getDisplayInfo(mDisplayInfo);
                final int newRotation = mDisplayInfo.rotation;""",
        """            public void onDisplayChanged(int displayId) {
                mContext.getDisplay().getDisplayInfo(mDisplayInfo);
                relayoutPlasmaUdcProtect(); // AuroraOS: UDC visual-top
                final int newRotation = mDisplayInfo.rotation;""",
        1,
    )
    text = text.replace(
        "            setupDecorations();\n            if (mOverlays != null) {",
        "            setupDecorations();\n            relayoutPlasmaUdcProtect();\n"
        "            if (mOverlays != null) {",
        1,
    )

    java.write_text(text, encoding="utf-8")
    print(f"[plasma-udc-cam] patched {java.name}")


def patch_face_scanning(kt: Path) -> None:
    text = kt.read_text(encoding="utf-8")
    ungated = """            // AuroraOS: UDC software camera protection overlay
            if (!protectionRect.isEmpty) {"""
    gated = """            // AuroraOS: UDC software camera protection overlay
            if (context.resources.getBoolean(R.bool.config_plasmaUdcCameraProtect)
                    && !protectionRect.isEmpty) {"""
    if gated in text:
        print("[plasma-udc-cam] FaceScanningOverlay already gated")
        return
    if ungated in text:
        kt.write_text(text.replace(ungated, gated, 1), encoding="utf-8")
        print(f"[plasma-udc-cam] gated FaceScanningOverlay {kt.name}")
        return
    old = """        if (mBounds.isEmpty()) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }"""
    new = f"""        if (mBounds.isEmpty()) {{
            // {MARKER}
            if (context.resources.getBoolean(R.bool.config_plasmaUdcCameraProtect)
                    && !protectionRect.isEmpty) {{
                val box = RectF(protectionRect)
                if (!rimRect.isEmpty) {{
                    box.union(rimRect)
                }}
                setMeasuredDimension(
                    resolveSizeAndState(box.width().toInt().coerceAtLeast(1), widthMeasureSpec, 0),
                    resolveSizeAndState(box.height().toInt().coerceAtLeast(1), heightMeasureSpec, 0),
                )
                return
            }}
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }}"""
    if old not in text:
        raise SystemExit("[plasma-udc-cam] FaceScanningOverlay.onMeasure anchor missing")
    kt.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[plasma-udc-cam] patched {kt.name}")


def patch_camera_listener(kt: Path) -> None:
    text = kt.read_text(encoding="utf-8")
    if "plasmaUdcProtect" in text and "config_plasmaUdcCameraProtect" in text:
        print("[plasma-udc-cam] CameraAvailabilityListener already gated")
        return
    if "import android.hardware.camera2.CameraCharacteristics" not in text:
        text = text.replace(
            "import android.hardware.camera2.CameraManager",
            "import android.hardware.camera2.CameraCharacteristics\n"
            "import android.hardware.camera2.CameraManager",
            1,
        )
    old_ctor = """class CameraAvailabilityListener(
    private val cameraManager: CameraManager,
    private val cameraProtectionInfoList: List<CameraProtectionInfo>,
    excludedPackages: String,
    private val executor: Executor
)"""
    new_ctor = """class CameraAvailabilityListener(
    private val cameraManager: CameraManager,
    private val cameraProtectionInfoList: List<CameraProtectionInfo>,
    excludedPackages: String,
    private val executor: Executor,
    private val plasmaUdcProtect: Boolean,
)"""
    if old_ctor in text:
        text = text.replace(old_ctor, new_ctor, 1)
    ungated = """                // AuroraOS: UDC software camera protection overlay: UDC / mismatched overlay camera id — still show hole for front cam
                if (protectionInfo == null && cameraProtectionInfoList.isNotEmpty()) {"""
    gated = """                // AuroraOS: UDC software camera protection overlay: UDC / mismatched overlay camera id — still show hole for front cam
                if (plasmaUdcProtect && protectionInfo == null && cameraProtectionInfoList.isNotEmpty()) {"""
    if ungated in text:
        text = text.replace(ungated, gated, 1)
    else:
        old = """                val protectionInfo =
                    cameraProtectionInfoList.firstOrNull {
                        logicalCameraId == it.logicalCameraId &&
                            it.physicalCameraId !in unavailablePhysicalCameras
                    }
                if (protectionInfo != null) {
                    activeProtectionInfo = protectionInfo
                    notifyCameraActive(protectionInfo)
                }"""
        new = f"""                var protectionInfo =
                    cameraProtectionInfoList.firstOrNull {{
                        logicalCameraId == it.logicalCameraId &&
                            it.physicalCameraId !in unavailablePhysicalCameras
                    }}
                // {MARKER}: UDC / mismatched overlay camera id — still show hole for front cam
                if (plasmaUdcProtect && protectionInfo == null && cameraProtectionInfoList.isNotEmpty()) {{
                    try {{
                        val facing =
                            cameraManager
                                .getCameraCharacteristics(logicalCameraId)
                                .get(CameraCharacteristics.LENS_FACING)
                        if (facing == CameraCharacteristics.LENS_FACING_FRONT) {{
                            protectionInfo = cameraProtectionInfoList.first()
                        }}
                    }} catch (_: Exception) {{}}
                }}
                if (protectionInfo != null) {{
                    activeProtectionInfo = protectionInfo
                    notifyCameraActive(protectionInfo)
                }}"""
        if old not in text:
            raise SystemExit("[plasma-udc-cam] CameraAvailabilityListener.onCameraOpened missing")
        text = text.replace(old, new, 1)
    old_build = """            return CameraAvailabilityListener(manager, cameraProtectionInfoList, excluded, executor)"""
    new_build = """            val plasmaUdcProtect = res.getBoolean(R.bool.config_plasmaUdcCameraProtect)
            return CameraAvailabilityListener(
                manager, cameraProtectionInfoList, excluded, executor, plasmaUdcProtect
            )"""
    if old_build in text:
        text = text.replace(old_build, new_build, 1)
    elif "R.bool.config_plasmaUdcCameraProtect" not in text:
        raise SystemExit("[plasma-udc-cam] CameraAvailabilityListener.Factory.build anchor missing")
    kt.write_text(text, encoding="utf-8")
    print(f"[plasma-udc-cam] patched {kt.name}")


def patch_base_view(kt: Path) -> None:
    text = revert_old_on_draw(kt.read_text(encoding="utf-8"))
    kt.write_text(text, encoding="utf-8")
    print(f"[plasma-udc-cam] DisplayCutoutBaseView onDraw restored")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    root = Path(sys.argv[1])
    sysui = root / "frameworks/base/packages/SystemUI"
    patch_config_xml(sysui / "res/values/config.xml")
    src = sysui / "src/com/android/systemui"
    patch_base_view(src / "DisplayCutoutBaseView.kt")
    patch_screen_decorations(src / "ScreenDecorations.java")
    patch_face_scanning(src / "FaceScanningOverlay.kt")
    patch_camera_listener(src / "CameraAvailabilityListener.kt")
    install_cerro_overlay(root)


if __name__ == "__main__":
    main()
