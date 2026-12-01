/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.wallpapers;

/**
 * Pure-Java motion integrator and frame pacer for Aurora Alive static-wallpaper effects.
 *
 * <p>Integrates gyroscope angular velocity (or gravity-filtered accelerometer deltas on devices
 * without a gyroscope), workspace page offsets, and damped touch ripples. Returns cleanly to rest
 * so zero VSync frames are scheduled while stationary.
 */
final class AuroraAliveMotion {
    static final String STYLE_SETTING = "aurora_alive_wallpaper_style";
    static final String SENSITIVITY_SETTING = "aurora_alive_wallpaper_sensitivity";
    static final String AOD_MOTION_SETTING = "aurora_alive_wallpaper_aod_motion";

    static final int MIN_SENSITIVITY = -50;
    static final int MAX_SENSITIVITY = 50;
    static final int DEFAULT_SENSITIVITY = 0;

    static final int ACTION_DOWN = 0;
    static final int ACTION_MOVE = 2;

    private static final int MAX_RIPPLES = 4;
    private static final long BASE_RIPPLE_DURATION_MS = 920L;
    private static final long MOVE_SPAWN_INTERVAL_MS = 52L;
    private static final float MOVE_SPAWN_DISTANCE_SQ = 0.0016f;
    private static final float GYRO_WAKE_THRESHOLD = 0.0004f;
    private static final float GYRO_QUIET_SPEED = 0.02f;
    private static final float GYRO_QUIET_SECONDS = 0.75f;
    private static final float ACCEL_WAKE_THRESHOLD = 0.14f;
    private static final float ACCEL_QUIET_SECONDS = 0.50f;
    private static final float REST_EPSILON = 1e-4f;
    private static final float OFFSET_EPSILON = 5e-4f;
    private static final float SWIPE_EPSILON = 1e-3f;

    private long mLastVsyncNanos = Long.MIN_VALUE;
    private long mLastAdvanceNanos = -1L;

    private int mSensitivity = DEFAULT_SENSITIVITY;
    private float mGain = 1f;
    private boolean mAllowAodMotion = true;
    private boolean mInAmbient;

    // 3D normal vector (nx, ny, nz) integrated from screen-mapped angular velocity.
    private float mNx;
    private float mNy;
    private float mNz = 1f;
    private float mRx;
    private float mRy;
    private float mRz;
    private float mSensorAge = 1f;
    private float mQuiet = 1f;
    private long mSensorStamp = -1L;
    private boolean mSensorMoving;

    // Gravity low-pass state for accelerometer fallback on gyro-less devices.
    private boolean mGravityInitialized;
    private boolean mUsingAccelerometer;
    private float mGravX;
    private float mGravY;
    private float mAccelTargetX;
    private float mAccelTargetY;

    // Smoothed screen-space tilt in [-1, 1].
    private float mSmoothTiltX;
    private float mSmoothTiltY;
    private final float[] mMappedAxes = new float[2];

    // Workspace page offset centered in [-0.5, 0.5] plus damped fluid swipe impulse.
    private boolean mOffsetInitialized;
    private float mTargetOffset;
    private float mSmoothOffset;
    private float mSwipeWave;

    // Fixed-size touch ripple ring buffer (zero per-event heap allocation).
    private final float[] mRippleX = new float[MAX_RIPPLES];
    private final float[] mRippleY = new float[MAX_RIPPLES];
    private final long[] mRippleStartMs = new long[MAX_RIPPLES];
    private final float[] mRippleStrength = new float[MAX_RIPPLES];
    private final float[] mRippleProgress = new float[MAX_RIPPLES];
    private int mRippleCursor;
    private int mActiveRipples;
    private long mLastTouchMs = Long.MIN_VALUE;
    private float mLastTouchX = -1f;
    private float mLastTouchY = -1f;

    static int clampSensitivity(int relative) {
        return Math.max(MIN_SENSITIVITY, Math.min(MAX_SENSITIVITY, relative));
    }

    static float sensitivityGain(int relative) {
        final int clamped = clampSensitivity(relative);
        // Matches OpenAlive StereoMotion / VivoSensorGain: -50 -> 0.1x, 0 -> 1.0x, +50 -> 2.0x.
        return (float) Math.pow(clamped < 0 ? 10.0 : 2.0, clamped / 50.0);
    }

    /** Maps device sensor X/Y into right-handed screen X/Y for Display.ROTATION_0..270. */
    static void mapDisplayAxes(int rotation, float dx, float dy, float[] out) {
        switch (rotation & 3) {
            case 1 -> { // ROTATION_90
                out[0] = -dy;
                out[1] = dx;
            }
            case 2 -> { // ROTATION_180
                out[0] = -dx;
                out[1] = -dy;
            }
            case 3 -> { // ROTATION_270
                out[0] = dy;
                out[1] = -dx;
            }
            default -> { // ROTATION_0
                out[0] = dx;
                out[1] = dy;
            }
        }
    }

    void resetVsync() {
        mLastVsyncNanos = Long.MIN_VALUE;
        mLastAdvanceNanos = -1L;
    }

    boolean dueVsync(long vsyncNanos) {
        if (vsyncNanos <= mLastVsyncNanos) return false;
        mLastVsyncNanos = vsyncNanos;
        return true;
    }

    boolean configure(int sensitivity, boolean allowAodMotion, boolean inAmbient) {
        final int clamped = clampSensitivity(sensitivity);
        final float nextGain = sensitivityGain(clamped);
        final boolean changed = clamped != mSensitivity || allowAodMotion != mAllowAodMotion
                || inAmbient != mInAmbient;
        mSensitivity = clamped;
        mGain = nextGain;
        mAllowAodMotion = allowAodMotion;
        mInAmbient = inAmbient;
        if (inAmbient && !allowAodMotion) {
            clearSensorVelocity();
        } else if ((mRx * mRx + mRy * mRy + mRz * mRz) * mGain * mGain > GYRO_WAKE_THRESHOLD) {
            mQuiet = 0f;
            mSensorMoving = true;
        }
        return changed && isActive();
    }

    void setInAmbient(boolean inAmbient) {
        mInAmbient = inAmbient;
        if (inAmbient && !mAllowAodMotion) {
            clearSensorVelocity();
        }
    }

    void pauseSensors() {
        clearSensorVelocity();
        mLastAdvanceNanos = -1L;
    }

    void snapToRest() {
        clearSensorVelocity();
        mNx = 0f;
        mNy = 0f;
        mNz = 1f;
        mAccelTargetX = 0f;
        mAccelTargetY = 0f;
        mSmoothTiltX = 0f;
        mSmoothTiltY = 0f;
        mSensorMoving = false;
        mSmoothOffset = mTargetOffset;
        mSwipeWave = 0f;
        for (int i = 0; i < MAX_RIPPLES; i++) {
            mRippleStartMs[i] = 0L;
            mRippleProgress[i] = 1f;
            mRippleStrength[i] = 0f;
        }
        mActiveRipples = 0;
        mLastAdvanceNanos = -1L;
    }

    private void clearSensorVelocity() {
        mSensorStamp = -1L;
        mSensorAge = 1f;
        mRx = 0f;
        mRy = 0f;
        mRz = 0f;
        mQuiet = 1f;
        mGravityInitialized = false;
    }

    boolean onGyroscope(float gx, float gy, float gz, long timestampNanos, int rotation) {
        if ((mInAmbient && !mAllowAodMotion)
                || !Float.isFinite(gx) || !Float.isFinite(gy) || !Float.isFinite(gz)) {
            return false;
        }
        mUsingAccelerometer = false;
        if (mSensorStamp < 0L || timestampNanos <= mSensorStamp
                || timestampNanos - mSensorStamp > 500_000_000L) {
            mSensorStamp = timestampNanos;
            mSensorAge = 0f;
            return false;
        }
        mSensorStamp = timestampNanos;
        mSensorAge = 0f;
        mapDisplayAxes(rotation, gx, gy, mMappedAxes);
        mRx = mMappedAxes[0];
        mRy = mMappedAxes[1];
        mRz = gz;
        if ((mRx * mRx + mRy * mRy + mRz * mRz) * mGain * mGain > GYRO_WAKE_THRESHOLD) {
            mQuiet = 0f;
            mSensorMoving = true;
            return true;
        }
        return isActive();
    }

    boolean onAccelerometer(float ax, float ay, float az, long timestampNanos, int rotation) {
        if ((mInAmbient && !mAllowAodMotion)
                || !Float.isFinite(ax) || !Float.isFinite(ay) || !Float.isFinite(az)) {
            return false;
        }
        mUsingAccelerometer = true;
        mapDisplayAxes(rotation, ax, ay, mMappedAxes);
        final float sx = mMappedAxes[0];
        final float sy = mMappedAxes[1];
        if (!mGravityInitialized || mSensorStamp < 0L || timestampNanos <= mSensorStamp
                || timestampNanos - mSensorStamp > 500_000_000L) {
            mGravX = sx;
            mGravY = sy;
            mGravityInitialized = true;
            mSensorStamp = timestampNanos;
            mSensorAge = 0f;
            return false;
        }
        final float dt = Math.min(0.1f, Math.max(1e-3f, (timestampNanos - mSensorStamp) * 1e-9f));
        mSensorStamp = timestampNanos;
        mSensorAge = 0f;
        final float alpha = dt / (0.18f + dt);
        mGravX += alpha * (sx - mGravX);
        mGravY += alpha * (sy - mGravY);
        // Scale delta only after gravity removal so slider changes never induce a false shake.
        final float deltaX = sx - mGravX;
        final float deltaY = sy - mGravY;
        final float mag = (float) Math.hypot(deltaX, deltaY) * mGain;
        if (mag > ACCEL_WAKE_THRESHOLD) {
            mAccelTargetX = clampUnit(-deltaX * 0.14f * mGain);
            mAccelTargetY = clampUnit(deltaY * 0.14f * mGain);
            mQuiet = 0f;
            mSensorMoving = true;
            return true;
        }
        return isActive();
    }

    boolean onOffsetChanged(float xOffset, boolean animate) {
        if (!Float.isFinite(xOffset)) return false;
        final float next = Math.max(0f, Math.min(1f, xOffset)) - 0.5f;
        if (!mOffsetInitialized) {
            mOffsetInitialized = true;
            mTargetOffset = next;
            mSmoothOffset = next;
            return false;
        }
        final float delta = next - mTargetOffset;
        if (Math.abs(delta) < OFFSET_EPSILON) return false;
        mTargetOffset = next;
        if (!animate || (mInAmbient && !mAllowAodMotion)) {
            mSmoothOffset = next;
            mSwipeWave = 0f;
            return true;
        }
        mSwipeWave = clampUnit(mSwipeWave + delta * 2.2f * Math.min(1.5f, 0.5f + 0.5f * mGain));
        return true;
    }

    boolean onTouch(int action, float normX, float normY, long uptimeMs) {
        if (mInAmbient || !Float.isFinite(normX) || !Float.isFinite(normY)) return false;
        if (action != ACTION_DOWN && action != ACTION_MOVE) return false;
        final float cx = Math.max(0.04f, Math.min(0.96f, normX));
        final float cy = Math.max(0.04f, Math.min(0.96f, normY));
        if (action == ACTION_MOVE) {
            final float dx = cx - mLastTouchX;
            final float dy = cy - mLastTouchY;
            if (uptimeMs - mLastTouchMs < MOVE_SPAWN_INTERVAL_MS
                    || dx * dx + dy * dy < MOVE_SPAWN_DISTANCE_SQ) {
                return false;
            }
        }
        mLastTouchMs = uptimeMs;
        mLastTouchX = cx;
        mLastTouchY = cy;
        final int slot = mRippleCursor;
        mRippleCursor = (mRippleCursor + 1) % MAX_RIPPLES;
        mRippleX[slot] = cx;
        mRippleY[slot] = cy;
        mRippleStartMs[slot] = Math.max(1L, uptimeMs);
        final float gainBoost = 0.72f + 0.28f * Math.min(2f, mGain);
        mRippleStrength[slot] = (action == ACTION_DOWN ? 1f : 0.60f) * gainBoost;
        mRippleProgress[slot] = 0f;
        mActiveRipples = Math.min(MAX_RIPPLES, mActiveRipples + 1);
        return true;
    }

    void advance(long frameTimeNanos, long uptimeMs, float durationScale) {
        final long clockNanos = frameTimeNanos > 0L ? frameTimeNanos : uptimeMs * 1_000_000L;
        final float dt = mLastAdvanceNanos < 0L ? 0.016f
                : Math.min(0.05f, Math.max(0f, (clockNanos - mLastAdvanceNanos) * 1e-9f));
        mLastAdvanceNanos = clockNanos;

        advanceTilt(dt);
        advanceOffsets(dt);
        advanceRipples(uptimeMs, durationScale);
    }

    private void advanceTilt(float dt) {
        mSensorAge += dt;
        final float targetX;
        final float targetY;
        if (mUsingAccelerometer) {
            if (mSensorAge > 0.25f) mQuiet += dt;
            else mQuiet += dt * 0.5f;
            if ((mInAmbient && !mAllowAodMotion) || mQuiet >= ACCEL_QUIET_SECONDS) {
                mAccelTargetX = returnAxis(mAccelTargetX, dt * 1.4f);
                mAccelTargetY = returnAxis(mAccelTargetY, dt * 1.4f);
                mSensorMoving = mAccelTargetX != 0f || mAccelTargetY != 0f;
            }
            targetX = mAccelTargetX;
            targetY = mAccelTargetY;
        } else {
            if (mSensorAge > 0.25f) {
                mRx = 0f;
                mRy = 0f;
                mRz = 0f;
            }
            final float vx = mRx * mGain;
            final float vy = mRy * mGain;
            final float vz = mRz * mGain;
            final float length = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (length < GYRO_QUIET_SPEED) mQuiet += dt;
            else mQuiet = 0f;

            if ((mInAmbient && !mAllowAodMotion) || mQuiet >= GYRO_QUIET_SECONDS) {
                mNx = returnAxis(mNx, dt);
                mNy = returnAxis(mNy, dt);
                mNz = (mNz < 0f ? -1f : 1f)
                        * (float) Math.sqrt(Math.max(0f, 1f - mNx * mNx - mNy * mNy));
                mSensorMoving = mNx != 0f || mNy != 0f;
            } else if (length > 0f && dt > 0f) {
                final float gain = length > 0.1f ? 1f : length;
                final float angle = -length * dt * gain;
                final float ax = vx / length;
                final float ay = vy / length;
                final float az = vz / length;
                final float c = (float) Math.cos(angle);
                final float s = (float) Math.sin(angle);
                final float dot = ax * mNx + ay * mNy + az * mNz;
                final float nextX = mNx * c + (ay * mNz - az * mNy) * s + ax * dot * (1f - c);
                final float nextY = mNy * c + (az * mNx - ax * mNz) * s + ay * dot * (1f - c);
                mNz = mNz * c + (ax * mNy - ay * mNx) * s + az * dot * (1f - c);
                mNx = Math.max(-0.65f, Math.min(0.65f, nextX));
                mNy = Math.max(-0.65f, Math.min(0.65f, nextY));
                mSensorMoving = true;
            }
            targetX = clampUnit(-2f * mNx);
            targetY = clampUnit(-1.4f * mNy);
        }

        final float blend = dt <= 0f ? 1f : 1f - (float) Math.exp(-dt * 16f);
        mSmoothTiltX += (targetX - mSmoothTiltX) * blend;
        mSmoothTiltY += (targetY - mSmoothTiltY) * blend;
        if (!mSensorMoving && Math.abs(mSmoothTiltX) < REST_EPSILON) mSmoothTiltX = 0f;
        if (!mSensorMoving && Math.abs(mSmoothTiltY) < REST_EPSILON) mSmoothTiltY = 0f;
    }

    private void advanceOffsets(float dt) {
        final float diff = mTargetOffset - mSmoothOffset;
        if (Math.abs(diff) <= OFFSET_EPSILON) {
            mSmoothOffset = mTargetOffset;
        } else {
            final float blend = dt <= 0f ? 1f : 1f - (float) Math.exp(-dt * 18f);
            mSmoothOffset += diff * blend;
        }
        if (Math.abs(mSwipeWave) <= SWIPE_EPSILON) {
            mSwipeWave = 0f;
        } else if (dt > 0f) {
            mSwipeWave *= (float) Math.exp(-dt * 7.5f);
            if (Math.abs(mSwipeWave) <= SWIPE_EPSILON) mSwipeWave = 0f;
        }
    }

    private void advanceRipples(long uptimeMs, float durationScale) {
        final float scale = Math.max(0.25f, Math.min(2.5f,
                Float.isFinite(durationScale) && durationScale > 0f ? durationScale : 1f));
        final float durationMs = BASE_RIPPLE_DURATION_MS * scale;
        int active = 0;
        for (int i = 0; i < MAX_RIPPLES; i++) {
            final long start = mRippleStartMs[i];
            if (start <= 0L) {
                mRippleProgress[i] = 1f;
                continue;
            }
            final float progress = (uptimeMs - start) / durationMs;
            if (progress >= 1f || durationScale <= 0f) {
                mRippleStartMs[i] = 0L;
                mRippleProgress[i] = 1f;
                mRippleStrength[i] = 0f;
            } else {
                mRippleProgress[i] = Math.max(0f, progress);
                active++;
            }
        }
        mActiveRipples = active;
    }

    private static float returnAxis(float value, float dt) {
        final float step = Math.max(Math.abs(value) * 0.35f, 0.18f) * dt;
        return Math.abs(value) <= step ? 0f : value - Math.copySign(step, value);
    }

    private static float clampUnit(float value) {
        return Math.max(-1f, Math.min(1f, value));
    }

    boolean isActive() {
        return mSensorMoving
                || Math.abs(mSmoothTiltX) > REST_EPSILON
                || Math.abs(mSmoothTiltY) > REST_EPSILON
                || Math.abs(mTargetOffset - mSmoothOffset) > OFFSET_EPSILON
                || Math.abs(mSwipeWave) > SWIPE_EPSILON
                || mActiveRipples > 0;
    }

    float tiltX() {
        return mSmoothTiltX;
    }

    float tiltY() {
        return mSmoothTiltY;
    }

    float pageOffset() {
        return mSmoothOffset;
    }

    float swipeWave() {
        return mSwipeWave;
    }

    int activeRipples() {
        return mActiveRipples;
    }

    int rippleCapacity() {
        return MAX_RIPPLES;
    }

    boolean isRippleActive(int slot) {
        return slot >= 0 && slot < MAX_RIPPLES && mRippleStartMs[slot] > 0L
                && mRippleProgress[slot] < 1f;
    }

    float rippleX(int slot) {
        return mRippleX[slot];
    }

    float rippleY(int slot) {
        return mRippleY[slot];
    }

    float rippleProgress(int slot) {
        return mRippleProgress[slot];
    }

    float rippleStrength(int slot) {
        return mRippleStrength[slot];
    }

    int sensitivity() {
        return mSensitivity;
    }

    boolean allowAodMotion() {
        return mAllowAodMotion;
    }
}
