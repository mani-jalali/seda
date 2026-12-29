package ir.dizainui.seda;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

public final class History {
    private static final String PREF = "seda";
    private History() {}
    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
    public static List<String> load(Context c) {
        String raw = prefs(c).getString("history", "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\u0001")) if (!s.trim().isEmpty()) out.add(s);
        }
        return out;
    }
    public static void add(Context c, String text) {
        if (text == null || text.trim().isEmpty()) return;
        List<String> items = load(c);
        items.add(0, text.trim());
        while (items.size() > 30) items.remove(items.size() - 1);
        prefs(c).edit().putString("history", String.join("\u0001", items)).apply();
    }
    public static void clear(Context c) {
        prefs(c).edit().remove("history").apply();
    }
    public static String lang(Context c) { return prefs(c).getString("lang", ModelManager.FA); }
    public static void setLang(Context c, String lang) { prefs(c).edit().putString("lang", lang).apply(); }
    public static boolean welcomed(Context c) { return prefs(c).getBoolean("welcomed", false); }
    public static void setWelcomed(Context c) { prefs(c).edit().putBoolean("welcomed", true).apply(); }
    public static boolean alwaysShow(Context c) { return prefs(c).getBoolean("always_show", false); }
    public static void setAlwaysShow(Context c, boolean v) { prefs(c).edit().putBoolean("always_show", v).apply(); }
}
