package ir.dizainui.seda;

import android.content.Context;

/** One loaded model at a time (fa / en packs are separate files). */
public final class Transcriber {
    private static long handle;
    private static String loadedLang;
    private Transcriber() {}

    /** Load (or switch) the model ahead of time so dictation starts fast. */
    public static synchronized void preload(Context c, String lang) throws Exception {
        ensureLoaded(c, lang);
    }

    public static synchronized String transcribe(Context c, float[] pcm, String lang) throws Exception {
        if (pcm.length < 1600) return "";
        ensureLoaded(c, lang);
        String text = NativeBridge.transcribe(handle, pcm, lang);
        // Dictionary + cleanup centrally: app, keyboard, bubble identical.
        return TextCleaner.process(c, text == null ? "" : text, lang);
    }

    private static void ensureLoaded(Context c, String lang) throws Exception {
        if (handle == 0 || !lang.equals(loadedLang)) {
            if (handle != 0) { NativeBridge.freeModel(handle); handle = 0; loadedLang = null; }
            ModelManager.ensureExtracted(c, lang);
            handle = NativeBridge.loadModel(
                    ModelManager.modelFile(c, lang).getAbsolutePath(),
                    ModelManager.vadFile(c).getAbsolutePath());
            if (handle == 0) throw new IllegalStateException("TinyASR load: " + NativeBridge.lastError());
            loadedLang = lang;
        }
    }
}
