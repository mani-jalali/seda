package ir.dizainui.seda;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared minimal building blocks so Home / Welcome / Settings match. */
public final class Widgets {
    private Widgets() {}

    public static TextView text(Context c, String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.3f);
        return t;
    }

    public static Button pill(Context c, String s, int bg, int fg) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextColor(fg);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setBackground(Ui.pill(bg, c));
        b.setPadding(Ui.dp(c, 20), Ui.dp(c, 12), Ui.dp(c, 20), Ui.dp(c, 12));
        b.setStateListAnimator(null);
        b.setMinHeight(Ui.dp(c, 52));
        Ui.pressAnim(b);
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(Ui.rounded(Ui.CARD, 28, c));
        l.setPadding(Ui.dp(c, 22), Ui.dp(c, 20), Ui.dp(c, 22), Ui.dp(c, 20));
        l.setElevation(Ui.dp(c, 5));
        return l;
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = Ui.dp(c, top);
        return p;
    }
    public static LinearLayout.LayoutParams matchTop(Context c, int top) {
        return lp(c, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, top);
    }

    /** Root frame with the faded giant SEDA backdrop. */
    public static FrameLayout rootWithGiant(Context c) {
        FrameLayout root = new FrameLayout(c);
        root.setBackgroundColor(Ui.CANVAS);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView giant = text(c, "SEDA", 118, Ui.FADED, true);
        giant.setGravity(Gravity.CENTER);
        giant.setLetterSpacing(0.05f);
        giant.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 168));
        gp.topMargin = Ui.dp(c, 2);
        root.addView(giant, gp);
        return root;
    }

    /** Black-circle logo mark with purple mic. */
    public static FrameLayout logo(Context c, int sizeDp) {
        FrameLayout logo = new FrameLayout(c);
        logo.setBackground(Ui.rounded(Ui.BUBBLE_BG, 999, c));
        Ui.MicView mic = new Ui.MicView(c);
        mic.setColor(Ui.PURPLE);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(
                Ui.dp(c, sizeDp * 0.42f), Ui.dp(c, sizeDp * 0.56f));
        mp.gravity = Gravity.CENTER;
        logo.addView(mic, mp);
        logo.setContentDescription("صدا");
        return logo;
    }

    /** Segmented control: equal pills, selected = ink. Returns row; the
     *  callback receives the picked index. Rebuild via refresh callback. */
    public interface OnPick { void pick(int index); }
    public static LinearLayout segmented(Context c, String[] labels, int selected,
                                         OnPick onPick) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = i == selected;
            Button b = pill(c, labels[i], sel ? Ui.INK : Ui.CHIP,
                    sel ? Ui.ON_INK : Ui.INK);
            b.setTextSize(14);
            b.setOnClickListener(v -> { Ui.haptic(v); onPick.pick(idx); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    0, Ui.dp(c, 50), 1f);
            if (i < labels.length - 1) p.setMarginEnd(Ui.dp(c, 8));
            row.addView(b, p);
        }
        return row;
    }

    /** Label + Switch row inside a card. */
    public static LinearLayout switchRow(Context c, String label, String sub,
                                         boolean checked,
                                         android.widget.CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(c, label, 16, Ui.INK, true));
        if (sub != null && !sub.isEmpty()) {
            texts.addView(text(c, sub, 13, Ui.MUTED, false));
        }
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.Switch sw = new android.widget.Switch(c);
        sw.setChecked(checked);
        sw.setContentDescription(label);
        sw.setOnCheckedChangeListener(listener);
        row.addView(sw);
        row.setMinimumHeight(Ui.dp(c, 56));
        return row;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Ui.CHIP);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 1));
        p.topMargin = Ui.dp(c, 14);
        p.bottomMargin = Ui.dp(c, 14);
        v.setLayoutParams(p);
        return v;
    }
}
