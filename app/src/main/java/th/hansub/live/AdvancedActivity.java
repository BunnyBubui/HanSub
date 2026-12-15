package th.hansub.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.ModelDownloadListener;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.util.HashSet;
import java.util.Set;

/** Speed test, measured speeds and the Android speech pack: things most people never need. */
public class AdvancedActivity extends Activity {
    private Ui.Screen screen;
    private SpeechRecognizer speechDownloader;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "ทดสอบและสถิติ", "ตัวเลขจากเครื่องนี้เท่านั้น", true);

        screen.section("ทดสอบความเร็ว");
        Ui.Group test = screen.group();
        Ui.Row run = test.row(IconView.PLAY, "เทียบโหมดเร็วกับผ่านภาษาอังกฤษ", "ใช้ประโยคเดียวกันแปลทั้งสองแบบ");
        android.widget.TextView result = Glass.text(this, "", 13, Glass.TEXT2, false);
        result.setPadding(Glass.dp(this, 16), 0, Glass.dp(this, 16), 0);
        screen.add(result, 8);
        run.onTap(v -> {
            if (getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("running", false)) {
                screen.notice.show("หยุดการแปลก่อนทดสอบ");
                return;
            }
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class).addOnSuccessListener(found -> {
                Set<String> have = new HashSet<>();
                for (TranslateRemoteModel m : found) have.add(m.getLanguage());
                if (!(have.contains("zh") && have.contains("en") && have.contains("th"))) {
                    screen.notice.show("ต้องโหลดชุดภาษาจีน ไทย และอังกฤษในแท็บโมเดลก่อน");
                    return;
                }
                run.setEnabled(false);
                run.value("กำลังทดสอบ");
                TranslationBenchmarker.run(report -> {
                    if (isDestroyed()) return;
                    result.setText(report);
                    run.setEnabled(true);
                    run.value("");
                });
            });
        });

        screen.section("วัดคุณภาพ OCR และคำแปล");
        Ui.Group quality = screen.group();
        Ui.Row bench = quality.row(IconView.PULSE, "ชุดทดสอบจีนไทย 100 ประโยค", "วัด chrF ของคำแปล CER ของ OCR และเวลา ใช้เวลาราว 2 ถึง 4 นาที");
        android.widget.TextView benchResult = Glass.text(this, "", 12, Glass.TEXT2, false);
        benchResult.setTextIsSelectable(true);
        benchResult.setTypeface(android.graphics.Typeface.MONOSPACE);
        benchResult.setPadding(Glass.dp(this, 16), 0, Glass.dp(this, 16), 0);
        screen.add(benchResult, 8);
        bench.onTap(v -> {
            if (getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("running", false)
                    || th.hansub.live.capture.LiveScreenService.active()) {
                screen.notice.show("หยุดการแปลก่อนวัดผล");
                return;
            }
            bench.setEnabled(false);
            bench.value("กำลังวัด");
            th.hansub.live.diagnostics.QualityBenchmark.run(this, new th.hansub.live.diagnostics.QualityBenchmark.Progress() {
                @Override public void step(String what) { if (!isDestroyed()) bench.note(what); }

                @Override public void done(String report) {
                    if (isDestroyed()) return;
                    benchResult.setText(report);
                    bench.setEnabled(true);
                    bench.value("เสร็จ");
                    bench.note("กดค้างที่ผลเพื่อคัดลอก ส่งให้ผู้พัฒนาได้ ไม่มีข้อความส่วนตัว");
                }
            });
        });
        screen.footnote("ประโยคชุดนี้เขียนขึ้นเองสำหรับโปรเจกต์ ใช้วัดเทียบรุ่นต่อรุ่น คะแนนอัตโนมัติไม่ใช่การประเมินโดยคน");

        screen.section("แปลหน้าจอครั้งล่าสุด");
        Ui.Group live = screen.group();
        String metrics = th.hansub.live.capture.LiveScreenService.lastMetrics;
        live.row(IconView.SCREEN, "สถิติเซสชัน", metrics == null || metrics.isEmpty() ? "ยังไม่มีข้อมูล" : metrics);
        screen.footnote("ตัวเลขเท่านั้น ไม่มีภาพหรือข้อความจากหน้าจอ");

        screen.section("เวลาแปลจากการใช้จริง");
        Ui.Group speed = screen.group();
        String[][] names = {{ModelCatalog.FAST, "เร็ว"}, {ModelCatalog.PIVOT, "ผ่านภาษาอังกฤษ"},
                {ModelCatalog.CLOUD_FAST, "Gemini Flash-Lite"}, {ModelCatalog.CLOUD_QUALITY, "Gemini Flash"},
                {ModelCatalog.CLOUD_GPT, "GPT"}, {ModelCatalog.CLOUD_CLAUDE, "Claude"}};
        for (String[] n : names) speed.row(-1, n[1], TranslationStats.summary(this, n[0]));
        screen.footnote("วัดเวลาตอบสนอง ไม่ได้วัดความแม่นยำ");

        screen.section("ชุดเสียงของ Android");
        Ui.Group pack = screen.group();
        pack.row(IconView.UPDATE, "ขอดาวน์โหลดชุดเสียงจีน", "ผ่านบริการเสียงของระบบ").chevron().onTap(v -> downloadSpeech());
        screen.footnote("ชุดนี้เป็นของระบบ Android ลบจากในแอปไม่ได้");
        if (state == null) screen.reveal();
    }

    private void downloadSpeech() {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            screen.notice.show("เครื่องนี้ไม่รองรับการขอดาวน์โหลดชุดเสียง");
            return;
        }
        try {
            if (speechDownloader != null) speechDownloader.destroy();
            speechDownloader = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            speechDownloader.setRecognitionListener(new Silent());
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
            screen.notice.show("ส่งคำขอดาวน์โหลดแล้ว");
            if (Build.VERSION.SDK_INT >= 34) {
                speechDownloader.triggerModelDownload(intent, this::runOnUiThread, new ModelDownloadListener() {
                    @Override public void onProgress(int progress) { screen.notice.show("กำลังดาวน์โหลด " + progress + " เปอร์เซ็นต์"); }
                    @Override public void onSuccess() { screen.notice.show("ชุดเสียงจีนพร้อมใช้แล้ว"); }
                    @Override public void onScheduled() { screen.notice.show("ระบบตั้งคิวดาวน์โหลดแล้ว"); }
                    @Override public void onError(int error) { screen.notice.show("ดาวน์โหลดไม่สำเร็จ รหัส " + error); }
                });
            } else {
                speechDownloader.triggerModelDownload(intent);
            }
        } catch (RuntimeException e) {
            screen.notice.show("บริการเสียงไม่รองรับ " + e.getClass().getSimpleName());
        }
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        screen.notice.cancel();
        if (speechDownloader != null) speechDownloader.destroy();
        super.onDestroy();
    }

    private static final class Silent implements RecognitionListener {
        @Override public void onReadyForSpeech(Bundle b) {}
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float v) {}
        @Override public void onBufferReceived(byte[] b) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onError(int e) {}
        @Override public void onResults(Bundle b) {}
        @Override public void onPartialResults(Bundle b) {}
        @Override public void onEvent(int e, Bundle b) {}
    }
}
