package th.hansub.live;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks for a newer build of HanSub. It reads the list of releases and takes the highest build number among
 * the "preview-r1-<number>" releases (the number is in the tag) and the older "preview-ui" release (the number is in
 * its notes), then compares it with the installed one. It only reads release pages and never installs anything:
 * the person opens the download link and installs it themselves. Only a download link on this project's
 * GitHub releases is accepted.
 */
final class UpdateChecker {
    private UpdateChecker() {}

    static final int FAILED = -1, CURRENT = 0, NEWER = 1;
    static final String RELEASE_API = "https://api.github.com/repos/BunnyBubui/HanSub/releases?per_page=30";
    /** Feed of releases on the web site itself. It has no per-address request limit like the API does. */
    static final String RELEASE_FEED = "https://github.com/BunnyBubui/HanSub/releases.atom";
    static final String APK_URL = "https://github.com/BunnyBubui/HanSub/releases/download/preview-ui/HanSub-debug.apk";
    static final String DOWNLOAD_PREFIX = "https://github.com/BunnyBubui/HanSub/releases/download/";
    private static final Pattern CODE = Pattern.compile("versionCode:?\\s*(\\d+)");
    private static final Pattern TAG = Pattern.compile("preview-r1-(\\d{1,9})");
    /** The APK address of the newest build found by the last check, or {@link #APK_URL} before any check. */
    static volatile String latestApkUrl = APK_URL;
    /** A short reason for the last failed check, such as "HTTP 403" or "ไม่มีเน็ต"; empty when it worked. */
    static volatile String lastError = "";
    private static final Pattern FEED_TAG = Pattern.compile("/releases/tag/(preview-r1-(\\d{1,9}))\"");

    interface Callback {
        void done(int status, long remoteCode, long localCode);
    }

    /** The number after "versionCode:" in release notes, or 0 when there is none. */
    static long parseVersionCode(String notes) {
        if (notes == null) return 0L;
        Matcher m = CODE.matcher(notes);
        if (!m.find()) return 0L;
        try {
            return Long.parseLong(m.group(1));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** One release as the checker needs it: its tag, notes and first asset address. */
    static final class Rel {
        final String tag, notes, apk;

        Rel(String tag, String notes, String apk) {
            this.tag = tag == null ? "" : tag;
            this.notes = notes == null ? "" : notes;
            this.apk = apk == null ? "" : apk;
        }
    }

    /** The release with the highest build number, as {number, index}, or {0, -1} when none has one. */
    static long[] newest(List<Rel> releases) {
        long best = 0L;
        int at = -1;
        for (int i = 0; i < releases.size(); i++) {
            Rel r = releases.get(i);
            long code;
            Matcher t = TAG.matcher(r.tag);
            if (t.matches()) code = Long.parseLong(t.group(1));
            else if ("preview-ui".equals(r.tag)) code = parseVersionCode(r.notes);
            else continue;
            if (code > best && r.apk.startsWith(DOWNLOAD_PREFIX)) {
                best = code;
                at = i;
            }
        }
        return new long[]{best, at};
    }

    /** Releases named preview-r1-N found in the feed; the APK address follows the fixed name HanSub-r1-N-debug.apk. */
    static List<Rel> parseFeed(String xml) {
        java.util.ArrayList<Rel> list = new java.util.ArrayList<>();
        if (xml == null) return list;
        Matcher m = FEED_TAG.matcher(xml);
        while (m.find()) {
            String tag = m.group(1);
            list.add(new Rel(tag, "", DOWNLOAD_PREFIX + tag + "/HanSub-r1-" + m.group(2) + "-debug.apk"));
        }
        return list;
    }

    static int compare(long remote, long local) {
        if (remote <= 0L) return FAILED;
        return remote > local ? NEWER : CURRENT;
    }

    @SuppressWarnings("deprecation")
    static long installedCode(Context c) {
        try {
            PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return 0L;
        }
    }

    /** Runs the check on a background thread and calls back on the main thread. */
    /** Only the preview app updates itself from GitHub; a release build has its own channel. */
    static boolean enabled(Context c) {
        return "th.hansub.live".equals(c.getApplicationContext().getPackageName());
    }

    static void check(Context context, Callback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        if (!"th.hansub.live".equals(app.getPackageName())) {
            // Preview builds are signed with the shared preview key; a release build must never be pointed at them.
            main.post(() -> callback.done(FAILED, 0L, installedCode(app)));
            return;
        }
        new Thread(() -> {
            long remote = 0L;
            String error = "";
            // First the API; when it is refused (shared mobile addresses often hit its limit) read the web feed instead.
            for (int attempt = 0; attempt < 2 && remote <= 0L; attempt++) {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(attempt == 0 ? RELEASE_API : RELEASE_FEED).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "HanSub-update-check");
                    conn.setRequestProperty("Accept", attempt == 0 ? "application/vnd.github+json" : "application/atom+xml");
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        error = "HTTP " + code;
                        continue;
                    }
                    java.util.ArrayList<Rel> list = new java.util.ArrayList<>();
                    String body = read(conn.getInputStream());
                    if (attempt == 0) {
                        JSONArray all = new JSONArray(body);
                        for (int i = 0; i < all.length(); i++) {
                            JSONObject o = all.getJSONObject(i);
                            JSONArray assets = o.optJSONArray("assets");
                            String apk = "";
                            if (assets != null) {
                                for (int j = 0; j < assets.length(); j++) {
                                    String u = assets.getJSONObject(j).optString("browser_download_url", "");
                                    if (u.endsWith(".apk")) { apk = u; break; }
                                }
                            }
                            list.add(new Rel(o.optString("tag_name", ""), o.optString("body", ""), apk));
                        }
                    } else {
                        list.addAll(parseFeed(body));
                    }
                    long[] best = newest(list);
                    if (best[1] >= 0) {
                        remote = best[0];
                        latestApkUrl = list.get((int) best[1]).apk;
                    } else {
                        error = "ไม่พบรุ่นใหม่ในรายการ";
                    }
                } catch (java.net.UnknownHostException | java.net.SocketTimeoutException | java.net.ConnectException e) {
                    error = "ต่อเน็ตไม่ได้";
                } catch (Exception e) {
                    error = e.getClass().getSimpleName();
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
            lastError = remote > 0L ? "" : error;
            final long local = installedCode(app);
            final long found = remote;
            main.post(() -> callback.done(compare(found, local), found, local));
        }).start();
    }

    private static String read(InputStream in) throws Exception {
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        return out.toString();
    }
}
