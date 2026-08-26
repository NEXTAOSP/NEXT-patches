#!/usr/bin/env python3
"""Apply AviumUI bottom-corner swipe gesture framework hooks (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SNIPPETS = ROOT / "snippets"
MARKER = "PlasmaOS: Avium bottom-corner swipe"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium] patched {path}")


def insert_once(text: str, anchor: str, insertion: str, label: str) -> str:
    if MARKER in text or label in text:
        return text
    if anchor not in text:
        raise SystemExit(f"{label}: anchor not found")
    return text.replace(anchor, insertion + anchor, 1)


def patch_input_h(source: Path) -> None:
    path = source / "frameworks/native/include/input/Input.h"
    text = read(path)
    if "POLICY_FLAG_SYSTEM_GESTURE_DOWN" in text:
        print(f"[artistos-avium] {path} already has gesture policy flags")
        return
    anchor = "    POLICY_FLAG_PASS_TO_USER = 0x40000000,"
    block = """\
    // PlasmaOS: Avium bottom-corner swipe gesture flags
    POLICY_FLAG_SYSTEM_GESTURE_DOWN = 0x100,
    POLICY_FLAG_SYSTEM_GESTURE_MOVE = 0x200,
    POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED = 0x400,
    POLICY_FLAG_SYSTEM_GESTURE_RESET = 0x800,
    POLICY_FLAG_SYSTEM_GESTURE_CANCELED = 0x1000,

"""
    write(path, insert_once(text, anchor, block, str(path)))


def patch_dispatcher_policy_iface(source: Path) -> None:
    path = source / (
        "frameworks/native/services/inputflinger/dispatcher/include/"
        "InputDispatcherPolicyInterface.h"
    )
    text = read(path)
    if "interceptMotionBeforeQueueingExt" in text:
        print(f"[artistos-avium] {path} already patched")
        return
    anchor = (
        "    virtual void interceptMotionBeforeQueueing(ui::LogicalDisplayId displayId,"
        " uint32_t source,\n"
        "                                               int32_t action, nsecs_t when,\n"
        "                                               uint32_t& policyFlags) = 0;\n"
    )
    block = anchor + "\n    virtual void interceptMotionBeforeQueueingExt(\n            const MotionEvent& motionEvent, uint32_t& policyFlags) = 0;\n"
    write(path, text.replace(anchor, block, 1))


def patch_dispatcher_h(source: Path) -> None:
    path = source / "frameworks/native/services/inputflinger/dispatcher/InputDispatcher.h"
    text = read(path)
    if "mBlockNextSystemGesture" in text:
        print(f"[artistos-avium] {path} already patched")
        return
    anchor = "    bool mDispatchFrozen GUARDED_BY(mLock);\n"
    block = (
        "    bool mDispatchFrozen GUARDED_BY(mLock);\n"
        "    bool mBlockNextSystemGesture GUARDED_BY(mLock);\n"
        "    nsecs_t mSystemGestureDownTime GUARDED_BY(mLock);\n"
    )
    write(path, text.replace(anchor, block, 1))


def patch_dispatcher_cpp(source: Path) -> None:
    path = source / "frameworks/native/services/inputflinger/dispatcher/InputDispatcher.cpp"
    text = read(path)

    if "mBlockNextSystemGesture" not in text:
        text = text.replace(
            "        mDispatchFrozen(false),\n",
            "        mDispatchFrozen(false),\n"
            "        mBlockNextSystemGesture(false),\n"
            "        mSystemGestureDownTime(0),\n",
            1,
        )

    if "POLICY_FLAG_SYSTEM_GESTURE_DOWN" not in text:
        anchor = (
            "    } else if (!mDispatchEnabled) {\n"
            "        dropReason = DropReason::DISABLED;\n"
            "    }\n"
        )
        block = anchor + (
            "\n    bool isSystemGesture = mPendingEvent->policyFlags &\n"
            "            (POLICY_FLAG_SYSTEM_GESTURE_DOWN |\n"
            "            POLICY_FLAG_SYSTEM_GESTURE_MOVE |\n"
            "            POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED |\n"
            "            POLICY_FLAG_SYSTEM_GESTURE_RESET);\n"
            "    if (isSystemGesture && mBlockNextSystemGesture) {\n"
            "        dropReason = DropReason::POLICY;\n"
            "        mBlockNextSystemGesture = false;\n"
            "    }\n"
        )
        text = text.replace(anchor, block, 1)

    if "interceptMotionBeforeQueueingExt" not in text:
        anchor = (
            "    android::base::Timer t;\n"
            "    mPolicy.interceptMotionBeforeQueueing(args.displayId, args.source, args.action,"
            " args.eventTime,\n"
            "                                          policyFlags);\n"
            "    if (t.duration() > SLOW_INTERCEPTION_THRESHOLD) {\n"
        )
        ext_block = (
            "    ui::Transform displayTransform;\n"
            "    mLock.lock();\n"
            "    displayTransform = mWindowInfos.getDisplayTransform(args.displayId);\n"
            "    mLock.unlock();\n"
            "\n"
            "    MotionEvent extEvent;\n"
            "    extEvent.initialize(args.id, args.deviceId, args.source, args.displayId,"
            " INVALID_HMAC,\n"
            "                        args.action, args.actionButton,"
            " ftl::Flags<MotionFlag>(args.flags),\n"
            "                        AMOTION_EVENT_EDGE_FLAG_NONE, args.metaState,"
            " args.buttonState,\n"
            "                        args.classification, displayTransform, args.xPrecision,\n"
            "                        args.yPrecision, args.xCursorPosition, args.yCursorPosition,\n"
            "                        displayTransform, args.downTime, args.eventTime,\n"
            "                        args.getPointerCount(), args.pointerProperties.data(),\n"
            "                        args.pointerCoords.data());\n"
            "\n"
            "    android::base::Timer t;\n"
            "    mPolicy.interceptMotionBeforeQueueing(args.displayId, args.source, args.action,"
            " args.eventTime,\n"
            "                                          policyFlags);\n"
            "    mPolicy.interceptMotionBeforeQueueingExt(extEvent, policyFlags);\n"
            "    if (t.duration() > SLOW_INTERCEPTION_THRESHOLD) {\n"
        )
        text = text.replace(anchor, ext_block, 1)

        # gesture flag handling + needWakeFromSystemGesture
        text = text.replace(
            "    bool needWake = false;\n"
            "    { // acquire lock\n"
            "        mLock.lock();\n"
            "        if (!(policyFlags & POLICY_FLAG_PASS_TO_USER)) {\n",
            "    bool needWake = false;\n"
            "    bool needWakeFromSystemGesture = false;\n"
            "    { // acquire lock\n"
            "        mLock.lock();\n"
            "        if (!(policyFlags & POLICY_FLAG_PASS_TO_USER)) {\n",
            1,
        )
        anchor2 = (
            "            if (mTouchStates.hasTouchingOrHoveringPointers(args.displayId, args.deviceId)) {\n"
            "                policyFlags |= POLICY_FLAG_PASS_TO_USER;\n"
            "            }\n"
            "        }\n"
            "\n"
            "        if (shouldSendMotionToInputFilterLocked(args)) {\n"
        )
        gesture_handle = (
            "            if (mTouchStates.hasTouchingOrHoveringPointers(args.displayId, args.deviceId)) {\n"
            "                policyFlags |= POLICY_FLAG_PASS_TO_USER;\n"
            "            }\n"
            "        }\n"
            "\n"
            "        if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_DOWN) {\n"
            "            mBlockNextSystemGesture = true;\n"
            "            mSystemGestureDownTime = args.eventTime;\n"
            "        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE) {\n"
            "            if (args.eventTime - mSystemGestureDownTime < 300 * 1000000LL) {\n"
            "                mLock.unlock();\n"
            "                return;\n"
            "            }\n"
            "            if (mBlockNextSystemGesture) {\n"
            "                mBlockNextSystemGesture = false;\n"
            "                needWakeFromSystemGesture = true;\n"
            "            }\n"
            "        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED) {\n"
            "            mLock.unlock();\n"
            "            return;\n"
            "        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_RESET) {\n"
            "            mBlockNextSystemGesture = true;\n"
            "            needWakeFromSystemGesture = true;\n"
            "        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_CANCELED) {\n"
            "            mBlockNextSystemGesture = false;\n"
            "            needWakeFromSystemGesture = true;\n"
            "        }\n"
            "\n"
            "        if (shouldSendMotionToInputFilterLocked(args)) {\n"
        )
        text = text.replace(anchor2, gesture_handle, 1)
        motion_wake = (
            "        needWake = enqueueInboundEventLocked(std::move(newEntry));\n"
            "        mLock.unlock();\n"
            "    } // release lock\n\n"
            "    if (needWake || needWakeFromSystemGesture) {\n"
            "        mLooper->wake();\n"
            "    }\n"
            "}\n\n"
            "void InputDispatcher::notifySensor(const NotifySensorArgs& args) {\n"
        )
        text = text.replace(
            "        needWake = enqueueInboundEventLocked(std::move(newEntry));\n"
            "        mLock.unlock();\n"
            "    } // release lock\n\n"
            "    if (needWake) {\n"
            "        mLooper->wake();\n"
            "    }\n"
            "}\n\n"
            "void InputDispatcher::notifySensor(const NotifySensorArgs& args) {\n",
            motion_wake,
            1,
        )

        # injection path
        inj_anchor = (
            "                mPolicy.interceptMotionBeforeQueueing(displayId, motionEvent.getSource(),\n"
            "                                                      motionEvent.getAction(), eventTime,\n"
            "                                                      /*byref*/ policyFlags);\n"
            "                if (t.duration() > SLOW_INTERCEPTION_THRESHOLD) {\n"
        )
        inj_block = (
            "                MotionEvent extEvent;\n"
            "                extEvent.copyFrom(&motionEvent, true);\n"
            "                mPolicy.interceptMotionBeforeQueueing(displayId, motionEvent.getSource(),\n"
            "                                                      motionEvent.getAction(), eventTime,\n"
            "                                                      /*byref*/ policyFlags);\n"
            "                mPolicy.interceptMotionBeforeQueueingExt(extEvent, /*byref*/ policyFlags);\n"
            "                if (t.duration() > SLOW_INTERCEPTION_THRESHOLD) {\n"
        )
        text = text.replace(inj_anchor, inj_block, 1)

    write(path, text)


def patch_wmp(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/policy/WindowManagerPolicy.java"
    text = read(path)
    if "SYSTEM_GESTURE_NONE" in text:
        print(f"[artistos-avium] {path} already patched")
        return
    if "import android.view.MotionEvent;" not in text:
        text = text.replace(
            "import android.view.animation.Animation;\n",
            "import android.view.animation.Animation;\nimport android.view.MotionEvent;\n",
            1,
        )
    anchor = "    int COLOR_FADE_LAYER = 0x40000001;\n"
    block = anchor + (
        "\n    // PlasmaOS: Avium bottom-corner swipe\n"
        "    int SYSTEM_GESTURE_NONE = 0x01;\n"
        "    int SYSTEM_GESTURE_DOWN = 0x02;\n"
        "    int SYSTEM_GESTURE_MOVE = 0x04;\n"
        "    int SYSTEM_GESTURE_MOVE_TRIGGERED = 0x08;\n"
        "    int SYSTEM_GESTURE_RESET = 0x10;\n"
        "    int SYSTEM_GESTURE_CANCELED = 0x20;\n"
    )
    text = text.replace(anchor, block, 1)
    anchor2 = "    boolean isGlobalKey(int keyCode);\n}"
    block2 = (
        "    boolean isGlobalKey(int keyCode);\n\n"
        "    // PlasmaOS: Avium bottom-corner swipe\n"
        "    default void notifySystemGestureState(boolean down) {}\n\n"
        "    default int interceptMotionBeforeQueueing(MotionEvent event) {\n"
        "        return SYSTEM_GESTURE_NONE;\n"
        "    }\n}"
    )
    text = text.replace(anchor2, block2, 1)
    write(path, text)


def patch_pwm(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java"
    text = read(path)
    fields = read(SNIPPETS / "pwm_gesture_fields.java")
    methods = read(SNIPPETS / "pwm_gesture_methods.java")

    if "TAG_GESTURE = \"AviumGesture\"" not in text:
        anchor = "    private static final String ACTION_TORCH_OFF =\n"
        text = text.replace(anchor, fields + "\n" + anchor, 1)

    if "interceptMotionBeforeQueueing(MotionEvent event)" not in text:
        for imp in (
            "import android.graphics.Point;\n",
            "import android.graphics.PointF;\n",
            "import android.view.MotionEvent;\n",
        ):
            if imp.split()[1].rstrip(";") not in text:
                line_end = text.find("\n", text.rfind("import "))
                text = text[: line_end + 1] + imp + text[line_end + 1 :]
        anchor = "    @Override\n    public void onSystemUiStarted() {\n"
        text = text.replace(anchor, methods + "\n" + anchor, 1)

    if "mDisplayManager.registerDisplayListener(mAviumGestureDisplayListener" not in text:
        anchor = "        mKeyguardDelegate.onSystemReady();\n"
        insert = (
            "        mKeyguardDelegate.onSystemReady();\n"
            "        updateGestureParams();\n"
            "        mDisplayManager.registerDisplayListener(mAviumGestureDisplayListener, mHandler);\n"
        )
        text = text.replace(anchor, insert, 1)

    write(path, text)


def patch_ims_callback(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/InputManagerCallback.java"
    text = read(path)
    if "interceptMotionBeforeQueueing(MotionEvent event)" in text:
        print(f"[artistos-avium] {path} already patched")
        return
    if "import android.view.MotionEvent;" not in text:
        text = text.replace(
            "import android.view.WindowManagerPolicyConstants;\n",
            "import android.view.WindowManagerPolicyConstants;\nimport android.view.MotionEvent;\n",
            1,
        )
    anchor = "    void dump(PrintWriter pw, String prefix) {\n"
    block = (
        "    // PlasmaOS: Avium bottom-corner swipe\n"
        "    @Override\n"
        "    public void notifySystemGestureState(boolean down) {\n"
        "        mService.mPolicy.notifySystemGestureState(down);\n"
        "    }\n\n"
        "    @Override\n"
        "    public int interceptMotionBeforeQueueing(MotionEvent event) {\n"
        "        return mService.mPolicy.interceptMotionBeforeQueueing(event);\n"
        "    }\n\n"
        "    void dump(PrintWriter pw, String prefix) {\n"
    )
    write(path, text.replace(anchor, block, 1))


def patch_ims(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/input/InputManagerService.java"
    text = read(path)
    if "private int interceptMotionBeforeQueueing(MotionEvent event)" in text:
        print(f"[artistos-avium] {path} already patched")
        return

    if "import android.view.MotionEvent;" not in text:
        text = text.replace(
            "import android.view.KeyEvent;\n",
            "import android.view.KeyEvent;\nimport android.view.MotionEvent;\n",
            1,
        )

    iface_anchor = (
        "        int interceptMotionBeforeQueueingNonInteractive(int displayId, int source, int action,\n"
        "                long whenNanos, int policyFlags);\n"
    )
    iface_block = (
        "        // PlasmaOS: Avium bottom-corner swipe\n"
        "        void notifySystemGestureState(boolean down);\n\n"
        "        int interceptMotionBeforeQueueing(MotionEvent event);\n\n"
        + iface_anchor
    )
    text = text.replace(iface_anchor, iface_block, 1)

    method_anchor = "    private int interceptMotionBeforeQueueingNonInteractive(int displayId,\n"
    method_block = (
        "    // PlasmaOS: Avium bottom-corner swipe\n"
        "    private void notifySystemGestureState(boolean down) {\n"
        "        mWindowManagerCallbacks.notifySystemGestureState(down);\n"
        "    }\n\n"
        "    private int interceptMotionBeforeQueueing(MotionEvent event) {\n"
        "        return mWindowManagerCallbacks.interceptMotionBeforeQueueing(event);\n"
        "    }\n\n"
        + method_anchor
    )
    write(path, text.replace(method_anchor, method_block, 1))


def patch_ims_jni(source: Path) -> None:
    path = source / "frameworks/base/services/core/jni/com_android_server_input_InputManagerService.cpp"
    text = read(path)

    if "interceptMotionBeforeQueueingExt" not in text:
        text = text.replace(
            "    jmethodID interceptKeyBeforeQueueing;\n"
            "    jmethodID interceptMotionBeforeQueueingNonInteractive;\n",
            "    jmethodID interceptKeyBeforeQueueing;\n"
            "    jmethodID interceptMotionBeforeQueueing;\n"
            "    jmethodID interceptMotionBeforeQueueingNonInteractive;\n",
            1,
        )
        text = text.replace(
            "    void setKeyRemapping(const std::map<int32_t, int32_t>& keyRemapping);\n"
            "\n"
            "    /* --- InputReaderPolicyInterface implementation --- */\n",
            "    void setKeyRemapping(const std::map<int32_t, int32_t>& keyRemapping);\n"
            "\n"
            "    // PlasmaOS: Avium bottom-corner swipe\n"
            "    void interceptMotionBeforeQueueingExt(const MotionEvent& motionEvent,\n"
            "                                          uint32_t& policyFlags) override;\n"
            "\n"
            "    /* --- InputReaderPolicyInterface implementation --- */\n",
            1,
        )
        insert_after = "    handleInterceptActions(wmActions, when, /*byref*/ policyFlags);\n}\n\n"
        ext_fn = insert_after + (
            "// PlasmaOS: Avium bottom-corner swipe\n"
            "void NativeInputManager::interceptMotionBeforeQueueingExt(const MotionEvent& motionEvent,\n"
            "        uint32_t& policyFlags) {\n"
            "    ATRACE_CALL();\n"
            "    JNIEnv* env = jniEnv();\n"
            "    ScopedLocalFrame localFrame(env);\n"
            "    ScopedLocalRef<jobject> motionEventObj = android_view_MotionEvent_obtainAsCopy(env, motionEvent);\n"
            "    if (!motionEventObj.get()) {\n"
            "        ALOGE(\"Failed to obtain motion event object for interceptMotionBeforeQueueingExt.\");\n"
            "        return;\n"
            "    }\n"
            "    const jint wmActions = env->CallIntMethod(mServiceObj,\n"
            "            gServiceClassInfo.interceptMotionBeforeQueueing, motionEventObj.get());\n"
            "    android_view_MotionEvent_recycle(env, motionEventObj.get());\n"
            "    if (checkAndClearExceptionFromCallback(env, \"interceptMotionBeforeQueueing\")) {\n"
            "        return;\n"
            "    }\n"
            "    if ((wmActions & 0x02) != 0) {\n"
            "        policyFlags |= POLICY_FLAG_SYSTEM_GESTURE_DOWN;\n"
            "    } else if ((wmActions & 0x04) != 0) {\n"
            "        policyFlags |= POLICY_FLAG_SYSTEM_GESTURE_MOVE;\n"
            "    } else if ((wmActions & 0x08) != 0) {\n"
            "        policyFlags |= POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED;\n"
            "    } else if ((wmActions & 0x10) != 0) {\n"
            "        policyFlags |= POLICY_FLAG_SYSTEM_GESTURE_RESET;\n"
            "    } else if ((wmActions & 0x20) != 0) {\n"
            "        policyFlags |= POLICY_FLAG_SYSTEM_GESTURE_CANCELED;\n"
            "    }\n"
            "}\n\n"
        )
        text = text.replace(insert_after, ext_fn, 1)
        text = text.replace(
            "    GET_METHOD_ID(gServiceClassInfo.interceptMotionBeforeQueueingNonInteractive, clazz,\n"
            "            \"interceptMotionBeforeQueueingNonInteractive\", \"(IIIJI)I\");\n",
            "    GET_METHOD_ID(gServiceClassInfo.interceptMotionBeforeQueueing, clazz,\n"
            "            \"interceptMotionBeforeQueueing\", \"(Landroid/view/MotionEvent;)I\");\n\n"
            "    GET_METHOD_ID(gServiceClassInfo.interceptMotionBeforeQueueingNonInteractive, clazz,\n"
            "            \"interceptMotionBeforeQueueingNonInteractive\", \"(IIIJI)I\");\n",
            1,
        )
        write(path, text)
    else:
        print(f"[artistos-avium] {path} already patched")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    patch_input_h(source)
    patch_dispatcher_policy_iface(source)
    patch_dispatcher_h(source)
    patch_dispatcher_cpp(source)
    patch_wmp(source)
    patch_pwm(source)
    patch_ims_callback(source)
    patch_ims(source)
    patch_ims_jni(source)


if __name__ == "__main__":
    main()
