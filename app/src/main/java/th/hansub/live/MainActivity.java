package th.hansub.live;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Home, the "translate" tab: pick what to translate from, then one button pinned at the bottom starts it.
 * Live captions, image translation, export and permissions are one tap away.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_MIC = 102, REQUEST_NOTIFY = 103, REQUEST_PROJECTION = 104;
    private static final int KIND_MIC = 0, KIND_OVERLAY = 1, KIND_NOTIFY = 2;
    static final String SOURCE_KEY = "home_source", SRC_PLAYBACK = "playback", SRC_MIC = "mic", SRC_SCREEN = "screen";
    private static boolean checkedForUpdate;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<PermRow> permRows = new ArrayList<>();
    private final List<SourceCard> sources = new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener runningListener = (p, key) -> {
        if ("running".equals(key)) refresh();
    };

    private boolean pendingStart;
    /** Consent to capture other apps' sound. It can be used once, so it is cleared after each start. */
    private int projectionCode;
    private Intent projectionData;
    private Boolean lastActive;
    private Boolean packsReady;

    private Ui.Screen screen;
    private Ui.Sheet permSheet;
    private Exporter exporter;
    private TextView status;
    private View statusDot;
    private View modelCard;
    private LinearLayout toggle;
    private Glass.Btn sheetDone;
    private Ui.Row exportRow, permRow;
    private ObjectAnimator pulse;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        build();
        refresh();
        refreshPermissionRows(false);
        if (state == null) {
            screen.reveal();
            if (!prefs().getBoolean(OnboardingActivity.DONE, false)) {
                if (prefs().getBoolean("perm_prompted", false)) {
                    // Updated from a version without the guide: the person has already set things up.
                    prefs().edit().putBoolean(OnboardingActivity.DONE, true).apply();
                } else {
                    startActivity(new Intent(this, OnboardingActivity.class));
                }
            } else {
                handler.postDelayed(this::firstRunPermissions, Motion.reduced(this) ? 300 : 900);
            }
            silentUpdateCheck();
        }
    }

    // ---- layout --------------------------------------------------------------------------------

    private void build() {
        screen = new Ui.Screen(this, null, null, false);
        FrameLayout theme = Ui.roundIcon(this, Glass.LIGHT ? IconView.MOON : IconView.SUN,
                Glass.LIGHT ? "เปลี่ยนเป็นธีมมืด" : "เปลี่ยนเป็นธีมสว่าง");
        theme.setOnClickListener(v -> {
            Glass.choose(this, Glass.LIGHT ? Glass.DARK_THEME : Glass.LIGHT_THEME);
            recreate();
        });
        screen.trailing.addView(theme, new LinearLayout.LayoutParams(dp(40), dp(40)));

        // Brand: the app's mark and name, large, in place of a page title.
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        LogoView logo = new LogoView(this);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView name = Glass.text(this, "HanSub", 30, Glass.TEXT, true);
        Ui.heading(name);
        names.addView(name);
        names.addView(Glass.text(this, "ซับจีนเป็นไทย บนเครื่องคุณ", 14, Glass.TEXT2, false));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.leftMargin = dp(12);
        brand.addView(names, np);
        screen.add(brand, 0);

        // Status, then a sample of what the captions look like.
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(12), dp(6), dp(14), dp(6));
        statusRow.setBackground(Glass.panel(this, 100, Glass.FILL_STRONG));
        statusDot = new View(this);
        LinearLayout.LayoutParams dotP = new LinearLayout.LayoutParams(dp(9), dp(9));
        dotP.rightMargin = dp(8);
        statusRow.addView(statusDot, dotP);
        status = Glass.text(this, "พร้อมเริ่มแปล", 13, Glass.TEXT, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusRow.addView(status);
        LinearLayout statusWrap = new LinearLayout(this);
        statusWrap.addView(statusRow, new LinearLayout.LayoutParams(-2, -2));
        screen.add(statusWrap, 18);
        screen.add(captionStrip(), 10);

        screen.section("แปลบนหน้าจอ");
        LinearLayout modesRow = new LinearLayout(this);
        String[][] modeCards = {{"SCREEN", "ทั้งหน้าจอ"}, {"SCROLL", "เลื่อนอ่าน"}, {"REGION", "เฉพาะพื้นที่"}};
        int[] modeIcons = {IconView.SCREEN, IconView.SCROLL, IconView.FRAME};
        for (int i = 0; i < modeCards.length; i++) {
            String id = modeCards[i][0];
            LinearLayout card = tile(modeIcons[i], modeCards[i][1]);
            card.setOnClickListener(v -> Ui.push(this, new Intent(this, LiveActivity.class).putExtra(LiveActivity.EXTRA_MODE, id)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(96), 1f);
            if (i > 0) p.leftMargin = dp(8);
            modesRow.addView(card, p);
        }
        screen.add(modesRow, 8);
        screen.footnote("วางคำแปลทับข้อความในแอปอื่น เช่น เว็บ การ์ตูน แชต เอกสาร");

        screen.section("ซับและเสียง");
        LinearLayout row = new LinearLayout(this);
        sources.add(new SourceCard(SRC_PLAYBACK, IconView.SPEAKER, "เสียงในเครื่อง"));
        sources.add(new SourceCard(SRC_MIC, IconView.MIC, "ไมโครโฟน"));
        sources.add(new SourceCard(SRC_SCREEN, IconView.FRAME, "ซับบนจอ"));
        for (int i = 0; i < sources.size(); i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(96), 1f);
            if (i > 0) p.leftMargin = dp(8);
            row.addView(sources.get(i).view, p);
        }
        screen.add(row, 8);
        screen.footnote("เสียงในเครื่องใช้กับหูฟังได้ ไมโครโฟนต้องเปิดลำโพง ซับบนจอใช้อ่านซับที่ฝังในวิดีโอ");

        modelCard = buildModelCard();
        screen.add(modelCard, 12);
        modelCard.setVisibility(View.GONE);

        screen.section("เครื่องมืออื่น");
        Ui.Group tools = screen.group();
        tools.row(IconView.SLIDERS, "ปรับแต่งการแสดงผล", "ซับ คำแปลบนจอ แถบลอย และพรีเซ็ต").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, OverlayStudioActivity.class)));
        tools.row(IconView.IMAGE, "แปลภาพ", "รูปจากเครื่องหรือภาพหน้าจอ").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, ImageTranslateActivity.class)));
        tools.row(IconView.TEXT, "แปลข้อความ", "พิมพ์ วาง หรือแชร์ข้อความ").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, TextTranslateActivity.class)));
        tools.row(IconView.BOOK, "คำศัพท์และชื่อเฉพาะ", "ชื่อตัวละคร สถานที่ คำเรียกญาติ").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, GlossaryActivity.class)));
        tools.row(IconView.CLOCK, "ประวัติการแปล", "ปิดไว้เป็นค่าเริ่มต้น").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, HistoryActivity.class)));
        exportRow = tools.row(IconView.SHARE, "ส่งออกซับ", "บันทึกข้อความที่แปลแล้วเป็นไฟล์").chevron();
        exportRow.onTap(v -> exporter.open());
        permRow = tools.row(IconView.SHIELD, "สิทธิ์การใช้งาน", "ไมโครโฟน แสดงทับแอปอื่น การแจ้งเตือน").chevron();
        permRow.onTap(v -> openPermissions(false));
        screen.footnote("ภาพหน้าจอและเสียงไม่ถูกบันทึก ประวัติปิดไว้จนกว่าคุณจะเปิด ข้อความออกจากเครื่องเมื่อคุณส่งออกหรือเปิดโหมดคลาวด์เองเท่านั้น");

        toggle = Glass.action(this, IconView.PLAY, "เริ่มแปลสด", Glass.ACCENT, Glass.ON_ACCENT);
        toggle.setOnClickListener(v -> onPrimary());
        screen.actions(toggle);
        screen.tabs(Ui.TAB_HOME);

        exporter = new Exporter(this, screen, this::refreshExport);
        buildPermissionSheet();
        selectSource(currentSource(), false);
    }

    /** The app's signature: a two-line caption, small Chinese over large Thai, always on black like real subtitles. */
    private View captionStrip() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setPadding(dp(18), dp(16), dp(18), dp(17));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff0a0b0d);
        bg.setCornerRadius(dp(18));
        strip.setBackground(bg);
        strip.addView(Glass.text(this, "你终于来了", 14, 0xffb5b9c2, false));
        TextView th = Glass.text(this, "ในที่สุดคุณก็มาแล้ว", 21, 0xffffffff, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = dp(2);
        strip.addView(th, tp);
        strip.setContentDescription("ตัวอย่างซับ จีนบรรทัดบน ไทยบรรทัดล่าง");
        return strip;
    }

    private View buildModelCard() {
        Ui.Group g = new Ui.Group(this);
        Ui.Row r = g.row(IconView.ALERT, "ต้องโหลดโมเดลก่อนใช้ครั้งแรก", "โหลดครั้งเดียว ใช้ออฟไลน์ได้").chevron();
        r.onTap(v -> Ui.tab(this, Ui.TAB_MODELS));
        return g;
    }

    /** A tile that opens a page: icon above a label, same shape as the source cards. */
    private LinearLayout tile(int iconKind, String name) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setPadding(dp(6), dp(8), dp(6), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(Glass.PANEL);
        bg.setStroke(Math.max(1, dp(0.8f)), Glass.LINE);
        view.setBackground(bg);
        IconView icon = new IconView(this, iconKind);
        icon.setWeight(1.9f);
        icon.setTint(Glass.ACCENT_INK);
        view.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView label = Glass.text(this, name, 14, Glass.TEXT, false);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(8);
        view.addView(label, lp);
        view.setContentDescription("แปล" + name);
        Motion.touchable(view);
        return view;
    }

    /** One of the three "translate from" cards. */
    private final class SourceCard {
        final String id;
        final LinearLayout view;
        final IconView icon;
        final TextView label;

        SourceCard(String id, int iconKind, String name) {
            this.id = id;
            view = new LinearLayout(MainActivity.this);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setGravity(Gravity.CENTER);
            view.setClickable(true);
            view.setPadding(dp(6), dp(8), dp(6), dp(8));
            icon = new IconView(MainActivity.this, iconKind);
            icon.setWeight(1.9f);
            view.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
            label = Glass.text(MainActivity.this, name, 14, Glass.TEXT, false);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = dp(8);
            view.addView(label, lp);
            view.setOnClickListener(v -> {
                if (!id.equals(currentSource())) selectSource(id, true);
            });
            Motion.touchable(view);
        }

        void style(boolean on, boolean animate) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(on ? Glass.ACCENT_SOFT : Glass.PANEL);
            bg.setStroke(Math.max(1, dp(on ? 1.5f : 0.8f)), on ? Glass.ACCENT : Glass.LINE);
            view.setBackground(bg);
            icon.setTint(on ? Glass.ACCENT_INK : Glass.TEXT2);
            label.setTypeface(android.graphics.Typeface.create(on ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
            view.setSelected(on);
            view.setContentDescription(label.getText() + (on ? " เลือกอยู่" : ""));
            if (on && animate) Motion.pop(icon);
        }
    }

    private String currentSource() {
        String s = prefs().getString(SOURCE_KEY, null);
        if (s != null) return s;
        return "playback".equals(prefs().getString("audio_path", "own")) ? SRC_PLAYBACK : SRC_MIC;
    }

    private void selectSource(String id, boolean animate) {
        if (SRC_PLAYBACK.equals(id) && Build.VERSION.SDK_INT < 29) {
            screen.notice.show("การจับเสียงในเครื่องใช้ได้ตั้งแต่ Android 10");
            id = SRC_MIC;
        }
        SharedPreferences.Editor e = prefs().edit().putString(SOURCE_KEY, id);
        if (SRC_PLAYBACK.equals(id)) e.putString("audio_path", "playback");
        if (SRC_MIC.equals(id) && "playback".equals(prefs().getString("audio_path", "own"))) e.putString("audio_path", "own");
        e.apply();
        for (SourceCard c : sources) c.style(c.id.equals(id), animate);
        if (animate) Motion.tick(screen.root);
        refresh();
    }

    // ---- permission sheet ----------------------------------------------------------------------

    /** One row of the sheet: what the permission is for, and a button or a tick. */
    private final class PermRow {
        final int kind;
        final Ui.Row row;
        final Glass.Btn grant;
        final IconView done;
        private boolean wasGranted;

        PermRow(Ui.Group g, int kind, int icon, String title, String hint) {
            this.kind = kind;
            row = g.row(icon, title, hint);
            FrameLayout slot = new FrameLayout(MainActivity.this);
            grant = Ui.pill(MainActivity.this, "อนุญาต", true);
            grant.setOnClickListener(v -> requestPermission(kind));
            done = new IconView(MainActivity.this, IconView.CHECK);
            done.setTint(Glass.GOOD);
            done.setWeight(2.6f);
            done.setContentDescription("อนุญาตแล้ว");
            slot.addView(grant, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            slot.addView(done, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            row.trailing(slot, -2, -2);
            wasGranted = granted();
            update(false);
        }

        boolean granted() {
            switch (kind) {
                case KIND_MIC: return micGranted();
                case KIND_OVERLAY: return Settings.canDrawOverlays(MainActivity.this);
                default: return notifyGranted();
            }
        }

        void update(boolean animate) {
            boolean ok = granted();
            grant.setVisibility(ok ? View.GONE : View.VISIBLE);
            done.setVisibility(ok ? View.VISIBLE : View.GONE);
            if (animate && ok && !wasGranted) {
                Motion.pop(done);
                Motion.tick(done);
            }
            wasGranted = ok;
        }
    }

    private void buildPermissionSheet() {
        permSheet = new Ui.Sheet(screen, "ตั้งค่าสิทธิ์");
        TextView intro = Glass.text(this, "HanSub ใช้สิทธิ์เหล่านี้เพื่อฟังเสียงและแสดงซับลอยทับแอปอื่น", 14, Glass.TEXT2, false);
        permSheet.content.addView(intro, new LinearLayout.LayoutParams(-1, -2));
        Ui.Group g = new Ui.Group(this);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = dp(12);
        permSheet.content.addView(g, gp);
        permRows.add(new PermRow(g, KIND_MIC, IconView.MIC, "ไมโครโฟน", "ใช้ฟังเสียงพูดภาษาจีน"));
        permRows.add(new PermRow(g, KIND_OVERLAY, IconView.WINDOW, "แสดงทับแอปอื่น", "ให้ซับลอยอยู่บนวิดีโอ"));
        if (Build.VERSION.SDK_INT >= 33) {
            permRows.add(new PermRow(g, KIND_NOTIFY, IconView.BELL, "การแจ้งเตือน", "ไม่บังคับ ช่วยให้เห็นปุ่มหยุดในแถบแจ้งเตือน"));
        }
        sheetDone = Ui.primary(this, "เสร็จสิ้น");
        sheetDone.setOnClickListener(v -> {
            boolean start = pendingStart && requiredGranted();
            permSheet.close(start ? this::startTranslation : null);
            pendingStart = false;
        });
        LinearLayout.LayoutParams doneP = new LinearLayout.LayoutParams(-1, dp(54));
        doneP.topMargin = dp(16);
        permSheet.content.addView(sheetDone, doneP);
    }

    private void openPermissions(boolean forStart) {
        pendingStart = forStart;
        refreshPermissionRows(false);
        permSheet.open();
    }

    @Override public void onBackPressed() {
        if (!screen.handleBack()) super.onBackPressed();
    }

    private void refreshPermissionRows(boolean animate) {
        for (PermRow row : permRows) row.update(animate);
        if (sheetDone != null) sheetDone.setText(pendingStart && requiredGranted() ? "เริ่มแปลเลย" : "เสร็จสิ้น");
    }

    /** The first time the app opens with something missing, the sheet offers to set it up. Never again after that. */
    private void firstRunPermissions() {
        if (isDestroyed() || prefs().getBoolean("perm_prompted", false) || requiredGranted()) return;
        prefs().edit().putBoolean("perm_prompted", true).apply();
        openPermissions(false);
    }

    private void requestPermission(int kind) {
        switch (kind) {
            case KIND_MIC:
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
                break;
            case KIND_OVERLAY:
                openOverlaySettings();
                break;
            default:
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY);
                break;
        }
    }

    /**
     * Opens the "display over other apps" page for this app. If the phone has no page for it, tries the
     * general page, then the app's own settings, and finally tells the person where to look.
     */
    private void openOverlaySettings() {
        Uri self = Uri.parse("package:" + getPackageName());
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self));
            return;
        } catch (RuntimeException ignored) {
            // fall through to the next page
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            return;
        } catch (RuntimeException ignored) {
            // fall through to the next page
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self));
            screen.notice.show("เลือกแสดงทับแอปอื่น แล้วเปิดให้ HanSub");
        } catch (RuntimeException e) {
            screen.notice.show("เปิดหน้าตั้งค่าไม่ได้ ไปที่ตั้งค่าของเครื่อง เลือกแอป HanSub แล้วเปิดแสดงทับแอปอื่น");
        }
    }

    // ---- state ---------------------------------------------------------------------------------

    private SharedPreferences prefs() {
        return getSharedPreferences("hansub", MODE_PRIVATE);
    }

    private boolean isRunning() {
        return prefs().getBoolean("running", false);
    }

    private boolean micGranted() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean notifyGranted() {
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean requiredGranted() {
        return micGranted() && Settings.canDrawOverlays(this);
    }

    private int missingRequired() {
        return (micGranted() ? 0 : 1) + (Settings.canDrawOverlays(this) ? 0 : 1);
    }

    /** Whether the chosen source can start without a download first. Unknown until the language packs are checked. */
    private boolean needsModel() {
        if (packsReady == null) return false;
        if (!packsReady) return true;
        boolean screenSource = SRC_SCREEN.equals(currentSource());
        boolean local = "local".equals(prefs().getString("asr_engine", "local"));
        return !screenSource && local && !LocalModels.activeReady(this);
    }

    private void checkPacks() {
        com.google.mlkit.common.model.RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(found -> {
                    Set<String> have = new HashSet<>();
                    for (TranslateRemoteModel m : found) have.add(m.getLanguage());
                    packsReady = have.contains("zh") && have.contains("th");
                    if (!isDestroyed()) refresh();
                })
                .addOnFailureListener(e -> packsReady = null);
    }

    private void refreshExport() {
        if (exportRow != null) exportRow.value(Transcript.size() == 0 ? "" : Transcript.size() + " บรรทัด");
    }

    private void refresh() {
        if (status == null) return;
        refreshExport();
        boolean active = isRunning();
        boolean screenSession = th.hansub.live.capture.LiveScreenService.active();
        status.setText(active ? "กำลังฟังและแปล" : screenSession
                ? "แปลหน้าจอ " + th.hansub.live.capture.LiveScreenService.current.label() : "พร้อมเริ่มแปล");
        statusDot.setBackground(Glass.oval(active || screenSession ? Glass.GOOD : Glass.TEXT3));
        boolean need = !active && needsModel();
        boolean wasShown = modelCard.getVisibility() == View.VISIBLE;
        if (need != wasShown) {
            if (need) Motion.show(modelCard, modelCard.getWidth() / 2f, 0f, false, null);
            else modelCard.setVisibility(View.GONE);
        }
        String label;
        int icon;
        if (active) {
            label = "หยุดแปล";
            icon = IconView.STOP;
        } else if (need) {
            label = "ไปโหลดโมเดลก่อน";
            icon = IconView.UPDATE;
        } else if (SRC_SCREEN.equals(currentSource())) {
            label = "วางกรอบแล้วเริ่มแปล";
            icon = IconView.FRAME;
        } else {
            label = "เริ่มแปลสด";
            icon = IconView.PLAY;
        }
        Glass.setAction(toggle, icon, label, active ? Glass.FILL_STRONG : Glass.ACCENT, active ? Glass.TEXT : Glass.ON_ACCENT);
        if (lastActive != null && lastActive != active) Motion.pop(toggle);
        lastActive = active;
        pulse(active);
        int missing = missingRequired();
        permRow.value(missing == 0 ? "ครบแล้ว" : "ขาด " + missing);
        permRow.value.setTextColor(missing == 0 ? Glass.TEXT3 : Glass.WARN);
    }

    /** The status dot breathes while the app is listening. */
    private void pulse(boolean active) {
        if (active && !Motion.reduced(this)) {
            if (pulse == null) {
                pulse = ObjectAnimator.ofFloat(statusDot, "alpha", 1f, 0.3f);
                pulse.setDuration(900);
                pulse.setRepeatCount(ValueAnimator.INFINITE);
                pulse.setRepeatMode(ValueAnimator.REVERSE);
            }
            if (!pulse.isStarted()) pulse.start();
        } else {
            if (pulse != null) {
                pulse.cancel();
                pulse = null;
            }
            statusDot.setAlpha(1f);
        }
    }

    private void onPrimary() {
        if (isRunning()) {
            stopTranslation();
            return;
        }
        if (needsModel()) {
            Ui.tab(this, Ui.TAB_MODELS);
            return;
        }
        if (SRC_SCREEN.equals(currentSource())) openCapture();
        else startTranslation();
    }

    /** Screen OCR runs in its own capture service; it cannot share the screen consent with the mic session. */
    private void openCapture() {
        if (isRunning()) {
            screen.notice.show("หยุดการแปลเสียงก่อน แล้วค่อยเริ่มแปลซับบนจอ");
            return;
        }
        Ui.push(this, new Intent(this, th.hansub.live.capture.CaptureActivity.class));
    }

    private void startTranslation() {
        if (th.hansub.live.capture.CaptureService.active || th.hansub.live.capture.SnapshotService.active
                || th.hansub.live.capture.LiveScreenService.active()) {
            screen.notice.show("หยุดการแปลซับบนจอก่อน แล้วค่อยเริ่มแปลเสียง");
            return;
        }
        if (!requiredGranted()) {
            // Ask for what is missing in one place, then carry on by itself once it is all granted.
            openPermissions(true);
            return;
        }
        pendingStart = false;
        if (wantsPlayback() && projectionData == null) {
            askForScreenCapture();
            return;
        }
        Intent start = new Intent(this, LiveTranslateService.class).setAction(LiveTranslateService.ACTION_START);
        if (projectionData != null) {
            start.putExtra("projection_code", projectionCode);
            start.putExtra("projection_data", projectionData);
            projectionData = null;
        }
        try {
            startForegroundService(start);
            status.setText("กำลังเตรียมโมเดลแปลภาษา");
        } catch (RuntimeException error) {
            status.setText("เริ่มไม่ได้ " + error.getClass().getSimpleName());
        }
    }

    private boolean wantsPlayback() {
        return Build.VERSION.SDK_INT >= 29
                && "playback".equals(prefs().getString("audio_path", "own"));
    }

    /** Android asks for screen-capture consent before an app may record the sound other apps play. */
    private void askForScreenCapture() {
        try {
            android.media.projection.MediaProjectionManager manager =
                    getSystemService(android.media.projection.MediaProjectionManager.class);
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_PROJECTION);
        } catch (RuntimeException e) {
            screen.notice.show("เปิดหน้าขอสิทธิ์จับเสียงไม่ได้ ลองเลือกไมโครโฟนแทน");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (exporter.onResult(requestCode, resultCode, data)) return;
        if (requestCode != REQUEST_PROJECTION) return;
        if (resultCode == RESULT_OK && data != null) {
            projectionCode = resultCode;
            projectionData = data;
            startTranslation();
        } else {
            screen.notice.show("ต้องอนุญาตก่อนจึงจะจับเสียงจากแอปอื่นได้ หรือเลือกไมโครโฟนแทน");
        }
    }

    private void stopTranslation() {
        stopService(new Intent(this, LiveTranslateService.class));
        prefs().edit().putBoolean("running", false).apply();
        refresh();
    }

    private void onPermissionsChanged() {
        refreshPermissionRows(true);
        refresh();
        if (pendingStart && requiredGranted()) {
            pendingStart = false;
            permSheet.close(this::startTranslation);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        onPermissionsChanged();
    }

    /** Checks once per launch; a newer preview build is announced quietly and offered in Settings. */
    private void silentUpdateCheck() {
        if (checkedForUpdate) return;
        checkedForUpdate = true;
        UpdateChecker.check(this, (result, remote, local) -> {
            if (result == UpdateChecker.NEWER && !isDestroyed()) screen.notice.show("มีเวอร์ชันใหม่ ดูได้ในหน้าตั้งค่า");
        });
    }

    // ---- lifecycle -----------------------------------------------------------------------------

    @Override protected void onStart() {
        super.onStart();
        prefs().registerOnSharedPreferenceChangeListener(runningListener);
    }

    @Override public void onResume() {
        super.onResume();
        // Back from Settings, a permission dialog or the models tab: pick up what changed.
        checkPacks();
        onPermissionsChanged();
        for (SourceCard c : sources) c.style(c.id.equals(currentSource()), false);
    }

    @Override protected void onStop() {
        prefs().unregisterOnSharedPreferenceChangeListener(runningListener);
        pulse(false);
        super.onStop();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (screen != null) screen.notice.cancel();
        super.onDestroy();
    }

    private int dp(float v) {
        return Glass.dp(this, v);
    }
}
