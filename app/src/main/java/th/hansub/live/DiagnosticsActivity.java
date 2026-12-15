package th.hansub.live;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import th.hansub.live.capture.CaptureService;
import th.hansub.live.capture.SnapshotService;

/**
 * "ตรวจสอบระบบ": what this phone and this install can do right now, so a problem can be described
 * without guessing. Reads state only; starts nothing. The copied report holds no captions, no audio,
 * no pictures, no server address and no token only yes or no answers, versions and timings.
 */
public final class DiagnosticsActivity extends Activity {
    private Ui.Screen screen;
    private LinearLayout column;
    private final List<String> report = new ArrayList<>();
    private Ui.Row packsLine;
    private int problems;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "ตรวจสอบระบบ", "", true);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        screen.add(column, 0);
        Glass.Btn copy = Ui.primary(this, "คัดลอกรายงาน");
        copy.setOnClickListener(v -> copyReport());
        screen.actions(copy);
        // build() runs in onResume, which always follows.
    }

    @Override protected void onResume() {
        super.onResume();
        // Permissions and battery settings may have changed in system settings.
        column.removeAllViews();
        report.clear();
        problems = 0;
        build();
        screen.setSubtitle(problems == 0 ? "ทุกอย่างพร้อมใช้งาน" : "มี " + problems + " รายการที่ควรแก้");
    }

    private void build() {
        Ui.Group perms = section("สิทธิ์");
        Runnable appSettings = () -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        check(perms, "ไมโครโฟน", checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED, appSettings);
        check(perms, "แสดงทับแอปอื่น", Settings.canDrawOverlays(this),
                () -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        if (Build.VERSION.SDK_INT >= 33) {
            check(perms, "การแจ้งเตือน", checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED, appSettings);
        }
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        boolean free = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        Ui.Row battery = check(perms, "ไม่จำกัดการใช้แบตเตอรี่", free,
                () -> open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        if (!free) battery.note("ColorOS และเครื่องอื่นอาจปิดแอปเมื่อแปลนาน ให้ตั้ง HanSub เป็นไม่จำกัด");

        Ui.Group models = section("โมเดล");
        packsLine = row(models, "ชุดภาษา", "กำลังตรวจ", null);
        row(models, "SenseVoice", ready(LocalModels.ready(this)), LocalModels.ready(this) ? true : null);
        row(models, "Zipformer-CTC", ready(LocalModels.zipReady(this)), null);
        row(models, "ตัวแยกเสียงผู้พูด", ready(LocalModels.speakerReady(this)), null);
        row(models, "Hy-MT2", ready(TranslatorModel.ready(this)), null);
        checkPacks();

        Ui.Group device = section("อุปกรณ์");
        ActivityManager am = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mem);
        row(device, "รุ่น", Build.MANUFACTURER + " " + Build.MODEL, null);
        row(device, "Android", Build.VERSION.RELEASE + " API " + Build.VERSION.SDK_INT, null);
        row(device, "HanSub", versionName() + " รุ่น " + UpdateChecker.installedCode(this), null);
        row(device, "สถาปัตยกรรม", String.join(" ", Build.SUPPORTED_ABIS), null);
        row(device, "RAM", mem.totalMem > 0 ? String.format(Locale.US, "%.1f GB", mem.totalMem / 1e9) : "ไม่ทราบ", null);

        Ui.Group caps = section("ความสามารถของเครื่อง");
        row(caps, "จับเสียงจากแอปอื่น", Build.VERSION.SDK_INT >= 29 ? "รองรับ บางแอปอาจปิดกั้น" : "ต้องใช้ Android 10 ขึ้นไป", Build.VERSION.SDK_INT >= 29);
        row(caps, "จับหน้าจอเพื่ออ่านซับ", "รองรับ ยกเว้นแอปที่ป้องกันการจับภาพ", null);
        row(caps, "บริการรู้จำเสียงของ Android", yes(SpeechRecognizer.isRecognitionAvailable(this)), null);
        boolean onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        row(caps, "รู้จำเสียงบนเครื่องของ Android", yes(onDevice), null);
        boolean arm64 = false;
        for (String abi : Build.SUPPORTED_ABIS) if ("arm64-v8a".equals(abi)) arm64 = true;
        row(caps, "รัน Hy-MT2 บนเครื่องได้", arm64 ? "ได้" : "ไม่ได้ ต้องเป็นเครื่อง 64 บิต", arm64 ? null : false);

        SharedPreferences prefs = getSharedPreferences("hansub", MODE_PRIVATE);
        Ui.Group session = section("การตั้งค่าและเซสชัน");
        row(session, "โหมดแปล", prefs.getString("translation_mode", ModelCatalog.FAST), null);
        row(session, "บริการเสียง", prefs.getString("speech_mode", ModelCatalog.SPEECH_DEFAULT), null);
        row(session, "แหล่งเสียง", prefs.getString("audio_path", "own"), null);
        row(session, "ภาษาซับบนจอ", "en".equals(prefs.getString("ocr_language", "zh")) ? "อังกฤษ" : "จีน", null);
        row(session, "ตั้งเซิร์ฟเวอร์คลาวด์แล้ว", yes(!prefs.getString("proxy_url", "").isEmpty()), null);
        row(session, "แปลเสียงทำงานอยู่", yes(prefs.getBoolean("running", false)), null);
        row(session, "แปลซับบนจอทำงานอยู่", yes(CaptureService.active), null);
        row(session, "จับภาพครั้งเดียวค้างอยู่", yes(SnapshotService.active), null);
        row(session, "สถานะจับภาพล่าสุด", redact(CaptureService.status), null);

        Ui.Group speed = section("เวลาแปลที่วัดได้");
        for (String mode : new String[]{ModelCatalog.FAST, ModelCatalog.PIVOT, ModelCatalog.CLOUD_FAST,
                ModelCatalog.CLOUD_QUALITY, ModelCatalog.CLOUD_GPT, ModelCatalog.CLOUD_CLAUDE}) {
            row(speed, mode, TranslationStats.summary(this, mode), null);
        }
        TextView privacy = Glass.text(this, "รายงานไม่มีข้อความซับ เสียง ภาพ ที่อยู่เซิร์ฟเวอร์ หรือรหัสใดๆ", 12, Glass.TEXT3, false);
        privacy.setPadding(dp(16), 0, dp(16), 0);
        add(column, privacy, 10);
    }

    /** The capture status line can contain OCR text and its translation; keep only the part before them. */
    public static String redact(String status) {
        if (status == null) return "";
        int cut = status.indexOf(" • OCR:");
        if (cut < 0) cut = status.indexOf(" OCR:");
        return cut >= 0 ? status.substring(0, cut) : status;
    }

    private void checkPacks() {
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(found -> {
                    Set<String> have = new HashSet<>();
                    for (TranslateRemoteModel m : found) have.add(m.getLanguage());
                    String text = "จีน " + mark(have.contains("zh")) + " ไทย " + mark(have.contains("th")) + " อังกฤษ " + mark(have.contains("en"));
                    setRow(packsLine, "ชุดภาษา", text, have.contains("zh") && have.contains("th"));
                })
                .addOnFailureListener(e -> setRow(packsLine, "ชุดภาษา", "ตรวจไม่ได้", false));
    }

    private void copyReport() {
        StringBuilder out = new StringBuilder("HanSub diagnostics\n");
        for (String line : report) out.append(line).append('\n');
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip != null) clip.setPrimaryClip(ClipData.newPlainText("HanSub diagnostics", out.toString()));
        if (Build.VERSION.SDK_INT < 33) screen.notice.show("คัดลอกรายงานแล้ว");
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            screen.notice.show("เปิดหน้าตั้งค่านี้ไม่ได้ ไปที่ตั้งค่าของเครื่องแล้วเลือกแอป HanSub");
        }
    }

    private Ui.Group section(String title) {
        TextView t = Glass.text(this, title, 13, Glass.TEXT2, true);
        t.setPadding(dp(16), 0, dp(16), 0);
        Ui.heading(t);
        add(column, t, 26);
        Ui.Group g = new Ui.Group(this);
        add(column, g, 8);
        report.add("");
        report.add("## " + title);
        return g;
    }

    /** A pass or fail line with a status mark, and a Fix button when it fails. */
    private Ui.Row check(Ui.Group g, String label, boolean ok, Runnable fix) {
        Ui.Row r = g.row(ok ? IconView.CHECK : IconView.ALERT, label, null);
        r.value(ok ? "พร้อม" : "");
        r.value.setTextColor(Glass.GOOD);
        if (!ok) {
            problems++;
            Glass.Btn b = Ui.pill(this, "แก้ไข", true);
            b.setOnClickListener(v -> fix.run());
            r.trailing(b, -2, -2);
        }
        report.add(label + ": " + yes(ok));
        r.setContentDescription(label + " " + (ok ? "พร้อม" : "ยังไม่พร้อม"));
        return r;
    }

    /** One label and value. {@code good}: true = fine, false = a problem (warning colour), null = neutral. */
    private Ui.Row row(Ui.Group g, String label, String value, Boolean good) {
        Ui.Row r = g.row(-1, label, null);
        r.value.setMaxWidth(dp(190));
        r.setTag(report.size());
        report.add(label + ": " + value);
        setRow(r, label, value, good);
        return r;
    }

    private void setRow(Ui.Row r, String label, String value, Boolean good) {
        r.value(value);
        r.value.setTextColor(good == null ? Glass.TEXT2 : good ? Glass.GOOD : Glass.WARN);
        Object index = r.getTag();
        if (index instanceof Integer && (Integer) index < report.size()) report.set((Integer) index, label + ": " + value);
        r.setContentDescription(label + " " + value);
    }

    private static String yes(boolean on) { return on ? "ใช่" : "ไม่"; }
    private static String ready(boolean on) { return on ? "พร้อม" : "ยังไม่ได้โหลด"; }
    private static String mark(boolean on) { return on ? "มี" : "ไม่มี"; }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void add(LinearLayout parent, View view, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        parent.addView(view, p);
    }

    @Override public void onBackPressed() {
        if (!screen.handleBack()) super.onBackPressed();
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        screen.notice.cancel();
        super.onDestroy();
    }

    private int dp(float v) { return Glass.dp(this, v); }
}
