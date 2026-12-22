package org.nextaosp.dailyqa;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Read-only provider for Launcher3 QuickSpace & desktop menu.
 */
public class DailyQaProvider extends ContentProvider {
    public static final String AUTHORITY = "org.nextaosp.dailyqa.provider";
    public static final Uri URI_TODAY = Uri.parse("content://" + AUTHORITY + "/today");
    public static final Uri URI_FEATURED = Uri.parse("content://" + AUTHORITY + "/featured");

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        Context ctx = getContext();
        if (ctx == null) return null;
        String path = uri.getLastPathSegment();
        if ("today".equals(path)) {
            MatrixCursor c = new MatrixCursor(new String[]{"question_id", "author_name", "content", "ratio_percent"});
            if (DailyQaStore.isEasterEggEnabled(ctx)) {
                String id = DailyQaStore.getTodayId(ctx);
                String text = DailyQaStore.getTodayText(ctx);
                if (!id.isEmpty() && !text.isEmpty()) {
                    c.addRow(new Object[]{id, DailyQaStore.getTodayAuthor(ctx), text, DailyQaStore.getFeaturedRatio(ctx)});
                }
            }
            return c;
        }
        if ("featured".equals(path)) {
            MatrixCursor c = new MatrixCursor(new String[]{"question_id", "answer_id", "author_name", "summary", "ratio_percent"});
            if (DailyQaStore.isFeaturedEnabled(ctx) && DailyQaStore.getServerFeaturedEnabled(ctx)) {
                try {
                    JSONArray arr = new JSONArray(DailyQaStore.getFeaturedJson(ctx));
                    int max = Math.min(arr.length(), DailyQaStore.getFeaturedMax(ctx));
                    int ratio = DailyQaStore.getFeaturedRatio(ctx);
                    for (int i = 0; i < max; i++) {
                        JSONObject item = arr.getJSONObject(i);
                        c.addRow(new Object[]{
                                item.optString("question_id"),
                                item.optString("answer_id"),
                                item.optString("author_name"),
                                item.optString("summary"),
                                ratio
                        });
                    }
                } catch (Exception ignored) {
                }
            }
            return c;
        }
        return null;
    }

    @Override public String getType(Uri uri) { return "vnd.android.cursor.dir/vnd.nextaosp.dailyqa"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
