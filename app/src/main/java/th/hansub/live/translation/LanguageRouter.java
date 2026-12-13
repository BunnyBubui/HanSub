package th.hansub.live.translation;

/**
 * Picks the source language of a piece of text from its script, with the person's choice taking priority.
 * Short or mixed text falls back to the chosen or last language instead of flipping every frame.
 */
public final class LanguageRouter {
    private LanguageRouter() {}

    public static final String AUTO = "auto", ZH = "zh", EN = "en", JA = "ja", KO = "ko", TH = "th", UNKNOWN = "und";
    /** Sources HanSub can read (OCR) and translate on the device. */
    public static final String[] SOURCES = {AUTO, ZH, EN, JA, KO};
    public static final String[] TARGETS = {TH, EN, ZH};

    public static String label(String lang) {
        switch (lang == null ? "" : lang) {
            case AUTO: return "อัตโนมัติ";
            case ZH: return "จีน";
            case EN: return "อังกฤษ";
            case JA: return "ญี่ปุ่น";
            case KO: return "เกาหลี";
            case TH: return "ไทย";
            default: return "ไม่ทราบ";
        }
    }

    /** Script counts of one text. */
    static int[] counts(String text) {
        int han = 0, kana = 0, hangul = 0, latin = 0, thai = 0;
        if (text != null) {
            for (int i = 0; i < text.length(); ) {
                int c = text.codePointAt(i);
                i += Character.charCount(c);
                Character.UnicodeScript s = Character.UnicodeScript.of(c);
                if (s == Character.UnicodeScript.HAN) han++;
                else if (s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA) kana++;
                else if (s == Character.UnicodeScript.HANGUL) hangul++;
                else if (s == Character.UnicodeScript.THAI) thai++;
                else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
            }
        }
        return new int[]{han, kana, hangul, latin, thai};
    }

    /** The language the script points to, or {@link #UNKNOWN}. */
    public static String detect(String text) {
        int[] n = counts(text);
        int han = n[0], kana = n[1], hangul = n[2], latin = n[3], thai = n[4];
        if (kana >= 2 || (kana >= 1 && kana * 4 >= han)) return JA;
        if (hangul >= 2 && hangul >= han) return KO;
        if (han >= 1) return ZH;
        if (thai >= 2 && thai >= latin) return TH;
        if (latin >= 2) return EN;
        return UNKNOWN;
    }

    /** True when the text has something in the source language worth translating. Pure Thai never is, so HanSub's own Thai is ignored. */
    public static boolean readable(String text, String source) {
        int[] n = counts(text);
        switch (source == null ? AUTO : source) {
            case ZH: return n[0] >= 1;
            case JA: return n[1] >= 1 || n[0] >= 1;
            case KO: return n[2] >= 1;
            case EN: return n[3] >= 2;
            default: return n[0] >= 1 || n[1] >= 1 || n[2] >= 1 || n[3] >= 2;
        }
    }

    /** Remembers the last language so automatic detection does not jump on a two-character line. */
    public static final class Sticky {
        private String current;
        private String candidate;
        private int strikes;

        public Sticky(String start) { current = start == null || AUTO.equals(start) ? ZH : start; }

        public synchronized String current() { return current; }

        public synchronized String decide(String text, String chosen) {
            if (chosen != null && !AUTO.equals(chosen)) return chosen;
            String d = detect(text);
            if (UNKNOWN.equals(d) || TH.equals(d) || d.equals(current)) {
                candidate = null;
                strikes = 0;
                return current;
            }
            int strong = 0;
            int[] n = counts(text);
            switch (d) {
                case ZH: strong = n[0]; break;
                case JA: strong = n[1]; break;
                case KO: strong = n[2]; break;
                case EN: strong = n[3] / 3; break;
                default: break;
            }
            if (strong >= 4) {
                current = d;
            } else {
                strikes = d.equals(candidate) ? strikes + 1 : 1;
                candidate = d;
                if (strikes >= 2) current = d;
                else return d.equals(EN) ? current : d;
            }
            candidate = null;
            strikes = 0;
            return current;
        }
    }
}
