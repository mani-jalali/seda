package ir.dizainui.seda;

import android.animation.ValueAnimator;
import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

/**
 * Floating mic bubble: docked right, draggable with edge snap.
 * Tap = toggle record. Press-and-hold = record while held, release inserts.
 */
public final class BubbleController {
    public interface Inserter { boolean insert(String text); }
    private enum State { IDLE, RECORDING, TRANSCRIBING }

    private final Context context;
    private final Inserter inserter;
    /** Standalone mode: no accessibility. Keyboard bridge, else clipboard + card. */
    private final boolean standalone;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AudioRecorder recorder = new AudioRecorder();
    private FrameLayout bubble;
    private LinearLayout resultCard;
    private WindowManager.LayoutParams resultParams;
    private final Runnable autoHideCard = this::hideResultCard;
    private Ui.MicView mic;
    private Ui.WaveView wave;
    private TextView label;
    private ValueAnimator expandAnim;
    private int dotsStep;
    private final Runnable dotsRunnable = new Runnable() {
        @Override public void run() {
            if (state != State.TRANSCRIBING || label == null) return;
            label.setText(new String[]{".", "..", "..."}[dotsStep++ % 3]);
            handler.postDelayed(this, 320);
        }
    };
    private WindowManager.LayoutParams params;
    private State state = State.IDLE;
    private boolean showing;
    private long recordStarted;

    public BubbleController(Context context, Inserter inserter) {
        this(context, inserter, false);
    }

    public BubbleController(Context context, Inserter inserter, boolean standalone) {
        this.context = context;
        this.inserter = inserter;
        this.standalone = standalone;
        this.wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean isBusy() { return state != State.IDLE; }

    private int sizePx() { return Ui.dp(context, Prefs.bubbleSizeDp(context)); }

    /** Re-apply size / opacity / side from Settings, live. */
    public void refreshAppearance() {
        Ui.applyTheme(context);
        if (bubble == null) return;
        int size = sizePx();
        bubble.setAlpha(Prefs.bubbleOpacity(context) / 100f);
        if (params != null) {
            params.width = state == State.IDLE ? size : expandedWidth();
            params.height = size;
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            // Keep the bubble docked to the chosen side.
            params.x = Prefs.bubbleRightSide(context)
                    ? dm.widthPixels - params.width - Ui.dp(context, 10)
                    : Ui.dp(context, 10);
            clamp();
            Prefs.setBubblePos(context, params.x, params.y);
            if (showing) {
                try { wm.updateViewLayout(bubble, params); } catch (Exception ignored) {}
            }
        }
        // Mic icon scales with the bubble.
        if (mic != null) {
            FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) mic.getLayoutParams();
            int icon = Math.round(size * 0.55f);
            mp.width = icon; mp.height = icon;
            mic.setLayoutParams(mp);
        }
    }

    public void show() {
        if (!Settings.canDrawOverlays(context)) return;
        if (bubble == null) build();
        refreshAppearance();
        if (showing) return;
        try {
            wm.addView(bubble, params);
            showing = true;
        } catch (Exception ignored) {}
    }
    public void hide() {
        if (!showing || bubble == null) return;
        try { wm.removeView(bubble); } catch (Exception ignored) {}
        showing = false;
    }
    public void destroy() {
        handler.removeCallbacksAndMessages(null);
        if (state == State.RECORDING) recorder.stop();
        hideResultCard();
        hide();
    }

    private void build() {
        Ui.applyTheme(context);
        int size = sizePx();
        bubble = new FrameLayout(context);
        bubble.setBackground(Ui.rounded(Ui.BUBBLE_BG, 999, context));
        bubble.setElevation(Ui.dp(context, 10));
        bubble.setAlpha(Prefs.bubbleOpacity(context) / 100f);
        bubble.setContentDescription("حباب میکروفون صدا");
        bubble.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        mic = new Ui.MicView(context);
        int icon = Math.round(size * 0.55f);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(icon, icon);
        mp.gravity = Gravity.CENTER;
        bubble.addView(mic, mp);
        // Live waveform, shown while speaking (bubble expands into a pill).
        wave = new Ui.WaveView(context);
        wave.setColor(Color.WHITE);
        wave.setVisibility(View.GONE);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, Math.round(size * 0.55f));
        wp.gravity = Gravity.CENTER_VERTICAL;
        wp.setMarginStart(Math.round(size * 0.78f));
        wp.setMarginEnd(Ui.dp(context, 46));
        bubble.addView(wave, wp);
        label = new TextView(context);
        label.setTextColor(Color.WHITE);
        label.setTextSize(12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setGravity(Gravity.CENTER);
        label.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Ui.dp(context, 44), FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        bubble.addView(label, lp);

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        params = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        int savedX = Prefs.bubbleX(context), savedY = Prefs.bubbleY(context);
        if (savedX >= 0 && savedY >= 0) {
            params.x = savedX;
            params.y = savedY;
        } else {
            params.x = Prefs.bubbleRightSide(context)
                    ? dm.widthPixels - size - Ui.dp(context, 10)
                    : Ui.dp(context, 10);
            params.y = dm.heightPixels / 2;
        }
        clamp();
        bubble.setOnTouchListener(new Touch());
    }

    private final class Touch implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;
        private boolean dragged, holdStarted;
        private Runnable holdRunnable;

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY();
                    startX = params.x; startY = params.y;
                    dragged = false; holdStarted = false;
                    String mode = Prefs.recordMode(context);
                    if (Prefs.MODE_HOLD.equals(mode)) {
                        // Hold-only: recording starts on press, stops on release.
                        holdRunnable = () -> {
                            if (!dragged && state == State.IDLE) {
                                holdStarted = true;
                                startRecording();
                            }
                        };
                        handler.postDelayed(holdRunnable, 120);
                    } else if (Prefs.MODE_BOTH.equals(mode)) {
                        holdRunnable = () -> {
                            if (!dragged && state == State.IDLE) {
                                holdStarted = true;
                                startRecording();
                            }
                        };
                        handler.postDelayed(holdRunnable, 380);
                    }
                    // Tap-only: no hold runnable; tap toggles on release.
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (Math.abs(dx) > Ui.dp(context, 10) || Math.abs(dy) > Ui.dp(context, 10)) {
                        if (!holdStarted) {
                            dragged = true;
                            if (holdRunnable != null) handler.removeCallbacks(holdRunnable);
                        }
                    }
                    if (dragged) {
                        params.x = startX + Math.round(dx);
                        params.y = startY + Math.round(dy);
                        clamp();
                        if (showing) wm.updateViewLayout(bubble, params);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (holdRunnable != null) handler.removeCallbacks(holdRunnable);
                    if (dragged) {
                        if (holdStarted && state == State.RECORDING) stopAndInsert();
                        snapToEdge();
                    } else if (holdStarted) {
                        stopAndInsert();
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                            && !Prefs.MODE_HOLD.equals(Prefs.recordMode(context))) {
                        if (state == State.IDLE) startRecording();
                        else if (state == State.RECORDING) stopAndInsert();
                    }
                    return true;
                default:
                    return false;
            }
        }
    }

    private void clamp() {
        if (params == null) return;
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int size = sizePx();
        params.x = Math.max(0, Math.min(params.x, dm.widthPixels - params.width));
        params.y = Math.max(0, Math.min(params.y, dm.heightPixels - size));
    }
    private void snapToEdge() {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int size = sizePx();
        int center = params.x + size / 2;
        boolean right = center >= dm.widthPixels / 2;
        params.x = right ? dm.widthPixels - size - Ui.dp(context, 10)
                : Ui.dp(context, 10);
        clamp();
        Prefs.setBubbleRightSide(context, right);
        Prefs.setBubblePos(context, params.x, params.y);
        if (showing) {
            bubble.animate().translationX(0f).setDuration(160).start();
            try { wm.updateViewLayout(bubble, params); } catch (Exception ignored) {}
        }
    }

    private int expandedWidth() { return Math.round(sizePx() * 2.6f); }

    /** Smoothly grow the round bubble into a waveform pill while speaking,
     *  and shrink it back when done. Anchored to its docked edge. */
    private void expand(boolean open) {
        if (bubble == null || params == null) return;
        int from = params.width;
        int to = open ? expandedWidth() : sizePx();
        if (expandAnim != null) expandAnim.cancel();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        boolean rightSide = params.x + from / 2 >= dm.widthPixels / 2;
        int anchorRight = params.x + from;
        expandAnim = ValueAnimator.ofInt(from, to);
        expandAnim.setDuration(260);
        expandAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        expandAnim.addUpdateListener(a -> {
            params.width = (int) a.getAnimatedValue();
            if (rightSide) params.x = anchorRight - params.width;
            clamp();
            if (showing) {
                try { wm.updateViewLayout(bubble, params); } catch (Exception ignored) {}
            }
        });
        expandAnim.start();
        // Mic slides to the start of the pill; wave + timer take the rest.
        FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) mic.getLayoutParams();
        if (open) {
            mp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            mp.setMarginStart(Math.round(sizePx() * 0.18f));
        } else {
            mp.gravity = Gravity.CENTER;
            mp.setMarginStart(0);
        }
        mic.setLayoutParams(mp);
    }

    private void setState(State s) {
        state = s;
        handler.post(() -> {
            if (bubble == null) return;
            handler.removeCallbacks(dotsRunnable);
            if (s == State.IDLE) {
                bubble.setBackground(Ui.rounded(Ui.BUBBLE_BG, 999, context));
                mic.setColor(Color.WHITE);
                wave.shimmer(false);
                wave.setVisibility(View.GONE);
                label.setVisibility(View.GONE);
                bubble.animate().cancel();
                bubble.setScaleX(1f); bubble.setScaleY(1f);
                expand(false);
            } else if (s == State.RECORDING) {
                bubble.setBackground(Ui.rounded(Ui.PURPLE, 999, context));
                wave.clear();
                wave.setVisibility(View.VISIBLE);
                label.setText("0:00");
                label.setVisibility(View.VISIBLE);
                expand(true);
                pulse();
            } else {
                bubble.setBackground(Ui.rounded(Ui.PURPLE, 999, context));
                wave.setVisibility(View.VISIBLE);
                wave.shimmer(true);
                dotsStep = 0;
                label.setVisibility(View.VISIBLE);
                handler.post(dotsRunnable);
                bubble.animate().cancel();
                bubble.setScaleX(1f); bubble.setScaleY(1f);
            }
        });
    }
    private void pulse() {
        if (state != State.RECORDING || bubble == null) return;
        float scale = bubble.getScaleX() > 1.02f ? 1f : 1.045f;
        bubble.animate().scaleX(scale).scaleY(scale).setDuration(460)
                .withEndAction(this::pulse).start();
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager)
                context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("seda", text));
    }

    /** No accessibility: write through the Seda keyboard if it is active,
     *  otherwise copy and show the result card next to the bubble. The card's
     *  primary button stores the text as pending and opens the keyboard
     *  picker; picking «صدا» then auto-writes it into the box. */
    private void deliverStandalone(String text) {
        History.add(context, text);
        if (Prefs.autoWrite(context) && ImeBridge.commit(text)) {
            Toast.makeText(context, "نوشته شد", Toast.LENGTH_SHORT).show();
            return;
        }
        copyToClipboard(text);
        showResultCard(text);
    }

    /** One tap: remember the text, open the picker; the Seda keyboard
     *  commits it automatically as soon as it connects to the field. */
    private void writeIntoBox(String text) {
        ImeBridge.setPending(text);
        hideResultCard();
        InputMethodManager imm = (InputMethodManager)
                context.getSystemService(Context.INPUT_METHOD_SERVICE);
        boolean shown = false;
        if (imm != null) {
            try { imm.showInputMethodPicker(); shown = true; }
            catch (Exception ignored) {}
        }
        Toast.makeText(context, shown
                        ? "کیبورد «صدا» رو انتخاب کن، خودش می‌نویسه"
                        : "متن کپی شد؛ کیبورد «صدا» رو انتخاب کن تا بنویسه",
                Toast.LENGTH_LONG).show();
    }

    private void showResultCard(String text) {
        hideResultCard();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int width = Math.min(Ui.dp(context, 320), dm.widthPixels - Ui.dp(context, 24));

        resultCard = new LinearLayout(context);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        resultCard.setBackground(Ui.rounded(Ui.CARD, 24, context));
        resultCard.setElevation(Ui.dp(context, 12));
        resultCard.setPadding(Ui.dp(context, 18), Ui.dp(context, 14),
                Ui.dp(context, 18), Ui.dp(context, 14));

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("کپی شد");
        title.setTextColor(Ui.PURPLE);
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = new Button(context);
        close.setText("×");
        close.setTextSize(18);
        close.setTextColor(Ui.MUTED);
        close.setAllCaps(false);
        close.setBackground(Ui.pill(Color.rgb(238, 238, 235), context));
        close.setStateListAnimator(null);
        close.setPadding(0, 0, 0, 0);
        close.setOnClickListener(v -> hideResultCard());
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)));
        resultCard.addView(head);

        TextView body = new TextView(context);
        body.setText(text);
        body.setTextColor(Ui.INK);
        body.setTextSize(16);
        body.setLineSpacing(0, 1.3f);
        body.setMaxLines(4);
        body.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(context, 8);
        resultCard.addView(body, bp);

        Button write = new Button(context);
        write.setText("بنویسش توی باکس");
        if (!Prefs.autoWrite(context)) write.setVisibility(View.GONE);
        write.setTextSize(15);
        write.setTextColor(Color.WHITE);
        write.setTypeface(Typeface.DEFAULT_BOLD);
        write.setAllCaps(false);
        write.setBackground(Ui.pill(Ui.INK, context));
        write.setStateListAnimator(null);
        write.setOnClickListener(v -> writeIntoBox(text));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 50));
        wp.topMargin = Ui.dp(context, 12);
        resultCard.addView(write, wp);

        TextView hint = new TextView(context);
        hint.setText(Prefs.autoWrite(context)
                ? "کیبورد «صدا» رو انتخاب کن، متن خودش نوشته می‌شه"
                : "متن کپی شد، هرجا خواستی پیست کن");
        hint.setTextColor(Ui.MUTED);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Ui.dp(context, 8);
        resultCard.addView(hint, hp);

        resultParams = new WindowManager.LayoutParams(width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        resultParams.gravity = Gravity.TOP | Gravity.START;
        positionResultCard();
        try { wm.addView(resultCard, resultParams); } catch (Exception ignored) {}
        handler.removeCallbacks(autoHideCard);
        handler.postDelayed(autoHideCard, 30000);
    }

    private void positionResultCard() {
        if (resultParams == null || params == null) return;
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int size = sizePx();
        int width = resultParams.width;
        // Near the bubble: same side, just above it when there is room.
        boolean rightSide = params.x + size / 2 >= dm.widthPixels / 2;
        resultParams.x = rightSide ? dm.widthPixels - width - Ui.dp(context, 12)
                : Ui.dp(context, 12);
        int above = params.y - Ui.dp(context, 260);
        resultParams.y = above > Ui.dp(context, 40) ? above : params.y + size + Ui.dp(context, 12);
        resultParams.y = Math.max(Ui.dp(context, 40),
                Math.min(resultParams.y, dm.heightPixels - Ui.dp(context, 300)));
    }

    private void hideResultCard() {
        handler.removeCallbacks(autoHideCard);
        if (resultCard != null) {
            try { wm.removeView(resultCard); } catch (Exception ignored) {}
            resultCard = null;
            resultParams = null;
        }
    }

    private void startRecording() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "اول توی برنامه‌ی صدا اجازه‌ی میکروفون رو بده", Toast.LENGTH_LONG).show();
            return;
        }
        hideResultCard();
        try {
            recordStarted = System.currentTimeMillis();
            recorder.start((level, elapsed) -> handler.post(() -> {
                if (state != State.RECORDING) return;
                wave.push(level);
                label.setText(String.format(Locale.US, "%d:%02d",
                        elapsed / 60000, (elapsed / 1000) % 60));
            }));
            Feedback.start(context, bubble);
            setState(State.RECORDING);
        } catch (Exception ex) {
            Toast.makeText(context, "میکروفون شروع نشد", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopAndInsert() {
        if (state != State.RECORDING) return;
        Feedback.stop(context, bubble);
        setState(State.TRANSCRIBING);
        new Thread(() -> {
            float[] pcm = recorder.stop();
            String text = "";
            try {
                text = Transcriber.transcribe(context, pcm, History.lang(context));
            } catch (Exception ignored) {}
            String finalText = text;
            handler.post(() -> {
                setState(State.IDLE);
                if (finalText.isEmpty()) {
                    Toast.makeText(context, "چیزی شنیده نشد", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (standalone) {
                    deliverStandalone(finalText);
                    return;
                }
                if (!Prefs.autoWrite(context)) {
                    copyToClipboard(finalText);
                    History.add(context, finalText);
                    Toast.makeText(context, "متن کپی شد", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = inserter.insert(finalText);
                if (!ok) {
                    copyToClipboard(finalText);
                    History.add(context, finalText);
                    Toast.makeText(context, "اینجا نشد بنویسم، متن کپی شد", Toast.LENGTH_LONG).show();
                }
            });
        }, "seda-bubble-transcribe").start();
    }
}
