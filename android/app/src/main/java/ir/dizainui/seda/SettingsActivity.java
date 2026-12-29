package ir.dizainui.seda;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/**
 * Real settings: bubble size/opacity/side/mode, writing behaviour,
 * dictionary, feedback, theme, history, quiet permission status, about.
 */
public class SettingsActivity extends Activity {
    public static final String VERSION = "1.2.0";
    private LinearLayout col;
    private FrameLayout bubblePreview;
    private TextView sizeLabel, opacityLabel, dictEmpty;
    private LinearLayout dictBox;
    private String themeSig = "";

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        themeSig = Ui.applyTheme(this);
        buildUi();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Ui.applyTheme(this).equals(themeSig)) { recreate(); return; }
        buildUi(); // refresh permission checkmarks + bubble state
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Ui.CANVAS);
        getWindow().setNavigationBarColor(Ui.CANVAS);
        FrameLayout root = Widgets.rootWithGiant(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 22), Ui.dp(this, 104), Ui.dp(this, 22), Ui.dp(this, 44));
        scroll.addView(col);
        root.addView(scroll);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Widgets.text(this, "تنظیمات", 34, Ui.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button back = Widgets.pill(this, "برگرد", Ui.CHIP, Ui.INK);
        back.setOnClickListener(v -> finish());
        head.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 52)));
        col.addView(head);

        bubbleSection();
        writingSection();
        dictionarySection();
        feedbackSection();
        themeSection();
        historySection();
        permissionsSection();
        aboutSection();

        setContentView(root);
        Ui.enter(col);
    }

    // ---------- sections ----------
    private LinearLayout section(String title, String sub) {
        LinearLayout card = Widgets.card(this);
        card.addView(Widgets.text(this, title, 18, Ui.INK, true));
        if (sub != null && !sub.isEmpty()) {
            card.addView(Widgets.text(this, sub, 13, Ui.MUTED, false),
                    Widgets.matchTop(this, 4));
        }
        col.addView(card, Widgets.matchTop(this, 18));
        return card;
    }

    private void bubbleSection() {
        LinearLayout card = section("حباب شناور",
                "حباب میکروفون روی برنامه‌ها. ابعاد و جاش دست خودته.");

        boolean on = BubbleService.isRunning();
        Button toggle = Widgets.pill(this,
                on ? "حباب روشنه — خاموش کن" : "حباب رو روشن کن",
                on ? Ui.PURPLE : Ui.INK, on ? Color.WHITE : Ui.ON_INK);
        toggle.setOnClickListener(v -> {
            Ui.haptic(v);
            if (BubbleService.isRunning()) {
                startService(new Intent(this, BubbleService.class)
                        .setAction(BubbleService.ACTION_STOP));
                toast("حباب خاموش شد");
            } else if (!Perms.mic(this)) {
                toast("اول اجازه‌ی میکروفون رو بده");
                Perms.requestMic(this);
                return;
            } else if (!Perms.overlay(this)) {
                toast("اول اجازه‌ی نمایش روی برنامه‌ها رو بده");
                Perms.openOverlaySettings(this);
                return;
            } else {
                startForegroundService(new Intent(this, BubbleService.class));
                toast("حباب روشن شد");
            }
            toggle.postDelayed(this::buildUi, 600);
        });
        card.addView(toggle, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 58), 16));

        // Live preview + size slider
        FrameLayout previewWrap = new FrameLayout(this);
        bubblePreview = new FrameLayout(this);
        bubblePreview.setBackground(Ui.rounded(Ui.BUBBLE_BG, 999, this));
        Ui.MicView mic = new Ui.MicView(this);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(
                Ui.dp(this, 30), Ui.dp(this, 30));
        mp.gravity = Gravity.CENTER;
        bubblePreview.addView(mic, mp);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                Ui.dp(this, Prefs.bubbleSizeDp(this)),
                Ui.dp(this, Prefs.bubbleSizeDp(this)));
        pp.gravity = Gravity.CENTER;
        previewWrap.addView(bubblePreview, pp);
        card.addView(previewWrap, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 116), 18));
        updatePreview();

        sizeLabel = Widgets.text(this, "", 14, Ui.INK, true);
        card.addView(sizeLabel, Widgets.matchTop(this, 6));
        SeekBar size = slider(Prefs.bubbleSizeDp(this) - Prefs.BUBBLE_MIN_DP,
                Prefs.BUBBLE_MAX_DP - Prefs.BUBBLE_MIN_DP);
        size.setContentDescription("اندازه‌ی حباب");
        size.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean user) {
                Prefs.setBubbleSizeDp(SettingsActivity.this,
                        progress + Prefs.BUBBLE_MIN_DP);
                updatePreview();
                refreshBubble();
            }
        });
        card.addView(size, Widgets.matchTop(this, 4));

        opacityLabel = Widgets.text(this, "", 14, Ui.INK, true);
        card.addView(opacityLabel, Widgets.matchTop(this, 14));
        SeekBar opacity = slider(Prefs.bubbleOpacity(this) - 35, 65);
        opacity.setContentDescription("شفافیت حباب");
        opacity.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean user) {
                Prefs.setBubbleOpacity(SettingsActivity.this, progress + 35);
                updatePreview();
                refreshBubble();
            }
        });
        card.addView(opacity, Widgets.matchTop(this, 4));
        updateLabels();

        card.addView(Widgets.text(this, "سمت حباب", 14, Ui.INK, true),
                Widgets.matchTop(this, 16));
        card.addView(Widgets.segmented(this, new String[]{"راست", "چپ"},
                Prefs.bubbleRightSide(this) ? 0 : 1, idx -> {
                    Prefs.setBubbleRightSide(this, idx == 0);
                    refreshBubble();
                    buildUi();
                }), Widgets.matchTop(this, 8));

        Button reset = Widgets.pill(this, "برگردوندن جای حباب به حالت اول",
                Ui.CHIP, Ui.INK);
        reset.setOnClickListener(v -> {
            Prefs.clearBubblePos(this);
            Prefs.setBubbleRightSide(this, true);
            refreshBubble();
            toast("جای حباب برگشت سمت راست");
            buildUi();
        });
        card.addView(reset, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52), 12));

        card.addView(Widgets.divider(this));
        card.addView(Widgets.text(this, "روش ضبط", 14, Ui.INK, true));
        card.addView(Widgets.text(this,
                "تپ: یک بار بزن، حرف بزن، دوباره بزن. نگه‌داشتن: نگه دار و ول کن.",
                13, Ui.MUTED, false), Widgets.matchTop(this, 4));
        String mode = Prefs.recordMode(this);
        int modeIdx = Prefs.MODE_TAP.equals(mode) ? 1
                : Prefs.MODE_HOLD.equals(mode) ? 2 : 0;
        card.addView(Widgets.segmented(this,
                new String[]{"هر دو", "فقط تپ", "فقط نگه‌داشتن"}, modeIdx, idx -> {
                    Prefs.setRecordMode(this, idx == 1 ? Prefs.MODE_TAP
                            : idx == 2 ? Prefs.MODE_HOLD : Prefs.MODE_BOTH);
                    buildUi();
                }), Widgets.matchTop(this, 10));

        card.addView(Widgets.switchRow(this, "حباب هوشمند همیشه دیده بشه",
                "فقط برای روش دسترس‌پذیری", History.alwaysShow(this),
                (b, checked) -> History.setAlwaysShow(this, checked)),
                Widgets.matchTop(this, 8));
    }

    private void writingSection() {
        LinearLayout card = section("نوشتن", null);
        card.addView(Widgets.text(this, "زبان", 14, Ui.INK, true));
        boolean fa = ModelManager.FA.equals(History.lang(this));
        card.addView(Widgets.segmented(this, new String[]{"فارسی", "English"},
                fa ? 0 : 1, idx -> {
                    History.setLang(this, idx == 0 ? ModelManager.FA : ModelManager.EN);
                    buildUi();
                }), Widgets.matchTop(this, 8));

        card.addView(Widgets.text(this, "بعد از گفتن", 14, Ui.INK, true),
                Widgets.matchTop(this, 16));
        card.addView(Widgets.segmented(this,
                new String[]{"خودش بنویسه", "فقط کپی کنه"},
                Prefs.autoWrite(this) ? 0 : 1, idx -> {
                    Prefs.setAutoWrite(this, idx == 0);
                    buildUi();
                }), Widgets.matchTop(this, 8));

        card.addView(Widgets.switchRow(this, "تمیزکاری متن",
                "فاصله و نشانه‌گذاری رو مرتب می‌کنه", Prefs.cleanup(this),
                (b, checked) -> Prefs.setCleanup(this, checked)),
                Widgets.matchTop(this, 8));
    }

    private void dictionarySection() {
        LinearLayout card = section("دیکشنری شخصی",
                "کلمه‌هایی که اشتباه شنیده می‌شن رو درست کن. همه‌جا اعمال می‌شه: برنامه، کیبورد و حباب.");
        dictBox = new LinearLayout(this);
        dictBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(dictBox, Widgets.matchTop(this, 12));
        renderDictionary();

        EditText from = input("اشتباه شنیده می‌شه، مثلاً: دیزاین یو آی");
        EditText to = input("درستش اینه، مثلاً: DizainUI");
        card.addView(from, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 14));
        card.addView(to, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 8));
        Button add = Widgets.pill(this, "اضافه کن", Ui.PURPLE, Color.WHITE);
        add.setOnClickListener(v -> {
            String f = from.getText().toString().trim();
            String t = to.getText().toString().trim();
            if (f.isEmpty() || t.isEmpty()) {
                toast("هر دو خونه رو پر کن");
                return;
            }
            List<String[]> dict = Prefs.dictionary(this);
            dict.removeIf(e -> e[0].equalsIgnoreCase(f));
            dict.add(new String[]{f, t});
            Prefs.setDictionary(this, dict);
            toast("به دیکشنری اضافه شد");
            buildUi();
        });
        card.addView(add, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 10));
    }

    private void renderDictionary() {
        dictBox.removeAllViews();
        List<String[]> dict = Prefs.dictionary(this);
        if (dict.isEmpty()) {
            dictEmpty = Widgets.text(this, "هنوز کلمه‌ای نیست.", 14, Ui.MUTED, false);
            dictBox.addView(dictEmpty);
            return;
        }
        for (String[] e : dict) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(Ui.CHIP, 20, this));
            row.setPadding(Ui.dp(this, 16), Ui.dp(this, 10),
                    Ui.dp(this, 10), Ui.dp(this, 10));
            TextView t = Widgets.text(this, e[0] + "  ←  " + e[1], 15, Ui.INK, false);
            row.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button del = Widgets.pill(this, "حذف", Ui.CARD, Ui.MUTED);
            del.setTextSize(13);
            del.setContentDescription("حذف " + e[0]);
            del.setOnClickListener(v -> {
                List<String[]> d = Prefs.dictionary(this);
                d.removeIf(x -> x[0].equals(e[0]) && x[1].equals(e[1]));
                Prefs.setDictionary(this, d);
                buildUi();
            });
            row.addView(del, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44)));
            dictBox.addView(row, Widgets.matchTop(this, 8));
        }
    }

    private void feedbackSection() {
        LinearLayout card = section("بازخورد", null);
        card.addView(Widgets.switchRow(this, "لرزش", "یه لرزش کوچیک موقع شروع و پایان ضبط",
                Prefs.haptic(this), (b, checked) -> Prefs.setHaptic(this, checked)),
                Widgets.matchTop(this, 6));
        card.addView(Widgets.switchRow(this, "صدای بوق", "بوق کوتاه موقع شروع و پایان ضبط",
                Prefs.sound(this), (b, checked) -> Prefs.setSound(this, checked)),
                Widgets.matchTop(this, 4));
    }

    private void themeSection() {
        LinearLayout card = section("ظاهر", null);
        String theme = Prefs.theme(this);
        int idx = Prefs.THEME_LIGHT.equals(theme) ? 0
                : Prefs.THEME_DARK.equals(theme) ? 1 : 2;
        card.addView(Widgets.segmented(this,
                new String[]{"روشن", "تیره", "سیستم"}, idx, i -> {
                    Prefs.setTheme(this, i == 0 ? Prefs.THEME_LIGHT
                            : i == 1 ? Prefs.THEME_DARK : Prefs.THEME_SYSTEM);
                    refreshBubble();
                    recreate();
                }), Widgets.matchTop(this, 12));
    }

    private void historySection() {
        int count = History.load(this).size();
        LinearLayout card = section("تاریخچه",
                count == 0 ? "هنوز چیزی ذخیره نشده." : count + " متن ذخیره شده، فقط روی گوشی.");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button export = Widgets.pill(this, "اشتراک همه", Ui.CHIP, Ui.INK);
        export.setOnClickListener(v -> {
            List<String> items = History.load(this);
            if (items.isEmpty()) { toast("تاریخچه خالیه"); return; }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, String.join("\n\n", items));
            startActivity(Intent.createChooser(i, "اشتراک تاریخچه"));
        });
        Button clear = Widgets.pill(this, "پاک‌کردن همه", Ui.CHIP, Ui.INK);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("تاریخچه پاک بشه؟")
                .setMessage("همه‌ی متن‌های ذخیره‌شده پاک می‌شن و برنمی‌گردن.")
                .setPositiveButton("پاک کن", (d, w) -> {
                    History.clear(this);
                    toast("تاریخچه پاک شد");
                    buildUi();
                })
                .setNegativeButton("نه", null)
                .show());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
        half.setMarginEnd(Ui.dp(this, 8));
        row.addView(export, half);
        row.addView(clear, new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f));
        card.addView(row, Widgets.matchTop(this, 14));
    }

    private void permissionsSection() {
        LinearLayout card = section("دسترسی‌ها",
                "اینا رو اول کار توی راهنمای شروع گرفتیم؛ اینجا فقط وضعیتشونه.");
        permRow(card, "میکروفون", Perms.mic(this), () -> Perms.requestMic(this));
        permRow(card, "نمایش روی برنامه‌های دیگر", Perms.overlay(this),
                () -> Perms.openOverlaySettings(this));
        permRow(card, "کیبورد صدا فعاله", Perms.keyboardEnabled(this),
                () -> Perms.openKeyboardSettings(this));
        permRow(card, "کیبورد صدا انتخاب شده", Perms.keyboardCurrent(this),
                () -> Perms.openKeyboardPicker(this));
        permRow(card, "دسترس‌پذیری (اختیاری)", Perms.accessibility(this),
                () -> Perms.openAccessibilitySettings(this));
    }

    private void permRow(LinearLayout card, String label, boolean ok, Runnable fix) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = Widgets.text(this, ok ? "✓" : "○", 18,
                ok ? Ui.PURPLE : Ui.MUTED, true);
        mark.setGravity(Gravity.CENTER);
        row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 34),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(Widgets.text(this, label, 15, Ui.INK, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!ok) {
            Button b = Widgets.pill(this, "درستش کن", Ui.CHIP, Ui.INK);
            b.setTextSize(13);
            b.setOnClickListener(v -> fix.run());
            row.addView(b, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 46)));
        }
        row.setMinimumHeight(Ui.dp(this, 54));
        card.addView(row, Widgets.matchTop(this, 4));
    }

    private void aboutSection() {
        LinearLayout card = section("درباره‌ی صدا", null);
        card.addView(Widgets.text(this,
                "نسخه " + VERSION + "\n"
                        + "تبدیل گفتار به متن با مدل TinyASR، کامل روی گوشی خودت.\n"
                        + "صدا و متن هیچ‌وقت از گوشی بیرون نمی‌رن؛ برنامه اصلاً اجازه‌ی اینترنت نداره.",
                14, Ui.MUTED, false), Widgets.matchTop(this, 8));
        Button replay = Widgets.pill(this, "راهنمای شروع رو دوباره ببین", Ui.CHIP, Ui.INK);
        replay.setOnClickListener(v -> {
            Intent i = new Intent(this, WelcomeActivity.class);
            i.putExtra("replay", true);
            startActivity(i);
        });
        card.addView(replay, Widgets.lp(this,
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 16));
    }

    // ---------- helpers ----------
    private SeekBar slider(int progress, int max) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(progress);
        s.setMinimumHeight(Ui.dp(this, 48));
        return s;
    }

    private EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.MUTED);
        e.setTextColor(Ui.INK);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setBackground(Ui.rounded(Ui.CHIP, 999, this));
        e.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        return e;
    }

    private void updatePreview() {
        if (bubblePreview == null) return;
        int size = Ui.dp(this, Prefs.bubbleSizeDp(this));
        FrameLayout.LayoutParams pp = (FrameLayout.LayoutParams)
                bubblePreview.getLayoutParams();
        pp.width = size;
        pp.height = size;
        bubblePreview.setLayoutParams(pp);
        bubblePreview.setAlpha(Prefs.bubbleOpacity(this) / 100f);
        updateLabels();
    }

    private void updateLabels() {
        if (sizeLabel != null) {
            sizeLabel.setText("اندازه‌ی حباب: " + Prefs.bubbleSizeDp(this));
        }
        if (opacityLabel != null) {
            opacityLabel.setText("شفافیت حباب: " + Prefs.bubbleOpacity(this) + "٪");
        }
    }

    private void refreshBubble() {
        if (BubbleService.isRunning()) {
            startService(new Intent(this, BubbleService.class)
                    .setAction(BubbleService.ACTION_REFRESH));
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private abstract static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) {}
    }
}
