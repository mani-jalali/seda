package ir.dizainui.seda;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.View;

/** Optional sound cues for record start/stop (off by default). */
public final class Feedback {
    private static ToneGenerator tone;
    private Feedback() {}

    public static void start(Context c, View v) {
        Ui.haptic(v);
        beep(c, ToneGenerator.TONE_PROP_BEEP, 90);
    }
    public static void stop(Context c, View v) {
        Ui.haptic(v);
        beep(c, ToneGenerator.TONE_PROP_ACK, 90);
    }

    private static synchronized void beep(Context c, int type, int ms) {
        if (!Prefs.sound(c)) return;
        try {
            if (tone == null) {
                tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55);
            }
            tone.startTone(type, ms);
        } catch (Exception ignored) {}
    }
}
