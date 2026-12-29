package ir.dizainui.seda;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

/** Permission / setup state + the intents that fix each one.
 *  Used by the welcome flow (asks everything up front) and Settings
 *  (quiet status). Home never asks. */
public final class Perms {
    private Perms() {}

    public static boolean mic(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }
    public static boolean overlay(Context c) {
        return Settings.canDrawOverlays(c);
    }
    public static boolean keyboardEnabled(Context c) {
        InputMethodManager imm =
                (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return false;
        for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
            if (c.getPackageName().equals(info.getPackageName())) return true;
        }
        return false;
    }
    public static boolean keyboardCurrent(Context c) {
        String current = Settings.Secure.getString(
                c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return current != null && current.startsWith(c.getPackageName());
    }
    public static boolean accessibility(Context c) {
        return SedaAccessibilityService.isEnabled(c);
    }

    public static void requestMic(Activity a) {
        a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }
    public static void openOverlaySettings(Context c) {
        c.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + c.getPackageName())));
    }
    public static void openKeyboardSettings(Context c) {
        c.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
    }
    public static void openKeyboardPicker(Context c) {
        InputMethodManager imm =
                (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }
    public static void openAccessibilitySettings(Context c) {
        c.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }
}
