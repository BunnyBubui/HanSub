package th.hansub.live;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.util.HashSet;
import java.util.Set;

import th.hansub.live.capture.LiveScreenService;
import th.hansub.live.session.LiveMode;
import th.hansub.live.session.SessionState;
import th.hansub.live.translation.LanguageRouter;
import th.hansub.live.translation.MlKitProvider;

/**
 * Starts and controls live screen translation (Screen, Scroll and Region modes). Everything needed is checked
 * here, one item at a time: drawing over other apps, notifications, and the language packs for the chosen
 * pair. Screen sharing is asked for each session through Android's own dialog, from this visible page.
 * Without the overlay permission the page offers the one-shot screenshot translation instead.
 */
public class LiveActivity extends Activity {
    public static final String EXTRA_MODE = "mode";
    private static final int REQUEST_CAPTURE = 401, REQUEST_NOTIFY = 402;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui.Screen screen;
    private Ui.Row stateRow, overlayRow, notifyRow, packRow;
    private Ui.Choice modes;
    private LinearLayout action;
    private Boolean packsReady;
    private boolean downloading;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    private SharedPreferences prefs() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        String asked = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_MODE);
        if (asked != null) prefs().edit().putString(LiveScreenService.PREF_MODE, LiveMode.parse(asked).name()).apply();
        screen = new Ui.Screen(this, "แปลบนหน้าจอ", "แปลข้อความในแอปอื่นแล้ววางคำแปลตรงที่ข้อความอยู่", true);
        build();
        if (state == null) screen.reveal();
    }

    private void build() {
        Ui.Group status = screen.group();
        stateRow = status.row(IconView.PULSE, "สถานะ", null);

        screen.section("โหมด");
        Ui.Group modeGroup = screen.group();
        LiveMode mode = LiveMode.parse(prefs().getString(LiveScreenService.PREF_MODE, LiveMode.SCROLL.name()));
        modes = modeGroup.choice(new String[][]{
                {"ทั้งหน้าจอ", "หน้าเว็บ เอกสาร การ์ตูน ที่ไม่ค่อยขยับ"},
                {"เลื่อนอ่าน", "หน้าที่เลื่อนบ่อย ซ่อนคำแปลเก่าทันทีที่เลื่อน"},
                {"เฉพาะพื้นที่", "ลากกรอบเลือกส่วนที่ต้องการ ประหยัดแบตกว่า"}},
                mode.ordinal(), i -> {
                    prefs().edit().putString(LiveScreenService.PREF_MODE, LiveMode.values()[i].name()).apply();
                    if (LiveScreenService.active()) screen.notice.show("เปลี่ยนโหมดได้จากแถบลอยระหว่างแปล");
                });
        Ui.Group other = screen.group();
        other.row(IconView.CAPTIONS, "ซับวิดีโอ", "อ่านซับที่ฝังในวิดีโอหรือซับ YouTube ที่เปิดไว้").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, th.hansub.live.capture.CaptureActivity.class)));

        screen.section("ภาษา");
        String src = prefs().getString(LiveScreenService.PREF_SOURCE, LanguageRouter.AUTO);
        String tgt = prefs().getString(LiveScreenService.PREF_TARGET, LanguageRouter.TH);
        screen.add(labelled("ต้นทาง", LanguageRouter.SOURCES, src, i -> {
            prefs().edit().putString(LiveScreenService.PREF_SOURCE, LanguageRouter.SOURCES[i]).apply();
            checkPacks();
        }), 6);
        screen.add(labelled("ปลายทาง", LanguageRouter.TARGETS, tgt, i -> {
            prefs().edit().putString(LiveScreenService.PREF_TARGET, LanguageRouter.TARGETS[i]).apply();
            checkPacks();
        }), 10);
        screen.footnote("อัตโนมัติอ่านจีนและอังกฤษ ถ้าเป็นญี่ปุ่นหรือเกาหลีให้เลือกภาษานั้น ข้อความไทยบนจออ่านไม่ได้ เพราะ ML Kit ไม่รองรับ");

        screen.section("ก่อนเริ่ม");
        Ui.Group checks = screen.group();
        overlayRow = checks.row(IconView.WINDOW, "แสดงทับแอปอื่น", "จำเป็น ใช้วางคำแปลและแถบควบคุม");
        Glass.Btn grantOverlay = Ui.pill(this, "อนุญาต", true);
        grantOverlay.setOnClickListener(v -> openOverlaySettings());
        overlayRow.trailing(grantOverlay, -2, -2);
        if (Build.VERSION.SDK_INT >= 33) {
            notifyRow = checks.row(IconView.BELL, "การแจ้งเตือน", "แนะนำ มีปุ่มพักและหยุดในแถบแจ้งเตือน");
            Glass.Btn grantNotify = Ui.pill(this, "อนุญาต", false);
            grantNotify.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY));
            notifyRow.trailing(grantNotify, -2, -2);
        }
        packRow = checks.row(IconView.UPDATE, "ชุดภาษาสำหรับแปลออฟไลน์", "กำลังตรวจ");
        packRow.onTap(v -> downloadPacks());
        checks.row(IconView.BATTERY, "ไม่ให้ระบบปิดแอประหว่างแปล", "ColorOS อาจปิดแอปที่ทำงานนาน ตั้งแบตเตอรี่เป็นไม่จำกัด").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, DiagnosticsActivity.class)));

        screen.section("ถ้าใช้แถบลอยไม่ได้");
        Ui.Group fallback = screen.group();
        fallback.row(IconView.IMAGE, "แปลภาพหน้าจอครั้งเดียว", "จับภาพแล้วแปลในแอปนี้ ไม่ต้องวางทับแอปอื่น").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, ImageTranslateActivity.class)));
        screen.footnote("Android จะถามสิทธิ์แชร์หน้าจอทุกครั้งที่เริ่ม ภาพหน้าจออยู่ในหน่วยความจำเท่านั้น ไม่บันทึกและไม่ส่งออกจากเครื่อง "
                + "แอปที่ห้ามจับภาพ เช่น แอปธนาคารหรือวิดีโอที่มีลิขสิทธิ์ จะขึ้นว่าห้ามจับภาพ และ HanSub จะไม่พยายามข้าม");

        action = Glass.action(this, IconView.PLAY, "เริ่มแปลหน้าจอ", Glass.ACCENT, Glass.ON_ACCENT);
        action.setOnClickListener(v -> onAction());
        screen.actions(action);
    }

    /** A label above a segmented control for language choice. */
    private View labelled(String label, String[] ids, String selected, java.util.function.IntConsumer picked) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Glass.text(this, label, 13, Glass.TEXT2, false));
        String[] names = new String[ids.length];
        int at = 0;
        for (int i = 0; i < ids.length; i++) {
            names[i] = LanguageRouter.label(ids[i]);
            if (ids[i].equals(selected)) at = i;
        }
        Ui.Segmented seg = new Ui.Segmented(this, names, at);
        seg.onPick(picked);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Glass.dp(this, 44));
        p.topMargin = Glass.dp(this, 6);
        col.addView(Ui.scrolling(seg, Glass.dp(this, 44)), p);
        return col;
    }

    private boolean overlayGranted() { return Settings.canDrawOverlays(this); }

    private boolean notifyGranted() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private String[] pair() {
        String src = prefs().getString(LiveScreenService.PREF_SOURCE, LanguageRouter.AUTO);
        String tgt = prefs().getString(LiveScreenService.PREF_TARGET, LanguageRouter.TH);
        // Automatic reads Chinese and English; Chinese is the pack that matters.
        return new String[]{LanguageRouter.AUTO.equals(src) ? LanguageRouter.ZH : src, tgt};
    }

    private void checkPacks() {
        String[] p = pair();
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(found -> {
                    Set<String> have = new HashSet<>();
                    for (TranslateRemoteModel m : found) have.add(m.getLanguage());
                    have.add("en"); // English is built into ML Kit translation.
                    packsReady = have.contains(MlKitProvider.code(p[0])) && have.contains(MlKitProvider.code(p[1]));
                    if (!isDestroyed()) refresh();
                })
                .addOnFailureListener(e -> packsReady = null);
    }

    private void downloadPacks() {
        if (downloading || Boolean.TRUE.equals(packsReady)) return;
        String[] p = pair();
        downloading = true;
        packRow.value("กำลังโหลด");
        DownloadConditions.Builder b = new DownloadConditions.Builder();
        if (prefs().getBoolean("wifi_only", false)) b.requireWifi();
        DownloadConditions c = b.build();
        RemoteModelManager mm = RemoteModelManager.getInstance();
        mm.download(new TranslateRemoteModel.Builder(MlKitProvider.code(p[0])).build(), c)
                .continueWithTask(t -> mm.download(new TranslateRemoteModel.Builder(MlKitProvider.code(p[1])).build(), c))
                .addOnCompleteListener(t -> {
                    downloading = false;
                    if (isDestroyed()) return;
                    screen.notice.show(t.isSuccessful() ? "โหลดชุดภาษาแล้ว ใช้ออฟไลน์ได้" : "โหลดไม่สำเร็จ ตรวจอินเทอร์เน็ตแล้วลองใหม่");
                    checkPacks();
                });
    }

    private void refresh() {
        SessionState s = LiveScreenService.current;
        String note = LiveScreenService.note;
        stateRow.value(s.label());
        stateRow.note(note == null || note.isEmpty() ? (s == SessionState.IDLE ? "ยังไม่ได้เริ่ม" : null) : note);
        boolean overlay = overlayGranted();
        overlayRow.trailingView().setVisibility(overlay ? View.GONE : View.VISIBLE);
        overlayRow.value(overlay ? "อนุญาตแล้ว" : "");
        if (notifyRow != null) {
            boolean n = notifyGranted();
            notifyRow.trailingView().setVisibility(n ? View.GONE : View.VISIBLE);
            notifyRow.value(n ? "อนุญาตแล้ว" : "");
        }
        if (!downloading) {
            String[] p = pair();
            String pairLabel = LanguageRouter.label(p[0]) + " และ " + LanguageRouter.label(p[1]);
            packRow.value(packsReady == null ? "" : packsReady ? "พร้อม" : "แตะเพื่อโหลด");
            packRow.note(pairLabel);
        }
        boolean active = LiveScreenService.active();
        String label;
        int icon;
        if (active) {
            label = "หยุดแปลหน้าจอ";
            icon = IconView.STOP;
        } else if (!overlay) {
            label = "อนุญาตแสดงทับแอปอื่นก่อน";
            icon = IconView.WINDOW;
        } else {
            label = "เริ่มแปลหน้าจอ";
            icon = IconView.PLAY;
        }
        Glass.setAction(action, icon, label, active ? Glass.FILL_STRONG : Glass.ACCENT, active ? Glass.TEXT : Glass.ON_ACCENT);
    }

    private void onAction() {
        if (LiveScreenService.active()) {
            startService(new Intent(this, LiveScreenService.class).setAction(LiveScreenService.STOP));
            return;
        }
        if (!overlayGranted()) {
            openOverlaySettings();
            return;
        }
        if (Boolean.FALSE.equals(packsReady)) {
            screen.notice.show("ยังไม่มีชุดภาษา จะโหลดให้ระหว่างแปลถ้ามีเน็ต");
        }
        try {
            MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
            // Translations are drawn at the text's place on the display, which is only known when the whole display
            // is shared. Android 14+ would otherwise also offer sharing a single app window.
            Intent ask = Build.VERSION.SDK_INT >= 34
                    ? m.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                    : m.createScreenCaptureIntent();
            startActivityForResult(ask, REQUEST_CAPTURE);
        } catch (RuntimeException e) {
            screen.notice.show("เปิดหน้าขอสิทธิ์แชร์หน้าจอไม่ได้");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_CAPTURE) return;
        if (result != RESULT_OK || data == null) {
            screen.notice.show("ไม่ได้อนุญาตแชร์หน้าจอ จึงยังไม่เริ่ม");
            return;
        }
        Intent start = new Intent(this, LiveScreenService.class).setAction(LiveScreenService.START)
                .putExtra(LiveScreenService.EXTRA_CONSENT, data).putExtra(LiveScreenService.EXTRA_RESULT, result);
        try {
            startForegroundService(start);
            screen.notice.show("เริ่มแล้ว สลับไปยังแอปที่ต้องการแปลได้เลย");
            // Leave the person on the app they want translated; the toolbar and notification control the session.
            handler.postDelayed(() -> {
                if (!isDestroyed()) moveTaskToBack(true);
            }, 900);
        } catch (RuntimeException e) {
            screen.notice.show("เริ่มไม่ได้ " + e.getClass().getSimpleName());
        }
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                screen.notice.show("เลือกแสดงทับแอปอื่น แล้วเปิดให้ HanSub");
            } catch (RuntimeException e2) {
                screen.notice.show("ไปที่ตั้งค่าของเครื่อง เลือกแอป HanSub แล้วเปิดแสดงทับแอปอื่น");
            }
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        checkPacks();
        refresh();
        modes.select(LiveMode.parse(prefs().getString(LiveScreenService.PREF_MODE, LiveMode.SCROLL.name())).ordinal(), false);
        handler.post(poll);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(poll);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (!screen.handleBack()) super.onBackPressed();
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        screen.notice.cancel();
        super.onDestroy();
    }
}
