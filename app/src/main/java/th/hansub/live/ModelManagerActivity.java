package th.hansub.live;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The models tab: only downloads live here, each with its size, its state and one button.
 * Which model to use is chosen in Settings.
 */
public class ModelManagerActivity extends Activity {
    private final RemoteModelManager manager = RemoteModelManager.getInstance();
    private final Map<String, Ui.Row> packRows = new HashMap<>();
    private final Map<String, PackButton> packButtons = new HashMap<>();
    private final Map<String, TextView> packStatus = new HashMap<>();
    private final Set<String> installed = new HashSet<>();
    private final Set<String> working = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui.Screen screen;
    private Card speech, translator;
    private Ui.Row storageRow;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "โมเดล", "โหลดครั้งเดียว ใช้ออฟไลน์ได้ ตรวจความถูกต้องก่อนใช้ทุกครั้ง", false);

        screen.section("ชุดภาษาสำหรับแปล");
        Ui.Group packs = screen.group();
        pack(packs, "zh", "ภาษาจีน", "ต้องใช้ทุกโหมด");
        pack(packs, "th", "ภาษาไทย", "ต้องใช้ทุกโหมด");
        pack(packs, "en", "ภาษาอังกฤษ", "ใช้กับโหมดผ่านภาษาอังกฤษและซับอังกฤษ");
        pack(packs, "ja", "ภาษาญี่ปุ่น", "ไม่บังคับ สำหรับแปลหน้าจอและข้อความญี่ปุ่น");
        pack(packs, "ko", "ภาษาเกาหลี", "ไม่บังคับ สำหรับแปลหน้าจอและข้อความเกาหลี");
        screen.footnote("ชุดละประมาณ 30 MB จาก Google ML Kit จัดการโดย ML Kit เอง ตรวจความสมบูรณ์ภายในไม่ได้จากแอปนี้");

        screen.section("อ่านข้อความบนจอ");
        Ui.Group ocrGroup = screen.group();
        ocrGroup.row(IconView.SCREEN, "จีนและอักษรละติน", "ML Kit Text Recognition v2 ติดมากับแอป ใช้ออฟไลน์ได้ทันที").value("พร้อม");
        ocrGroup.row(IconView.SCREEN, "ญี่ปุ่นและเกาหลี", "โหลดผ่าน Google Play services อัตโนมัติเมื่อเลือกภาษานั้นครั้งแรก");
        screen.footnote("ML Kit ไม่รองรับการอ่านตัวอักษรไทยบนภาพ จึงแปลจากไทยบนหน้าจอไม่ได้ แต่แปลข้อความไทยที่พิมพ์ได้");

        screen.section("ถอดเสียงจีน");
        speech = new Card();
        speech.button.setOnClickListener(v -> onSpeechButton());
        screen.add(speech.view, 8);
        screen.footnote("ทำงานในเครื่อง ไม่ใช้เน็ต ฟังต่อเนื่องและไม่ทำให้วิดีโอหยุด เลือกรุ่นที่ใช้ได้ในหน้าตั้งค่า");

        screen.section("แปลคุณภาพสูง");
        translator = new Card();
        translator.button.setOnClickListener(v -> onMtButton());
        screen.add(translator.view, 8);
        screen.footnote(memoryNote());
        screen.footnote("ที่มาและสัญญาอนุญาต โหลดตรงจากผู้เผยแพร่ HanSub ไม่ได้แจกจ่ายไฟล์เอง "
                + "SenseVoice ของ Alibaba ใช้ FunASR Model License ต้องให้เครดิต Zipformer และตัวแยกเสียงผ่าน sherpa-onnx ใช้ Apache 2.0 "
                + "Hy-MT2 ของ Tencent ใช้ Tencent HY Community License ซึ่งไม่ครอบคลุมสหภาพยุโรป "
                + "ไฟล์ที่โหลดเองตรวจ SHA-256 ก่อนใช้ทุกครั้ง");
        storageRow = screen.group().row(IconView.FILE, "พื้นที่ว่างในเครื่อง", null);
        screen.footnote("Powered by Google Translate");

        screen.tabs(Ui.TAB_MODELS);
        if (state == null) screen.reveal();
    }

    // ---- language packs ------------------------------------------------------------------------

    private void pack(Ui.Group g, String lang, String name, String note) {
        Ui.Row row = g.row(IconView.TRANSLATE, name, note);
        PackButton b = new PackButton();
        b.setOnClickListener(v -> togglePack(lang));
        TextView status = Glass.text(this, "", 12, Glass.GOOD, false);
        status.setGravity(android.view.Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        android.widget.LinearLayout column = new android.widget.LinearLayout(this);
        column.setOrientation(android.widget.LinearLayout.VERTICAL);
        column.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        column.addView(b, new android.widget.LinearLayout.LayoutParams(Glass.dp(this, 44), Glass.dp(this, 44)));
        android.widget.LinearLayout.LayoutParams sp = new android.widget.LinearLayout.LayoutParams(-2, -2);
        sp.topMargin = Glass.dp(this, 2);
        column.addView(status, sp);
        row.trailing(column, -2, -2);
        packRows.put(lang, row);
        packButtons.put(lang, b);
        packStatus.put(lang, status);
        b.show(false, true);
    }

    /** A round icon button: a download arrow while the pack is missing, a bin once it is installed. */
    private final class PackButton extends android.widget.FrameLayout {
        private final IconView glyph;

        PackButton() {
            super(ModelManagerActivity.this);
            setClickable(true);
            glyph = new IconView(ModelManagerActivity.this, IconView.UPDATE);
            glyph.setWeight(2.2f);
            addView(glyph, new android.widget.FrameLayout.LayoutParams(Glass.dp(getContext(), 20), Glass.dp(getContext(), 20),
                    android.view.Gravity.CENTER));
            Motion.touchable(this);
        }

        void show(boolean installed, boolean enabled) {
            glyph.setKind(installed ? IconView.TRASH : IconView.UPDATE);
            glyph.setTint(installed ? Glass.TEXT : Glass.ON_ACCENT);
            setBackground(Glass.oval(installed ? Glass.FILL_STRONG : Glass.ACCENT));
            setContentDescription(installed ? "ลบชุดภาษา" : "ดาวน์โหลดชุดภาษา");
            setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.5f);
        }
    }

    private void refreshPacks() {
        manager.getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(models -> {
                    installed.clear();
                    for (TranslateRemoteModel m : models) installed.add(m.getLanguage());
                    boolean running = running();
                    for (String lang : new String[]{"zh", "th", "en", "ja", "ko"}) {
                        if (working.contains(lang)) continue;
                        boolean present = installed.contains(lang);
                        TextView st = packStatus.get(lang);
                        st.setText(present ? "พร้อมใช้" : "");
                        st.setTextColor(Glass.GOOD);
                        packButtons.get(lang).show(present, !running);
                    }
                })
                .addOnFailureListener(e -> screen.notice.show("อ่านสถานะชุดภาษาไม่ได้ " + e.getClass().getSimpleName()));
    }

    private void togglePack(String lang) {
        if (running()) {
            screen.notice.show("หยุดการแปลก่อนจัดการโมเดล");
            return;
        }
        boolean remove = installed.contains(lang);
        working.add(lang);
        packButtons.get(lang).show(remove, false);
        TextView working1 = packStatus.get(lang);
        working1.setText(remove ? "กำลังลบ" : "กำลังโหลด");
        working1.setTextColor(Glass.TEXT3);
        TranslateRemoteModel model = new TranslateRemoteModel.Builder(lang).build();
        if (remove) {
            manager.deleteDownloadedModel(model)
                    .addOnSuccessListener(v -> done(lang, null))
                    .addOnFailureListener(e -> done(lang, "ลบไม่สำเร็จ " + e.getClass().getSimpleName()));
        } else {
            DownloadConditions.Builder conditions = new DownloadConditions.Builder();
            if (getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("wifi_only", false)) conditions.requireWifi();
            manager.download(model, conditions.build())
                    .addOnSuccessListener(v -> done(lang, null))
                    .addOnFailureListener(e -> done(lang, "ดาวน์โหลดไม่สำเร็จ " + e.getClass().getSimpleName()));
        }
    }

    private void done(String lang, String error) {
        working.remove(lang);
        if (error != null) screen.notice.show(error);
        else Motion.pop(packStatus.get(lang));
        refreshPacks();
    }

    // ---- big models ----------------------------------------------------------------------------

    /** A card for one large download: name and size, a line of state, a progress line and one button. */
    private final class Card {
        final LinearLayout view;
        final TextView name, size, status;
        final Ui.Bar bar;
        final Glass.Btn button;

        Card() {
            view = Ui.card(ModelManagerActivity.this);
            LinearLayout top = new LinearLayout(ModelManagerActivity.this);
            name = Glass.text(ModelManagerActivity.this, "", 16, Glass.TEXT, true);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            size = Glass.text(ModelManagerActivity.this, "", 14, Glass.TEXT3, false);
            top.addView(size);
            view.addView(top);
            bar = new Ui.Bar(ModelManagerActivity.this);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Glass.dp(ModelManagerActivity.this, 6));
            bp.topMargin = Glass.dp(ModelManagerActivity.this, 12);
            view.addView(bar, bp);
            status = Glass.text(ModelManagerActivity.this, "", 13, Glass.TEXT2, false);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
            sp.topMargin = Glass.dp(ModelManagerActivity.this, 6);
            view.addView(status, sp);
            button = Ui.primary(ModelManagerActivity.this, "");
            button.setMinHeight(Glass.dp(ModelManagerActivity.this, 48));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = Glass.dp(ModelManagerActivity.this, 12);
            view.addView(button, p);
        }

        void show(String title, String sizeText, String state, int stateColor, float fraction, boolean busy,
                  String action, boolean strong) {
            name.setText(title);
            size.setText(sizeText);
            status.setText(state);
            status.setTextColor(stateColor);
            if (busy && fraction < 0f) bar.busy();
            else bar.set(Math.max(0f, fraction));
            Glass.setButton(button, action, strong ? Glass.ACCENT : Glass.FILL_STRONG, strong ? Glass.ON_ACCENT : Glass.TEXT);
        }
    }

    /** True when the phone has room for a download of about {@code mb}, with a margin; tells the person otherwise. */
    private boolean room(long mb) {
        long free = getFilesDir().getUsableSpace() / 1048576;
        if (free < mb + mb / 5 + 100) {
            screen.notice.show("พื้นที่ว่างไม่พอ ต้องการประมาณ " + (mb + mb / 5 + 100) + " MB มีอยู่ " + free + " MB");
            return false;
        }
        if (getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("wifi_only", false) && metered()) {
            screen.notice.show("ตั้งให้โหลดผ่าน Wi-Fi เท่านั้น ต่อ Wi-Fi ก่อน หรือปิดตัวเลือกนี้ในหน้าตั้งค่า");
            return false;
        }
        return true;
    }

    private boolean metered() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        return cm == null || cm.isActiveNetworkMetered();
    }

    private void refreshStorage() {
        if (storageRow == null) return;
        long free = getFilesDir().getUsableSpace() / 1048576;
        long used = (LocalModels.sizeOnDisk(this) + LocalModels.zipSizeOnDisk(this) + TranslatorModel.sizeOnDisk(this)) / 1048576;
        storageRow.value(free >= 1024 ? String.format(java.util.Locale.US, "%.1f GB", free / 1024.0) : free + " MB");
        storageRow.note("โมเดลของ HanSub ใช้ " + used + " MB");
    }

    private void onSpeechButton() {
        if (LocalModels.state == LocalModels.RUNNING) {
            LocalModels.cancel();
        } else if (LocalModels.useZip(this)) {
            if (LocalModels.zipReady(this)) {
                LocalModels.deleteZip(this);
                screen.notice.show("ลบ Zipformer-CTC แล้ว");
            } else {
                if (!room(300)) return;
                LocalModels.downloadZip(this);
                screen.notice.show("เริ่มดาวน์โหลด แนะนำให้ใช้ Wi-Fi");
            }
        } else if (LocalModels.ready(this) && !LocalModels.speakerReady(this)) {
            if (!room(30)) return;
            LocalModels.download(this);
            screen.notice.show("กำลังโหลดตัวแยกเสียงผู้พูด");
        } else if (LocalModels.ready(this)) {
            LocalModels.delete(this);
            screen.notice.show("ลบโมเดลถอดเสียงแล้ว");
        } else {
            if (!room(400)) return;
            LocalModels.download(this);
            screen.notice.show("เริ่มดาวน์โหลด แนะนำให้ใช้ Wi-Fi");
        }
        refreshSpeech();
    }

    /** Shows download progress; while a download runs, checks again every half second. */
    private void refreshSpeech() {
        if (isDestroyed()) return;
        boolean zip = LocalModels.useZip(this);
        String title = zip ? "Zipformer-CTC" : "SenseVoice";
        int st = LocalModels.state;
        if (st == LocalModels.RUNNING) {
            long done = LocalModels.doneBytes / 1048576, total = LocalModels.totalBytes / 1048576;
            speech.show(title, total > 0 ? done + " จาก " + total + " MB" : done + " MB",
                    "กำลังดาวน์โหลด", Glass.TEXT2, total > 0 ? done / (float) total : -1f, true, "ยกเลิก", false);
            handler.postDelayed(this::refreshSpeech, 500);
            return;
        }
        String failed = st == LocalModels.FAILED ? "ดาวน์โหลดไม่สำเร็จ " + LocalModels.error + " กดเพื่อทำต่อจากเดิม" : null;
        if (zip) {
            if (LocalModels.zipReady(this)) {
                speech.show(title, (LocalModels.zipSizeOnDisk(this) / 1048576) + " MB",
                        LocalModels.speakerReady(this) ? "พร้อมใช้ พร้อมตัวแยกเสียงผู้พูด" : "พร้อมใช้ ยังไม่มีตัวแยกเสียงผู้พูด",
                        Glass.GOOD, 1f, false, "ลบโมเดล", false);
            } else {
                speech.show(title, "ประมาณ 370 MB", failed != null ? failed : "ยังไม่ได้โหลด",
                        failed != null ? Glass.WARN : Glass.TEXT2, 0f, false, failed != null ? "ดาวน์โหลดต่อ" : "ดาวน์โหลด", true);
            }
            return;
        }
        if (LocalModels.ready(this) && !LocalModels.speakerReady(this)) {
            speech.show(title, (LocalModels.sizeOnDisk(this) / 1048576) + " MB", "พร้อมใช้ ยังไม่มีตัวแยกเสียงผู้พูด",
                    Glass.GOOD, 1f, false, "โหลดตัวแยกเสียงผู้พูด ประมาณ 28 MB", true);
        } else if (LocalModels.ready(this)) {
            speech.show(title, (LocalModels.sizeOnDisk(this) / 1048576) + " MB", "พร้อมใช้ พร้อมตัวแยกเสียงผู้พูด",
                    Glass.GOOD, 1f, false, "ลบโมเดล", false);
        } else {
            speech.show(title, "ประมาณ 230 MB", failed != null ? failed : "ยังไม่ได้โหลด",
                    failed != null ? Glass.WARN : Glass.TEXT2, 0f, false, failed != null ? "ดาวน์โหลดต่อ" : "ดาวน์โหลด", true);
        }
    }

    private void onMtButton() {
        if (TranslatorModel.state == TranslatorModel.RUNNING) {
            TranslatorModel.cancel();
        } else if (TranslatorModel.ready(this)) {
            TranslatorModel.delete(this);
            screen.notice.show("ลบโมเดล Hy-MT2 แล้ว");
        } else {
            if (!room(1200)) return;
            TranslatorModel.download(this);
            screen.notice.show("เริ่มดาวน์โหลด ไฟล์ใหญ่ ควรใช้ Wi-Fi");
        }
        refreshMt();
    }

    private void refreshMt() {
        if (isDestroyed()) return;
        int st = TranslatorModel.state;
        if (st == TranslatorModel.RUNNING) {
            long done = TranslatorModel.doneBytes / 1048576, total = TranslatorModel.totalBytes / 1048576;
            translator.show("Hy-MT2", total > 0 ? done + " จาก " + total + " MB" : done + " MB", "กำลังดาวน์โหลด",
                    Glass.TEXT2, total > 0 ? done / (float) total : -1f, true, "ยกเลิก", false);
            handler.postDelayed(this::refreshMt, 500);
        } else if (TranslatorModel.ready(this)) {
            translator.show("Hy-MT2", (TranslatorModel.sizeOnDisk(this) / 1048576) + " MB", "พร้อมใช้",
                    Glass.GOOD, 1f, false, "ลบโมเดล", false);
        } else {
            boolean failed = st == TranslatorModel.FAILED;
            translator.show("Hy-MT2", "ประมาณ 1.1 GB",
                    failed ? "ดาวน์โหลดไม่สำเร็จ " + TranslatorModel.error + " กดเพื่อทำต่อจากเดิม" : "ยังไม่ได้โหลด ไม่บังคับ",
                    failed ? Glass.WARN : Glass.TEXT2, 0f, false, failed ? "ดาวน์โหลดต่อ" : "ดาวน์โหลด", true);
        }
    }

    /** The model needs about 1.5 GB of extra RAM while translating, on top of the speech model. */
    private String memoryNote() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        double gb = info.totalMem / 1073741824.0;
        String ram = String.format(java.util.Locale.US, "เครื่องนี้มี RAM ประมาณ %.1f GB", gb);
        return "แปลทับคำแปลร่างให้ละเอียดขึ้น ใช้ได้เฉพาะเครื่อง 64 บิต และใช้ RAM เพิ่มราว 1.5 GB ตอนแปล "
                + ram + (gb < 5.5 ? " ซึ่งอาจตึง ระบบอาจปิดแอปเอง" : "");
    }

    private boolean running() {
        // A model is never deleted while a session that may be using it runs.
        return getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("running", false)
                || th.hansub.live.capture.LiveScreenService.active() || th.hansub.live.capture.CaptureService.active;
    }

    @Override protected void onResume() {
        super.onResume();
        refreshPacks();
        refreshSpeech();
        refreshMt();
        refreshStorage();
    }

    @Override protected void onPause() {
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (screen.handleBack()) return;
        Ui.tab(this, Ui.TAB_HOME);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        screen.notice.cancel();
        super.onDestroy();
    }
}
