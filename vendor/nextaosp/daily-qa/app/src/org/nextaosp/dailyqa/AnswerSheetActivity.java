package org.nextaosp.dailyqa;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Dedicated modal bottom-sheet opened when tapping the desktop QuickSpace easter egg.
 */
public class AnswerSheetActivity extends Activity {
    private static final int MAX_LEN = 200;

    private String mQuestionId;
    private String mQuestionText;
    private View mScrim;
    private LinearLayout mSheet;
    private Button mSubmitBtn;
    private TextView mErrorView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mQuestionId = getIntent().getStringExtra("question_id");
        mQuestionText = getIntent().getStringExtra("question_text");
        if (mQuestionId == null || mQuestionId.isEmpty()) {
            mQuestionId = DailyQaStore.getTodayId(this);
        }
        if (mQuestionText == null || mQuestionText.isEmpty()) {
            mQuestionText = DailyQaStore.getTodayText(this);
        }

        boolean night = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int cardBg = night ? Color.parseColor("#1D2026") : Color.parseColor("#FFFFFF");
        int innerBg = night ? Color.parseColor("#2A2E37") : Color.parseColor("#F2F4F8");
        int fg = night ? Color.parseColor("#EEF1F5") : Color.parseColor("#15181E");
        int subFg = night ? Color.parseColor("#9DA7B4") : Color.parseColor("#5C6470");
        int accent = Color.parseColor("#3B6DFF");

        FrameLayout root = new FrameLayout(this);
        mScrim = new View(this);
        mScrim.setBackgroundColor(Color.BLACK);
        mScrim.setAlpha(0f);
        mScrim.setOnClickListener(v -> dismissWithAnim());
        root.addView(mScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mSheet = new LinearLayout(this);
        mSheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardBg);
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        mSheet.setBackground(bg);
        mSheet.setPadding(dp(20), dp(12), dp(20), dp(22));
        mSheet.setClickable(true);

        // Drag handle
        View handle = new View(this);
        GradientDrawable hbg = new GradientDrawable();
        hbg.setColor(subFg);
        hbg.setCornerRadius(dp(2));
        handle.setBackground(hbg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(12);
        mSheet.addView(handle, hlp);

        // Header row
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.sheet_title);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(fg);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button closeBtn = new Button(this);
        closeBtn.setText(R.string.close);
        closeBtn.setAllCaps(false);
        closeBtn.setBackgroundColor(Color.TRANSPARENT);
        closeBtn.setTextColor(subFg);
        closeBtn.setOnClickListener(v -> dismissWithAnim());
        header.addView(closeBtn);
        mSheet.addView(header);

        // Question card
        TextView qView = new TextView(this);
        GradientDrawable qbg = new GradientDrawable();
        qbg.setColor(innerBg);
        qbg.setCornerRadius(dp(16));
        qView.setBackground(qbg);
        qView.setPadding(dp(14), dp(12), dp(14), dp(12));
        qView.setTextSize(16);
        qView.setTextColor(fg);
        qView.setText(mQuestionText.isEmpty() ? getString(R.string.no_today_question) : mQuestionText);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin = dp(10);
        qlp.bottomMargin = dp(12);
        mSheet.addView(qView, qlp);

        // Nickname input
        EditText nickInput = new EditText(this);
        nickInput.setHint(R.string.nickname_hint);
        nickInput.setText(DailyQaStore.getNickname(this));
        nickInput.setSingleLine(true);
        nickInput.setTextColor(fg);
        nickInput.setHintTextColor(subFg);
        nickInput.setBackground(roundBox(innerBg, 14));
        nickInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        nickInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = dp(10);
        mSheet.addView(nickInput, nlp);

        // Answer input
        EditText answerInput = new EditText(this);
        answerInput.setHint(R.string.answer_hint);
        answerInput.setMinLines(3);
        answerInput.setMaxLines(6);
        answerInput.setGravity(Gravity.TOP | Gravity.START);
        answerInput.setTextColor(fg);
        answerInput.setHintTextColor(subFg);
        answerInput.setBackground(roundBox(innerBg, 14));
        answerInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        answerInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_LEN)});
        mSheet.addView(answerInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView counter = new TextView(this);
        counter.setText("0/" + MAX_LEN);
        counter.setTextSize(12);
        counter.setTextColor(subFg);
        counter.setGravity(Gravity.END);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(4);
        mSheet.addView(counter, clp);

        answerInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                counter.setText(s.length() + "/" + MAX_LEN);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        mErrorView = new TextView(this);
        mErrorView.setTextColor(Color.parseColor("#E04848"));
        mErrorView.setTextSize(13);
        mErrorView.setVisibility(View.GONE);
        mSheet.addView(mErrorView);

        // Actions row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(12);

        Button allBtn = new Button(this);
        allBtn.setText(R.string.view_all_answers);
        allBtn.setAllCaps(false);
        allBtn.setTextColor(accent);
        allBtn.setBackgroundColor(Color.TRANSPARENT);
        allBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, DailyQaActivity.class));
            dismissWithAnim();
        });
        actions.addView(allBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mSubmitBtn = new Button(this);
        mSubmitBtn.setText(R.string.submit_answer);
        mSubmitBtn.setAllCaps(false);
        mSubmitBtn.setTextColor(Color.WHITE);
        mSubmitBtn.setBackground(roundBox(accent, 18));
        mSubmitBtn.setEnabled(!mQuestionId.isEmpty());
        mSubmitBtn.setOnClickListener(v -> submit(nickInput.getText().toString(), answerInput.getText().toString()));
        actions.addView(mSubmitBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mSheet.addView(actions, alp);

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(mSheet, slp);
        setContentView(root);

        // Spring enter animation
        mSheet.setTranslationY(dp(360));
        mScrim.animate().alpha(0.45f).setDuration(220).start();
        mSheet.animate().translationY(0f).setDuration(320)
                .setInterpolator(new OvershootInterpolator(0.75f)).start();
    }

    private void submit(String nick, String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            mErrorView.setText(R.string.empty_answer);
            mErrorView.setVisibility(View.VISIBLE);
            return;
        }
        mErrorView.setVisibility(View.GONE);
        mSubmitBtn.setEnabled(false);
        DailyQaStore.saveNickname(this, nick);
        new Thread(() -> {
            try {
                DailyQaApi.submitAnswer(mQuestionId, DailyQaStore.getDeviceHash(this), nick, trimmed);
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.submitted_pending, Toast.LENGTH_SHORT).show();
                    dismissWithAnim();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mSubmitBtn.setEnabled(true);
                    mErrorView.setText(getString(R.string.submit_failed, e.getMessage()));
                    mErrorView.setVisibility(View.VISIBLE);
                });
            }
        }).start();
    }

    private void dismissWithAnim() {
        mScrim.animate().alpha(0f).setDuration(180).start();
        mSheet.animate().translationY(dp(380)).setDuration(180)
                .withEndAction(() -> {
                    finish();
                    overridePendingTransition(0, 0);
                }).start();
    }

    @Override
    public void onBackPressed() {
        dismissWithAnim();
    }

    private GradientDrawable roundBox(int color, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
