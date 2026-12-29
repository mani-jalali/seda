package ir.dizainui.seda;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Detects focused editable fields and shows the floating mic bubble.
 * Only editable-focus events are processed; other apps' content is never
 * read or stored beyond the focused field's own text at insert time.
 */
public class SedaAccessibilityService extends AccessibilityService {
    private BubbleController bubble;

    public static boolean isEnabled(Context c) {
        String flat = Settings.Secure.getString(c.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (flat == null) return false;
        ComponentName me = new ComponentName(c, SedaAccessibilityService.class);
        for (String part : flat.split(":")) {
            if (me.equals(ComponentName.unflattenFromString(part))) return true;
        }
        return false;
    }

    @Override protected void onServiceConnected() {
        bubble = new BubbleController(this, this::insertText);
        if (History.alwaysShow(this)) bubble.show();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (bubble == null) return;
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED
                || type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            AccessibilityNodeInfo node = event.getSource();
            if (node != null && node.isEditable() && !node.isPassword()) {
                bubble.show();
            } else if (!History.alwaysShow(this) && !bubble.isBusy()) {
                bubble.hide();
            }
            if (node != null) node.recycle();
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            AccessibilityNodeInfo focused = root == null ? null : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            boolean editable = focused != null && focused.isEditable() && !focused.isPassword();
            if (editable || History.alwaysShow(this)) bubble.show();
            else if (!bubble.isBusy()) bubble.hide();
            if (focused != null) focused.recycle();
            if (root != null) root.recycle();
        }
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(android.content.Intent intent) {
        if (bubble != null) bubble.destroy();
        return super.onUnbind(intent);
    }

    /** Insert at cursor in the currently focused editable field. */
    boolean insertText(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (node == null || !node.isEditable() || node.isPassword()) {
            if (node != null) node.recycle();
            root.recycle();
            return false;
        }
        boolean ok = false;
        try {
            CharSequence current = node.getText();
            int start = node.getTextSelectionStart();
            // WhatsApp reports its faded "Message" placeholder as the field
            // text (hint null, isShowingHintText false); never merge the
            // placeholder into what the user dictated. See PlaceholderGuard.
            CharSequence hint = node.getHintText();
            CharSequence desc = node.getContentDescription();
            String existing = PlaceholderGuard.effectiveExisting(
                    current == null ? "" : current.toString(),
                    hint == null ? null : hint.toString(),
                    desc == null ? null : desc.toString(),
                    node.isShowingHintText(), start);
            int end = node.getTextSelectionEnd();
            if (start < 0 || start > existing.length()) start = existing.length();
            if (end < start || end > existing.length()) end = start;
            String insert = text.trim();
            String before = existing.substring(0, start);
            String after = existing.substring(end);
            if (!before.isEmpty() && !before.endsWith(" ") && !before.endsWith("\n")) insert = " " + insert;
            if (!after.isEmpty() && !after.startsWith(" ") && !after.startsWith("\n")) insert = insert + " ";
            String merged = before + insert + after;
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged);
            ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (ok) {
                Bundle sel = new Bundle();
                int pos = before.length() + insert.length();
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos);
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos);
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
            } else {
                // Fallback: clipboard + paste at cursor.
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("seda", insert.trim()));
                ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            }
        } catch (Exception ignored) {
            ok = false;
        } finally {
            node.recycle();
            root.recycle();
        }
        if (ok) History.add(this, text.trim());
        return ok;
    }
}
