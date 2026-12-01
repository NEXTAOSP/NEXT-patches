package org.aliveclean;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.List;

/**
 * PrismEngine-driven UI widgets.
 * Renders Axion MD3 Expressive by default, and dynamically adapts to Metro PanoramaPivot,
 * TileGrid, AngularFlat controls, FullBleedBand overlays, custom fonts, and text transforms
 * whenever a .prism theme pack is active.
 */
final class Md3eWidgets {
    static final int POS_SINGLE = 0;
    static final int POS_TOP = 1;
    static final int POS_MIDDLE = 2;
    static final int POS_BOTTOM = 3;

    static final class ItemSpec {
        final int icon;
        final int iconBg;
        final int iconTint;
        final String title;
        final String subtitle;
        final View.OnClickListener click;

        ItemSpec(int icon, int iconBg, int iconTint, String title, String subtitle, View.OnClickListener click) {
            this.icon = icon;
            this.iconBg = iconBg;
            this.iconTint = iconTint;
            this.title = title;
            this.subtitle = subtitle;
            this.click = click;
        }
    }

    static int groupPosition(int index, int count) {
        if (count <= 1) return POS_SINGLE;
        if (index == 0) return POS_TOP;
        if (index == count - 1) return POS_BOTTOM;
        return POS_MIDDLE;
    }

    /** Edge-to-edge inset helper that adds status/nav/cutout padding cleanly. */
    static void applySystemBarInsets(View target, boolean top, boolean bottom) {
        final int padL = target.getPaddingLeft();
        final int padT = target.getPaddingTop();
        final int padR = target.getPaddingRight();
        final int padB = target.getPaddingBottom();
        target.setOnApplyWindowInsetsListener((view, insets) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = bars.left;
                t = top ? bars.top : 0;
                r = bars.right;
                b = bottom ? bars.bottom : 0;
            } else {
                l = insets.getSystemWindowInsetLeft();
                t = top ? insets.getSystemWindowInsetTop() : 0;
                r = insets.getSystemWindowInsetRight();
                b = bottom ? insets.getSystemWindowInsetBottom() : 0;
            }
            view.setPadding(padL + l, padT + t, padR + r, padB + b);
            return insets;
        });
        target.requestApplyInsets();
    }

    /** Expressive press feedback (subtle scale or Metro angular tilt/press). */
    static void attachPressScale(View view, float pressedScale) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(100).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            }
            return false;
        });
    }

    /**
     * Prism-aware page shell:
     * - MD3E (BottomBar/FloatingCapsule): Axion expressive top bar with tonal circular buttons.
     * - Metro (PanoramaPivot): Large pivot display title + angular flat navigation/action chrome.
     */
    static LinearLayout createScreen(Activity activity, Md3eTheme theme, String title,
                                     boolean showBack, int actionIcon, String actionDesc,
                                     View.OnClickListener onAction) {
        LinearLayout screen = new LinearLayout(activity);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(theme.surfaceContainer);
        applySystemBarInsets(screen, true, false);

        int padH = theme.dp(theme.outerPaddingDp);

        if (theme.isPanoramaPivot()) {
            // Metro Panorama Pivot header: compact top action row + giant pivot title
            if (showBack || (actionIcon != 0 && onAction != null)) {
                LinearLayout navRow = new LinearLayout(activity);
                navRow.setOrientation(LinearLayout.HORIZONTAL);
                navRow.setGravity(Gravity.CENTER_VERTICAL);
                navRow.setPadding(padH, theme.dp(10), padH, 0);
                if (showBack) {
                    View backBtn = tonalIconButton(activity, theme, Md3eIcons.ARROW_BACK, "返回", v -> activity.finish());
                    navRow.addView(backBtn, new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40)));
                }
                navRow.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
                if (actionIcon != 0 && onAction != null) {
                    View actionBtn = tonalIconButton(activity, theme, actionIcon, actionDesc, onAction);
                    navRow.addView(actionBtn, new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40)));
                }
                screen.addView(navRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            TextView pivotTitle = new TextView(activity);
            pivotTitle.setText(theme.text(title, "Title"));
            pivotTitle.setTextSize(Math.min(44f, theme.pack.pivotTitleSize));
            pivotTitle.setTypeface(theme.headingTypeface());
            pivotTitle.setTextColor(theme.onSurface);
            pivotTitle.setMaxLines(1);
            pivotTitle.setEllipsize(TextUtils.TruncateAt.END);
            pivotTitle.setPadding(padH, theme.dp(4), padH, theme.dp(10));
            screen.addView(pivotTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            LinearLayout topBar = new LinearLayout(activity);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(padH, theme.dp(10), padH, theme.dp(8));

            if (showBack) {
                View backBtn = tonalIconButton(activity, theme, Md3eIcons.ARROW_BACK, "返回", v -> activity.finish());
                LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40));
                backLp.setMarginEnd(theme.dp(12));
                topBar.addView(backBtn, backLp);
            }

            TextView titleView = new TextView(activity);
            titleView.setText(theme.text(title, "Title"));
            titleView.setTextSize(showBack ? 22f : 26f);
            titleView.setTypeface(theme.headingTypeface());
            titleView.setTextColor(theme.onSurface);
            titleView.setMaxLines(1);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (!showBack) titleLp.setMarginStart(theme.dp(4));
            topBar.addView(titleView, titleLp);

            if (actionIcon != 0 && onAction != null) {
                View actionBtn = tonalIconButton(activity, theme, actionIcon, actionDesc, onAction);
                LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40));
                actionLp.setMarginStart(theme.dp(8));
                topBar.addView(actionBtn, actionLp);
            }

            screen.addView(topBar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        activity.setContentView(screen);
        theme.applyPageSystemBars(activity);
        PrismThemeClient.markFirstFrameStable(activity, screen);
        return screen;
    }

    /** Tonal icon button (circular in MD3E, angular bordered in Metro). */
    static FrameLayout tonalIconButton(Context context, Md3eTheme theme, int iconKind,
                                       String contentDescription, View.OnClickListener listener) {
        FrameLayout btn = new FrameLayout(context);
        if (theme.isAngularFlat()) {
            btn.setBackground(theme.ripple(theme.roundedStroked(
                    theme.cardColor(), theme.cornerOuterDp, 1, theme.outline)));
        } else {
            btn.setBackground(theme.rippleRounded(theme.secondaryContainer, 20f));
        }
        btn.setContentDescription(contentDescription);
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(listener);

        ImageView iv = new ImageView(context);
        iv.setImageDrawable(Md3eIcons.icon(iconKind,
                theme.isAngularFlat() ? theme.onSurface : theme.onSecondaryContainer,
                theme.dp(20)));
        btn.addView(iv, new FrameLayout.LayoutParams(theme.dp(20), theme.dp(20), Gravity.CENTER));
        attachPressScale(btn, 0.93f);
        return btn;
    }

    /** ScrollView with bottom navigation bar inset padding. */
    static ScrollView createScrollContainer(Context context, Md3eTheme theme, LinearLayout outContent) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        int padH = theme.dp(theme.outerPaddingDp);
        outContent.setOrientation(LinearLayout.VERTICAL);
        outContent.setPadding(padH, theme.dp(4), padH, theme.dp(28));
        applySystemBarInsets(outContent, false, true);
        scroll.addView(outContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** Section header (respects Prism showSectionHeading, headingTypeface & text pipeline). */
    static TextView sectionHeader(Context context, Md3eTheme theme, String title) {
        TextView tv = new TextView(context);
        tv.setText(theme.text(title, "Section"));
        tv.setTextSize(theme.isPanoramaPivot() ? 16f : 14f);
        tv.setTypeface(theme.headingTypeface());
        tv.setTextColor(theme.isPanoramaPivot() ? theme.onSurface : theme.primary);
        tv.setPadding(
                theme.isPanoramaPivot() ? 0 : theme.dp(12),
                theme.dp(18),
                theme.dp(12),
                theme.dp(8));
        if (!theme.pack.showSectionHeading) tv.setVisibility(View.GONE);
        return tv;
    }

    /**
     * Render a collection of items using the active Prism CollectionTopology:
     * - tile_grid (Metro): 2-column angular live tiles with accent/surface fill.
     * - grouped_cards (MD3E): Axion segmented preference group.
     * - vertical_list: Flat vertical rows.
     */
    static void addCollection(Context context, Md3eTheme theme, LinearLayout parent, List<ItemSpec> items) {
        if (items.isEmpty()) return;
        if (theme.isTileGrid()) {
            int gapPx = theme.dp(Math.max(6f, theme.gapDp));
            int tileH = theme.dp(Math.max(108f, theme.pack.tileTrackHeight * 1.65f));
            for (int i = 0; i < items.size(); i += 2) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rowLp.topMargin = gapPx;

                ItemSpec left = items.get(i);
                View leftTile = metroTile(context, theme, left, i % 3 == 0);
                LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, tileH, 1f);
                row.addView(leftTile, leftLp);

                if (i + 1 < items.size()) {
                    ItemSpec right = items.get(i + 1);
                    View rightTile = metroTile(context, theme, right, (i + 1) % 3 == 0);
                    LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, tileH, 1f);
                    rightLp.setMarginStart(gapPx);
                    row.addView(rightTile, rightLp);
                } else {
                    View spacer = new View(context);
                    LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, tileH, 1f);
                    spLp.setMarginStart(gapPx);
                    row.addView(spacer, spLp);
                }
                parent.addView(row, rowLp);
            }
            return;
        }

        for (int i = 0; i < items.size(); i++) {
            ItemSpec s = items.get(i);
            int pos = groupPosition(i, items.size());
            View row = preferenceRow(
                    context, theme, pos, s.icon, s.iconBg, s.iconTint, s.title, s.subtitle, s.click);
            parent.addView(row, groupItemParams(theme, i == items.size() - 1));
        }
    }

    private static FrameLayout metroTile(Context context, Md3eTheme theme, ItemSpec spec, boolean accentFill) {
        FrameLayout tile = new FrameLayout(context);
        int bgColor = accentFill ? theme.primary : theme.cardColor();
        int fgColor = accentFill ? theme.onPrimary : theme.onSurface;
        int subColor = accentFill ? Md3eTheme.withAlpha(theme.onPrimary, 0xcc) : theme.onSurfaceVariant;
        tile.setBackground(theme.rippleRounded(bgColor, theme.cornerOuterDp));
        tile.setPadding(theme.dp(14), theme.dp(14), theme.dp(14), theme.dp(12));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(spec.click);
        tile.setContentDescription(spec.title);
        attachPressScale(tile, 0.96f);

        if (spec.icon != 0) {
            ImageView iv = new ImageView(context);
            iv.setImageDrawable(Md3eIcons.icon(spec.icon, fgColor, theme.dp(28)));
            tile.addView(iv, new FrameLayout.LayoutParams(theme.dp(28), theme.dp(28), Gravity.TOP | Gravity.START));
        }

        LinearLayout bottom = new LinearLayout(context);
        bottom.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(context);
        titleTv.setText(theme.text(spec.title, "Title"));
        titleTv.setTextSize(15f);
        titleTv.setTypeface(theme.headingTypeface());
        titleTv.setTextColor(fgColor);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        bottom.addView(titleTv);

        if (spec.subtitle != null && !spec.subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(spec.subtitle);
            subTv.setTextSize(11.5f);
            subTv.setTypeface(theme.bodyTypeface(false));
            subTv.setTextColor(subColor);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = theme.dp(2);
            bottom.addView(subTv, sLp);
        }
        tile.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return tile;
    }

    /** Segmented preference row (MD3E rounded group or AngularFlat row). */
    static LinearLayout preferenceRow(Context context, Md3eTheme theme, int position,
                                      int iconKind, int iconBgColor, int iconTintColor,
                                      String title, String subtitle,
                                      View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(theme.dp(72));
        row.setPadding(theme.dp(16), theme.dp(14), theme.dp(16), theme.dp(14));
        row.setBackground(theme.rippleGroupItem(theme.cardColor(), position));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(onClick);
        row.setContentDescription(title);

        if (iconKind != 0) {
            FrameLayout badge = new FrameLayout(context);
            float badgeRadius = theme.isAngularFlat() ? theme.cornerOuterDp : 20f;
            badge.setBackground(theme.rounded(theme.isAngularFlat() ? theme.primary : iconBgColor, badgeRadius));
            ImageView iv = new ImageView(context);
            iv.setImageDrawable(Md3eIcons.icon(
                    iconKind,
                    theme.isAngularFlat() ? theme.onPrimary : iconTintColor,
                    theme.dp(22)));
            badge.addView(iv, new FrameLayout.LayoutParams(theme.dp(22), theme.dp(22), Gravity.CENTER));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(theme.dp(40), theme.dp(40));
            badgeLp.setMarginEnd(theme.dp(14));
            row.addView(badge, badgeLp);
        }

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(context);
        titleTv.setText(theme.text(title, "Title"));
        titleTv.setTextSize(16f);
        titleTv.setTypeface(theme.bodyTypeface(true));
        titleTv.setTextColor(theme.onSurface);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextSize(13f);
            subTv.setTypeface(theme.bodyTypeface(false));
            subTv.setTextColor(theme.onSurfaceVariant);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = theme.dp(2);
            texts.addView(subTv, subLp);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(context);
        chevron.setImageDrawable(Md3eIcons.icon(Md3eIcons.CHEVRON_RIGHT, theme.onSurfaceVariant, theme.dp(20)));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(theme.dp(20), theme.dp(20));
        chevLp.setMarginStart(theme.dp(8));
        row.addView(chevron, chevLp);

        return row;
    }

    static LinearLayout.LayoutParams groupItemParams(Md3eTheme theme, boolean isLast) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = isLast ? 0 : theme.dp(theme.groupGapDp);
        return lp;
    }

    /** Primary or Tonal action button (pill in MD3E, sharp angular in Metro). */
    static TextView pillButton(Context context, Md3eTheme theme, String label, boolean filled,
                               View.OnClickListener onClick) {
        TextView btn = new TextView(context);
        btn.setText(theme.text(label, "Action"));
        btn.setTextSize(15f);
        btn.setTypeface(theme.bodyTypeface(true));
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(theme.dp(46));
        btn.setPadding(theme.dp(22), theme.dp(10), theme.dp(22), theme.dp(10));
        btn.setTextColor(filled ? theme.onPrimary : theme.onSecondaryContainer);
        if (theme.isAngularFlat() && !filled) {
            btn.setBackground(theme.ripple(theme.roundedStroked(
                    theme.cardColor(), theme.cornerOuterDp, 1, theme.outline)));
            btn.setTextColor(theme.onSurface);
        } else {
            btn.setBackground(theme.rippleRounded(
                    filled ? theme.primary : theme.secondaryContainer,
                    theme.cornerPillDp));
        }
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(onClick);
        attachPressScale(btn, 0.96f);
        return btn;
    }

    /** Style a standard SeekBar with Prism primary tinting. */
    static void styleSeekBar(SeekBar seek, Md3eTheme theme) {
        seek.setThumbTintList(ColorStateList.valueOf(theme.primary));
        seek.setProgressTintList(ColorStateList.valueOf(theme.primary));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(theme.surfaceContainerHighest));
    }

    /** Build a Prism-aware dialog (MD3E rounded modal or Metro full-bleed band). */
    static Dialog createDialog(Context context, Md3eTheme theme, String title,
                               CharSequence[] items, DialogInterface.OnClickListener selection,
                               View customContent) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        boolean band = theme.isFullBleedOverlay();
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(theme.rounded(theme.surfaceContainerHigh, band ? 0f : theme.cornerLargeDp));
        container.setPadding(theme.dp(20), theme.dp(22), theme.dp(20), theme.dp(16));

        if (title != null && !title.isEmpty()) {
            TextView titleTv = new TextView(context);
            titleTv.setText(theme.text(title, "Title"));
            titleTv.setTextSize(20f);
            titleTv.setTypeface(theme.headingTypeface());
            titleTv.setTextColor(theme.onSurface);
            titleTv.setPadding(theme.dp(4), 0, theme.dp(4), theme.dp(14));
            container.addView(titleTv);
        }

        if (items != null && items.length > 0) {
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < items.length; i++) {
                final int index = i;
                int pos = groupPosition(i, items.length);
                TextView itemTv = new TextView(context);
                itemTv.setText(items[i]);
                itemTv.setTextSize(16f);
                itemTv.setTypeface(theme.bodyTypeface(false));
                itemTv.setTextColor(theme.onSurface);
                itemTv.setGravity(Gravity.CENTER_VERTICAL);
                itemTv.setMinHeight(theme.dp(52));
                itemTv.setPadding(theme.dp(16), theme.dp(12), theme.dp(16), theme.dp(12));
                itemTv.setBackground(theme.rippleGroupItem(theme.cardColor(), pos));
                itemTv.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (selection != null) selection.onClick(dialog, index);
                });
                list.addView(itemTv, groupItemParams(theme, i == items.length - 1));
            }
            container.addView(list, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (customContent != null) {
            container.addView(customContent, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(0, theme.dp(14), 0, 0);

        TextView cancelBtn = new TextView(context);
        cancelBtn.setText(theme.text("取消", "Action"));
        cancelBtn.setTextSize(14f);
        cancelBtn.setTypeface(theme.bodyTypeface(true));
        cancelBtn.setTextColor(theme.primary);
        cancelBtn.setPadding(theme.dp(16), theme.dp(10), theme.dp(16), theme.dp(10));
        cancelBtn.setBackground(theme.rippleRounded(Color.TRANSPARENT, theme.cornerPillDp));
        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        footer.addView(cancelBtn);
        container.addView(footer);

        FrameLayout wrapper = new FrameLayout(context);
        int pad = band ? 0 : theme.dp(20);
        wrapper.setPadding(pad, pad, pad, pad);
        wrapper.addView(container, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(wrapper);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new GradientDrawable());
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dialog;
    }

    /** Axion-style WallpaperCard hero banner (adapts corner radius & badges to active Prism pack). */
    static FrameLayout wallpaperHeroCard(Context context, Md3eTheme theme, Drawable artwork,
                                         String title, String subtitle, String badgeText,
                                         int heightDp, View.OnClickListener onClick) {
        FrameLayout card = new FrameLayout(context);
        card.setBackground(theme.roundedStroked(theme.cardColor(), theme.cornerLargeDp, 1,
                Md3eTheme.withAlpha(theme.outlineVariant, 0x66)));
        card.setClipToOutline(true);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(onClick);
        card.setContentDescription(title);

        if (artwork != null) {
            ImageView iv = new ImageView(context);
            iv.setImageDrawable(artwork);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            View fallback = new View(context);
            GradientDrawable grad = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{theme.primaryContainer, theme.tertiaryContainer});
            fallback.setBackground(grad);
            card.addView(fallback, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        View scrim = new View(context);
        GradientDrawable scrimBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x44000000, 0xbb000000});
        scrim.setBackground(scrimBg);
        card.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (badgeText != null && !badgeText.isEmpty()) {
            TextView badge = new TextView(context);
            badge.setText(theme.text(badgeText, "Badge"));
            badge.setTextSize(12f);
            badge.setTypeface(theme.bodyTypeface(true));
            badge.setTextColor(Color.WHITE);
            badge.setBackground(theme.rounded(0x66000000, theme.cornerPillDp));
            badge.setPadding(theme.dp(12), theme.dp(5), theme.dp(12), theme.dp(5));
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            badgeLp.setMargins(0, theme.dp(14), theme.dp(14), 0);
            card.addView(badge, badgeLp);
        }

        LinearLayout bottomRow = new LinearLayout(context);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.BOTTOM);
        bottomRow.setPadding(theme.dp(20), theme.dp(16), theme.dp(18), theme.dp(18));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(context);
        titleTv.setText(theme.text(title, "Title"));
        titleTv.setTextSize(22f);
        titleTv.setTypeface(theme.headingTypeface());
        titleTv.setTextColor(Color.WHITE);
        texts.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextSize(13f);
            subTv.setTypeface(theme.bodyTypeface(false));
            subTv.setTextColor(0xd9ffffff);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = theme.dp(3);
            texts.addView(subTv, subLp);
        }
        bottomRow.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout arrowPill = new FrameLayout(context);
        arrowPill.setBackground(theme.rounded(0x44ffffff, theme.isAngularFlat() ? theme.cornerOuterDp : 18f));
        ImageView arrowIv = new ImageView(context);
        arrowIv.setImageDrawable(Md3eIcons.icon(Md3eIcons.CHEVRON_RIGHT, Color.WHITE, theme.dp(18)));
        arrowPill.addView(arrowIv, new FrameLayout.LayoutParams(theme.dp(18), theme.dp(18), Gravity.CENTER));
        bottomRow.addView(arrowPill, new LinearLayout.LayoutParams(theme.dp(34), theme.dp(34)));

        card.addView(bottomRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        card.setForeground(theme.rippleRounded(Color.TRANSPARENT, theme.cornerLargeDp));
        attachPressScale(card, 0.97f);
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(heightDp)));
        return card;
    }
}
