package ir.dizainui.seda;

/**
 * Static bridge from the standalone floating bubble to the Seda keyboard.
 * When the Seda IME is the active keyboard with a live input connection,
 * the bubble can commit text straight into the focused field.
 *
 * When it is not active, the bubble stores the dictated text as "pending"
 * and opens the input-method picker; as soon as the Seda keyboard next
 * connects to an editor it commits the pending text automatically.
 * Pending text expires after {@link #PENDING_TTL_MS} so it never
 * surprise-inserts into an unrelated field later.
 */
public final class ImeBridge {
    static final long PENDING_TTL_MS = 2 * 60 * 1000L;

    private static volatile SedaInputMethodService ime;
    private static String pendingText;
    private static long pendingAt;

    private ImeBridge() {}

    static void register(SedaInputMethodService service) { ime = service; }

    static void unregister(SedaInputMethodService service) {
        if (ime == service) ime = null;
    }

    /** True only if text was actually committed through the keyboard. */
    public static boolean commit(String text) {
        SedaInputMethodService service = ime;
        if (service == null || text == null || text.trim().isEmpty()) return false;
        try {
            return service.commitFromBubble(text.trim());
        } catch (Exception e) {
            return false;
        }
    }

    /** Remember dictated text to auto-write once the Seda keyboard connects. */
    public static synchronized void setPending(String text) {
        if (text == null || text.trim().isEmpty()) {
            pendingText = null;
            return;
        }
        pendingText = text.trim();
        pendingAt = System.currentTimeMillis();
    }

    /**
     * Take the pending text if it is still fresh, clearing it either way.
     * Returns null when there is nothing (or it expired).
     */
    static synchronized String takePending() {
        String text = pendingText;
        long age = System.currentTimeMillis() - pendingAt;
        pendingText = null;
        if (text == null || age > PENDING_TTL_MS) return null;
        return text;
    }

    static synchronized void clearPending() { pendingText = null; }
}
