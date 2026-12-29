package ir.dizainui.seda;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.util.ArrayList;
import java.util.List;

/** 16 kHz mono PCM16 capture, converted to float [-1,1] for TinyASR. */
public final class AudioRecorder {
    public interface Listener { void onLevel(float level, long elapsedMs); }
    private static final int RATE = 16000;
    private static final int MAX_SECONDS = 180;
    private AudioRecord record;
    private Thread thread;
    private volatile boolean running;
    private final List<float[]> chunks = new ArrayList<>();
    private long startedAt;

    @SuppressLint("MissingPermission")
    public synchronized void start(Listener listener) {
        if (running) return;
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(min, RATE);
        record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
        if (record.getState() != AudioRecord.STATE_INITIALIZED) {
            record.release(); record = null;
            throw new IllegalStateException("AudioRecord init failed");
        }
        chunks.clear();
        running = true;
        startedAt = System.currentTimeMillis();
        record.startRecording();
        thread = new Thread(() -> {
            short[] buf = new short[RATE / 10]; // 100 ms
            while (running) {
                int n = record.read(buf, 0, buf.length);
                if (n <= 0) continue;
                float[] f = new float[n];
                double sum = 0;
                for (int i = 0; i < n; i++) { f[i] = buf[i] / 32768f; sum += f[i] * f[i]; }
                synchronized (chunks) { chunks.add(f); }
                long elapsed = System.currentTimeMillis() - startedAt;
                if (listener != null) listener.onLevel((float) Math.sqrt(sum / n), elapsed);
                if (elapsed > MAX_SECONDS * 1000L) break;
            }
        }, "seda-recorder");
        thread.start();
    }

    public synchronized float[] stop() {
        if (!running && record == null) return new float[0];
        running = false;
        try { if (thread != null) thread.join(1500); } catch (InterruptedException ignored) {}
        if (record != null) {
            try { record.stop(); } catch (Exception ignored) {}
            record.release(); record = null;
        }
        synchronized (chunks) {
            int total = 0;
            for (float[] c : chunks) total += c.length;
            float[] out = new float[total];
            int pos = 0;
            for (float[] c : chunks) { System.arraycopy(c, 0, out, pos, c.length); pos += c.length; }
            chunks.clear();
            return out;
        }
    }
    public boolean isRunning() { return running; }
}
