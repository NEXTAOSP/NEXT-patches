package org.aliveclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** MD3E dynamic wallpaper gallery, backed by the local Flyme cosmic/video catalogue. */
public final class DynamicLibraryActivity extends Activity {
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final ArrayList<Entry> entries = new ArrayList<>();
    private Md3eTheme theme;
    private PrismThemeClient.Watcher prismWatcher;

    private static final class Entry {
        int id;
        String name;
        String thumbnail;
        Bitmap bitmap;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            theme = new Md3eTheme(this);
            prismWatcher = new PrismThemeClient.Watcher(this, theme.pack.fingerprint);
            LinearLayout screen = Md3eWidgets.createScreen(
                    this, theme, "动态壁纸", true, 0, null, null);

            JSONArray catalogue = new JSONArray(AssetGl.text(getAssets(), "cosmic/catalog.json"));
            for (int i = 0; i < catalogue.length(); i++) {
                JSONObject item = catalogue.getJSONObject(i);
                Entry entry = new Entry();
                entry.id = item.getInt("id");
                entry.name = item.getString("name");
                entry.thumbnail = item.getString("thumbnail");
                entries.add(entry);
            }

            GridView grid = new GridView(this);
            grid.setNumColumns(3);
            grid.setClipToPadding(false);
            grid.setSelector(android.R.color.transparent);
            grid.setPadding(theme.dp(16), theme.dp(8), theme.dp(16), theme.dp(28));
            grid.setHorizontalSpacing(theme.dp(10));
            grid.setVerticalSpacing(theme.dp(14));
            Md3eWidgets.applySystemBarInsets(grid, false, true);

            BaseAdapter adapter = new BaseAdapter() {
                @Override public int getCount() { return entries.size(); }
                @Override public Object getItem(int p) { return entries.get(p); }
                @Override public long getItemId(int p) { return entries.get(p).id; }

                @Override public View getView(int p, View recycled, ViewGroup parent) {
                    LinearLayout cell;
                    ImageView image;
                    TextView label;
                    FrameLayout thumbBox;
                    if (recycled == null) {
                        cell = new LinearLayout(DynamicLibraryActivity.this);
                        cell.setOrientation(LinearLayout.VERTICAL);
                        cell.setGravity(Gravity.CENTER_HORIZONTAL);
                        cell.setBackground(theme.rippleRounded(theme.cardColor(), theme.cornerOuterDp));
                        cell.setPadding(theme.dp(6), theme.dp(6), theme.dp(6), theme.dp(10));

                        thumbBox = new FrameLayout(DynamicLibraryActivity.this);
                        thumbBox.setBackground(theme.rounded(theme.surfaceContainerHighest,
                                Math.max(0f, theme.cornerOuterDp - 5f)));
                        thumbBox.setClipToOutline(true);

                        image = new ImageView(DynamicLibraryActivity.this);
                        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        thumbBox.addView(image, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                        cell.addView(thumbBox, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(100)));

                        label = new TextView(DynamicLibraryActivity.this);
                        label.setTextSize(13f);
                        label.setTypeface(theme.bodyTypeface(true));
                        label.setTextColor(theme.onSurface);
                        label.setGravity(Gravity.CENTER);
                        label.setMaxLines(1);
                        label.setEllipsize(TextUtils.TruncateAt.END);
                        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lblLp.topMargin = theme.dp(8);
                        cell.addView(label, lblLp);

                        cell.setTag(new View[]{thumbBox, image, label});
                    } else {
                        cell = (LinearLayout) recycled;
                        View[] holder = (View[]) cell.getTag();
                        thumbBox = (FrameLayout) holder[0];
                        image = (ImageView) holder[1];
                        label = (TextView) holder[2];
                    }

                    Entry entry = entries.get(p);
                    int gridW = grid.getWidth() > 0 ? grid.getWidth() : getResources().getDisplayMetrics().widthPixels;
                    int cellW = Math.max(theme.dp(80),
                            (gridW - grid.getPaddingLeft() - grid.getPaddingRight() - 2 * grid.getHorizontalSpacing()) / 3);
                    int thumbSize = Math.max(theme.dp(64), cellW - theme.dp(12));
                    ViewGroup.LayoutParams boxLp = thumbBox.getLayoutParams();
                    if (boxLp.height != thumbSize) {
                        boxLp.height = thumbSize;
                        thumbBox.setLayoutParams(boxLp);
                    }

                    image.setImageBitmap(entry.bitmap);
                    label.setText(entry.name);
                    cell.setContentDescription(entry.name);
                    return cell;
                }
            };

            grid.setAdapter(adapter);
            screen.addView(grid, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            grid.setOnItemClickListener((parent, view, p, id) ->
                    startActivity(new Intent(this, MainActivity.class).putExtra("cosmic_variant", entries.get(p).id)));

            for (Entry entry : entries) {
                decoder.execute(() -> {
                    if (Thread.currentThread().isInterrupted()) return;
                    try (InputStream input = getAssets().open(
                            entry.thumbnail.indexOf('/') >= 0 ? entry.thumbnail : "cosmic/" + entry.thumbnail)) {
                        BitmapFactory.Options options = new BitmapFactory.Options();
                        options.inSampleSize = 2;
                        Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
                        runOnUiThread(() -> {
                            if (isDestroyed()) {
                                if (bitmap != null) bitmap.recycle();
                                return;
                            }
                            entry.bitmap = bitmap;
                            adapter.notifyDataSetChanged();
                        });
                    } catch (IOException error) {
                        android.util.Log.e("AliveClean", "Wallpaper thumbnail unavailable", error);
                    }
                });
            }
        } catch (Exception error) {
            SettingsScreen.fail(this, error);
        }
    }

    @Override protected void onDestroy() {
        if (prismWatcher != null) prismWatcher.close();
        decoder.shutdownNow();
        super.onDestroy();
    }
}
