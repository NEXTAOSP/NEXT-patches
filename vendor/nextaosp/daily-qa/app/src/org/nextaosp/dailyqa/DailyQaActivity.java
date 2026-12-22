package org.nextaosp.dailyqa;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Dedicated Q&A browser page: today's question, featured-first answers,
 * daily question submission, and personal submission review statuses.
 */
public class DailyQaActivity extends Activity {
    private LinearLayout mAnswersContainer;
    private TextView mQuestionTextView;
    private TextView mQuestionMetaView;
    private String mQuestionId = "";
    private String mQuestionText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        // Top actions
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        TextView header = new TextView(this);
        header.setText(R.string.app_name);
        header.setTextSize(20);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(header, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button mineBtn = new Button(this);
        mineBtn.setText(R.string.my_submissions);
        mineBtn.setAllCaps(false);
        mineBtn.setOnClickListener(v -> showMineDialog());
        topBar.addView(mineBtn);

        Button refreshBtn = new Button(this);
        refreshBtn.setText(R.string.refresh);
        refreshBtn.setAllCaps(false);
        refreshBtn.setOnClickListener(v -> loadData());
        topBar.addView(refreshBtn);
        root.addView(topBar);

        // Today question card
        LinearLayout qCard = new LinearLayout(this);
        qCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable qbg = new GradientDrawable();
        qbg.setColor(Color.parseColor("#232A38"));
        qbg.setCornerRadius(dp(18));
        qCard.setBackground(qbg);
        qCard.setPadding(dp(16), dp(16), dp(16), dp(16));

        mQuestionTextView = new TextView(this);
        mQuestionTextView.setTextSize(17);
        mQuestionTextView.setTextColor(Color.WHITE);
        mQuestionTextView.setText(DailyQaStore.getTodayText(this).isEmpty()
                ? getString(R.string.no_today_question) : DailyQaStore.getTodayText(this));
        qCard.addView(mQuestionTextView);

        mQuestionMetaView = new TextView(this);
        mQuestionMetaView.setTextSize(12);
        mQuestionMetaView.setTextColor(Color.parseColor("#AEB8C7"));
        qCard.addView(mQuestionMetaView);

        LinearLayout qActions = new LinearLayout(this);
        qActions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qalp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qalp.topMargin = dp(12);

        Button answerBtn = new Button(this);
        answerBtn.setText(R.string.answer_now);
        answerBtn.setAllCaps(false);
        answerBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, AnswerSheetActivity.class)
                    .putExtra("question_id", mQuestionId)
                    .putExtra("question_text", mQuestionText));
        });
        qActions.addView(answerBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button askBtn = new Button(this);
        askBtn.setText(R.string.ask_daily);
        askBtn.setAllCaps(false);
        askBtn.setOnClickListener(v -> showAskDialog());
        qActions.addView(askBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        qCard.addView(qActions, qalp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(12);
        clp.bottomMargin = dp(12);
        root.addView(qCard, clp);

        ScrollView scroll = new ScrollView(this);
        mAnswersContainer = new LinearLayout(this);
        mAnswersContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(mAnswersContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        loadData();
    }

    private void loadData() {
        new Thread(() -> {
            try {
                DailyQaSyncService.syncNow(this);
                JSONObject today = DailyQaApi.getToday();
                JSONObject q = today.optJSONObject("question");
                int ansCount = today.optInt("answer_count", 0);
                int featCount = today.optInt("featured_count", 0);
                JSONArray answers = new JSONArray();
                if (q != null) {
                    mQuestionId = q.optString("id");
                    mQuestionText = q.optString("content");
                    JSONObject ansResp = DailyQaApi.getAnswers(mQuestionId);
                    JSONArray tmp = ansResp.optJSONArray("answers");
                    if (tmp != null) answers = tmp;
                } else {
                    mQuestionId = "";
                    mQuestionText = "";
                }
                final JSONArray finalAnswers = answers;
                final String qText = mQuestionText;
                runOnUiThread(() -> {
                    mQuestionTextView.setText(qText.isEmpty() ? getString(R.string.no_today_question) : qText);
                    mQuestionMetaView.setText("回答 " + ansCount + " · 精选 " + featCount);
                    renderAnswers(finalAnswers);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        getString(R.string.submit_failed, e.getMessage()), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void renderAnswers(JSONArray arr) {
        mAnswersContainer.removeAllViews();
        if (arr.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.no_answers);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(24), 0, dp(24));
            mAnswersContainer.addView(empty);
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject a = arr.optJSONObject(i);
            if (a == null) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(a.optBoolean("is_featured") ? Color.parseColor("#28344E") : Color.parseColor("#1B1F27"));
            bg.setCornerRadius(dp(14));
            card.setBackground(bg);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView author = new TextView(this);
            String label = a.optString("author_name");
            if (a.optBoolean("is_featured")) {
                label = "★ " + getString(R.string.featured_badge) + " · " + label;
            }
            author.setText(label);
            author.setTextSize(13);
            author.setTypeface(Typeface.DEFAULT_BOLD);
            author.setTextColor(Color.parseColor("#9EB6FF"));
            card.addView(author);

            TextView body = new TextView(this);
            body.setText(a.optString("content"));
            body.setTextSize(15);
            body.setTextColor(Color.parseColor("#ECEFF4"));
            body.setPadding(0, dp(6), 0, 0);
            card.addView(body);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            mAnswersContainer.addView(card, lp);
        }
    }

    private void showAskDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);

        EditText nick = new EditText(this);
        nick.setHint(R.string.nickname_hint);
        nick.setText(DailyQaStore.getNickname(this));
        nick.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        box.addView(nick);

        EditText content = new EditText(this);
        content.setHint(R.string.question_hint);
        content.setMinLines(3);
        content.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        box.addView(content);

        new AlertDialog.Builder(this)
                .setTitle(R.string.ask_daily)
                .setView(box)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.submit_answer, (d, w) -> {
                    String n = nick.getText().toString().trim();
                    String c = content.getText().toString().trim();
                    if (c.isEmpty()) return;
                    DailyQaStore.saveNickname(this, n);
                    new Thread(() -> {
                        try {
                            DailyQaApi.submitQuestion(DailyQaStore.getDeviceHash(this), n, c);
                            runOnUiThread(() -> Toast.makeText(this,
                                    R.string.question_submitted, Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            runOnUiThread(() -> Toast.makeText(this,
                                    getString(R.string.submit_failed, e.getMessage()), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                })
                .show();
    }

    private void showMineDialog() {
        new Thread(() -> {
            try {
                JSONObject mine = DailyQaApi.getMine(DailyQaStore.getDeviceHash(this));
                StringBuilder sb = new StringBuilder();
                appendMine(sb, "问题", mine.optJSONArray("questions"));
                appendMine(sb, "回答", mine.optJSONArray("answers"));
                String msg = sb.length() == 0 ? getString(R.string.no_submissions) : sb.toString();
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle(R.string.my_submissions)
                        .setMessage(msg)
                        .setPositiveButton(R.string.close, null)
                        .show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        getString(R.string.submit_failed, e.getMessage()), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void appendMine(StringBuilder sb, String type, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String st = o.optString("status");
            String stLabel = "approved".equals(st) ? getString(R.string.status_approved)
                    : "rejected".equals(st) ? getString(R.string.status_rejected)
                    : getString(R.string.status_pending);
            sb.append("[").append(type).append(" · ").append(stLabel).append("] ")
                    .append(o.optString("content")).append("\n");
            String reason = o.optString("reject_reason");
            if (!reason.isEmpty()) {
                sb.append("  原因：").append(reason).append("\n");
            }
            sb.append("\n");
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
