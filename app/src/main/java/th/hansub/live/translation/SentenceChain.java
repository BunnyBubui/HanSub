package th.hansub.live.translation;

import java.util.ArrayList;
import java.util.List;

import th.hansub.live.core.PipelineContracts;

/**
 * Translates a long caption sentence by sentence through an engine that remembers what it translated. When the same
 * caption grows ("A。B。" then "A。B。C。") only the new sentence goes to the translator; the rest comes straight from
 * the engine's cache. Short captions (one sentence) are passed through untouched. Plain Java, so it can be tested.
 */
public final class SentenceChain {
    /** Anything shorter than this is sent as one piece: splitting would only cost time. */
    static final int MIN_TO_SPLIT = 16;
    /** A piece longer than this is cut again at commas so one slow call never holds the whole line. */
    static final int MAX_PIECE = 60;
    /** A piece shorter than this is joined to its neighbour (a lone "好。" translates badly alone). */
    static final int MIN_PIECE = 4;

    private SentenceChain() {}

    /** Splits {@code text} after sentence-ending marks and line breaks; the marks stay with their sentence. */
    public static List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        if (text == null) return pieces;
        String t = text.trim();
        if (t.isEmpty()) return pieces;
        if (t.length() < MIN_TO_SPLIT) {
            pieces.add(t);
            return pieces;
        }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '\n') {
                flush(pieces, cur);
                continue;
            }
            cur.append(c);
            if (isEnd(c) && !(i + 1 < t.length() && isEnd(t.charAt(i + 1)))) flush(pieces, cur);
        }
        flush(pieces, cur);
        List<String> cut = new ArrayList<>();
        for (String p : pieces) cutLong(p, cut);
        List<String> out = new ArrayList<>();
        for (String p : cut) {
            if (!out.isEmpty() && (p.length() < MIN_PIECE || out.get(out.size() - 1).length() < MIN_PIECE)) {
                out.set(out.size() - 1, out.get(out.size() - 1) + p);
            } else {
                out.add(p);
            }
        }
        return out;
    }

    private static boolean isEnd(char c) {
        return c == '。' || c == '！' || c == '？' || c == '!' || c == '?' || c == '；' || c == ';' || c == '…';
    }

    private static void flush(List<String> into, StringBuilder cur) {
        String s = cur.toString().trim();
        cur.setLength(0);
        if (!s.isEmpty()) into.add(s);
    }

    private static void cutLong(String p, List<String> out) {
        if (p.length() <= MAX_PIECE) {
            out.add(p);
            return;
        }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            cur.append(c);
            boolean comma = c == '，' || c == ',' || c == '、' || c == '：' || c == ':';
            if (comma && cur.length() >= 20) flush(out, cur);
        }
        flush(out, cur);
    }

    /** Translates each piece in turn and joins the answers with a space; the first failure ends it. */
    public static void translate(PipelineContracts.TranslationEngine engine, String text, PipelineContracts.Result<String> done) {
        List<String> pieces = split(text);
        if (pieces.size() <= 1) {
            engine.translate(pieces.isEmpty() ? text : pieces.get(0), done);
            return;
        }
        next(engine, pieces, 0, new StringBuilder(), done);
    }

    private static void next(PipelineContracts.TranslationEngine engine, List<String> pieces, int at, StringBuilder joined,
                             PipelineContracts.Result<String> done) {
        if (at >= pieces.size()) {
            done.complete(joined.toString(), null);
            return;
        }
        engine.translate(pieces.get(at), (thai, error) -> {
            if (error != null || thai == null) {
                done.complete(null, error == null ? new IllegalStateException("ว่าง") : error);
                return;
            }
            if (joined.length() > 0) joined.append(' ');
            joined.append(thai.trim());
            next(engine, pieces, at + 1, joined, done);
        });
    }
}
