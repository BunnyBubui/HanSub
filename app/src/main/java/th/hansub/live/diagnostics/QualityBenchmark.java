package th.hansub.live.diagnostics;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import th.hansub.live.translation.MlKitProvider;
import th.hansub.live.translation.TranslationRouter;

/**
 * On-device benchmark with the bundled 100-pair zh-th set. Translation: ML Kit direct (the engine the earlier
 * "fast" mode used, the baseline) and through English, scored with corpus chrF against the references, with
 * cold and warm latency; then the router's cached path. OCR: each Chinese sentence is drawn in three styles
 * (clean text, white subtitle with outline over a busy background, small grey text), read with ML Kit, and
 * scored by CER and character recall. The report holds numbers only, plus the device and network state.
 * chrF here is an automatic score; it does not replace people rating the translations.
 */
public final class QualityBenchmark {
    public interface Progress {
        void step(String what);

        void done(String report);
    }

    private QualityBenchmark() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static List<BenchCorpus.Pair> load(Context c) {
        try (InputStream in = c.getAssets().open(BenchCorpus.ASSET)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return BenchCorpus.parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static void run(Context context, Progress p) {
        Context c = context.getApplicationContext();
        List<BenchCorpus.Pair> pairs = load(c);
        if (pairs.isEmpty()) {
            p.done("อ่านชุดทดสอบไม่ได้");
            return;
        }
        StringBuilder report = new StringBuilder();
        report.append("HanSub quality benchmark, set zh_th_v1 (").append(pairs.size()).append(" pairs)\n");
        report.append("Device ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        report.append("Network ").append(network(c)).append('\n');
        MlKitProvider direct = new MlKitProvider(false, false), pivot = new MlKitProvider(true, false);
        translate(c, pairs, direct, "direct", 0, new ArrayList<>(), new long[pairs.size()], report, p, () ->
                translate(c, pairs, pivot, "via English", 0, new ArrayList<>(), new long[pairs.size()], report, p, () ->
                        cached(pairs, direct, report, p, () -> {
                            direct.close();
                            pivot.close();
                            ocr(c, pairs, report, p);
                        })));
    }

    private static String network(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null || cm.getActiveNetwork() == null) return "offline";
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (nc == null) return "offline";
        return nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "wifi" : nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "cellular" : "other";
    }

    private static void translate(Context c, List<BenchCorpus.Pair> pairs, MlKitProvider engine, String name, int i,
                                  List<String> hyps, long[] ms, StringBuilder report, Progress p, Runnable next) {
        if (i >= pairs.size()) {
            summarise(pairs, hyps, ms, name, report);
            next.run();
            return;
        }
        if (i % 10 == 0) p.step("แปล " + name + " " + i + "/" + pairs.size());
        long t0 = SystemClock.elapsedRealtime();
        engine.translate(pairs.get(i).source, "zh", "th", (out, error) -> MAIN.post(() -> {
            ms[i] = SystemClock.elapsedRealtime() - t0;
            hyps.add(error == null && out != null ? out : "");
            translate(c, pairs, engine, name, i + 1, hyps, ms, report, p, next);
        }));
    }

    private static void summarise(List<BenchCorpus.Pair> pairs, List<String> hyps, long[] ms, String name, StringBuilder report) {
        List<String> refs = new ArrayList<>();
        int failed = 0;
        for (int i = 0; i < pairs.size(); i++) {
            refs.add(pairs.get(i).reference);
            if (hyps.get(i).isEmpty()) failed++;
        }
        report.append(String.format(Locale.US, "\nTranslation ML Kit %s: chrF %.1f, failed %d/%d\n", name, Metrics.chrF(refs, hyps), failed, pairs.size()));
        for (String cat : BenchCorpus.categories(pairs)) {
            List<String> r = new ArrayList<>(), h = new ArrayList<>();
            for (int i = 0; i < pairs.size(); i++) {
                if (!pairs.get(i).category.equals(cat)) continue;
                r.add(refs.get(i));
                h.add(hyps.get(i));
            }
            report.append(String.format(Locale.US, "  %s (%d): chrF %.1f\n", cat, r.size(), Metrics.chrF(r, h)));
        }
        long[] warm = java.util.Arrays.copyOfRange(ms, 1, ms.length);
        report.append(String.format(Locale.US, "  latency first call (cold) %d ms; warm p50 %d ms, p95 %d ms (n=%d)\n",
                ms[0], Metrics.percentile(warm, 50), Metrics.percentile(warm, 95), warm.length));
    }

    /** Second pass through the router: every request should come from the cache. */
    private static void cached(List<BenchCorpus.Pair> pairs, MlKitProvider engine, StringBuilder report, Progress p, Runnable next) {
        p.step("วัดเวลาจากแคช");
        TranslationRouter router = new TranslationRouter(engine, null, SystemClock::elapsedRealtime, null, 0);
        long[] ms = new long[pairs.size()];
        int[] hits = {0};
        fill(router, pairs, 0, null, () ->
            fill(router, pairs, 0, (i, r) -> {
                ms[i] = r.latencyMs;
                if (r.status == TranslationRouter.Status.CACHED) hits[0]++;
            }, () -> {
                report.append(String.format(Locale.US, "\nCached translation (router, second pass): hits %d/%d, p50 %d ms, p95 %d ms\n",
                        hits[0], pairs.size(), Metrics.percentile(ms, 50), Metrics.percentile(ms, 95)));
                router.close();
                next.run();
            }));
    }

    private interface Each { void on(int i, TranslationRouter.Result r); }

    private static void fill(TranslationRouter router, List<BenchCorpus.Pair> pairs, int i, Each each, Runnable done) {
        if (i >= pairs.size()) {
            done.run();
            return;
        }
        router.translate(pairs.get(i).source, "zh", "th", r -> MAIN.post(() -> {
            if (each != null) each.on(i, r);
            fill(router, pairs, i + 1, each, done);
        }));
    }

    // ---- OCR on drawn text ------------------------------------------------------------------------------------

    static final String[] STYLES = {"clean", "subtitle", "small"};

    static Bitmap draw(String text, int style, Random random) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(style == 2 ? 20f : style == 1 ? 30f : 34f);
        float w = paint.measureText(text);
        int width = (int) Math.max(240, w + 48), height = (int) (paint.getTextSize() * 2.4f);
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        float baseline = height / 2f + paint.getTextSize() / 2.6f;
        if (style == 0) {
            canvas.drawColor(Color.WHITE);
            paint.setColor(Color.BLACK);
            canvas.drawText(text, 24, baseline, paint);
        } else if (style == 1) {
            // A busy video-like background: random coloured blocks.
            Paint block = new Paint();
            for (int k = 0; k < 40; k++) {
                block.setColor(Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
                float x = random.nextInt(width), y = random.nextInt(height);
                canvas.drawRect(x, y, x + 20 + random.nextInt(120), y + 10 + random.nextInt(40), block);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f);
            paint.setColor(Color.BLACK);
            canvas.drawText(text, 24, baseline, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawText(text, 24, baseline, paint);
        } else {
            canvas.drawColor(0xffeeeeee);
            paint.setColor(0xff555555);
            canvas.drawText(text, 24, baseline, paint);
        }
        return b;
    }

    private static void ocr(Context c, List<BenchCorpus.Pair> pairs, StringBuilder report, Progress p) {
        TextRecognizer r = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        int n = pairs.size();
        double[][] cer = new double[3][n], recall = new double[3][n];
        long[][] ms = new long[3][n];
        Random random = new Random(42);
        step(r, pairs, 0, 0, random, cer, recall, ms, p, () -> {
            r.close();
            report.append("\nOCR ML Kit Text Recognition v2 Chinese (bundled), text drawn on the device\n");
            for (int s = 0; s < 3; s++) {
                double sumCer = 0, sumRec = 0;
                int exact = 0;
                for (int i = 0; i < n; i++) {
                    sumCer += cer[s][i];
                    sumRec += recall[s][i];
                    if (cer[s][i] == 0) exact++;
                }
                long[] warm = java.util.Arrays.copyOfRange(ms[s], s == 0 ? 1 : 0, n);
                report.append(String.format(Locale.US, "  %s: mean CER %.1f%%, recall %.1f%%, exact %d/%d, p50 %d ms, p95 %d ms\n",
                        STYLES[s], 100 * sumCer / n, 100 * sumRec / n, exact, n, Metrics.percentile(warm, 50), Metrics.percentile(warm, 95)));
            }
            p.done(report.toString());
        });
    }

    private static void step(TextRecognizer r, List<BenchCorpus.Pair> pairs, int style, int i, Random random,
                             double[][] cer, double[][] recall, long[][] ms, Progress p, Runnable done) {
        if (style >= 3) {
            done.run();
            return;
        }
        if (i >= pairs.size()) {
            step(r, pairs, style + 1, 0, random, cer, recall, ms, p, done);
            return;
        }
        if (i % 20 == 0) p.step("อ่านภาพ " + STYLES[style] + " " + i + "/" + pairs.size());
        String ref = pairs.get(i).source;
        Bitmap b = draw(ref, style, random);
        long t0 = SystemClock.elapsedRealtime();
        r.process(InputImage.fromBitmap(b, 0)).addOnCompleteListener(task -> {
            ms[style][i] = SystemClock.elapsedRealtime() - t0;
            String hyp = task.isSuccessful() ? task.getResult().getText() : "";
            b.recycle();
            cer[style][i] = Math.min(1, Metrics.cer(ref, hyp));
            recall[style][i] = Metrics.charRecall(ref, hyp);
            step(r, pairs, style, i + 1, random, cer, recall, ms, p, done);
        });
    }
}
