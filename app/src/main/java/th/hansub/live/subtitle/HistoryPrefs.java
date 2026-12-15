package th.hansub.live.subtitle;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Subtitle-history settings for screen subtitles, stored next to the app's other settings ("hansub" preferences).
 * New keys only, each with its own default, so an update keeps every existing setting and subtitle position.
 * "Keep after closing the app" is the app's existing saved history ({@link th.hansub.live.data.History}): one store,
 * one switch, its own retention and delete button.
 */
public final class HistoryPrefs {
    public static final String KEEP = "subhist_keep", VIEW = "subhist_view", PREVIOUS = "subhist_previous",
            CATCH_UP = "subhist_catchup", SOURCE = "subhist_source", TIME = "subhist_time", CAP = "subhist_cap",
            AFTER_STOP = "subhist_after_stop";
    /** Display: latest line only, latest plus the previous line (default since 0.12.1), or a live history panel. */
    public static final int VIEW_LATEST = 0, VIEW_PREVIOUS = 1, VIEW_PANEL = 2;
    public static final int[] CAPS = {100, 300, 500};

    private HistoryPrefs() {}

    public static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hansub", Context.MODE_PRIVATE); }

    public static boolean keep(Context c) { return prefs(c).getBoolean(KEEP, true); }

    public static int view(Context c) {
        int v = prefs(c).getInt(VIEW, VIEW_PREVIOUS);
        return v < VIEW_LATEST || v > VIEW_PANEL ? VIEW_PREVIOUS : v;
    }

    public static int previous(Context c) { return Math.max(1, Math.min(5, prefs(c).getInt(PREVIOUS, 1))); }

    public static boolean catchUp(Context c) { return prefs(c).getBoolean(CATCH_UP, true); }

    public static boolean showSource(Context c) { return prefs(c).getBoolean(SOURCE, true); }

    public static boolean showTime(Context c) { return prefs(c).getBoolean(TIME, true); }

    public static int cap(Context c) {
        int v = prefs(c).getInt(CAP, 300);
        for (int k : CAPS) if (k == v) return v;
        return 300;
    }

    public static boolean afterStop(Context c) { return prefs(c).getBoolean(AFTER_STOP, true); }

    public static SubtitleSession.Settings settings(Context c) {
        SubtitleSession.Settings s = new SubtitleSession.Settings();
        s.keepHistory = keep(c);
        s.catchUp = catchUp(c);
        s.historyCap = cap(c);
        s.minKeep = Math.max(6, previous(c) + 2);
        return s;
    }
}
