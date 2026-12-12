package th.hansub.live;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UpdateCheckerTest {
    @Test public void readsTheVersionCodeFromReleaseNotes() {
        assertEquals(1042L, UpdateChecker.parseVersionCode(
                "Preview build. versionCode: 1042. Commit abc. Debug APK."));
        assertEquals(7L, UpdateChecker.parseVersionCode("versionCode:7"));
    }

    @Test public void missingOrBrokenNotesGiveZero() {
        assertEquals(0L, UpdateChecker.parseVersionCode(null));
        assertEquals(0L, UpdateChecker.parseVersionCode(""));
        assertEquals(0L, UpdateChecker.parseVersionCode("no number here"));
        assertEquals(0L, UpdateChecker.parseVersionCode("versionCode: 99999999999999999999999"));
    }

    @Test public void comparesRemoteWithInstalled() {
        assertEquals(UpdateChecker.NEWER, UpdateChecker.compare(1050L, 1042L));
        assertEquals(UpdateChecker.CURRENT, UpdateChecker.compare(1042L, 1042L));
        assertEquals(UpdateChecker.CURRENT, UpdateChecker.compare(1000L, 1042L));
        assertEquals(UpdateChecker.FAILED, UpdateChecker.compare(0L, 1042L));
    }

    private static final String BASE = UpdateChecker.DOWNLOAD_PREFIX;

    @org.junit.Test public void picksTheHighestBuildAcrossBothReleaseKinds() {
        java.util.List<UpdateChecker.Rel> list = java.util.Arrays.asList(
                new UpdateChecker.Rel("preview-r1-1068", "", BASE + "preview-r1-1068/a.apk"),
                new UpdateChecker.Rel("preview-r1-1070", "", BASE + "preview-r1-1070/b.apk"),
                new UpdateChecker.Rel("preview-ui", "versionCode: 1049.", BASE + "preview-ui/HanSub-debug.apk"),
                new UpdateChecker.Rel("v0.3", "versionCode: 9999", BASE + "v0.3/x.apk"));
        long[] best = UpdateChecker.newest(list);
        assertEquals(1070L, best[0]);
        assertEquals(1, best[1]);
    }

    @org.junit.Test public void ignoresReleasesWithoutAnApkFromThisProject() {
        java.util.List<UpdateChecker.Rel> list = java.util.Arrays.asList(
                new UpdateChecker.Rel("preview-r1-2000", "", "https://evil.example/a.apk"),
                new UpdateChecker.Rel("preview-r1-1500", "", ""),
                new UpdateChecker.Rel("preview-ui", "versionCode 1049", BASE + "preview-ui/HanSub-debug.apk"));
        long[] best = UpdateChecker.newest(list);
        assertEquals(1049L, best[0]);
        assertEquals(2, best[1]);
        assertEquals(-1, UpdateChecker.newest(java.util.Collections.<UpdateChecker.Rel>emptyList())[1]);
    }

    @org.junit.Test public void acceptsNotesWithOrWithoutColon() {
        assertEquals(1070L, UpdateChecker.parseVersionCode("R1 preview, versionCode 1070, commit abc"));
    }

    @Test
    public void feedGivesNewestPreviewBuild() {
        String xml = "<feed><entry><link rel=\"alternate\" href=\"https://github.com/BunnyBubui/HanSub/releases/tag/preview-r1-1080\"/></entry>"
                + "<entry><link href=\"https://github.com/BunnyBubui/HanSub/releases/tag/v1.0.0\"/></entry>"
                + "<entry><link href=\"https://github.com/BunnyBubui/HanSub/releases/tag/preview-r1-1076\"/></entry></feed>";
        java.util.List<UpdateChecker.Rel> list = UpdateChecker.parseFeed(xml);
        assertEquals(2, list.size());
        long[] best = UpdateChecker.newest(list);
        assertEquals(1080L, best[0]);
        assertEquals(BASE + "preview-r1-1080/HanSub-r1-1080-debug.apk", list.get((int) best[1]).apk);
        assertEquals(0, UpdateChecker.parseFeed(null).size());
    }
}
