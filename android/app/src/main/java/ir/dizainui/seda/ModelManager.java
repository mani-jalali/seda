package ir.dizainui.seda;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/** Extracts bundled .tzf.gz model packs + VAD from assets to filesDir once. */
public final class ModelManager {
    public static final String FA = "fa";
    public static final String EN = "en";
    private ModelManager() {}

    public static String assetFor(String lang) {
        return EN.equals(lang) ? "models/en-ru-uk.tzf.gz" : "models/fa.tzf.gz";
    }
    public static File modelFile(Context c, String lang) {
        return new File(dir(c), EN.equals(lang) ? "en-ru-uk.tzf" : "fa.tzf");
    }
    public static File vadFile(Context c) { return new File(dir(c), "silero_vad.onnx"); }
    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    public static synchronized void ensureExtracted(Context c, String lang) throws Exception {
        extract(c, assetFor(lang), modelFile(c, lang));
        extract(c, "models/silero_vad.onnx.gz", vadFile(c));
    }
    private static void extract(Context c, String asset, File out) throws Exception {
        File done = new File(out.getParent(), out.getName() + ".ok");
        if (out.exists() && out.length() > 0 && done.exists()) return;
        File tmp = new File(out.getParent(), out.getName() + ".tmp");
        try (InputStream in = new GZIPInputStream(c.getAssets().open(asset));
             FileOutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
        if (out.exists()) out.delete();
        if (!tmp.renameTo(out)) throw new IllegalStateException("rename failed: " + out);
        try (FileOutputStream os = new FileOutputStream(done)) { os.write(1); }
    }
}
