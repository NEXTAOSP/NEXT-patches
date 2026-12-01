package org.aliveclean;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.provider.Settings;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Lifecycle-bound live wallpaper previews inside MD3E rounded preview cards. */
final class HomeScenePreview extends FrameLayout implements TextureView.SurfaceTextureListener {
    static final String SETTING_ALIVE_AOD_CLOCK_ENABLED = "aurora_alive_aod_clock_enabled";
    private final TextureView texture;
    private final int mode;
    private RenderLoop renderer;
    private Surface surface;
    private boolean active;
    private final ImageView thumbnail;
    private final EditorClockView clock;
    private XiaomiHomePreview.Card card;
    private XiaomiHomePreview.Clock xiaomiClock;

    HomeScenePreview(Context context, int mode) {
        super(context);
        this.mode = mode;
        setBackgroundColor(Color.BLACK);
        final float radius = Md3eTheme.CORNER_PREVIEW_DP * getResources().getDisplayMetrics().density;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, getWidth(), getHeight(), radius);
            }
        });
        setClipToOutline(true);
        texture = new TextureView(context);
        texture.setSurfaceTextureListener(this);
        addView(texture, new LayoutParams(-1, -1));
        thumbnail = new ImageView(context);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnail.setVisibility(GONE);
        addView(thumbnail, new LayoutParams(-1, -1));
        clock = mode == 0 ? new EditorClockView(context, null) : null;
        if (clock != null) addView(clock, new LayoutParams(-1, -1));
    }

    static boolean isAliveAodClockEnabled(Context context) {
        return Settings.Secure.getInt(
                context.getContentResolver(), SETTING_ALIVE_AOD_CLOCK_ENABLED, 1) == 1;
    }

    void start() { start(null); }

    void start(XiaomiHomePreview.Card value) {
        stop();
        card = value;
        active = true;
        if (xiaomiClock != null) {
            removeView(xiaomiClock);
            xiaomiClock = null;
        }
        texture.setVisibility(card == null ? VISIBLE : GONE);
        thumbnail.setVisibility(card == null ? GONE : VISIBLE);
        thumbnail.setImageBitmap(card == null ? null : card.image);
        boolean clockEnabled = isAliveAodClockEnabled(getContext());
        if (clock != null) {
            clock.scene(card == null && clockEnabled);
        }
        if (card != null && mode == 0 && clockEnabled) {
            try {
                xiaomiClock = new XiaomiHomePreview.Clock(getContext(), card.pack.clock);
                addView(xiaomiClock, new LayoutParams(-1, -1));
                xiaomiClock.active(true);
            } catch (Exception | LinkageError error) {
                android.util.Log.w("OpenAliveXiaomi", "Home AOD clock", error);
            }
        }
        if (card == null && texture.isAvailable()) {
            attach(texture.getSurfaceTexture(), texture.getWidth(), texture.getHeight());
        }
    }

    void refreshClockVisibility() {
        if (!active || mode != 0) return;
        boolean clockEnabled = isAliveAodClockEnabled(getContext());
        if (card == null) {
            if (clock != null) clock.scene(clockEnabled);
            return;
        }
        if (clockEnabled) {
            if (xiaomiClock == null) {
                try {
                    xiaomiClock = new XiaomiHomePreview.Clock(getContext(), card.pack.clock);
                    addView(xiaomiClock, new LayoutParams(-1, -1));
                    xiaomiClock.active(true);
                } catch (Exception | LinkageError error) {
                    android.util.Log.w("OpenAliveXiaomi", "Home AOD clock", error);
                }
            }
        } else if (xiaomiClock != null) {
            xiaomiClock.active(false);
            removeView(xiaomiClock);
            xiaomiClock = null;
        }
    }

    boolean openXiaomi() {
        if (card == null) return false;
        getContext().startActivity(XiaomiPreviewActivity.intent(getContext(), card.pack, mode));
        return true;
    }

    void stop() {
        active = false;
        releaseSurface();
        if (clock != null) clock.scene(false);
        if (xiaomiClock != null) xiaomiClock.active(false);
    }

    private void releaseSurface() {
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }

    private void attach(SurfaceTexture value, int width, int height) {
        if (!active || card != null || renderer != null) return;
        renderer = new RenderLoop(getContext());
        renderer.mode(mode, false);
        surface = new Surface(value);
        renderer.attach(surface, width, height);
        renderer.visible(true);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture value, int width, int height) {
        attach(value, width, height);
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture value, int width, int height) {
        releaseSurface();
        attach(value, width, height);
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture value) {
        releaseSurface();
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture value) {}
}
