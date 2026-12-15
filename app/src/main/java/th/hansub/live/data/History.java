package th.hansub.live.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/**
 * The app's single history store. History is off until the person turns it on; while it is off nothing is
 * written. Old entries are pruned to the chosen retention on every write. The file is in the app's private
 * no-backup folder, so it is not copied by Android backup.
 */
public final class History {
    private History() {}

    public static final String ENABLED = "history_enabled", DAYS = "history_days";
    private static HistoryStore store;

    public static synchronized HistoryStore store(Context c) {
        if (store == null) {
            File dir = c.getApplicationContext().getNoBackupFilesDir();
            store = new HistoryStore(new File(dir, "history.tsv"), System::currentTimeMillis);
        }
        return store;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("hansub", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) { return prefs(c).getBoolean(ENABLED, false); }

    /** Days to keep; 0 keeps entries until the person deletes them. */
    public static int days(Context c) { return prefs(c).getInt(DAYS, 30); }

    /** Records one translation when history is on. Safe to call from any thread. */
    public static void record(Context c, String mode, String source, String target) {
        if (c == null || !enabled(c)) return;
        HistoryStore s = store(c);
        s.add(mode, source, target);
        int d = days(c);
        if (d > 0) s.prune(d * 86_400_000L);
    }

    public static String modeLabel(String mode) {
        switch (mode == null ? "" : mode) {
            case "text": return "ข้อความ";
            case "image": return "ภาพ";
            case "subtitle": return "ซับบนจอ";
            case "screen": return "หน้าจอ";
            case "audio": return "เสียง";
            default: return "";
        }
    }
}
