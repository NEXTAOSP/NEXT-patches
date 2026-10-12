/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.doze;

import android.app.AlarmManager;
import android.content.Context;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.doze.dagger.DozeScope;
import com.android.systemui.util.AlarmTimeout;

import javax.inject.Inject;

/**
 * Turns off the AOD panel after a user-configured delay ({@link
 * Settings.Secure#DOZE_ALWAYS_ON_SCREEN_OFF_TIMEOUT}) to reduce OLED burn-in.
 */
@DozeScope
public class DozeAodScreenOffTimeout implements DozeMachine.Part {
    private static final String TAG = "DozeAodScreenOffTimeout";

    private final Context mContext;
    private final AlarmTimeout mScreenOffTimeout;
    private DozeMachine mMachine;

    @Inject
    public DozeAodScreenOffTimeout(Context context, @Main Handler handler,
            AlarmManager alarmManager) {
        mContext = context;
        mScreenOffTimeout = new AlarmTimeout(alarmManager, this::onTimeout, TAG, handler);
    }

    @Override
    public void setDozeMachine(DozeMachine dozeMachine) {
        mMachine = dozeMachine;
    }

    @Override
    public void transitionTo(DozeMachine.State oldState, DozeMachine.State newState) {
        if (isAlwaysOnDisplayState(newState)) {
            scheduleIfNeeded();
            return;
        }
        mScreenOffTimeout.cancel();
    }

    private static boolean isAlwaysOnDisplayState(DozeMachine.State state) {
        return state == DozeMachine.State.DOZE_AOD
                || state == DozeMachine.State.DOZE_AOD_DOCKED
                || state == DozeMachine.State.DOZE_AOD_MINMODE;
    }

    private void scheduleIfNeeded() {
        final long timeoutMs = getTimeoutMs();
        if (timeoutMs <= 0) {
            mScreenOffTimeout.cancel();
            return;
        }
        mScreenOffTimeout.schedule(timeoutMs, AlarmTimeout.MODE_IGNORE_IF_SCHEDULED);
    }

    private long getTimeoutMs() {
        final int seconds = Settings.Secure.getIntForUser(
                mContext.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON_SCREEN_OFF_TIMEOUT,
                0,
                UserHandle.USER_CURRENT);
        if (seconds <= 0) {
            return 0;
        }
        return seconds * 1000L;
    }

    private void onTimeout() {
        if (mMachine == null) {
            return;
        }
        final DozeMachine.State state = mMachine.getState();
        if (state == null || !isAlwaysOnDisplayState(state)) {
            return;
        }
        if (DozeService.DEBUG) {
            Log.d(TAG, "AOD screen-off timeout elapsed, pausing AOD");
        }
        mMachine.requestState(DozeMachine.State.DOZE_AOD_PAUSED);
    }
}
