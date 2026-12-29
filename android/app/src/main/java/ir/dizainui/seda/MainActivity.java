package ir.dizainui.seda;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

/**
 * Clean home: record, transcript, history, settings entry.
 * Permissions are asked once in Welcome and managed quietly in Settings —
 * never here.
 */
public class MainActivity extends Activity {
    private final AudioRecorder recorder = new AudioRecorder();
    private TextView transcript, status, timer;
    private Ui.WaveView wave;
    private Button micButton, bubbleButton;
    private LinearLayout historyBox, langSlot;
    private EditText search;
    private boolean recording, busy;
    private String themeSig = "";

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!History.welcomed(this)) {
            startActivity(new Intent(this, WelcomeActivity.class));
            finish();
            return;
        }
        themeSig = Ui.applyTheme(this);
        buildUi();
        refreshLang();
        refreshHistory();
        refreshBubbleButton();
    }

    @Override protected void onResume() {
        super.onResume();
        // Theme may have changed in Settings.
        if (!Ui.applyTheme(this).equals(themeSig)) {
            recreate();
            return;
        }
        refreshLang();
        refreshHistory();
        refreshBubbleButton();
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Ui.CANVAS);
        getWindow().setNavigationBarColor(Ui.CANVAS);
        FrameLayout root = Widgets.rootWithGiant(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 22), Ui.dp(this, 112), Ui.dp(this, 22), Ui.dp(this, 40));
        scroll.addView(col);
        root.addView(scroll);

        // Header: title + settings entry
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Widgets.text(this, "صدا", 40, Ui.INK, true));
        titles.addView(Widgets.text(this,
                "حرف بزن، متن تحویل بگیر. روی گوشی، بدون اینترنت.", 14, Ui.MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button settings = Widgets.pill(this, "تنظیمات", Ui.CHIP, Ui.INK);
        settings.setContentDescription("تنظیمات صدا");
        settings.setOnClickListener(v -> {
            Ui.haptic(v);
            startActivity(new Intent(this, SettingsActivity.class));
        });
        head.addView(settings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 52)));
        col.addView(head);

        // Language
        langSlot = new LinearLayout(this);
        langSlot.setOrientation(LinearLayout.VERTICAL);
        col.addView(langSlot, Widgets.matchTop(this, 22));

        // Transcript card
        LinearLayout tCard = Widgets.card(this);
        status = Widgets.text(this, "آماده‌ام", 13, Ui.PURPLE, true);
        tCard.addView(status);
        transcript = Widgets.text(this, "متنت اینجا میاد…", 19, Ui.INK, false);
        transcript.setTextIsSelectable(true);
        transcript.setMinHeight(Ui.dp(this, 92));
        tCard.addView(transcript, Widgets.matchTop(this, 10));
        wave = new Ui.WaveView(this);
        tCard.addView(wave, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44), 8));
        timer = Widgets.text(this, "00:00", 13, Ui.MUTED, false);
        timer.setGravity(Gravity.CENTER);
        tCard.addView(timer, Widgets.matchTop(this, 2));
        col.addView(tCard, Widgets.matchTop(this, 16));

        micButton = Widgets.pill(this, "شروع ضبط", Ui.INK, Ui.ON_INK);
        micButton.setTextSize(17);
        micButton.setContentDescription("شروع یا پایان ضبط");
        micButton.setOnClickListener(v -> toggleRecord());
        col.addView(micButton, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 68), 16));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button copy = Widgets.pill(this, "کپی", Ui.CHIP, Ui.INK);
        Button share = Widgets.pill(this, "اشتراک", Ui.CHIP, Ui.INK);
        copy.setOnClickListener(v -> copyText(transcript.getText().toString()));
        share.setOnClickListener(v -> shareText(transcript.getText().toString()));
        LinearLayout.LayoutParams ah = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
        ah.setMarginEnd(Ui.dp(this, 8));
        actions.addView(copy, ah);
        actions.addView(share, new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f));
        col.addView(actions, Widgets.matchTop(this, 10));

        // Floating bubble quick toggle (setup lives in Settings/Welcome)
        bubbleButton = Widgets.pill(this, "حباب شناور", Ui.CHIP, Ui.INK);
        bubbleButton.setOnClickListener(v -> toggleBubble());
        col.addView(bubbleButton, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56), 10));

        // History + search
        col.addView(Widgets.text(this, "تاریخچه", 18, Ui.INK, true),
                Widgets.matchTop(this, 28));
        search = new EditText(this);
        search.setHint("جستجو در تاریخچه…");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.INK);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setBackground(Ui.rounded(Ui.CARD, 999, this));
        search.setPadding(Ui.dp(this, 20), Ui.dp(this, 14),
                Ui.dp(this, 20), Ui.dp(this, 14));
        search.setContentDescription("جستجو در تاریخچه");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                refreshHistory();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        col.addView(search, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 12));
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(historyBox, Widgets.matchTop(this, 6));

        TextView foot = Widgets.text(this, "TinyASR · روی گوشی · آفلاین", 12, Ui.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        col.addView(foot, Widgets.matchTop(this, 26));

        setContentView(root);
        Ui.enter(col);
    }

    private void refreshLang() {
        if (langSlot == null) return;
        langSlot.removeAllViews();
        boolean fa = ModelManager.FA.equals(History.lang(this));
        langSlot.addView(Widgets.segmented(this,
                new String[]{"فارسی", "English"}, fa ? 0 : 1, idx -> {
                    History.setLang(this, idx == 0 ? ModelManager.FA : ModelManager.EN);
                    refreshLang();
                }));
    }

    private void refreshBubbleButton() {
        if (bubbleButton == null) return;
        boolean on = BubbleService.isRunning();
        bubbleButton.setText(on ? "حباب شناور روشنه — خاموش کن" : "حباب شناور رو روشن کن");
        bubbleButton.setBackground(Ui.pill(on ? Ui.PURPLE : Ui.CHIP, this));
        bubbleButton.setTextColor(on ? Color.WHITE : Ui.INK);
    }

    private void toggleBubble() {
        Ui.haptic(bubbleButton);
        if (BubbleService.isRunning()) {
            startService(new Intent(this, BubbleService.class)
                    .setAction(BubbleService.ACTION_STOP));
            toast("حباب خاموش شد");
        } else if (!Perms.mic(this) || !Perms.overlay(this)) {
            // No permission clutter on Home: one quiet pointer to Settings.
            toast("اول توی تنظیمات، دسترسی‌ها رو کامل کن");
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        } else {
            startForegroundService(new Intent(this, BubbleService.class));
            toast("حباب روشن شد");
        }
        bubbleButton.postDelayed(this::refreshBubbleButton, 600);
    }

    private void refreshHistory() {
        if (historyBox == null) return;
        historyBox.removeAllViews();
        String q = search == null ? "" : search.getText().toString().trim();
        List<String> items = History.load(this);
        int shown = 0;
        for (String item : items) {
            if (!q.isEmpty() && !item.contains(q)) continue;
            shown++;
            LinearLayout c = Widgets.card(this);
            c.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
            TextView t = Widgets.text(this, item, 15, Ui.INK, false);
            t.setMaxLines(3);
            c.addView(t);
            TextView hint = Widgets.text(this, "بزن تا کپی بشه", 12, Ui.MUTED, false);
            c.addView(hint, Widgets.matchTop(this, 6));
            c.setContentDescription(item);
            c.setOnClickListener(v -> {
                transcript.setText(item);
                copyText(item);
            });
            Ui.pressAnim(c);
            historyBox.addView(c, Widgets.matchTop(this, 10));
        }
        if (shown == 0) {
            LinearLayout empty = Widgets.card(this);
            TextView t = Widgets.text(this, items.isEmpty()
                    ? "هنوز چیزی نیست.\nاولین جمله‌ت رو بگو، اینجا می‌مونه."
                    : "چیزی با این جستجو پیدا نشد.", 15, Ui.MUTED, false);
            t.setGravity(Gravity.CENTER);
            empty.addView(t);
            historyBox.addView(empty, Widgets.matchTop(this, 10));
        }
    }

    private void toggleRecord() {
        if (busy) return;
        if (!recording) {
            if (!Perms.mic(this)) {
                toast("اول توی تنظیمات اجازه‌ی میکروفون رو بده");
                startActivity(new Intent(this, SettingsActivity.class));
                return;
            }
            try {
                wave.clear();
                recorder.start((level, elapsed) -> runOnUiThread(() -> {
                    wave.push(level);
                    timer.setText(String.format(Locale.US, "%02d:%02d",
                            elapsed / 60000, (elapsed / 1000) % 60));
                }));
                recording = true;
                Feedback.start(this, micButton);
                status.setText("دارم گوش می‌دم…");
                micButton.setText("تمام شد، متن کن");
                micButton.setBackground(Ui.pill(Ui.PURPLE, this));
                micButton.setTextColor(Color.WHITE);
                pulseMic();
            } catch (Exception e) {
                toast("میکروفون شروع نشد: " + e.getMessage());
            }
        } else {
            recording = false;
            busy = true;
            Feedback.stop(this, micButton);
            micButton.animate().cancel();
            micButton.setScaleX(1f); micButton.setScaleY(1f);
            micButton.setText("دارم متن می‌کنم…");
            status.setText("در حال تبدیل…");
            new Thread(() -> {
                float[] pcm = recorder.stop();
                String result = "";
                try {
                    result = Transcriber.transcribe(this, pcm, History.lang(this));
                } catch (Exception e) {
                    runOnUiThread(() -> toast("خطا: " + e.getMessage()));
                }
                String finalResult = result;
                runOnUiThread(() -> {
                    busy = false;
                    micButton.setText("شروع ضبط");
                    micButton.setBackground(Ui.pill(Ui.INK, this));
                    micButton.setTextColor(Ui.ON_INK);
                    status.setText(finalResult.isEmpty() ? "چیزی شنیده نشد" : "آماده‌ست");
                    if (!finalResult.isEmpty()) {
                        transcript.setText(finalResult);
                        History.add(this, finalResult);
                        refreshHistory();
                    }
                });
            }, "seda-transcribe").start();
        }
    }

    private void pulseMic() {
        if (!recording || micButton == null) return;
        float s = micButton.getScaleX() > 1.01f ? 1f : 1.02f;
        micButton.animate().scaleX(s).scaleY(s).setDuration(440)
                .withEndAction(this::pulseMic).start();
    }

    private boolean hasTranscript(String s) {
        return s != null && !s.trim().isEmpty() && !s.contains("اینجا میاد");
    }
    private void copyText(String s) {
        if (!hasTranscript(s)) { toast("اول یه چیزی بگو"); return; }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("seda", s));
        toast("کپی شد");
    }
    private void shareText(String s) {
        if (!hasTranscript(s)) { toast("اول یه چیزی بگو"); return; }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, s);
        startActivity(Intent.createChooser(i, "اشتراک متن"));
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
