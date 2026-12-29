package ir.dizainui.seda;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * GoMart-style tokens: calm canvas, faded giant type, black pills,
 * one purple accent. Palette follows the theme setting (light/dark/system);
 * call {@link #applyTheme(Context)} before building any UI.
 */
public final class Ui {
    public static int CANVAS = Color.rgb(247, 247, 245);
    public static int INK = Color.rgb(17, 17, 17);
    /** Foreground on an INK-filled pill (white in light, near-black in dark). */
    public static int ON_INK = Color.WHITE;
    public static int MUTED = Color.rgb(120, 120, 118);
    public static int FADED = Color.rgb(233, 233, 230);
    public static int CARD = Color.WHITE;
    public static int CHIP = Color.rgb(238, 238, 235);
    public static final int PURPLE = Color.rgb(124, 92, 255);
    /** Bubble stays black in both themes so it reads on any app. */
    public static final int BUBBLE_BG = Color.rgb(17, 17, 17);
    private static String appliedSignature = "";

    private Ui() {}

    /** Resolve the theme setting and swap the palette. Returns a signature
     *  that changes when the effective palette changes (for recreate()). */
    public static String applyTheme(Context c) {
        String mode = Prefs.theme(c);
        boolean dark;
        if (Prefs.THEME_DARK.equals(mode)) dark = true;
        else if (Prefs.THEME_LIGHT.equals(mode)) dark = false;
        else dark = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            CANVAS = Color.rgb(20, 20, 20);
            INK = Color.rgb(245, 245, 242);
            ON_INK = Color.rgb(17, 17, 17);
            MUTED = Color.rgb(163, 163, 160);
            FADED = Color.rgb(38, 38, 38);
            CARD = Color.rgb(30, 30, 30);
            CHIP = Color.rgb(42, 42, 42);
        } else {
            CANVAS = Color.rgb(247, 247, 245);
            INK = Color.rgb(17, 17, 17);
            ON_INK = Color.WHITE;
            MUTED = Color.rgb(120, 120, 118);
            FADED = Color.rgb(233, 233, 230);
            CARD = Color.WHITE;
            CHIP = Color.rgb(238, 238, 235);
        }
        appliedSignature = mode + ":" + dark;
        return appliedSignature;
    }
    public static String themeSignature() { return appliedSignature; }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
    public static GradientDrawable rounded(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }
    public static GradientDrawable pill(int color, Context c) { return rounded(color, 999, c); }

    /** Gentle press feedback: slight shrink while touched. */
    public static void pressAnim(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                    break;
                default:
                    break;
            }
            return false; // let click handling run as usual
        });
    }

    /** Soft entrance: fade + rise. */
    public static void enter(View v) {
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 14));
        v.animate().alpha(1f).translationY(0f).setDuration(320).start();
    }

    public static void haptic(View v) {
        if (v != null && Prefs.haptic(v.getContext())) {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    /** Drawn mic icon (no emoji), white on transparent. */
    public static final class MicView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int color = Color.WHITE;
        public MicView(Context c) { super(c); }
        public void setColor(int col) { color = col; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f;
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            float mw = w * 0.30f, mh = h * 0.46f;
            canvas.drawRoundRect(new RectF(cx - mw / 2, h * 0.14f, cx + mw / 2, h * 0.14f + mh),
                    mw / 2, mw / 2, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w * 0.075f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            RectF arc = new RectF(cx - w * 0.27f, h * 0.28f, cx + w * 0.27f, h * 0.72f);
            canvas.drawArc(arc, 0, 180, false, paint);
            canvas.drawLine(cx, h * 0.72f, cx, h * 0.86f, paint);
            canvas.drawLine(cx - w * 0.16f, h * 0.86f, cx + w * 0.16f, h * 0.86f, paint);
        }
    }

    /** Minimal live waveform bars, smoothed toward the mic level each
     *  frame so motion stays fluid (~60fps) instead of jumping per sample. */
    public static final class WaveView extends View {
        private final float[] levels = new float[28];
        private final float[] shown = new float[28];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean shimmering;
        private long shimmerStart;
        public WaveView(Context c) { super(c); paint.setColor(PURPLE); paint.setStrokeCap(Paint.Cap.ROUND); }
        public void setColor(int col) { paint.setColor(col); invalidate(); }
        public void push(float level) {
            System.arraycopy(levels, 1, levels, 0, levels.length - 1);
            levels[levels.length - 1] = Math.min(1f, level * 4f);
            postInvalidateOnAnimation();
        }
        public void clear() {
            java.util.Arrays.fill(levels, 0f);
            java.util.Arrays.fill(shown, 0f);
            shimmering = false;
            invalidate();
        }
        /** Gentle travelling wave while transcribing (no mic level then). */
        public void shimmer(boolean on) {
            shimmering = on;
            if (on) { shimmerStart = System.currentTimeMillis(); postInvalidateOnAnimation(); }
            else clear();
        }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float step = w / levels.length;
            paint.setStrokeWidth(Math.max(dp(getContext(), 2), step * 0.45f));
            boolean moving = shimmering;
            long t = System.currentTimeMillis() - shimmerStart;
            for (int i = 0; i < levels.length; i++) {
                float target = shimmering
                        ? 0.25f + 0.55f * (float) Math.abs(Math.sin(t / 260.0 - i * 0.45))
                        : levels[i];
                shown[i] += (target - shown[i]) * 0.35f;
                if (Math.abs(target - shown[i]) > 0.01f) moving = true;
                float bh = Math.max(dp(getContext(), 3), shown[i] * h);
                float x = step * i + step / 2;
                canvas.drawLine(x, (h - bh) / 2, x, (h + bh) / 2, paint);
            }
            if (moving) postInvalidateOnAnimation();
        }
    }
}
