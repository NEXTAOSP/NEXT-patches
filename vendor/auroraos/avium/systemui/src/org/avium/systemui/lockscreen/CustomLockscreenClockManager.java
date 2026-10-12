/*
 * Copyright (C) 2025-2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.avium.systemui.lockscreen;

import android.content.Context;
import android.os.Process;
import android.view.MotionEvent;
import android.view.View;

import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.plugins.statusbar.StatusBarStateController;

import org.avium.systemui.lockscreen.util.CustomLockscreenSettings;
import org.avium.systemui.lockscreen.util.SystemPropertiesWatcher;

import javax.inject.Inject;

@SysUISingleton
public class CustomLockscreenClockManager {

    private final Context mContext;
    private ICustomLockScreenClock mCustomClock;
    private final NativeLockscreenViewHider mNativeViewHider;
    private final SystemPropertiesWatcher mPropertiesWatcher;
    private final StatusBarStateController mStatusBarStateController;
    private View mCustomClockView;
    private View mNotificationCapsuleView;
    private Runnable mExpandLockscreenShadeRunnable;

    @Inject
    public CustomLockscreenClockManager(
            Context context,
            NativeLockscreenViewHider nativeViewHider,
            SystemPropertiesWatcher propertiesWatcher,
            StatusBarStateController statusBarStateController) {
        mContext = context;
        mNativeViewHider = nativeViewHider;
        mPropertiesWatcher = propertiesWatcher;
        mStatusBarStateController = statusBarStateController;
    }

    public boolean isEnabled() {
        return CustomLockscreenSettings.isEnabled();
    }

    public void hideNativeClock(View view) {
        mNativeViewHider.hideNativeViews(view);
    }

    public View getView() {
        if (mCustomClockView == null && isEnabled()) {
            mCustomClock = CustomLockScreenClockFactory.create(mContext, mStatusBarStateController);
            if (mCustomClock != null) {
                mCustomClockView = mCustomClock.getView(mContext);
            }
        }
        return mCustomClockView;
    }

    public void setNotificationCapsuleView(View view) {
        mNotificationCapsuleView = view;
    }

    public void setExpandLockscreenShadeRunnable(Runnable runnable) {
        mExpandLockscreenShadeRunnable = runnable;
    }

    public void expandLockscreenShade() {
        if (mExpandLockscreenShadeRunnable != null) {
            mExpandLockscreenShadeRunnable.run();
        }
    }

    /**
     * Consumes touch events that land on the notification capsule so NPVC does not steal them.
     */
    public boolean handleCapsuleTouch(MotionEvent event, Runnable expandAction) {
        if (!isEnabled() || mNotificationCapsuleView == null) {
            return false;
        }
        if (mNotificationCapsuleView.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] loc = new int[2];
        mNotificationCapsuleView.getLocationOnScreen(loc);
        float x = event.getRawX();
        float y = event.getRawY();
        int left = loc[0];
        int top = loc[1];
        int right = left + mNotificationCapsuleView.getWidth();
        int bottom = top + mNotificationCapsuleView.getHeight();
        if (x < left || x > right || y < top || y > bottom) {
            return false;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            expandAction.run();
        }
        return true;
    }

    public void onNotificationStateChanged(boolean hasNotifications) {
        if (mCustomClock != null && isEnabled()) {
            mCustomClock.onNotificationStateChanged(hasNotifications);
        }
    }

    public void onDestroy() {
        if (mCustomClock != null) {
            mCustomClock.onDestroy();
            mCustomClock = null;
            mCustomClockView = null;
        }
        if (mPropertiesWatcher != null) {
            mPropertiesWatcher.destroy();
        }
        mNotificationCapsuleView = null;
        mExpandLockscreenShadeRunnable = null;
    }

    public void restartSystemUI() {
        Process.killProcess(Process.myPid());
    }
}
