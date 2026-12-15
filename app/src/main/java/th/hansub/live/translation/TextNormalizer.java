package th.hansub.live.translation;

import java.text.Normalizer;

/**
 * Cleans OCR or typed text before it is translated or used as a cache key. It is careful on purpose:
 * punctuation, digits, names and emoji stay as they are (NFC only, never NFKC, so full-width Chinese
 * punctuation is kept). It only removes invisible characters, joins lines and drops the spaces OCR puts
 * between Chinese characters. It never "corrects" words.
 */
public final class TextNormalizer {
    private TextNormalizer() {}

    public static final int MAX_LENGTH = 1200;

    public static String normalize(String raw) {
        if (raw == null) return "";
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder(s.length());
        int last = -1;
        boolean space = false;
        for (int i = 0; i < s.length(); ) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            if (c == 0x200B || c == 0x200C || c == 0x200D || c == 0xFEFF || c == 0x00AD) continue;
            if (Character.isWhitespace(c) || c == 0x3000) {
                space = out.length() > 0;
                continue;
            }
            if (Character.isISOControl(c)) continue;
            if (space) {
                // A space between two CJK characters is an OCR or line-break artefact; between words it is real.
                if (!(cjk(last) && cjk(c))) out.append(' ');
                space = false;
            }
            out.appendCodePoint(c);
            last = c;
            if (out.length() >= MAX_LENGTH) break;
        }
        return out.toString();
    }

    /** Han, kana or CJK punctuation: scripts written without spaces between words. Hangul uses spaces, so it is not here. */
    public static boolean cjk(int c) {
        if (c < 0) return false;
        Character.UnicodeScript s = Character.UnicodeScript.of(c);
        return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA
                || s == Character.UnicodeScript.KATAKANA || (c >= 0x3000 && c <= 0x303F) || (c >= 0xFF00 && c <= 0xFF0F)
                || (c >= 0xFF1A && c <= 0xFF20);
    }
}
