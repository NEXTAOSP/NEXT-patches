/*
 * AuroraOS: QS tile as a GlobalActions power-menu action.
 */
package com.android.systemui.globalactions;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.android.systemui.res.R;

public final class QsTilePowerAction implements GlobalActionsDialogLite.Action {

    public static final String ID_PREFIX = "qs:";

    private final PlasmaPowerMenuQsBridge mBridge;
    private final String mSpec;

    public QsTilePowerAction(@NonNull PlasmaPowerMenuQsBridge bridge, @NonNull String spec) {
        mBridge = bridge;
        mSpec = spec;
    }

    @NonNull
    public String getSpec() {
        return mSpec;
    }

    @NonNull
    public static String toTileId(@NonNull String spec) {
        return ID_PREFIX + spec;
    }

    @Override
    public CharSequence getLabelForAccessibility(Context context) {
        return mBridge.getTileLabel(mSpec);
    }

    @Override
    public View create(Context context, View convertView, ViewGroup parent, LayoutInflater inflater) {
        return inflater.inflate(R.layout.global_actions_grid_item_lite, parent, false);
    }

    @Override
    public void onPress() {
        mBridge.clickTile(mSpec);
    }

    @Override
    public boolean showDuringKeyguard() {
        return true;
    }

    @Override
    public boolean showBeforeProvisioning() {
        return false;
    }

    @Override
    public boolean isEnabled() {
        return mBridge.isTileAvailable(mSpec);
    }

    @Override
    public int getMessageResId() {
        return 0;
    }

    @Override
    public Drawable getIcon(Context context) {
        return mBridge.getTileIcon(mSpec);
    }

    @Override
    public CharSequence getMessage() {
        return mBridge.getTileLabel(mSpec);
    }

    @Override
    public boolean shouldShow() {
        return isEnabled();
    }
}
