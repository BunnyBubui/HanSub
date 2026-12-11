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
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
 * no pictures, no server address and no token — only yes/no answers, versions and timings.
 */
public final class DiagnosticsActivity extends Activity {
    private LinearLayout column;
    private Notice notice;
    private final List<String> report = new ArrayList<>();
    private TextView packsLine;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        FrameLayout host = new FrameLayout(this);
        host.setBackground(Glass.page());
        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        column = new Glass.Column(this, 620);
        column.setPadding(dp(18), dp(14), dp(18), dp(28));
        page.addView(column, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL));
        host.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(host);
        notice = new Notice(host);
        Glass.fitSystemBars(page, (l, t, r, b) -> notice.setBottomInset(b));
        // build() runs in onResume, which always follows.
    }

    @Override protected void onResume() {
        super.onResume();
        // Permissions may have changed in system settings.
        column.removeAllViews();
        report.clear();
        build();
    }

    private void build() {
        column.addView(Glass.text(this, "ตรวจสอบระบบ", 24, Glass.TEXT, true));
        add(column, Glass.text(this, "สถานะจริงของเครื่องนี้ ใช้แนบเวลารายงานปัญหา รายงานไม่มีข้อความซับ เสียง ภาพ ที่อยู่เซิร์ฟเวอร์ หรือ token", 13, Glass.TEXT3, false), 4);

        LinearLayout device = section("อุปกรณ์");
        ActivityManager am = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mem);
        row(device, "รุ่น", Build.MANUFACTURER + " " + Build.MODEL, null);
        row(device, "Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")", null);
        row(device, "HanSub", versionName() + " (" + UpdateChecker.installedCode(this) + ")", null);
        row(device, "สถาปัตยกรรม", String.join(", ", Build.SUPPORTED_ABIS), null);
        row(device, "RAM", mem.totalMem > 0 ? String.format(Locale.US, "%.1f GB", mem.totalMem / 1e9) : "ไม่ทราบ", null);

        LinearLayout perms = section("สิทธิ์");
        row(perms, "ไมโครโฟน", yes(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED), true);
        row(perms, "แสดงทับแอปอื่น", yes(Settings.canDrawOverlays(this)), true);
        if (Build.VERSION.SDK_INT >= 33) {
            row(perms, "การแจ้งเตือน", yes(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED), true);
        }
        Glass.Btn settings = Glass.button(this, "เปิดการตั้งค่าแอป", Glass.FILL_STRONG, Glass.TEXT);
        settings.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException ignored) {
            }
        });
        add(perms, settings, 10);

        LinearLayout caps = section("ความสามารถของเครื่อง");
        row(caps, "จับเสียงจากแอปอื่น", Build.VERSION.SDK_INT >= 29 ? "รองรับ (Android 10+) แต่บางแอปอาจปิดกั้น" : "ไม่รองรับ (ต้อง Android 10+)", Build.VERSION.SDK_INT >= 29);
        row(caps, "จับหน้าจอ (OCR)", "รองรับ ยกเว้นแอปที่ป้องกันการจับภาพ", true);
        row(caps, "บริการรู้จำเสียงของ Android", yes(SpeechRecognizer.isRecognitionAvailable(this)), SpeechRecognizer.isRecognitionAvailable(this));
        boolean onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        row(caps, "รู้จำเสียงบนเครื่องของ Android", yes(onDevice), null);
        boolean arm64 = false;
        for (String abi : Build.SUPPORTED_ABIS) if ("arm64-v8a".equals(abi)) arm64 = true;
        row(caps, "รัน Hy-MT2 บนเครื่องได้", arm64 ? "ได้ (arm64)" : "ไม่ได้ (ต้อง arm64)", arm64);

        LinearLayout models = section("โมเดล");
        packsLine = row(models, "ชุดภาษา ML Kit", "กำลังตรวจ…", null);
        row(models, LocalModels.NAME, ready(LocalModels.ready(this)), null);
        row(models, LocalModels.ZIP_NAME, ready(LocalModels.zipReady(this)), null);
        row(models, "แยกเสียงผู้พูด (CAM++)", ready(LocalModels.speakerReady(this)), null);
        row(models, TranslatorModel.NAME, ready(TranslatorModel.ready(this)), null);
        checkPacks();

        SharedPreferences prefs = getSharedPreferences("hansub", MODE_PRIVATE);
        LinearLayout session = section("การตั้งค่าและเซสชัน");
        row(session, "โหมดแปล", prefs.getString("translation_mode", ModelCatalog.FAST), null);
        row(session, "เสียง", prefs.getString("speech_mode", ModelCatalog.SPEECH_DEFAULT) + " • " + prefs.getString("audio_path", "own"), null);
        row(session, "ภาษาซับบนจอ", "en".equals(prefs.getString("ocr_language", "zh")) ? "อังกฤษ" : "จีน", null);
        row(session, "ตั้งเซิร์ฟเวอร์ Cloud แล้ว", yes(!prefs.getString("proxy_url", "").isEmpty()), null);
        row(session, "แปลเสียงทำงานอยู่", yes(prefs.getBoolean("running", false)), null);
        row(session, "แปลซับบนจอทำงานอยู่", yes(CaptureService.active), null);
        row(session, "จับภาพครั้งเดียวค้างอยู่", yes(SnapshotService.active), null);
        row(session, "สถานะจับภาพล่าสุด", redact(CaptureService.status), null);

        LinearLayout speed = section("เวลาแปลที่วัดได้บนเครื่องนี้");
        for (String mode : new String[]{ModelCatalog.FAST, ModelCatalog.PIVOT, ModelCatalog.CLOUD_FAST,
                ModelCatalog.CLOUD_QUALITY, ModelCatalog.CLOUD_GPT, ModelCatalog.CLOUD_CLAUDE}) {
            row(speed, mode, TranslationStats.summary(this, mode), null);
        }

        Glass.Btn copy = Glass.button(this, "คัดลอกรายงาน", Glass.ACCENT, Glass.ON_ACCENT);
        copy.setOnClickListener(v -> copyReport());
        add(column, copy, 18);
    }

    /** The capture status line can contain OCR text and its translation; keep only the part before them. */
    static String redact(String status) {
        if (status == null) return "";
        int cut = status.indexOf(" • OCR:");
        return cut >= 0 ? status.substring(0, cut) : status;
    }

    private void checkPacks() {
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(found -> {
                    Set<String> have = new HashSet<>();
                    for (TranslateRemoteModel m : found) have.add(m.getLanguage());
                    String text = "จีน " + mark(have.contains("zh")) + " • ไทย " + mark(have.contains("th")) + " • อังกฤษ " + mark(have.contains("en"));
                    setRow(packsLine, "ชุดภาษา ML Kit", text, have.contains("zh") && have.contains("th"));
                })
                .addOnFailureListener(e -> setRow(packsLine, "ชุดภาษา ML Kit", "ตรวจไม่ได้", false));
    }

    private void copyReport() {
        StringBuilder out = new StringBuilder("HanSub diagnostics\n");
        for (String line : report) out.append(line).append('\n');
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip != null) clip.setPrimaryClip(ClipData.newPlainText("HanSub diagnostics", out.toString()));
        if (Build.VERSION.SDK_INT < 33) notice.show("คัดลอกรายงานแล้ว");
    }

    private LinearLayout section(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(Glass.panel(this, 16, Glass.FILL));
        card.addView(Glass.text(this, title, 16, Glass.TEXT, true));
        add(column, card, 14);
        report.add("");
        report.add("## " + title);
        return card;
    }

    /** One label/value line. {@code good}: true = fine, false = problem (warning colour), null = neutral. */
    private TextView row(LinearLayout card, String label, String value, Boolean good) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(36));
        TextView name = Glass.text(this, label, 14, Glass.TEXT2, false);
        line.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Glass.text(this, value, 14, Glass.TEXT, true);
        v.setGravity(Gravity.END);
        line.addView(v, new LinearLayout.LayoutParams(0, -2, 1.2f));
        setRow(v, label, value, good);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        line.setContentDescription(label + ": " + value);
        add(card, line, 6);
        v.setTag(report.size());
        report.add(label + ": " + value);
        return v;
    }

    private void setRow(TextView v, String label, String value, Boolean good) {
        v.setText(value);
        v.setTextColor(good == null ? Glass.TEXT : good ? Glass.TEXT : Glass.WARN);
        Object index = v.getTag();
        if (index instanceof Integer && (Integer) index < report.size()) report.set((Integer) index, label + ": " + value);
        View parent = (View) v.getParent();
        if (parent != null) parent.setContentDescription(label + ": " + value);
    }

    private static String yes(boolean on) { return on ? "ใช่" : "ไม่"; }
    private static String ready(boolean on) { return on ? "พร้อม" : "ยังไม่ได้ดาวน์โหลด"; }
    private static String mark(boolean on) { return on ? "✓" : "✗"; }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void add(LinearLayout parent, View view, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        parent.addView(view, p);
    }

    private int dp(float v) { return Glass.dp(this, v); }
}
