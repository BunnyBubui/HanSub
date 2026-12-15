package th.hansub.live.studio;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where overlay profiles and the person's own presets are kept (private SharedPreferences "hansub_overlay").
 * The first read after updating from 0.9 builds the profiles from the old settings (see {@link ProfileMigration})
 * and marks the migration done, so it runs once and never resets a profile later (not on theme or language changes).
 * Presets store only style values: no pictures, sound, translated text or keys.
 */
public final class OverlayProfiles {
    private OverlayProfiles() {}

    public static final String PREFS = "hansub_overlay";
    private static final String MIGRATED = "migrated_v1", PRESETS = "user_presets";
    public static final int MAX_PRESETS = 20, MAX_NAME = 32;

    public static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(OverlayTarget t) { return "profile:" + t.name(); }

    private static synchronized void migrate(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(MIGRATED, false)) return;
        Map<String, ?> old = c.getApplicationContext().getSharedPreferences("hansub", Context.MODE_PRIVATE).getAll();
        Map<OverlayTarget, OverlayProfile> built = ProfileMigration.fromLegacy(old);
        SharedPreferences.Editor e = p.edit();
        for (Map.Entry<OverlayTarget, OverlayProfile> en : built.entrySet()) {
            if (!p.contains(key(en.getKey()))) e.putString(key(en.getKey()), en.getValue().encode());
        }
        e.putBoolean(MIGRATED, true).apply();
    }

    public static OverlayProfile load(Context c, OverlayTarget t) {
        migrate(c);
        return OverlayProfile.decode(t, prefs(c).getString(key(t), null));
    }

    public static Map<OverlayTarget, OverlayProfile> loadAll(Context c) {
        Map<OverlayTarget, OverlayProfile> m = new EnumMap<>(OverlayTarget.class);
        for (OverlayTarget t : OverlayTarget.values()) m.put(t, load(c, t));
        return m;
    }

    public static void save(Context c, OverlayProfile p) {
        prefs(c).edit().putString(key(p.target), p.encode()).apply();
    }

    public static OverlayProfile reset(Context c, OverlayTarget t) {
        OverlayProfile d = OverlayProfile.defaults(t);
        save(c, d);
        return d;
    }

    // ---- the person's presets --------------------------------------------------------------------------------

    public static final class UserPreset {
        public final String name;
        public final OverlayStyle style;

        UserPreset(String name, OverlayStyle style) {
            this.name = name;
            this.style = style;
        }
    }

    public static String cleanName(String raw) {
        if (raw == null) return "";
        String n = raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        return n.length() > MAX_NAME ? n.substring(0, MAX_NAME) : n;
    }

    public static List<UserPreset> userPresets(Context c) {
        List<UserPreset> out = new ArrayList<>();
        String raw = prefs(c).getString(PRESETS, "");
        for (String line : raw.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            out.add(new UserPreset(line.substring(0, tab), OverlayStyle.decode(line.substring(tab + 1), null)));
        }
        return out;
    }

    private static void write(Context c, List<UserPreset> list) {
        StringBuilder b = new StringBuilder();
        for (UserPreset u : list) b.append(u.name).append('\t').append(u.style.encode()).append('\n');
        prefs(c).edit().putString(PRESETS, b.toString()).apply();
    }

    /** Adds or replaces a preset; false when the name is empty or there are already too many. */
    public static boolean savePreset(Context c, String name, OverlayStyle style) {
        String n = cleanName(name);
        if (n.isEmpty()) return false;
        List<UserPreset> list = userPresets(c);
        Map<String, Integer> at = new HashMap<>();
        for (int i = 0; i < list.size(); i++) at.put(list.get(i).name, i);
        if (at.containsKey(n)) list.set(at.get(n), new UserPreset(n, style));
        else if (list.size() >= MAX_PRESETS) return false;
        else list.add(new UserPreset(n, style));
        write(c, list);
        return true;
    }

    public static boolean renamePreset(Context c, String from, String to) {
        String n = cleanName(to);
        if (n.isEmpty()) return false;
        List<UserPreset> list = userPresets(c);
        for (UserPreset u : list) if (u.name.equals(n)) return false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equals(from)) {
                list.set(i, new UserPreset(n, list.get(i).style));
                write(c, list);
                return true;
            }
        }
        return false;
    }

    public static String duplicatePreset(Context c, String name) {
        for (UserPreset u : userPresets(c)) {
            if (!u.name.equals(name)) continue;
            for (int k = 2; k < 100; k++) {
                String copy = cleanName(name + " " + k);
                boolean taken = false;
                for (UserPreset o : userPresets(c)) taken |= o.name.equals(copy);
                if (!taken) return savePreset(c, copy, u.style) ? copy : null;
            }
        }
        return null;
    }

    public static void deletePreset(Context c, String name) {
        List<UserPreset> list = userPresets(c);
        list.removeIf(u -> u.name.equals(name));
        write(c, list);
    }

    // ---- motion settings -------------------------------------------------------------------------------------

    public static final String MOTION_LEVEL = "motion_level", MOTION_SUBTITLE = "motion_subtitle",
            MOTION_BUBBLES = "motion_bubbles", MOTION_ONBOARDING = "motion_onboarding";
}
