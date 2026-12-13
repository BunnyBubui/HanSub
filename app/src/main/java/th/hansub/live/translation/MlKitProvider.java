package th.hansub.live.translation;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.HashMap;
import java.util.Map;

/**
 * On-device ML Kit translation for any supported pair. One client per pair is kept for the session and its
 * language packs are fetched by ML Kit itself the first time (optionally only on Wi-Fi). ML Kit translates
 * between two non-English languages through English inside its own models; with {@code viaEnglish} this
 * provider does the two steps itself, which is the "ผ่านภาษาอังกฤษ" mode and the router's fallback.
 * Works offline once the packs are on the device.
 */
public final class MlKitProvider implements TranslationRouter.Provider {
    private final boolean viaEnglish;
    private final boolean wifiOnly;
    private final Map<String, Translator> clients = new HashMap<>();
    private volatile boolean closed;

    public MlKitProvider(boolean viaEnglish, boolean wifiOnly) {
        this.viaEnglish = viaEnglish;
        this.wifiOnly = wifiOnly;
    }

    @Override public String id() { return viaEnglish ? "mlkit-17.0.3-pivot" : "mlkit-17.0.3"; }

    /** ML Kit language code, or null when ML Kit does not translate that language. */
    public static String code(String lang) {
        if (lang == null) return null;
        switch (lang) {
            case LanguageRouter.ZH: return TranslateLanguage.CHINESE;
            case LanguageRouter.EN: return TranslateLanguage.ENGLISH;
            case LanguageRouter.JA: return TranslateLanguage.JAPANESE;
            case LanguageRouter.KO: return TranslateLanguage.KOREAN;
            case LanguageRouter.TH: return TranslateLanguage.THAI;
            default: return null;
        }
    }

    private synchronized Translator client(String src, String tgt) {
        String key = src + ">" + tgt;
        Translator t = clients.get(key);
        if (t == null) {
            t = Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(tgt).build());
            clients.put(key, t);
        }
        return t;
    }

    private DownloadConditions conditions() {
        DownloadConditions.Builder b = new DownloadConditions.Builder();
        if (wifiOnly) b.requireWifi();
        return b.build();
    }

    @Override public void translate(String text, String source, String target, TranslationRouter.Callback cb) {
        String s = code(source), t = code(target);
        if (closed) return;
        if (s == null || t == null) {
            cb.done(null, new IllegalArgumentException("unsupported language pair"));
            return;
        }
        if (viaEnglish && !TranslateLanguage.ENGLISH.equals(s) && !TranslateLanguage.ENGLISH.equals(t)) {
            step(client(s, TranslateLanguage.ENGLISH), text, (english, e) -> {
                if (e != null || english == null) cb.done(null, e);
                else step(client(TranslateLanguage.ENGLISH, t), english, cb);
            });
        } else {
            step(client(s, t), text, cb);
        }
    }

    private void step(Translator client, String text, TranslationRouter.Callback cb) {
        client.downloadModelIfNeeded(conditions())
                .addOnSuccessListener(v -> {
                    if (closed) return;
                    client.translate(text)
                            .addOnSuccessListener(out -> { if (!closed) cb.done(out, null); })
                            .addOnFailureListener(e -> { if (!closed) cb.done(null, e); });
                })
                .addOnFailureListener(e -> { if (!closed) cb.done(null, e); });
    }

    public synchronized void close() {
        closed = true;
        for (Translator t : clients.values()) t.close();
        clients.clear();
    }
}
