package ir.dizainui.seda;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * First-start welcome. ALL permissions are asked here, up front, with live
 * checkmarks — Home never asks. Skippable; replayable from Settings.
 * Steps: intro -> three ways -> permissions checklist -> try it.
 */
public class WelcomeActivity extends Activity {
    private final AudioRecorder recorder = new AudioRecorder();
    private LinearLayout content;
    private TextView dots;
    private Button next;
    private int step;
    private boolean recording, busy, replay;
    private String themeSig = "";

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        replay = getIntent().getBooleanExtra("replay", false);
        themeSig = Ui.applyTheme(this);
        buildUi();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Ui.applyTheme(this).equals(themeSig)) { recreate(); return; }
        if (step == 2) render(); // refresh permission checkmarks live
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Ui.CANVAS);
        getWindow().setNavigationBarColor(Ui.CANVAS);
        FrameLayout root = Widgets.rootWithGiant(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 26), Ui.dp(this, 140), Ui.dp(this, 26), Ui.dp(this, 28));
        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout logo = Widgets.logo(this, 76);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 76), Ui.dp(this, 76));
        logoLp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(logo, logoLp);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        col.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dots = Widgets.text(this, "", 15, Ui.PURPLE, true);
        dots.setGravity(Gravity.CENTER);
        col.addView(dots, Widgets.matchTop(this, 10));

        next = Widgets.pill(this, "بعدی", Ui.INK, Ui.ON_INK);
        next.setTextSize(16);
        next.setOnClickListener(v -> {
            Ui.haptic(v);
            if (step < 3) { step++; render(); }
            else finishWelcome();
        });
        col.addView(next, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 60), 12));

        Button skip = Widgets.pill(this, replay ? "بستن" : "رد کن", Ui.CANVAS, Ui.MUTED);
        skip.setOnClickListener(v -> finishWelcome());
        col.addView(skip, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48), 2));

        setContentView(root);
        Ui.enter(col);
    }

    private void render() {
        content.removeAllViews();
        dots.setText(step == 0 ? "● ○ ○ ○" : step == 1 ? "○ ● ○ ○"
                : step == 2 ? "○ ○ ● ○" : "○ ○ ○ ●");
        next.setText(step == 3 ? "شروع" : "بعدی");
        switch (step) {
            case 0:
                title("به صدا خوش اومدی");
                body("حرف بزن، متن بگیر.\nکامل روی گوشی خودت، بدون اینترنت.\nصدات هیچ‌وقت از گوشی بیرون نمی‌ره.");
                break;
            case 1:
                title("سه راه داری");
                card("کیبورد صدا", "پیشنهادی — هرجا تایپ می‌کنی، کیبورد رو به «صدا» عوض کن و حرف بزن. توی Second Space هم کار می‌کنه.");
                card("حباب شناور", "حباب میکروفون همیشه روی صفحه‌ست؛ اندازه و جاش توی تنظیمات دست خودته. با کیبورد صدا، متن خودش توی باکس نوشته می‌شه.");
                card("حباب هوشمند", "اختیاری — با دسترس‌پذیری، متن مستقیم توی باکس نوشته می‌شه. فقط فضای اول.");
                break;
            case 2:
                title("دسترسی‌ها");
                body("همه رو همین‌جا کامل کن تا بعداً معطل نشی.\nهرکدوم رو زدی، تیکش سبز می‌شه.");
                permRow("میکروفون", "برای شنیدن صدات", Perms.mic(this),
                        () -> Perms.requestMic(this));
                permRow("نمایش روی برنامه‌های دیگر", "برای حباب شناور",
                        Perms.overlay(this), () -> Perms.openOverlaySettings(this));
                permRow("فعال‌کردن کیبورد صدا", "روش پیشنهادی نوشتن",
                        Perms.keyboardEnabled(this),
                        () -> Perms.openKeyboardSettings(this));
                permRow("انتخاب کیبورد صدا", "تا متن خودش توی باکس بیاد",
                        Perms.keyboardCurrent(this),
                        () -> Perms.openKeyboardPicker(this));
                permRow("دسترس‌پذیری (اختیاری)", "حباب هوشمند، فقط فضای اول",
                        Perms.accessibility(this),
                        () -> Perms.openAccessibilitySettings(this));
                break;
            default:
                title("یه تست بزن");
                body("دکمه رو بزن و یه جمله بگو، مثلاً: «سلام، این صداست»");
                TextView result = Widgets.text(this, "متنت اینجا میاد…", 18, Ui.INK, false);
                result.setGravity(Gravity.CENTER);
                result.setMinHeight(Ui.dp(this, 80));
                content.addView(result, Widgets.matchTop(this, 18));
                Button micBtn = Widgets.pill(this, "شروع ضبط", Ui.PURPLE, Color.WHITE);
                micBtn.setOnClickListener(v -> toggleTest(micBtn, result));
                content.addView(micBtn, Widgets.lp(this,
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 64), 10));
                break;
        }
        Ui.enter(content);
    }

    private void permRow(String label, String sub, boolean ok, Runnable fix) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(Ui.CARD, 24, this));
        row.setElevation(Ui.dp(this, 4));
        row.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));

        TextView mark = Widgets.text(this, ok ? "✓" : "○", 20,
                ok ? Ui.PURPLE : Ui.MUTED, true);
        mark.setGravity(Gravity.CENTER);
        row.addView(mark, new LinearLayout.LayoutParams(
                Ui.dp(this, 38), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Widgets.text(this, label, 16, Ui.INK, true));
        texts.addView(Widgets.text(this, sub, 13, Ui.MUTED, false));
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!ok) {
            Button b = Widgets.pill(this, "بده", Ui.INK, Ui.ON_INK);
            b.setTextSize(14);
            b.setContentDescription(label);
            b.setOnClickListener(v -> fix.run());
            row.addView(b, new LinearLayout.LayoutParams(
                    Ui.dp(this, 76), Ui.dp(this, 50)));
        } else {
            TextView done = Widgets.text(this, "تمومه", 13, Ui.PURPLE, true);
            row.addView(done);
        }
        row.setMinimumHeight(Ui.dp(this, 72));
        content.addView(row, Widgets.matchTop(this, 12));
    }

    private void toggleTest(Button btn, TextView result) {
        if (busy) return;
        if (!recording) {
            if (!Perms.mic(this)) {
                Perms.requestMic(this);
                toast("اول اجازه‌ی میکروفون رو بده");
                return;
            }
            try {
                recorder.start(null);
                recording = true;
                Feedback.start(this, btn);
                btn.setText("تمام شد، متن کن");
                result.setText("دارم گوش می‌دم…");
                pulse(btn);
            } catch (Exception e) {
                toast("میکروفون شروع نشد");
            }
        } else {
            recording = false;
            busy = true;
            Feedback.stop(this, btn);
            btn.animate().cancel();
            btn.setScaleX(1f); btn.setScaleY(1f);
            btn.setText("دارم متن می‌کنم…");
            new Thread(() -> {
                float[] pcm = recorder.stop();
                String out = "";
                try {
                    out = Transcriber.transcribe(this, pcm, History.lang(this));
                } catch (Exception ignored) {}
                String finalOut = out;
                runOnUiThread(() -> {
                    busy = false;
                    btn.setText("دوباره تست کن");
                    result.setText(finalOut.isEmpty()
                            ? "چیزی شنیده نشد، دوباره بگو" : finalOut);
                });
            }, "seda-welcome-test").start();
        }
    }

    private void pulse(View v) {
        if (!recording) return;
        float s = v.getScaleX() > 1.02f ? 1f : 1.04f;
        v.animate().scaleX(s).scaleY(s).setDuration(420)
                .withEndAction(() -> pulse(v)).start();
    }

    private void finishWelcome() {
        History.setWelcomed(this);
        if (recording) { recording = false; new Thread(recorder::stop).start(); }
        if (!replay) {
            startActivity(new android.content.Intent(this, MainActivity.class));
        }
        finish();
    }

    private void title(String s) {
        TextView t = Widgets.text(this, s, 32, Ui.INK, true);
        t.setGravity(Gravity.CENTER);
        content.addView(t, Widgets.matchTop(this, 26));
    }
    private void body(String s) {
        TextView t = Widgets.text(this, s, 16, Ui.MUTED, false);
        t.setGravity(Gravity.CENTER);
        content.addView(t, Widgets.matchTop(this, 12));
    }
    private void card(String head, String sub) {
        LinearLayout c = Widgets.card(this);
        c.addView(Widgets.text(this, head, 18, Ui.INK, true));
        c.addView(Widgets.text(this, sub, 14, Ui.MUTED, false),
                Widgets.matchTop(this, 6));
        content.addView(c, Widgets.matchTop(this, 14));
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
