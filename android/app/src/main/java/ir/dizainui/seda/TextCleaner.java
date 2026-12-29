package ir.dizainui.seda;

import android.content.Context;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Post-transcription polish, applied centrally in Transcriber so the app,
 * keyboard and bubble all behave the same: personal dictionary first,
 * then (if enabled) gentle cleanup — spacing around punctuation,
 * Arabic-script letter normalisation, English capitalisation.
 * Conservative on purpose: never rewrites words.
 */
public final class TextCleaner {
    private TextCleaner() {}

    public static String process(Context c, String text, String lang) {
        if (text == null) return "";
        String out = text.trim();
        if (out.isEmpty()) return out;
        out = applyDictionary(c, out);
        if (Prefs.cleanup(c)) out = cleanup(out, lang);
        return out.trim();
    }

    static String applyDictionary(Context c, String text) {
        List<String[]> dict = Prefs.dictionary(c);
        String out = text;
        for (String[] e : dict) {
            if (e[0].isEmpty()) continue;
            // Whole-word where the entry is a single word; plain replace
            // for phrases. Case-insensitive for Latin entries.
            out = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])"
                            + Pattern.quote(e[0]) + "(?![\\p{L}\\p{N}])")
                    .matcher(out)
                    .replaceAll(java.util.regex.Matcher.quoteReplacement(e[1]));
        }
        return out;
    }

    static String cleanup(String text, String lang) {
        String out = text;
        // Arabic-script variants -> Persian forms.
        out = out.replace('ي', 'ی').replace('ك', 'ک')
                .replace('ة', 'ه').replace('ؤ', 'و')
                .replace('إ', 'ا').replace('أ', 'ا');
        // Collapse runs of spaces/tabs.
        out = out.replaceAll("[ \\t]+", " ");
        // No space before punctuation.
        out = out.replaceAll(" +([،؛؟.!:…»])", "$1");
        out = out.replaceAll("« +", "«");
        // One space after sentence punctuation when text continues.
        out = out.replaceAll("([،؛؟.!:])(?=[^\\s،؛؟.!:»])", "$1 ");
        // Trim stray leading punctuation spacing.
        out = out.trim();
        if (ModelManager.EN.equals(lang) && !out.isEmpty()) {
            out = Character.toUpperCase(out.charAt(0)) + out.substring(1);
            out = out.replaceAll("(?i)(?<![\\p{L}])i(?![\\p{L}])", "I");
        }
        return out;
    }
}
