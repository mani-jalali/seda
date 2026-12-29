package ir.dizainui.seda;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

/**
 * Dictation-first keyboard: works without Accessibility, so it also works
 * in Xiaomi Second Space where sideloaded accessibility services are blocked
 * by Android's "Restricted setting". Tap mic to toggle, or press-and-hold.
 */
public class SedaInputMethodService extends InputMethodService {
    private final AudioRecorder recorder = new AudioRecorder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView status;
    private TextView micLabel;
    private FrameLayout micButton;
    private Button langButton;
    private Ui.WaveView wave;
    private boolean recording, busy, startedThisTouch;
    private long downAt;

    @Override public void onCreate() {
        super.onCreate();
        ImeBridge.register(this);
    }

    @Override public void onDestroy() {
        ImeBridge.unregister(this);
        super.onDestroy();
    }

    /** Used by the standalone bubble when this keyboard is active. */
    boolean commitFromBubble(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || !isInputViewShown()) return false;
        return ic.commitText(text, 1);
    }

    @Override public View onCreateInputView() {
        Ui.applyTheme(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.CANVAS);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 18));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("صدا", 20, Ui.INK, true);
        top.addView(title);
        status = text("حرف بزن، متن می‌نویسم", 13, Ui.MUTED, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp.setMarginStart(Ui.dp(this, 10));
        top.addView(status, sp);
        langButton = key(langLabel(), 13);
        langButton.setOnClickListener(v -> toggleLang());
        top.addView(langButton, new LinearLayout.LayoutParams(
                Ui.dp(this, 74), Ui.dp(this, 40)));
        root.addView(top);

        wave = new Ui.WaveView(this);
        root.addView(wave, lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 34), 10));

        // Big mic pill: tap = toggle recording, press-and-hold = record while held.
        micButton = new FrameLayout(this);
        micButton.setBackground(Ui.pill(Ui.INK, this));
        micButton.setContentDescription("میکروفون صدا، بزن و حرف بزن");
        micButton.setElevation(Ui.dp(this, 6));
        Ui.MicView micIcon = new Ui.MicView(this);
        micIcon.setColor(Ui.ON_INK);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 44));
        ip.gravity = Gravity.CENTER;
        ip.bottomMargin = Ui.dp(this, 22);
        micButton.addView(micIcon, ip);
        micLabel = text("بزن و حرف بزن", 14, Ui.ON_INK, true);
        micLabel.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        mlp.bottomMargin = Ui.dp(this, 10);
        micButton.addView(micLabel, mlp);
        micButton.setOnTouchListener(this::onMicTouch);
        root.addView(micButton, lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 96), 8));

        // Punctuation row
        LinearLayout punct = row();
        for (String p : new String[]{"،", ".", "؟", "!", ":", "«»"}) {
            Button b = key(p, 17);
            b.setOnClickListener(v -> commit(p.equals("«»") ? "«»" : p + " "));
            punct.addView(b, weight(6));
        }
        root.addView(punct, lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50), 12));

        // Editing row: switch keyboard / space / backspace / enter
        LinearLayout edit = row();
        Button globe = key("تعویض کیبورد", 12);
        globe.setOnClickListener(v -> showPicker());
        edit.addView(globe, weight(4));
        Button space = key("فاصله", 14);
        space.setOnClickListener(v -> commit(" "));
        edit.addView(space, weight(2));
        Button back = key("⌫", 19);
        back.setOnTouchListener(this::onBackspaceTouch);
        edit.addView(back, weight(4));
        Button enter = key("↵", 19);
        enter.setBackground(Ui.pill(Ui.PURPLE, this));
        enter.setTextColor(Color.WHITE);
        enter.setOnClickListener(v -> sendEnter());
        edit.addView(enter, weight(4));
        root.addView(edit, lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), 8));
        return root;
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        flushPending();
    }

    /**
     * If the floating bubble left dictated text pending (user tapped
     * «بنویسش توی باکس» and picked this keyboard), write it at the cursor
     * now. Pending text expires after two minutes (see ImeBridge).
     */
    private void flushPending() {
        String pending = ImeBridge.takePending();
        if (pending == null || pending.isEmpty()) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String out = pending.endsWith(" ") ? pending : pending + " ";
        if (ic.commitText(out, 1)) {
            if (status != null) status.setText("نوشته شد");
            Toast.makeText(this, "نوشته شد", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        flushPending();
        if (langButton != null) langButton.setText(langLabel());
        Ui.applyTheme(this);
        if (status != null && !recording && !busy) status.setText("حرف بزن، متن می‌نویسم");
        if (micLabel != null && !recording && !busy) {
            micLabel.setText(Prefs.MODE_HOLD.equals(Prefs.recordMode(this))
                    ? "نگه دار و حرف بزن" : "بزن و حرف بزن");
        }
        // Warm the model up so the first dictation is fast.
        new Thread(() -> {
            try { Transcriber.preload(this, History.lang(this)); } catch (Exception ignored) {}
        }, "seda-preload").start();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        if (recording) { // keyboard hidden mid-recording: discard quietly
            recording = false;
            new Thread(recorder::stop, "seda-discard").start();
            setMicIdle();
        }
        super.onFinishInputView(finishingInput);
    }

    private boolean onMicTouch(View v, MotionEvent e) {
        if (busy) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downAt = System.currentTimeMillis();
                if (recording && !Prefs.MODE_HOLD.equals(Prefs.recordMode(this))) {
                    startedThisTouch = false;
                    stopAndTranscribe();
                } else if (recording) {
                    startedThisTouch = false;
                } else {
                    startedThisTouch = startRecording();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // Hold/both: held long enough stops. Tap-only: keeps recording.
                String mode = Prefs.recordMode(this);
                long held = System.currentTimeMillis() - downAt;
                if (startedThisTouch && recording
                        && ((Prefs.MODE_HOLD.equals(mode) && held > 150)
                            || (Prefs.MODE_BOTH.equals(mode) && held > 400))) {
                    stopAndTranscribe();
                }
                startedThisTouch = false;
                return true;
            default:
                return true;
        }
    }

    private boolean startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "اول توی برنامه‌ی صدا اجازه‌ی میکروفون رو بده",
                    Toast.LENGTH_LONG).show();
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return false;
        }
        try {
            wave.clear();
            recorder.start((level, elapsed) -> ui.post(() -> {
                wave.push(level);
                status.setText("دارم گوش می‌دم…  " + String.format(Locale.US,
                        "%02d:%02d", elapsed / 60000, (elapsed / 1000) % 60));
            }));
            recording = true;
            Feedback.start(this, micButton);
            micButton.setBackground(Ui.pill(Ui.PURPLE, this));
            micLabel.setTextColor(Color.WHITE);
            pulseMic();
            micLabel.setText("دوباره بزن تا متن بشه");
            status.setText("دارم گوش می‌دم…");
            return true;
        } catch (Exception ex) {
            Toast.makeText(this, "میکروفون شروع نشد: " + ex.getMessage(),
                    Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void stopAndTranscribe() {
        if (!recording || busy) return;
        recording = false;
        busy = true;
        Feedback.stop(this, micButton);
        micButton.animate().cancel();
        micButton.setScaleX(1f); micButton.setScaleY(1f);
        micButton.setBackground(Ui.pill(Ui.MUTED, this));
        animateDots(0);
        status.setText("در حال تبدیل…");
        final String lang = History.lang(this);
        new Thread(() -> {
            float[] pcm = recorder.stop();
            String result = "";
            String error = null;
            try {
                result = Transcriber.transcribe(this, pcm, lang);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            final String text = result;
            final String err = error;
            ui.post(() -> {
                busy = false;
                setMicIdle();
                if (err != null) {
                    status.setText("خطا شد، دوباره بگو");
                    Toast.makeText(this, "خطا: " + err, Toast.LENGTH_SHORT).show();
                } else if (text.isEmpty()) {
                    status.setText("چیزی شنیده نشد، دوباره بگو");
                } else {
                    commit(text.endsWith(" ") ? text : text + " ");
                    History.add(this, text);
                    status.setText("نوشته شد");
                }
            });
        }, "seda-ime-transcribe").start();
    }

    private void pulseMic() {
        if (!recording || micButton == null) return;
        float s = micButton.getScaleX() > 1.01f ? 1f : 1.025f;
        micButton.animate().scaleX(s).scaleY(s).setDuration(420)
                .withEndAction(this::pulseMic).start();
    }

    private void animateDots(int n) {
        if (!busy || micLabel == null) return;
        micLabel.setText("دارم متن می‌کنم" + new String[]{".", "..", "..."}[n % 3]);
        ui.postDelayed(() -> animateDots(n + 1), 320);
    }

    private void setMicIdle() {
        if (micButton != null) micButton.setBackground(Ui.pill(Ui.INK, this));
        if (micLabel != null) {
            micLabel.setText("بزن و حرف بزن");
            micLabel.setTextColor(Ui.ON_INK);
        }
    }

    private void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(s, 1);
    }

    private void sendEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        EditorInfo info = getCurrentInputEditorInfo();
        int action = info != null ? info.imeOptions & EditorInfo.IME_MASK_ACTION : 0;
        if (action != 0 && action != EditorInfo.IME_ACTION_NONE
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            ic.performEditorAction(action);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    private final Runnable repeatBackspace = new Runnable() {
        @Override public void run() {
            deleteOne();
            ui.postDelayed(this, 55);
        }
    };

    private boolean onBackspaceTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                deleteOne();
                ui.postDelayed(repeatBackspace, 380);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                ui.removeCallbacks(repeatBackspace);
                return true;
            default:
                return true;
        }
    }

    private void deleteOne() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else ic.deleteSurroundingText(1, 0);
    }

    private void toggleLang() {
        boolean fa = ModelManager.FA.equals(History.lang(this));
        History.setLang(this, fa ? ModelManager.EN : ModelManager.FA);
        langButton.setText(langLabel());
        status.setText(fa ? "English" : "فارسی");
        new Thread(() -> {
            try { Transcriber.preload(this, History.lang(this)); } catch (Exception ignored) {}
        }, "seda-preload").start();
    }

    private String langLabel() {
        return ModelManager.FA.equals(History.lang(this)) ? "فارسی" : "EN";
    }

    private void showPicker() {
        InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    // --- small view helpers, same tokens as the main app ---
    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private Button key(String s, float size) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(size);
        b.setTextColor(Ui.INK);
        b.setAllCaps(false);
        b.setBackground(Ui.rounded(Ui.CARD, 18, this));
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        return b;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }
    private LinearLayout.LayoutParams weight(int marginEndDp) {
        LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        p.setMarginEnd(Ui.dp(this, marginEndDp));
        return p;
    }
    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = Ui.dp(this, top);
        return p;
    }
}
