package th.hansub.live;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.SpeechRecognizer;

/**
 * The settings tab, grouped the way iOS Settings is: appearance, translation, sound, tools, about.
 * Every choice is one tap; anything long (the cloud server, speed tests) lives on its own page.
 */
public class SettingsActivity extends Activity {
    private Ui.Screen screen;
    private Exporter exporter;
    private Ui.Row exportRow, cloudRow, updateRow, historyRow;
    private Ui.Choice modes, paths, engines, speech;
    private boolean updateAvailable;

    private static final String[] MODE_IDS = {ModelCatalog.FAST, ModelCatalog.PIVOT, ModelCatalog.CLOUD_FAST,
            ModelCatalog.CLOUD_QUALITY, ModelCatalog.CLOUD_GPT, ModelCatalog.CLOUD_CLAUDE};
    private static final String[] PATH_IDS = {"playback", "own", "system"};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "ตั้งค่า", null, false);
        build();
        screen.tabs(Ui.TAB_SETTINGS);
        exporter = new Exporter(this, screen, this::refresh);
        if (state == null) screen.reveal();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("hansub", MODE_PRIVATE);
    }

    private void build() {
        // Appearance
        screen.section("หน้าตา");
        Ui.Group look = screen.group();
        String choice = Glass.choice(this);
        int themeIndex = Glass.LIGHT_THEME.equals(choice) ? 1 : Glass.DARK_THEME.equals(choice) ? 2 : 0;
        android.widget.LinearLayout themeRow = new android.widget.LinearLayout(this);
        themeRow.setOrientation(android.widget.LinearLayout.VERTICAL);
        themeRow.setPadding(Glass.dp(this, 16), Glass.dp(this, 12), Glass.dp(this, 16), Glass.dp(this, 14));
        themeRow.addView(Glass.text(this, "ธีม", 16, Glass.TEXT, false));
        Ui.Segmented seg = new Ui.Segmented(this, new String[]{"ตามระบบ", "สว่าง", "มืด"}, themeIndex);
        seg.onPick(i -> {
            Glass.choose(this, i == 1 ? Glass.LIGHT_THEME : i == 2 ? Glass.DARK_THEME : Glass.SYSTEM);
            // Let the thumb finish its slide before the page redraws in the new colours.
            screen.root.postDelayed(this::recreate, Motion.reduced(this) ? 0 : 260);
        });
        android.widget.LinearLayout.LayoutParams sp = new android.widget.LinearLayout.LayoutParams(-1, Glass.dp(this, 44));
        sp.topMargin = Glass.dp(this, 10);
        themeRow.addView(seg, sp);
        look.add(themeRow);

        // Skin: the Ink and Jade look is the default; the classic 0.11 colours stay one tap away.
        android.widget.LinearLayout skinRow = new android.widget.LinearLayout(this);
        skinRow.setOrientation(android.widget.LinearLayout.VERTICAL);
        skinRow.setPadding(Glass.dp(this, 16), Glass.dp(this, 12), Glass.dp(this, 16), Glass.dp(this, 14));
        skinRow.addView(Glass.text(this, "รูปแบบหน้าตา", 16, Glass.TEXT, false));
        skinRow.addView(Glass.text(this, "เลือกชุดสีใหม่ หรือกลับไปใช้แบบเดิม", 13, Glass.TEXT3, false));
        Ui.Segmented skinSeg = new Ui.Segmented(this, new String[]{"ใหม่ หยก", "เดิม"}, Glass.jadeSaved(this) ? 0 : 1);
        skinSeg.onPick(i -> {
            Glass.chooseSkin(this, i == 0);
            screen.root.postDelayed(this::recreate, Motion.reduced(this) ? 0 : 260);
        });
        android.widget.LinearLayout.LayoutParams kp = new android.widget.LinearLayout.LayoutParams(-1, Glass.dp(this, 44));
        kp.topMargin = Glass.dp(this, 10);
        skinRow.addView(skinSeg, kp);
        look.add(skinRow);

        // Translation
        screen.section("วิธีแปล");
        Ui.Group modeGroup = screen.group();
        String mode = ModelCatalog.normalizeMode(prefs().getString("translation_mode", ModelCatalog.FAST));
        modes = modeGroup.choice(new String[][]{
                {"เร็ว แปลตรงจากจีนเป็นไทย", "แนะนำ เหมาะกับซับสด"},
                {"ผ่านภาษาอังกฤษ", "แปลสองขั้น ทดลอง อาจช้ากว่า"},
                {"คลาวด์ Gemini Flash-Lite", "ต้องมีเซิร์ฟเวอร์ของคุณเอง"},
                {"คลาวด์ Gemini Flash", "ต้องมีเซิร์ฟเวอร์ของคุณเอง"},
                {"คลาวด์ GPT ของ OpenAI", "ใส่คีย์ที่เซิร์ฟเวอร์ของคุณ"},
                {"คลาวด์ Claude ของ Anthropic", "ใส่คีย์ที่เซิร์ฟเวอร์ของคุณ"}},
                indexOf(MODE_IDS, mode, 0), i -> {
                    prefs().edit().putString("translation_mode", MODE_IDS[i]).apply();
                    if (ModelCatalog.isCloud(MODE_IDS[i]) && prefs().getString("proxy_url", "").isEmpty()) {
                        screen.notice.show("ตั้งเซิร์ฟเวอร์คลาวด์ก่อน ไม่อย่างนั้นจะแปลในเครื่องแทน");
                    } else {
                        screen.notice.show("มีผลเมื่อเริ่มแปลครั้งถัดไป");
                    }
                });
        Ui.Group extra = screen.group();
        extra.toggle("แสดงคำแปลสดระหว่างพูด", "ขึ้นคำแปลจางๆ ก่อนพูดจบ ซับเร็วขึ้นแต่เปลี่ยนบ่อยกว่า",
                prefs().getBoolean("live_draft", true), on -> saved("live_draft", on));
        extra.toggle("ใช้ Hy-MT2 แปลทับร่าง", "แปลละเอียดขึ้นในเครื่อง ต้องโหลดโมเดลในแท็บโมเดลก่อน",
                prefs().getBoolean("mt_local", true), on -> saved("mt_local", on));
        cloudRow = extra.row(IconView.CLOUD, "เซิร์ฟเวอร์คลาวด์และชื่อตัวละคร", null).chevron();
        cloudRow.onTap(v -> Ui.push(this, new Intent(this, CloudActivity.class)));

        // Screen translation
        screen.section("แปลบนหน้าจอ");
        Ui.Group overlayGroup = screen.group();
        overlayGroup.choice(new String[][]{{"คำแปลอย่างเดียว", null}, {"สองภาษา", "ต้นฉบับตัวเล็กเหนือคำแปล"}},
                Math.min(1, prefs().getInt("overlay_view", 0)), i -> {
                    prefs().edit().putInt("overlay_view", i).apply();
                    screen.notice.show("มีผลเมื่อเริ่มแปลครั้งถัดไป หรือกดปุ่มรูปตาบนแถบลอย");
                });
        Ui.Group studio = screen.group();
        studio.row(IconView.SLIDERS, "ปรับแต่งการแสดงผล", "ตำแหน่ง ขนาด สี ตัวอักษร พรีเซ็ต ของคำแปลบนจอ ซับ และแถบลอย").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, OverlayStudioActivity.class)));
        screen.footnote("ทุกกล่องอยู่ในพื้นที่ปลอดภัยของจอเสมอ ไม่ทับแถบระบบหรือรอยบาก ทั้งแนวตั้งและแนวนอน");

        screen.section("การเคลื่อนไหว");
        Ui.Group motion = screen.group();
        String level = prefs().getString(th.hansub.live.studio.OverlayProfiles.MOTION_LEVEL, "SIGNATURE");
        android.widget.LinearLayout motionRow = new android.widget.LinearLayout(this);
        motionRow.setOrientation(android.widget.LinearLayout.VERTICAL);
        motionRow.setPadding(Glass.dp(this, 16), Glass.dp(this, 12), Glass.dp(this, 16), Glass.dp(this, 14));
        motionRow.addView(Glass.text(this, "ระดับการเคลื่อนไหว", 16, Glass.TEXT, false));
        Ui.Segmented motionSeg = new Ui.Segmented(this, new String[]{"ปิด", "เบา", "เต็ม"},
                "OFF".equals(level) ? 0 : "SUBTLE".equals(level) ? 1 : 2);
        motionSeg.onPick(i -> prefs().edit().putString(th.hansub.live.studio.OverlayProfiles.MOTION_LEVEL,
                i == 0 ? "OFF" : i == 1 ? "SUBTLE" : "SIGNATURE").apply());
        android.widget.LinearLayout.LayoutParams mp = new android.widget.LinearLayout.LayoutParams(-1, Glass.dp(this, 44));
        mp.topMargin = Glass.dp(this, 10);
        motionRow.addView(motionSeg, mp);
        motion.add(motionRow);
        motion.row(IconView.PLAY, "ดูบทแนะนำอีกครั้ง", null).chevron()
                .onTap(v -> Ui.push(this, new Intent(this, OnboardingActivity.class).putExtra(OnboardingActivity.EXTRA_REPLAY, true)));
        screen.footnote("ถ้าปิดภาพเคลื่อนไหวในตั้งค่าของเครื่อง ทุกอย่างจะเปลี่ยนทันทีโดยไม่เคลื่อนไหว");

        // Sound
        screen.section("แหล่งเสียง");
        Ui.Group pathGroup = screen.group();
        String path = prefs().getString("audio_path", "own");
        paths = pathGroup.choice(new String[][]{
                {"เสียงในเครื่อง", "จับเสียงจากแอปที่เล่นอยู่ ใช้กับหูฟังได้"},
                {"ไมโครโฟนของแอป", "ต้องเปิดลำโพง วิดีโอไม่หยุด"},
                {"ไมโครโฟนของระบบ", "แบบเดิม วิดีโออาจหยุดทุกประโยค"}},
                indexOf(PATH_IDS, path, 1), i -> {
                    if (i == 0 && Build.VERSION.SDK_INT < 29) {
                        screen.notice.show("การจับเสียงในเครื่องใช้ได้ตั้งแต่ Android 10");
                        paths.select(indexOf(PATH_IDS, prefs().getString("audio_path", "own"), 1), true);
                        return;
                    }
                    prefs().edit().putString("audio_path", PATH_IDS[i])
                            .putString(MainActivity.SOURCE_KEY, i == 0 ? MainActivity.SRC_PLAYBACK : MainActivity.SRC_MIC).apply();
                    screen.notice.show("มีผลเมื่อเริ่มแปลครั้งถัดไป");
                });
        screen.footnote("เสียงในเครื่องต้องอนุญาตแชร์หน้าจอทุกครั้งที่เริ่ม บางแอปเช่น Netflix ห้ามดึงเสียง");

        screen.section("ตัวถอดเสียงจีน");
        Ui.Group engineGroup = screen.group();
        boolean local = "local".equals(prefs().getString("asr_engine", "local"));
        engines = engineGroup.choice(new String[][]{
                {"ในเครื่อง", "แนะนำ ไม่ใช้เน็ต ฟังต่อเนื่อง"},
                {"ตัวรู้จำเสียงของ Android", "ใช้เมื่อยังไม่มีโมเดลหรือเครื่องช้ามาก"}},
                local ? 0 : 1, i -> {
                    prefs().edit().putString("asr_engine", i == 0 ? "local" : "system").apply();
                    screen.notice.show(i == 0 && !LocalModels.activeReady(this)
                            ? "โหลดโมเดลถอดเสียงในแท็บโมเดลก่อน" : "มีผลเมื่อเริ่มแปลครั้งถัดไป");
                });
        Ui.Group engineExtra = screen.group();
        engineExtra.toggle("ใช้ Zipformer-CTC แทน SenseVoice", "ทดลอง ถอดพูดเร็วและเพลงได้ดีกว่า แต่ไม่มีวรรคตอน",
                LocalModels.useZip(this), on -> {
                    prefs().edit().putString("local_model", on ? "zip" : "sense").apply();
                    screen.notice.show(on && !LocalModels.zipReady(this)
                            ? "โหลด Zipformer-CTC ในแท็บโมเดลก่อน" : "มีผลเมื่อเริ่มแปลครั้งถัดไป");
                });
        engineExtra.toggle("แยกเสียงผู้พูด", "ตัดซับเมื่อคนพูดเปลี่ยน และใส่สีต่างกันให้แต่ละเสียง",
                prefs().getBoolean("speaker_split", true), on -> saved("speaker_split", on));

        screen.section("บริการเสียงของ Android");
        Ui.Group speechGroup = screen.group();
        boolean offline = ModelCatalog.isOfflineSpeech(prefs().getString("speech_mode", ModelCatalog.SPEECH_DEFAULT));
        speech = speechGroup.choice(new String[][]{{"ค่าเริ่มต้นของระบบ", null}, {"บนเครื่องเท่านั้น", "ถ้าเครื่องรองรับ"}},
                offline ? 1 : 0, i -> {
                    if (i == 1 && (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this))) {
                        screen.notice.show("เครื่องนี้ไม่มีบริการรู้จำเสียงบนเครื่องของ Android");
                        speech.select(0, true);
                        return;
                    }
                    prefs().edit().putString("speech_mode", i == 1 ? ModelCatalog.SPEECH_OFFLINE : ModelCatalog.SPEECH_DEFAULT).apply();
                    screen.notice.show("มีผลเมื่อเริ่มแปลครั้งถัดไป");
                });
        screen.footnote("ใช้เฉพาะตอนเลือกตัวรู้จำเสียงของ Android");

        // Tools
        screen.section("ข้อมูลและเครื่องมือ");
        Ui.Group tools = screen.group();
        exportRow = tools.row(IconView.SHARE, "ส่งออกซับ", "SRT VTT หรือ TXT").chevron();
        exportRow.onTap(v -> exporter.open());
        tools.row(IconView.PULSE, "ตรวจสอบระบบ", "สิทธิ์ โมเดล และแบตเตอรี่").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, DiagnosticsActivity.class)));
        tools.row(IconView.CHIP, "ทดสอบและสถิติความเร็ว", "เทียบโหมดแปลและวัดคุณภาพบนเครื่องนี้").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, AdvancedActivity.class)));
        tools.row(IconView.BOOK, "คำศัพท์และชื่อเฉพาะ", "ใช้กับทุกโหมด").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, GlossaryActivity.class)));
        historyRow = tools.row(IconView.CLOCK, "ประวัติการแปล", "เก็บในเครื่อง เปิดหรือปิดได้").chevron();
        historyRow.onTap(v -> Ui.push(this, new Intent(this, HistoryActivity.class)));
        tools.row(IconView.SHIELD, "คู่มือเริ่มใช้งาน", "สิทธิ์ที่ใช้และเหตุผล ทีละขั้น").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, OnboardingActivity.class)));

        screen.section("การดาวน์โหลด");
        Ui.Group dl = screen.group();
        dl.toggle("โหลดชุดภาษาผ่าน Wi-Fi เท่านั้น", "ชุดภาษาของ ML Kit ประมาณ 30 MB ต่อภาษา",
                prefs().getBoolean("wifi_only", false), on -> saved("wifi_only", on));

        // About
        screen.section("เกี่ยวกับ");
        Ui.Group about = screen.group();
        about.row(-1, "เวอร์ชัน", null).value(versionName() + " (" + UpdateChecker.installedCode(this) + ")");
        if (UpdateChecker.enabled(this)) {
            updateRow = about.row(IconView.UPDATE, "ตรวจอัปเดต", "รุ่นทดสอบจาก GitHub");
            updateRow.onTap(v -> onUpdate());
        }
        screen.footnote("Powered by Google Translate");
        screen.footnote("แปลในเครื่องด้วย Google ML Kit โมเดลถอดเสียง sherpa-onnx และ Hy-MT2 รายละเอียดสัญญาอนุญาตอยู่ในเอกสาร THIRD_PARTY_NOTICES ของโปรเจกต์");
    }

    private void saved(String key, boolean on) {
        prefs().edit().putBoolean(key, on).apply();
        screen.notice.show("มีผลเมื่อเริ่มแปลครั้งถัดไป");
    }

    private void refresh() {
        if (exportRow != null) exportRow.value(Transcript.size() == 0 ? "" : Transcript.size() + " บรรทัด");
        if (cloudRow != null) cloudRow.value(prefs().getString("proxy_url", "").isEmpty() ? "ยังไม่ได้ตั้ง" : "ตั้งแล้ว");
        if (historyRow != null) historyRow.value(th.hansub.live.data.History.enabled(this) ? "เปิด" : "ปิด");
    }

    private void onUpdate() {
        if (updateAvailable) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.latestApkUrl)));
            } catch (RuntimeException e) {
                screen.notice.show("เปิดลิงก์ดาวน์โหลดไม่ได้");
            }
            return;
        }
        updateRow.value("กำลังตรวจ");
        UpdateChecker.check(this, (result, remote, local) -> {
            if (isDestroyed()) return;
            if (result == UpdateChecker.NEWER) {
                updateAvailable = true;
                updateRow.value("มีรุ่น " + remote);
                updateRow.value.setTextColor(Glass.ACCENT_INK);
                updateRow.note("แตะเพื่อดาวน์โหลด");
                Motion.pop(updateRow.value);
            } else if (result == UpdateChecker.CURRENT) {
                updateRow.value("ล่าสุดแล้ว");
            } else {
                updateRow.value("ตรวจไม่ได้");
                updateRow.note(UpdateChecker.lastError.isEmpty() ? "แตะเพื่อลองใหม่" : UpdateChecker.lastError + " แตะเพื่อลองใหม่");
            }
        });
    }

    static int indexOf(String[] ids, String id, int fallback) {
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(id)) return i;
        return fallback;
    }

    private String versionName() {
        try {
            String n = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return n == null ? "" : n;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        exporter.onResult(requestCode, resultCode, data);
    }

    @Override public void onBackPressed() {
        if (screen.handleBack()) return;
        // Back from a tab returns to the translate tab, like leaving a tab bar app's other tab.
        Ui.tab(this, Ui.TAB_HOME);
    }

    @Override protected void onDestroy() {
        if (screen != null) screen.notice.cancel();
        super.onDestroy();
    }
}
