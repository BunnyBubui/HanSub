package th.hansub.live.translation;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Where the glossary lives: the app's private preferences, as "source=target" lines. It is kept identical to
 * the older "character_names" box (used by the cloud and subtitle modes), so terms added in either place
 * reach every mode. The older box only kept 30 lines; the glossary keeps the full list in its own key.
 */
public final class Glossaries {
    private Glossaries() {}

    static final String KEY = "glossary_v1", LEGACY = "character_names";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("hansub", Context.MODE_PRIVATE);
    }

    public static Glossary load(Context c) {
        SharedPreferences p = prefs(c);
        String raw = p.getString(KEY, null);
        if (raw == null) {
            // First run after the update: start from the character names the person already typed.
            raw = p.getString(LEGACY, "");
            p.edit().putString(KEY, raw).apply();
        }
        return Glossary.parse(raw);
    }

    public static void save(Context c, Glossary g) {
        String text = g.format();
        prefs(c).edit().putString(KEY, text).putString(LEGACY, text).apply();
    }

    /** Whether terms are swapped into the text before on-device translation (on by default). */
    public static boolean applyLocally(Context c) {
        return prefs(c).getBoolean("glossary_local", true);
    }
}
