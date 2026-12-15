package th.hansub.live.translation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * One entry point for every text translation in the screen modes and the text page. It normalises the text,
 * skips work when source and target are the same, applies the glossary, answers from a cache (LRU + TTL)
 * and joins identical requests that are already running (single flight). A failure is retried once, then the
 * fallback provider is tried once; it never loops. Results are checked: an empty answer, or one that is still
 * the source text, is reported as such and not cached.
 */
public final class TranslationRouter {
    public interface Callback { void done(String translated, Throwable error); }

    /** A translation engine. Implementations call back exactly once per request, on any thread. */
    public interface Provider {
        /** Engine and model version; part of the cache key. */
        String id();

        void translate(String text, String source, String target, Callback cb);
    }

    /** Runs a task after a delay and returns a way to cancel it; lets tests drive timeouts by hand. */
    public interface Scheduler { Runnable schedule(Runnable task, long delayMs); }

    public enum Status { OK, CACHED, SAME_LANGUAGE, EMPTY, UNTRANSLATED, FAILED }

    public static final class Result {
        public final String source, text, engine, sourceLang, targetLang;
        public final Status status;
        public final long latencyMs;

        Result(String source, String text, Status status, String engine, String sourceLang, String targetLang, long latencyMs) {
            this.source = source;
            this.text = text;
            this.status = status;
            this.engine = engine;
            this.sourceLang = sourceLang;
            this.targetLang = targetLang;
            this.latencyMs = latencyMs;
        }

        public boolean ok() { return status == Status.OK || status == Status.CACHED || status == Status.SAME_LANGUAGE; }
    }

    public interface Listener { void done(Result r); }

    private final Provider primary, fallback;
    private final LongSupplier clock;
    private final Scheduler scheduler;
    private final long timeoutMs;
    private final TtlLruCache<String, String> cache;
    private final Map<String, List<Listener>> inFlight = new HashMap<>();
    private volatile Glossary glossary = Glossary.EMPTY;
    private volatile boolean glossaryInSource = true;
    private volatile boolean closed;

    public TranslationRouter(Provider primary, Provider fallback, LongSupplier clock, Scheduler scheduler, long timeoutMs) {
        if (primary == null || clock == null) throw new IllegalArgumentException("router");
        this.primary = primary;
        this.fallback = fallback;
        this.clock = clock;
        this.scheduler = scheduler;
        this.timeoutMs = timeoutMs;
        this.cache = new TtlLruCache<>(512, 30 * 60_000L, clock);
    }

    /** Replaces the glossary. Cached results made with the old one no longer match (the key holds its signature). */
    public void setGlossary(Glossary g, boolean applyToSource) {
        glossary = g == null ? Glossary.EMPTY : g;
        glossaryInSource = applyToSource;
    }

    public Glossary glossary() { return glossary; }

    public TtlLruCache<String, String> cache() { return cache; }

    public void clearCache() { cache.clear(); }

    public void close() {
        closed = true;
        cache.clear();
        synchronized (inFlight) { inFlight.clear(); }
    }

    static String key(String engine, String src, String tgt, String gsig, String text) {
        return engine + '\u0001' + src + '\u0001' + tgt + '\u0001' + gsig + '\u0001' + text;
    }

    public void translate(String raw, String sourceLang, String targetLang, Listener listener) {
        long start = clock.getAsLong();
        String text = TextNormalizer.normalize(raw);
        if (closed) return;
        if (text.isEmpty()) {
            listener.done(new Result(text, "", Status.EMPTY, "", sourceLang, targetLang, 0));
            return;
        }
        if (sourceLang != null && sourceLang.equals(targetLang)) {
            listener.done(new Result(text, text, Status.SAME_LANGUAGE, "", sourceLang, targetLang, 0));
            return;
        }
        Glossary g = glossary;
        boolean useGlossary = glossaryInSource && g.matches(text);
        String key = key(primary.id(), sourceLang, targetLang, useGlossary ? g.signature() : "-", text);
        String hit = cache.get(key);
        if (hit != null) {
            listener.done(new Result(text, hit, Status.CACHED, primary.id(), sourceLang, targetLang, clock.getAsLong() - start));
            return;
        }
        synchronized (inFlight) {
            List<Listener> waiting = inFlight.get(key);
            if (waiting != null) {
                waiting.add(listener);
                return;
            }
            List<Listener> list = new ArrayList<>();
            list.add(listener);
            inFlight.put(key, list);
        }
        String input = useGlossary ? g.apply(text) : text;
        attempt(primary, 0, key, text, input, sourceLang, targetLang, start);
    }

    private void attempt(Provider p, int tries, String key, String text, String input, String src, String tgt, long start) {
        final Object token = new Object();
        final boolean[] finished = {false};
        final Runnable[] cancel = {null};
        Callback cb = (out, error) -> {
            synchronized (token) {
                if (finished[0]) return;
                finished[0] = true;
            }
            if (cancel[0] != null) cancel[0].run();
            if (closed) return;
            Status st = error != null ? Status.FAILED : check(text, out, tgt);
            if (st == Status.OK) {
                cache.put(key, out.trim());
                finish(key, new Result(text, out.trim(), Status.OK, p.id(), src, tgt, clock.getAsLong() - start));
            } else if (tries == 0 && st == Status.FAILED) {
                attempt(p, 1, key, text, input, src, tgt, start);
            } else if (fallback != null && p != fallback) {
                attempt(fallback, 1, key, text, input, src, tgt, start);
            } else {
                finish(key, new Result(text, out == null ? "" : out.trim(), st, p.id(), src, tgt, clock.getAsLong() - start));
            }
        };
        if (scheduler != null && timeoutMs > 0) {
            cancel[0] = scheduler.schedule(() -> cb.done(null, new java.util.concurrent.TimeoutException("translation timed out")), timeoutMs);
        }
        try {
            p.translate(input, src, tgt, cb);
        } catch (RuntimeException e) {
            cb.done(null, e);
        }
    }

    private void finish(String key, Result r) {
        List<Listener> list;
        synchronized (inFlight) { list = inFlight.remove(key); }
        if (list == null) return;
        for (Listener l : list) l.done(r);
    }

    /** OK, EMPTY or UNTRANSLATED for an answer that came back without an error. */
    static Status check(String source, String out, String target) {
        if (out == null || out.trim().isEmpty()) return Status.EMPTY;
        String o = out.trim();
        if (o.equals(source.trim()) && LanguageRouter.readable(source, LanguageRouter.AUTO)) return Status.UNTRANSLATED;
        if (LanguageRouter.TH.equals(target)) {
            boolean thai = false;
            for (int i = 0; i < o.length(); i++) {
                char c = o.charAt(i);
                if (c >= '\u0e01' && c <= '\u0e5b') { thai = true; break; }
            }
            // Numbers or a lone name may legitimately come back without Thai letters.
            if (!thai && LanguageRouter.readable(source, LanguageRouter.AUTO) && letters(source) > 1) return Status.UNTRANSLATED;
        }
        return Status.OK;
    }

    private static int letters(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) n++;
        return n;
    }
}
