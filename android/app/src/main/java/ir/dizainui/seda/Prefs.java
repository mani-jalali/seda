package ir.dizainui.seda;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** All user settings, one place. Stored in the same "seda" prefs file. */
public final class Prefs {
    public static final String MODE_BOTH = "both";
    public static final String MODE_TAP = "tap";
    public static final String MODE_HOLD = "hold";
    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public static final int BUBBLE_MIN_DP = 46;
    public static final int BUBBLE_MAX_DP = 92;
    public static final int BUBBLE_DEFAULT_DP = 62;

    private Prefs() {}
    private static SharedPreferences p(Context c) { return History.prefs(c); }

    // --- bubble ---
    public static int bubbleSizeDp(Context c) {
        return clamp(p(c).getInt("bubble_size", BUBBLE_DEFAULT_DP),
                BUBBLE_MIN_DP, BUBBLE_MAX_DP);
    }
    public static void setBubbleSizeDp(Context c, int v) {
        p(c).edit().putInt("bubble_size", clamp(v, BUBBLE_MIN_DP, BUBBLE_MAX_DP)).apply();
    }
    /** 35..100 percent. */
    public static int bubbleOpacity(Context c) {
        return clamp(p(c).getInt("bubble_opacity", 100), 35, 100);
    }
    public static void setBubbleOpacity(Context c, int v) {
        p(c).edit().putInt("bubble_opacity", clamp(v, 35, 100)).apply();
    }
    /** true = dock right (default), false = dock left. */
    public static boolean bubbleRightSide(Context c) {
        return p(c).getBoolean("bubble_right", true);
    }
    public static void setBubbleRightSide(Context c, boolean right) {
        p(c).edit().putBoolean("bubble_right", right).apply();
    }
    public static int bubbleX(Context c) { return p(c).getInt("bubble_x", -1); }
    public static int bubbleY(Context c) { return p(c).getInt("bubble_y", -1); }
    public static void setBubblePos(Context c, int x, int y) {
        p(c).edit().putInt("bubble_x", x).putInt("bubble_y", y).apply();
    }
    public static void clearBubblePos(Context c) {
        p(c).edit().remove("bubble_x").remove("bubble_y").apply();
    }
    /** both / tap / hold */
    public static String recordMode(Context c) {
        return p(c).getString("record_mode", MODE_BOTH);
    }
    public static void setRecordMode(Context c, String mode) {
        p(c).edit().putString("record_mode", mode).apply();
    }

    // --- writing ---
    /** true = write into the box automatically, false = copy only. */
    public static boolean autoWrite(Context c) {
        return p(c).getBoolean("auto_write", true);
    }
    public static void setAutoWrite(Context c, boolean v) {
        p(c).edit().putBoolean("auto_write", v).apply();
    }
    public static boolean cleanup(Context c) {
        return p(c).getBoolean("cleanup", true);
    }
    public static void setCleanup(Context c, boolean v) {
        p(c).edit().putBoolean("cleanup", v).apply();
    }

    // --- feedback & theme ---
    public static boolean haptic(Context c) { return p(c).getBoolean("haptic", true); }
    public static void setHaptic(Context c, boolean v) {
        p(c).edit().putBoolean("haptic", v).apply();
    }
    public static boolean sound(Context c) { return p(c).getBoolean("sound", false); }
    public static void setSound(Context c, boolean v) {
        p(c).edit().putBoolean("sound", v).apply();
    }
    public static String theme(Context c) {
        return p(c).getString("theme", THEME_SYSTEM);
    }
    public static void setTheme(Context c, String theme) {
        p(c).edit().putString("theme", theme).apply();
    }

    // --- personal dictionary: lines of "wrong=right" ---
    public static List<String[]> dictionary(Context c) {
        List<String[]> out = new ArrayList<>();
        String raw = p(c).getString("dictionary", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String from = line.substring(0, eq).trim();
            String to = line.substring(eq + 1).trim();
            if (!from.isEmpty()) out.add(new String[]{from, to});
        }
        return out;
    }
    public static void setDictionary(Context c, List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : entries) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('=').append(e[1]);
        }
        p(c).edit().putString("dictionary", sb.toString()).apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
