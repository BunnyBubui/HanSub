package th.hansub.live.share;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds one YouTube video link in shared text and rebuilds a clean https URL from its video ID only. */
public final class YouTubeLink {
    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private YouTubeLink() {}

    /** Returns https://www.youtube.com/watch?v=ID (or /shorts/ID), or null when the text has no YouTube video link. */
    public static String clean(String shared) {
        if (shared == null) return null;
        Matcher m = URL.matcher(shared);
        while (m.find()) {
            String id = null;
            boolean shorts = false;
            try {
                URI uri = new URI(m.group().replaceAll("[)\\],.]+$", ""));
                if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) continue;
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                String path = uri.getPath() == null ? "" : uri.getPath();
                if (host.equals("youtu.be")) {
                    id = first(path);
                } else if (host.equals("youtube.com") || host.endsWith(".youtube.com")) {
                    if (path.startsWith("/shorts/")) { id = first(path.substring(7)); shorts = true; }
                    else if (path.startsWith("/live/")) id = first(path.substring(5));
                    else if (path.equals("/watch")) id = query(uri.getRawQuery(), "v");
                }
            } catch (Exception ignored) {
                continue;
            }
            if (id != null && ID.matcher(id).matches()) {
                return shorts ? "https://www.youtube.com/shorts/" + id : "https://www.youtube.com/watch?v=" + id;
            }
        }
        return null;
    }

    private static String first(String path) {
        String p = path.startsWith("/") ? path.substring(1) : path;
        int slash = p.indexOf('/');
        return slash < 0 ? p : p.substring(0, slash);
    }

    private static String query(String raw, String key) {
        if (raw == null) return null;
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) return part.substring(eq + 1);
        }
        return null;
    }
}
