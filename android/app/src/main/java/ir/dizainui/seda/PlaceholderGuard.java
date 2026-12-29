package ir.dizainui.seda;

import java.util.Locale;

/**
 * Some apps (WhatsApp is the known case) report their faded placeholder /
 * hint — e.g. "Message" — as the field's text through Accessibility, with
 * getHintText() null and isShowingHintText() false. Merging dictated text
 * with that "existing" text then writes the placeholder into the box even
 * though the user never said it.
 *
 * This guard decides what part of the reported field text is real user
 * content. It only treats text as a placeholder when there is positive
 * evidence: the node says it is showing its hint, the text equals the
 * node's hint/content-description, or the whole field is exactly a known
 * placeholder phrase while the cursor sits at position 0 (a user who really
 * typed "Message" would have the cursor after it, so their text is kept).
 */
final class PlaceholderGuard {
    private PlaceholderGuard() {}

    /** Whole-field placeholder phrases seen in chat/message apps. */
    private static final String[] KNOWN = {
            "message", "type a message", "type message", "write a message",
            "send a message", "پیام", "پیام بنویسید", "پیام را بنویسید",
            "نوشتن پیام", "متن پیام", "search", "جستجو",
    };

    /**
     * @param existing    text reported for the field (may be the hint)
     * @param hint        node hint text, may be null
     * @param description node content description, may be null
     * @param showingHint node.isShowingHintText()
     * @param selStart    selection start (-1 if unknown)
     * @return the real existing content, "" when it is only a placeholder
     */
    static String effectiveExisting(String existing, String hint,
                                    String description, boolean showingHint,
                                    int selStart) {
        if (existing == null || existing.isEmpty()) return "";
        if (showingHint) return "";
        String trimmed = existing.trim();
        if (sameText(trimmed, hint) || sameText(trimmed, description)) return "";
        if (selStart <= 0) {
            String lower = trimmed.toLowerCase(Locale.ROOT);
            for (String known : KNOWN) {
                if (lower.equals(known)) return "";
            }
        }
        return existing;
    }

    private static boolean sameText(String a, String b) {
        return b != null && !b.trim().isEmpty()
                && a.equalsIgnoreCase(b.trim());
    }
}
