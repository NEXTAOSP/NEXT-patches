/*
 * PlasmaOS: bridge QS tiles into Rising Compose power menu.
 */
package com.android.systemui.globalactions;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.qs.QSHost;
import com.android.systemui.res.R;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import javax.inject.Inject;

@SysUISingleton
public class PlasmaPowerMenuQsBridge {

    private static final Object LISTENING_TOKEN = new Object();

    private final Context mContext;
    private final QSHost mQsHost;

    @Inject
    public PlasmaPowerMenuQsBridge(Context context, QSHost qsHost) {
        mContext = context;
        mQsHost = qsHost;
    }

    /** All stock + currently configured QS tile specs. */
    @NonNull
    public List<String> getAvailableTileSpecs() {
        LinkedHashSet<String> specs = new LinkedHashSet<>();
        String stock = mContext.getString(R.string.quick_settings_tiles_stock);
        for (String part : stock.split(",")) {
            String s = part.trim();
            if (!s.isEmpty()) {
                specs.add(s);
            }
        }
        specs.addAll(mQsHost.getSpecs());
        return new ArrayList<>(specs);
    }

    @NonNull
    public QsTilePowerAction createAction(@NonNull String spec) {
        return new QsTilePowerAction(this, spec);
    }

    @Nullable
    public Drawable getTileIcon(@NonNull String spec) {
        QSTile tile = mQsHost.createTile(spec);
        if (tile == null) {
            return null;
        }
        try {
            tile.setListening(LISTENING_TOKEN, true);
            tile.refreshState();
            QSTile.State state = tile.getState();
            if (state == null) {
                return null;
            }
            if (state.iconSupplier != null) {
                QSTile.Icon icon = state.iconSupplier.get();
                if (icon != null) {
                    return icon.getDrawable(mContext);
                }
            }
            if (state.icon != null) {
                return state.icon.getDrawable(mContext);
            }
        } catch (RuntimeException ignored) {
        } finally {
            tile.setListening(LISTENING_TOKEN, false);
            tile.destroy();
        }
        return null;
    }

    @NonNull
    public CharSequence getTileLabel(@NonNull String spec) {
        QSTile tile = mQsHost.createTile(spec);
        if (tile == null) {
            return friendlySpecLabel(spec);
        }
        try {
            tile.setListening(LISTENING_TOKEN, true);
            tile.refreshState();
            try {
                CharSequence label = tile.getTileLabel();
                if (!TextUtils.isEmpty(label)) {
                    return label;
                }
            } catch (RuntimeException ignored) {
            }
            QSTile.State state = tile.getState();
            if (state != null) {
                if (!TextUtils.isEmpty(state.label)) {
                    return state.label;
                }
                if (state.contentDescription != null) {
                    return state.contentDescription;
                }
            }
        } catch (RuntimeException ignored) {
        } finally {
            tile.setListening(LISTENING_TOKEN, false);
            tile.destroy();
        }
        return friendlySpecLabel(spec);
    }

    /** Skip tiles that NPE before state is ready (e.g. ModesTile). */
    public boolean isPickerSpecSupported(@NonNull String spec) {
        QSTile tile = mQsHost.createTile(spec);
        if (tile == null) {
            return false;
        }
        try {
            if (!tile.isAvailable()) {
                return false;
            }
            tile.setListening(LISTENING_TOKEN, true);
            tile.refreshState();
            try {
                CharSequence label = tile.getTileLabel();
                if (!TextUtils.isEmpty(label)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
            }
            QSTile.State state = tile.getState();
            return state != null
                    && (!TextUtils.isEmpty(state.label) || state.contentDescription != null);
        } catch (RuntimeException ignored) {
            return false;
        } finally {
            tile.setListening(LISTENING_TOKEN, false);
            tile.destroy();
        }
    }

    public void clickTile(@NonNull String spec) {
        QSTile tile = mQsHost.createTile(spec);
        if (tile == null) {
            return;
        }
        try {
            tile.setListening(LISTENING_TOKEN, true);
            tile.refreshState();
            tile.click(null);
        } catch (RuntimeException ignored) {
        } finally {
            tile.setListening(LISTENING_TOKEN, false);
            tile.destroy();
        }
    }

    public boolean isTileAvailable(@NonNull String spec) {
        QSTile tile = mQsHost.createTile(spec);
        if (tile == null) {
            return false;
        }
        try {
            return tile.isAvailable();
        } finally {
            tile.destroy();
        }
    }

    @NonNull
    private static CharSequence friendlySpecLabel(@NonNull String spec) {
        final int slash = spec.lastIndexOf('/');
        if (slash >= 0 && slash < spec.length() - 1) {
            return spec.substring(slash + 1);
        }
        return spec;
    }
}
