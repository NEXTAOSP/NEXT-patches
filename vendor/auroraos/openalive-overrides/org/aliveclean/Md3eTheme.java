package org.aliveclean;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;

/**
 * PrismEngine-backed theme & geometry tokens.
 * Defaults to Axion's MD3 Expressive (MD3E) dynamic Monet palette when no external
 * .prism pack is active, and seamlessly switches colors, corners, spacing, fonts,
 * text transforms, and layout topologies when any Prism pack (e.g. Metro) is active.
 */
final class Md3eTheme {
    final PrismThemeClient.ResolvedPack pack;
    final boolean dark;
    final float density;

    // Effective color roles
    final int surfaceContainer;
    final int surfaceBright;
    final int surfaceContainerLow;
    final int surfaceContainerHigh;
    final int surfaceContainerHighest;
    final int surfaceLowest;
    final int primary;
    final int onPrimary;
    final int primaryContainer;
    final int onPrimaryContainer;
    final int secondaryContainer;
    final int onSecondaryContainer;
    final int tertiaryContainer;
    final int onTertiaryContainer;
    final int onSurface;
    final int onSurfaceVariant;
    final int outline;
    final int outlineVariant;
    final int error;
    final int onErrorContainer;
    final int errorContainer;

    final int statusOk;
    final int statusPending;
    final int statusError;

    // Effective Prism geometry tokens (in dp)
    final float cornerOuterDp;
    final float cornerInnerDp;
    final float cornerLargeDp;
    final float cornerPreviewDp;
    final float cornerPillDp;
    final float groupGapDp;
    final float outerPaddingDp;
    final float gapDp;

    static final int CORNER_OUTER_DP = 20;
    static final int CORNER_INNER_DP = 4;
    static final int CORNER_LARGE_DP = 28;
    static final int CORNER_PREVIEW_DP = 22;
    static final int CORNER_PILL_DP = 42;
    static final int GROUP_GAP_DP = 2;

    Md3eTheme(Context context) {
        this(context, isNight(context));
    }

    Md3eTheme(Context context, boolean forceDark) {
        this.pack = PrismThemeClient.load(context);
        this.dark = forceDark;
        this.density = context.getResources().getDisplayMetrics().density;

        boolean angular = isAngularFlat();
        this.cornerOuterDp = pack.external ? pack.corner : CORNER_OUTER_DP;
        this.cornerInnerDp = angular ? 0f : Math.min(4f, cornerOuterDp * 0.25f);
        this.cornerLargeDp = angular ? cornerOuterDp : (pack.external ? Math.min(32f, cornerOuterDp + 6f) : CORNER_LARGE_DP);
        this.cornerPreviewDp = angular ? cornerOuterDp : (pack.external ? Math.min(24f, cornerOuterDp + 2f) : CORNER_PREVIEW_DP);
        this.cornerPillDp = angular ? cornerOuterDp : CORNER_PILL_DP;
        this.groupGapDp = angular ? Math.max(4f, pack.gap) : GROUP_GAP_DP;
        this.outerPaddingDp = pack.outerPadding;
        this.gapDp = pack.gap;

        // 1) Base colors from API 35 dynamic Monet
        int dynSurfCont = sysColor(context,
                dark ? android.R.color.system_surface_container_dark : android.R.color.system_surface_container_light,
                dark ? 0xff1d1b20 : 0xfff3edf7);
        int dynSurfBright = sysColor(context,
                dark ? android.R.color.system_surface_bright_dark : android.R.color.system_surface_bright_light,
                dark ? 0xff3b383e : 0xfffef7ff);
        int dynSurfLow = sysColor(context,
                dark ? android.R.color.system_surface_container_low_dark : android.R.color.system_surface_container_low_light,
                dark ? 0xff1d1b20 : 0xfff7f2fa);
        int dynSurfHigh = sysColor(context,
                dark ? android.R.color.system_surface_container_high_dark : android.R.color.system_surface_container_high_light,
                dark ? 0xff2b2930 : 0xffece6f0);
        int dynSurfHighest = sysColor(context,
                dark ? android.R.color.system_surface_container_highest_dark : android.R.color.system_surface_container_highest_light,
                dark ? 0xff36343b : 0xffe6e0e9);
        int dynSurfLowest = sysColor(context,
                dark ? android.R.color.system_surface_container_lowest_dark : android.R.color.system_surface_container_lowest_light,
                dark ? 0xff0f0d13 : 0xffffffff);
        int dynPrimary = sysColor(context,
                dark ? android.R.color.system_primary_dark : android.R.color.system_primary_light,
                dark ? 0xffd0bcff : 0xff6750a4);
        int dynOnPrimary = sysColor(context,
                dark ? android.R.color.system_on_primary_dark : android.R.color.system_on_primary_light,
                dark ? 0xff381e72 : 0xffffffff);
        int dynPrimaryCont = sysColor(context,
                dark ? android.R.color.system_primary_container_dark : android.R.color.system_primary_container_light,
                dark ? 0xff4f378b : 0xffeaddff);
        int dynOnPrimaryCont = sysColor(context,
                dark ? android.R.color.system_on_primary_container_dark : android.R.color.system_on_primary_container_light,
                dark ? 0xffeaddff : 0xff21005d);
        int dynSecCont = sysColor(context,
                dark ? android.R.color.system_secondary_container_dark : android.R.color.system_secondary_container_light,
                dark ? 0xff4a4458 : 0xffe8def8);
        int dynOnSecCont = sysColor(context,
                dark ? android.R.color.system_on_secondary_container_dark : android.R.color.system_on_secondary_container_light,
                dark ? 0xffe8def8 : 0xff1d192b);
        int dynTertCont = sysColor(context,
                dark ? android.R.color.system_tertiary_container_dark : android.R.color.system_tertiary_container_light,
                dark ? 0xff633b48 : 0xffffd8e4);
        int dynOnTertCont = sysColor(context,
                dark ? android.R.color.system_on_tertiary_container_dark : android.R.color.system_on_tertiary_container_light,
                dark ? 0xffffd8e4 : 0xff31111d);
        int dynOnSurf = sysColor(context,
                dark ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light,
                dark ? 0xffe6e0e9 : 0xff1d1b20);
        int dynOnSurfVar = sysColor(context,
                dark ? android.R.color.system_on_surface_variant_dark : android.R.color.system_on_surface_variant_light,
                dark ? 0xffcac4d0 : 0xff49454f);
        int dynOutline = sysColor(context,
                dark ? android.R.color.system_outline_dark : android.R.color.system_outline_light,
                dark ? 0xff938f99 : 0xff79747e);
        int dynOutlineVar = sysColor(context,
                dark ? android.R.color.system_outline_variant_dark : android.R.color.system_outline_variant_light,
                dark ? 0xff49454f : 0xffcac4d0);

        // 2) Apply Prism PaletteMode (Dynamic / Seed / Oled / Exact) & explicit role overrides
        int pPrimary = dynPrimary;
        int pOnPrimary = dynOnPrimary;
        int pBg = dynSurfCont;
        int pCard = dark ? dynSurfHigh : dynSurfBright;
        int pOnSurf = dynOnSurf;
        int pOnSurfVar = dynOnSurfVar;
        int pPrimaryCont = dynPrimaryCont;
        int pOnPrimaryCont = dynOnPrimaryCont;
        int pSecCont = dynSecCont;
        int pOnSecCont = dynOnSecCont;
        int pTertCont = dynTertCont;
        int pOnTertCont = dynOnTertCont;

        if (pack.external) {
            if (PrismThemeClient.PALETTE_SEED.equals(pack.palette)
                    || PrismThemeClient.PALETTE_OLED.equals(pack.palette)
                    || PrismThemeClient.PALETTE_EXACT.equals(pack.palette)) {
                int seed = pack.seed;
                pPrimary = dark ? lighten(seed, 0.22f) : seed;
                pOnPrimary = contrastOn(pPrimary);
                pPrimaryCont = dark ? blend(seed, 0xff141418, 0.55f) : blend(seed, Color.WHITE, 0.78f);
                pOnPrimaryCont = contrastOn(pPrimaryCont);
                pSecCont = dark ? blend(seed, 0xff1c1c22, 0.74f) : blend(seed, Color.WHITE, 0.86f);
                pOnSecCont = contrastOn(pSecCont);
                pTertCont = dark ? blend(shiftHue(seed, 55f), 0xff1c1c22, 0.65f) : blend(shiftHue(seed, 55f), Color.WHITE, 0.82f);
                pOnTertCont = contrastOn(pTertCont);
                if (PrismThemeClient.PALETTE_OLED.equals(pack.palette) && dark) {
                    pBg = 0xff000000;
                    pCard = 0xff141418;
                    pOnSurf = 0xffffffff;
                    pOnSurfVar = 0xffb8b8c2;
                }
            }
            PrismThemeClient.ColorRoles r = dark ? pack.darkRoles : pack.roles;
            if (r.primary != null) {
                pPrimary = r.primary;
                pOnPrimary = r.onPrimary != null ? r.onPrimary : contrastOn(pPrimary);
                pPrimaryCont = dark ? blend(pPrimary, 0xff101014, 0.52f) : blend(pPrimary, Color.WHITE, 0.78f);
                pOnPrimaryCont = contrastOn(pPrimaryCont);
            }
            if (r.onPrimary != null) pOnPrimary = r.onPrimary;
            if (r.background != null) pBg = r.background;
            if (r.surface != null) pCard = r.surface;
            if (r.onSurface != null) pOnSurf = r.onSurface;
            else if (r.onBackground != null) pOnSurf = r.onBackground;
            if (r.onSurfaceVariant != null) pOnSurfVar = r.onSurfaceVariant;
            if (r.surfaceVariant != null) {
                pSecCont = r.surfaceVariant;
                pOnSecCont = contrastOn(pSecCont);
            }
        }

        surfaceContainer = pBg;
        surfaceBright = pCard;
        surfaceContainerLow = pack.external ? blend(pBg, pCard, 0.35f) : dynSurfLow;
        surfaceContainerHigh = pCard;
        surfaceContainerHighest = pack.external ? blend(pCard, pOnSurf, 0.14f) : dynSurfHighest;
        surfaceLowest = dark ? 0xff000000 : dynSurfLowest;
        primary = pPrimary;
        onPrimary = pOnPrimary;
        primaryContainer = pPrimaryCont;
        onPrimaryContainer = pOnPrimaryCont;
        secondaryContainer = pSecCont;
        onSecondaryContainer = pOnSecCont;
        tertiaryContainer = pTertCont;
        onTertiaryContainer = pOnTertCont;
        onSurface = pOnSurf;
        onSurfaceVariant = pOnSurfVar;
        outline = pack.external ? blend(pOnSurfVar, pBg, 0.35f) : dynOutline;
        outlineVariant = pack.external ? blend(pOnSurfVar, pBg, 0.65f) : dynOutlineVar;

        error = sysColor(context,
                dark ? android.R.color.system_error_dark : android.R.color.system_error_light,
                dark ? 0xfff2b8b5 : 0xffb3261e);
        errorContainer = sysColor(context,
                dark ? android.R.color.system_error_container_dark : android.R.color.system_error_container_light,
                dark ? 0xff8c1d18 : 0xfff9dedc);
        onErrorContainer = sysColor(context,
                dark ? android.R.color.system_on_error_container_dark : android.R.color.system_on_error_container_light,
                dark ? 0xfff9dedc : 0xff410e0b);

        statusOk = dark ? 0xff5bd394 : 0xff1b8a52;
        statusPending = outline;
        statusError = error;
    }

    boolean isPanoramaPivot() {
        return PrismThemeClient.SHELL_PANORAMA_PIVOT.equals(pack.shell);
    }

    boolean isTileGrid() {
        return PrismThemeClient.COLLECTION_TILE_GRID.equals(pack.collection);
    }

    boolean isVerticalList() {
        return PrismThemeClient.COLLECTION_VERTICAL_LIST.equals(pack.collection);
    }

    boolean isAngularFlat() {
        return PrismThemeClient.CONTROL_ANGULAR_FLAT.equals(pack.controls);
    }

    boolean isFullBleedOverlay() {
        return PrismThemeClient.OVERLAY_FULL_BLEED_BAND.equals(pack.overlays);
    }

    String text(String value, String scope) {
        return pack.transformText(value, scope);
    }

    Typeface bodyTypeface(boolean medium) {
        if (pack.bodyFont != null) {
            return Build.VERSION.SDK_INT >= 28
                    ? Typeface.create(pack.bodyFont, medium ? 500 : 400, false)
                    : pack.bodyFont;
        }
        return Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
    }

    Typeface headingTypeface() {
        Typeface base = pack.displayFont != null ? pack.displayFont : pack.bodyFont;
        if (Build.VERSION.SDK_INT >= 28) {
            return Typeface.create(base != null ? base : Typeface.SANS_SERIF, pack.headingWeight, false);
        }
        return Typeface.create(base != null ? base : Typeface.SANS_SERIF,
                pack.headingWeight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }

    static boolean isNight(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int sysColor(Context context, int resId, int fallback) {
        try {
            return context.getColor(resId);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    int dp(float value) {
        return Math.round(value * density);
    }

    float dpf(float value) {
        return value * density;
    }

    int cardColor() {
        return dark ? surfaceContainerHigh : surfaceBright;
    }

    int rippleColor() {
        return withAlpha(onSurface, dark ? 0x22 : 0x18);
    }

    static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | ((alpha & 0xff) << 24);
    }

    private static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    private static int lighten(int color, float amount) {
        return blend(color, Color.WHITE, amount);
    }

    private static int contrastOn(int bg) {
        return Color.luminance(bg) > 0.42f ? 0xff141418 : 0xffffffff;
    }

    private static int shiftHue(int color, float deg) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + deg) % 360f;
        return Color.HSVToColor(hsv);
    }

    @SuppressWarnings("deprecation")
    void applySystemBars(Activity activity, int barColor, boolean lightBars) {
        Window window = activity.getWindow();
        View decor = window.getDecorView();
        window.setStatusBarColor(barColor);
        window.setNavigationBarColor(barColor);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = decor != null ? decor.getWindowInsetsController() : null;
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(lightBars ? mask : 0, mask);
            } else if (decor != null) {
                int flags = decor.getSystemUiVisibility();
                int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility(lightBars ? (flags | lightFlags) : (flags & ~lightFlags));
            }
        } else if (decor != null) {
            int flags = decor.getSystemUiVisibility();
            int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(lightBars ? (flags | lightFlags) : (flags & ~lightFlags));
        }
    }

    void applyPageSystemBars(Activity activity) {
        applySystemBars(activity, surfaceContainer, Color.luminance(surfaceContainer) > 0.5f);
    }

    GradientDrawable rounded(int fillColor, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dpf(Math.max(0f, radiusDp)));
        return d;
    }

    GradientDrawable rounded(int fillColor, float topLeftDp, float topRightDp, float bottomRightDp, float bottomLeftDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        float tl = dpf(Math.max(0f, topLeftDp)), tr = dpf(Math.max(0f, topRightDp));
        float br = dpf(Math.max(0f, bottomRightDp)), bl = dpf(Math.max(0f, bottomLeftDp));
        d.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        return d;
    }

    GradientDrawable roundedStroked(int fillColor, float radiusDp, int strokeWidthDp, int strokeColor) {
        GradientDrawable d = rounded(fillColor, radiusDp);
        d.setStroke(dp(strokeWidthDp), strokeColor);
        return d;
    }

    Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor()), content, null);
    }

    Drawable rippleRounded(int fillColor, float radiusDp) {
        return ripple(rounded(fillColor, radiusDp));
    }

    Drawable rippleGroupItem(int fillColor, int position) {
        float outer = cornerOuterDp;
        float inner = cornerInnerDp;
        if (isVerticalList() || isAngularFlat()) {
            return ripple(rounded(fillColor, outer));
        }
        GradientDrawable shape;
        switch (position) {
            case Md3eWidgets.POS_TOP:
                shape = rounded(fillColor, outer, outer, inner, inner);
                break;
            case Md3eWidgets.POS_MIDDLE:
                shape = rounded(fillColor, inner, inner, inner, inner);
                break;
            case Md3eWidgets.POS_BOTTOM:
                shape = rounded(fillColor, inner, inner, outer, outer);
                break;
            default:
                shape = rounded(fillColor, outer);
                break;
        }
        return ripple(shape);
    }
}
