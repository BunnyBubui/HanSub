import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import th.hansub.live.diagnostics.Metrics;
import th.hansub.live.tracking.Box;
import th.hansub.live.tracking.FrameDiffer;
import th.hansub.live.tracking.RegionTracker;
import th.hansub.live.translation.TranslationRouter;

/**
 * JVM micro-benchmark of the plain-Java core (change detection, tracking, cached translation path).
 * It measures this code on a desktop JVM only; phone numbers come from the in-app benchmark.
 * Run: see docs/BENCHMARK.md.
 */
public final class CoreMicroBench {
    public static void main(String[] args) {
        int w = 864, h = 1920, stride = w * 4 + 64;
        ByteBuffer a = ByteBuffer.allocate(stride * h), b = ByteBuffer.allocate(stride * h);
        Random r = new Random(7);
        for (int i = 0; i < a.capacity(); i++) a.put(i, (byte) r.nextInt(256));
        for (int i = 0; i < b.capacity(); i++) b.put(i, a.get((i + stride * 40) % a.capacity()));
        FrameDiffer d = FrameDiffer.forFrame(w, h, 18);
        List<Box> own = new ArrayList<>();
        for (int i = 0; i < 12; i++) own.add(new Box(40, 100 + i * 140, 800, 160 + i * 140));
        long[] diff = new long[2000];
        for (int k = 0; k < 2200; k++) {
            long t0 = System.nanoTime();
            boolean[] mask = d.mask(own, w, h);
            d.compare(d.grid(k % 2 == 0 ? a : b, stride, 4, w, h), mask);
            long t = System.nanoTime() - t0;
            if (k >= 200) diff[k - 200] = t / 1000;
        }
        System.out.println("FrameDiffer grid+mask+compare 864x1920 (us): p50 " + Metrics.percentile(diff, 50) + " p95 " + Metrics.percentile(diff, 95) + " n=" + diff.length);

        RegionTracker tracker = new RegionTracker();
        long[] track = new long[2000];
        for (int k = 0; k < 2200; k++) {
            List<RegionTracker.Seen> seen = new ArrayList<>();
            int shift = (k % 10) * 12;
            for (int i = 0; i < 30; i++) seen.add(new RegionTracker.Seen(new Box(20, 60 * i - shift, 840, 60 * i + 44 - shift), "这是第" + i + "行文字内容"));
            long t0 = System.nanoTime();
            tracker.reconcile(seen, null, null);
            long t = System.nanoTime() - t0;
            if (k >= 200) track[k - 200] = t / 1000;
        }
        System.out.println("RegionTracker reconcile 30 regions with scroll (us): p50 " + Metrics.percentile(track, 50) + " p95 " + Metrics.percentile(track, 95) + " n=" + track.length);

        TranslationRouter.Provider instant = new TranslationRouter.Provider() {
            @Override public String id() { return "fake"; }
            @Override public void translate(String text, String s, String t, TranslationRouter.Callback cb) { cb.done("คำแปล" + text.length(), null); }
        };
        TranslationRouter router = new TranslationRouter(instant, null, System::nanoTime, null, 0);
        for (int i = 0; i < 100; i++) router.translate("句子" + i, "zh", "th", x -> { });
        long[] cached = new long[20000];
        for (int k = 0; k < 20000; k++) {
            long t0 = System.nanoTime();
            router.translate("句子" + (k % 100), "zh", "th", x -> { });
            cached[k] = (System.nanoTime() - t0) / 1000;
        }
        System.out.println("TranslationRouter cached lookup (us): p50 " + Metrics.percentile(cached, 50) + " p95 " + Metrics.percentile(cached, 95) + " n=" + cached.length);
        System.out.println("JVM " + System.getProperty("java.version") + " on " + System.getProperty("os.arch") + ", " + Runtime.getRuntime().availableProcessors() + " cores");
    }
}
