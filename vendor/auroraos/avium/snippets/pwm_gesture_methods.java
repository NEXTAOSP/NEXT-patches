    // AuroraOS: Avium bottom-corner swipe → AviumSystemUIEX popup launcher
    @Override
    public void notifySystemGestureState(boolean down) {
        if (AVIUM_DEBUG) {
            Slog.d(TAG_GESTURE, "notifySystemGestureState called with: " + down);
        }
        mIsTrackingSystemGesture = down;
        if (!down) {
            mGestureTriggered = false;
        }
    }

    @Override
    public int interceptMotionBeforeQueueing(MotionEvent event) {
        boolean isPopupViewEnable =
                SystemProperties.getBoolean("persist.avium.popup_gesture", true);
        if (!isPopupViewEnable) {
            return SYSTEM_GESTURE_NONE;
        }
        final int action = event.getActionMasked();
        final float x = event.getRawX();
        final float y = event.getRawY();
        boolean gestureTriggered = false;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                boolean inGestureArea = y > (mDisplayHeight - mGestureAreaHeightPx)
                        && (x < mGestureAreaWidthPx
                        || x > (mDisplayWidth - mGestureAreaWidthPx));
                if (inGestureArea) {
                    mIsTrackingSideGesture = true;
                    mGestureStartPoint.set(x, y);
                    return SYSTEM_GESTURE_DOWN;
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (mIsTrackingSideGesture) {
                    final float dx = x - mGestureStartPoint.x;
                    final float dy = y - mGestureStartPoint.y;
                    final float distance = (float) Math.hypot(dx, dy);

                    if (distance > mMinGestureDistancePx) {
                        final float absDx = Math.abs(dx);
                        final float absDy = Math.abs(dy);
                        final float angle = (float) Math.atan2(absDy, absDx);

                        if (dy < 0 && angle < TRIGGER_MAX_ANGLE_RAD) {
                            boolean isLeftSwipe =
                                    mGestureStartPoint.x < mGestureAreaWidthPx && dx > 0;
                            boolean isRightSwipe = mGestureStartPoint.x
                                    > (mDisplayWidth - mGestureAreaWidthPx) && dx < 0;

                            if (isLeftSwipe || isRightSwipe) {
                                onSideGestureDetected(isRightSwipe);
                                mIsTrackingSideGesture = false;
                                gestureTriggered = true;
                            }
                        }
                        if (!gestureTriggered) {
                            mIsTrackingSideGesture = false;
                        }
                    }
                    if (gestureTriggered || !mIsTrackingSideGesture) {
                        return SYSTEM_GESTURE_RESET;
                    }
                    return SYSTEM_GESTURE_MOVE;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mIsTrackingSideGesture) {
                    mIsTrackingSideGesture = false;
                    return SYSTEM_GESTURE_RESET;
                }
                break;
        }

        return SYSTEM_GESTURE_NONE;
    }

    private void onSideGestureDetected(boolean fromRight) {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(
                "org.avium.systemuiex",
                "org.avium.systemuiex.service.GestureService"));
        intent.putExtra("isLeft", !fromRight);

        PendingIntent pendingIntent = PendingIntent.getForegroundService(
                mContext, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            pendingIntent.send();
        } catch (Exception e) {
            // ignore
        }
    }

    private final DisplayManager.DisplayListener mAviumGestureDisplayListener =
            new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int displayId) {}

                @Override
                public void onDisplayRemoved(int displayId) {}

                @Override
                public void onDisplayChanged(int displayId) {
                    if (displayId == Display.DEFAULT_DISPLAY) {
                        updateGestureParams();
                        mIsTrackingSideGesture = false;
                        mGestureTriggered = false;
                    }
                }
            };

    private void updateGestureParams() {
        Display display = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display != null) {
            Point size = new Point();
            display.getRealSize(size);
            mDisplayWidth = size.x;
            mDisplayHeight = size.y;
        }
        float density = mContext.getResources().getDisplayMetrics().density;
        GESTURE_AREA_HEIGHT_DP = Float.parseFloat(SystemProperties.get(
                "persist.avium.gesture_area_height_dp",
                String.valueOf(GESTURE_AREA_HEIGHT_DP)));
        GESTURE_AREA_WIDTH_DP = Float.parseFloat(SystemProperties.get(
                "persist.avium.gesture_area_width_dp",
                String.valueOf(GESTURE_AREA_WIDTH_DP)));
        mMinGestureDistancePx = TRIGGER_MIN_DISTANCE_DP * density;
        mGestureAreaHeightPx = GESTURE_AREA_HEIGHT_DP * density;
        mGestureAreaWidthPx = GESTURE_AREA_WIDTH_DP * density;
    }
