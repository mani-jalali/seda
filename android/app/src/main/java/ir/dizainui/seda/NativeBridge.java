package ir.dizainui.seda;

/** JNI bridge to TinyASR (GPL-3.0-or-later). See jni/seda_jni.c. */
public final class NativeBridge {
    static { System.loadLibrary("seda"); }
    private NativeBridge() {}
    /** Loads .tzf + silero_vad.onnx from disk paths. Returns handle or 0. */
    public static native long loadModel(String asrPath, String vadPath);
    public static native String lastError();
    /** Offline transcription of mono float PCM at 16 kHz. Returns plain text. */
    public static native String transcribe(long handle, float[] pcm, String lang);
    public static native void freeModel(long handle);
    public static native int version();
}
