package th.hansub.live.capture;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import th.hansub.live.Glass;
import th.hansub.live.IconView;
import th.hansub.live.Ui;

/**
 * Screen-caption setup. Two ways to place the caption box: draw it here (on a plan, or on one real
 * frame), or draw it straight over the video app once capture starts, usually in landscape.
 * No screenshot is kept: a real frame lives in memory only while this page is open.
 */
public final class CaptureActivity extends Activity {
    private static final int REQUEST = 205, REQUEST_FRAME = 206;
    /** A cleaned YouTube link from ShareLinkActivity: opened in YouTube once capture has started. */
    public static final String EXTRA_OPEN_URL = "open_url";
    /** Cache path of one real screen frame from SnapshotService, drawn under the caption-area boxes. */
    public static final String EXTRA_BACKGROUND = "background_path";
    public static final String EXTRA_BACKGROUND_NOTE = "background_note";
    private static final String MODE_KEY = "roi_mode", ON_VIDEO = "video", IN_APP = "app";

    private android.graphics.Bitmap background;
    private String openUrl;
    private final Handler main = new Handler(Looper.getMainLooper());
    private CaptureProfiles profiles;
    private EditText profile;
    private TextView status, regionLabel;
    private Ui.Segmented modeSeg, orientSeg;
    private Ui.Screen screen;
    private boolean lockedOn;
    private LinearLayout videoPanel, appPanel, startButton;
    private Glass.Btn stopButton;
    private RoiView editor;
    private List<CaptureRegion> regions = new ArrayList<>();
    private int selected = 0;
    private String loadedProfile;
    private boolean loadedLandscape = true, onVideo;
    private final Runnable refresh = new Runnable() {
        public void run() {
            if (status != null) status.setText(CaptureService.active ? "กำลังอ่านซับอยู่ ปรับกรอบได้จากการแจ้งเตือน"
                    : CaptureService.finishing ? "หยุดจับภาพแล้ว กำลังแปลรายการที่เหลือ" : th.hansub.live.DiagnosticsActivity.redact(CaptureService.status));
            if (stopButton != null) {
                stopButton.setVisibility(CaptureService.active || CaptureService.finishing ? View.VISIBLE : View.GONE);
                stopButton.setText(CaptureService.finishing ? "หยุดทั้งหมด" : "หยุดอ่านซับ");
            }
            main.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        profiles = new CaptureProfiles(this);
        onVideo = !IN_APP.equals(prefs().getString(MODE_KEY, ON_VIDEO));

        screen = new Ui.Screen(this, "แปลซับบนจอ", "อ่านซับจีนจากแอปที่ดูอยู่ แล้วขึ้นซับไทยลอยด้านบน", true);
        Glass.Column root = screen.body;
        openUrl = getIntent().getStringExtra(EXTRA_OPEN_URL);
        if (openUrl != null) {
            TextView link = note("วิดีโอที่แชร์มาจะเปิดใน YouTube หลังกดเริ่ม อย่าลืมเปิดคำบรรยายภาษาจีน");
            link.setBackground(Glass.panel(this, 12, Glass.ACCENT_SOFT));
            link.setPadding(dp(14), dp(12), dp(14), dp(12));
            link.setTextColor(Glass.TEXT);
            add(root, link, 14);
        }

        screen.section("วางกรอบที่ไหน");
        modeSeg = new Ui.Segmented(this, new String[]{"บนวิดีโอจริง", "ในแอปนี้"}, onVideo ? 0 : 1);
        modeSeg.onPick(i -> setMode(i == 0));
        addSized(root, modeSeg, 44, 8);

        videoPanel = Ui.card(this);
        videoPanel.addView(Glass.text(this, "วางกรอบตอนดูวิดีโอแนวนอน", 16, Glass.TEXT, true));
        step(videoPanel, "1", "กดเริ่ม แล้วอนุญาตให้แชร์หน้าจอ");
        step(videoPanel, "2", "เปิดวิดีโอ แล้วหมุนจอเป็นแนวนอน");
        step(videoPanel, "3", "ลากกรอบให้ครอบซับจีน แล้วกดบันทึกและแปล");
        add(videoPanel, note("ปรับกรอบใหม่ได้ทุกเมื่อจากปุ่มปรับกรอบในการแจ้งเตือน"), 12);
        add(root, videoPanel, 12);

        appPanel = vertical();
        orientSeg = new Ui.Segmented(this, new String[]{"แนวนอน", "แนวตั้ง"}, loadedLandscape ? 0 : 1);
        orientSeg.onPick(i -> setOrientation(i == 0));
        addSized(appPanel, orientSeg, 44, 0);
        editor = new RoiView();
        editor.setBackground(Glass.panel(this, 14, Glass.FILL_STRONG));
        editor.setContentDescription("แผนผังหน้าจอ แตะค้างแล้วลากเพื่อวาดกรอบซับ");
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, dp(260));
        ep.topMargin = dp(10);
        appPanel.addView(editor, ep);
        regionLabel = Glass.text(this, "", 12, Glass.TEXT3, false);
        regionLabel.setPadding(dp(4), 0, dp(4), 0);
        add(appPanel, regionLabel, 8);
        LinearLayout row = new LinearLayout(this);
        row.addView(small("กรอบถัดไป", v -> { selected = (selected + 1) % regions.size(); update(); }), weight(0));
        row.addView(small("เพิ่มกรอบ", v -> {
            if (regions.size() < 4) { regions.add(new CaptureRegion(100, 100, 900, 300)); selected = regions.size() - 1; update(); }
        }), weight(dp(8)));
        row.addView(small("ลบกรอบ", v -> {
            if (regions.size() > 1) { regions.remove(selected); selected = Math.min(selected, regions.size() - 1); update(); }
        }), weight(dp(8)));
        add(appPanel, row, 10);
        Ui.Group appOptions = new Ui.Group(this);
        appOptions.row(th.hansub.live.IconView.IMAGE, "ใช้ภาพหน้าจอจริงเป็นพื้นหลัง", "จับภาพหนึ่งครั้ง ไม่บันทึกภาพ").chevron()
                .onTap(v -> askFrame());
        appOptions.toggle("ล็อกกรอบ", "กันลากพลาดระหว่างเลื่อนหน้า", false, on -> lockedOn = on);
        add(appPanel, appOptions, 12);
        add(root, appPanel, 12);

        screen.section("ตัวเลือก");
        Ui.Group options = screen.group();
        options.toggle("ซับเป็นภาษาอังกฤษ", "แปลอังกฤษเป็นไทยแทนจีน", "en".equals(prefs().getString("ocr_language", "zh")),
                on -> prefs().edit().putString("ocr_language", on ? "en" : "zh").apply());
        LinearLayout nameRow = vertical();
        nameRow.setPadding(dp(16), dp(10), dp(16), dp(6));
        nameRow.addView(Glass.text(this, "ชื่อโปรไฟล์", 16, Glass.TEXT, false));
        nameRow.addView(Glass.text(this, "แยกกรอบตามแอปหรือเกม", 13, Glass.TEXT2, false));
        profile = new EditText(this);
        profile.setSingleLine(true);
        profile.setInputType(InputType.TYPE_CLASS_TEXT);
        profile.setText(profiles.selected());
        profile.setTextColor(Glass.TEXT);
        profile.setHintTextColor(Glass.TEXT3);
        profile.setHint("Default");
        profile.setBackground(null);
        profile.setPadding(0, dp(6), 0, dp(6));
        profile.setOnFocusChangeListener((v, has) -> { if (!has) load(); });
        nameRow.addView(profile);
        options.add(nameRow);

        screen.section("ประวัติซับ");
        Ui.Group history = screen.group();
        history.row(IconView.CLOCK, "ประวัติซับ", "ซับที่แปลแล้วและที่แปลย้อนหลังของรอบนี้").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, th.hansub.live.subtitle.SubtitleHistoryActivity.class)));
        history.row(IconView.SLIDERS, "ตั้งค่าประวัติซับ", "รูปแบบการแสดง ซับก่อนหน้า การแปลย้อนหลัง").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, th.hansub.live.OverlayStudioActivity.class)
                        .putExtra(th.hansub.live.OverlayStudioActivity.EXTRA_TARGET, "SUBTITLE_OCR")
                        .putExtra(th.hansub.live.OverlayStudioActivity.EXTRA_TAB, "history")));

        status = Glass.text(this, "", 13, Glass.TEXT2, false);
        status.setPadding(dp(16), 0, dp(16), 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(root, status, 14);
        TextView privacy = note("อ่านเฉพาะพื้นที่ในกรอบ ไม่บันทึกภาพหน้าจอ และคำแปลขึ้นเป็นซับลอยด้านบนจอ");
        privacy.setPadding(dp(16), 0, dp(16), 0);
        add(root, privacy, 6);

        startButton = Glass.action(this, IconView.PLAY, "", Glass.ACCENT, Glass.ON_ACCENT);
        startButton.setOnClickListener(v -> startCapture());
        stopButton = Ui.secondary(this, "หยุดอ่านซับ");
        // Stop lets lines already read finish translating; pressing again while they finish stops everything.
        stopButton.setOnClickListener(v -> startService(new Intent(this, CaptureService.class)
                .setAction(CaptureService.finishing ? CaptureService.STOP_ALL : CaptureService.STOP)));
        stopButton.setVisibility(View.GONE);
        screen.actions(stopButton, startButton);

        load();
        setMode(onVideo);
        useBackground(getIntent());
    }

    // ---- small builders -----------------------------------------------------------------------

    private Glass.Btn small(String label, View.OnClickListener click) {
        Glass.Btn b = Glass.button(this, label, Glass.FILL_STRONG, Glass.TEXT);
        b.setTextSize(13);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setOnClickListener(click);
        return b;
    }

    private void step(LinearLayout parent, String number, String text) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = Glass.text(this, number, 13, Glass.ON_ACCENT, true);
        n.setGravity(Gravity.CENTER);
        n.setBackground(Glass.oval(Glass.ACCENT));
        row.addView(n, new LinearLayout.LayoutParams(dp(26), dp(26)));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = dp(12);
        row.addView(Glass.text(this, text, 14, Glass.TEXT, false), tp);
        add(parent, row, 12);
    }

    private TextView note(String text) {
        TextView t = Glass.text(this, text, 12, Glass.TEXT3, false);
        return t;
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams weight(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        p.leftMargin = left;
        return p;
    }

    private void add(LinearLayout parent, View v, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        parent.addView(v, p);
    }

    private void addSized(LinearLayout parent, View v, int heightDp, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(heightDp));
        p.topMargin = dp(topDp);
        parent.addView(v, p);
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    private int dp(float v) { return Glass.dp(this, v); }

    private SharedPreferences prefs() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    // ---- state ----------------------------------------------------------------------------------

    private void setMode(boolean video) {
        onVideo = video;
        prefs().edit().putString(MODE_KEY, video ? ON_VIDEO : IN_APP).apply();
        if (modeSeg != null) modeSeg.select(video ? 0 : 1, true);
        videoPanel.setVisibility(video ? View.VISIBLE : View.GONE);
        appPanel.setVisibility(video ? View.GONE : View.VISIBLE);
        Glass.setAction(startButton, IconView.PLAY, video ? "เริ่มแล้ววางกรอบบนวิดีโอ" : "บันทึกกรอบและเริ่ม",
                Glass.ACCENT, Glass.ON_ACCENT);
    }

    private void setOrientation(boolean wide) {
        if (wide == loadedLandscape) return;
        save(false);
        loadedLandscape = wide;
        load();
    }

    private String name() {
        String s = profile.getText().toString().trim();
        return s.isEmpty() ? "Default" : s.substring(0, Math.min(80, s.length()));
    }

    private void load() {
        loadedProfile = name();
        regions = profiles.load(loadedProfile, loadedLandscape);
        selected = 0;
        if (orientSeg != null) orientSeg.select(loadedLandscape ? 0 : 1, true);
        update();
    }

    private void update() {
        regionLabel.setText("กรอบที่ " + (selected + 1) + " จาก " + regions.size() + " "
                + (background != null ? "วางบนภาพจริง ภาพไม่ถูกบันทึก" : "แตะค้างแล้วลากเพื่อวาดกรอบ"));
        editor.invalidate();
    }

    private void save(boolean tell) {
        if (!name().equals(loadedProfile)) { load(); return; }
        profiles.save(loadedProfile, loadedLandscape, regions);
        profiles.select(loadedProfile);
        if (tell) screen.notice.show("บันทึกกรอบแล้ว");
    }

    @Override protected void onPause() {
        main.removeCallbacks(refresh);
        if (!onVideo && loadedProfile != null) save(false);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        main.removeCallbacks(refresh);
        main.post(refresh);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        useBackground(intent);
    }

    @Override protected void onDestroy() {
        if (background != null) { background.recycle(); background = null; }
        super.onDestroy();
    }

    // ---- capture --------------------------------------------------------------------------------

    private boolean busy() {
        if (CaptureService.active || SnapshotService.active) { screen.notice.show("หยุดรอบเดิมก่อน"); return true; }
        if (prefs().getBoolean("running", false)) { screen.notice.show("หยุดการแปลเสียงก่อน"); return true; }
        return false;
    }

    /** Asks for screen sharing once; SnapshotService takes one frame and sends it back here. */
    private void askFrame() {
        if (busy()) return;
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        if (m == null) { status.setText("อุปกรณ์ไม่รองรับการจับหน้าจอ"); return; }
        try { startActivityForResult(m.createScreenCaptureIntent(), REQUEST_FRAME); }
        catch (RuntimeException e) { status.setText("เปิดหน้าขอสิทธิ์ไม่ได้"); }
    }

    private void startCapture() {
        if (CaptureService.active && onVideo) {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.PLACE));
            moveTaskToBack(true);
            return;
        }
        if (busy()) return;
        if (onVideo && !Settings.canDrawOverlays(this)) {
            screen.notice.show("อนุญาตแสดงทับแอปอื่นก่อน เพื่อวางกรอบบนวิดีโอ");
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException ignored) { }
            return;
        }
        loadedProfile = name();
        if (!onVideo) save(false);
        profiles.select(loadedProfile);
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        if (m == null) { status.setText("อุปกรณ์ไม่รองรับการจับหน้าจอ"); return; }
        try { startActivityForResult(m.createScreenCaptureIntent(), REQUEST); }
        catch (RuntimeException e) { status.setText("เปิดหน้าขอสิทธิ์ไม่ได้"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_FRAME) {
            if (result != RESULT_OK || data == null) { status.setText("ไม่ได้รับสิทธิ์จับภาพ"); return; }
            Intent f = new Intent(this, SnapshotService.class).setAction(SnapshotService.START)
                    .putExtra(SnapshotService.CONSENT, data).putExtra(SnapshotService.RESULT, result)
                    .putExtra(SnapshotService.TARGET, SnapshotService.TARGET_ROI);
            try {
                startForegroundService(f);
                screen.notice.show(Settings.canDrawOverlays(this)
                        ? "เปิดวิดีโอที่มีซับ แล้วกดปุ่มจับภาพที่ลอยอยู่" : "จะจับภาพใน 5 วินาที เปิดวิดีโอที่มีซับได้เลย");
                main.postDelayed(() -> moveTaskToBack(true), 900);
            } catch (RuntimeException e) { status.setText("เริ่มจับภาพไม่ได้ " + e.getClass().getSimpleName()); }
            return;
        }
        if (request != REQUEST) return;
        if (result != RESULT_OK || data == null) { status.setText("ไม่ได้รับสิทธิ์จับภาพ"); return; }
        Intent i = new Intent(this, CaptureService.class).setAction(CaptureService.START)
                .putExtra(CaptureService.CONSENT, data).putExtra(CaptureService.RESULT, result)
                .putExtra(CaptureService.EXTRA_PLACE_ON_SCREEN, onVideo);
        try { startForegroundService(i); }
        catch (RuntimeException e) { status.setText("เริ่มจับภาพไม่ได้ " + e.getClass().getSimpleName()); return; }
        if (openUrl != null) {
            String url = openUrl;
            openUrl = null;
            main.postDelayed(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                catch (RuntimeException e) { status.setText("เปิดวิดีโอไม่ได้ ไปที่ YouTube เองได้เลย"); }
            }, 600);
        } else if (onVideo) {
            main.postDelayed(() -> moveTaskToBack(true), 500);
        }
    }

    private void useBackground(Intent intent) {
        if (intent == null) return;
        String note = intent.getStringExtra(EXTRA_BACKGROUND_NOTE);
        if (note != null) { status.setText(note); intent.removeExtra(EXTRA_BACKGROUND_NOTE); }
        String path = intent.getStringExtra(EXTRA_BACKGROUND);
        if (path == null) return;
        intent.removeExtra(EXTRA_BACKGROUND);
        java.io.File file = new java.io.File(path);
        if (!file.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) return;
        android.graphics.Bitmap next = null;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            next = android.graphics.BitmapFactory.decodeFile(path, o);
        } catch (OutOfMemoryError ignored) { }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        if (next == null) { status.setText("เปิดภาพหน้าจอไม่ได้"); return; }
        if (background != null) background.recycle();
        background = next;
        setMode(false);
        boolean wide = next.getWidth() > next.getHeight();
        if (wide != loadedLandscape) { save(false); loadedLandscape = wide; }
        load();
        status.setText("วางกรอบบนภาพจริงได้เลย ภาพนี้อยู่ในหน่วยความจำเท่านั้น");
    }

    /** The plan of the screen: a real frame when there is one, boxes on top. Drag draws the selected box. */
    private final class RoiView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int x0, y0;
        private float ox, oy, w, h;

        RoiView() { super(CaptureActivity.this); }

        private void bounds() {
            float aspect = background != null && (background.getWidth() > background.getHeight()) == loadedLandscape
                    ? background.getWidth() / (float) background.getHeight()
                    : (loadedLandscape ? 16f / 9f : 9f / 16f);
            float pad = dp(12);
            w = Math.min(getWidth() - pad * 2, (getHeight() - pad * 2) * aspect);
            h = w / aspect;
            ox = (getWidth() - w) / 2;
            oy = (getHeight() - h) / 2;
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            bounds();
            if (w <= 0 || h <= 0) return;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff0c0b09);
            float r = dp(8);
            c.drawRoundRect(ox, oy, ox + w, oy + h, r, r, paint);
            if (background != null && (background.getWidth() > background.getHeight()) == loadedLandscape) {
                c.drawBitmap(background, null, new android.graphics.RectF(ox, oy, ox + w, oy + h), paint);
            }
            float stroke = dp(3);
            for (int i = 0; i < regions.size(); i++) {
                CaptureRegion g = regions.get(i);
                boolean sel = i == selected;
                float l = ox + g.left * w / 1000, t = oy + g.top * h / 1000, rr = ox + g.right * w / 1000, b = oy + g.bottom * h / 1000;
                if (sel) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Glass.alpha(Glass.ACCENT, 0x30));
                    c.drawRect(l, t, rr, b, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(sel ? stroke : stroke * 0.6f);
                paint.setColor(sel ? Glass.ACCENT : 0xccece5d8);
                c.drawRect(l, t, rr, b, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private int norm(float x, float origin, float size) {
            return Math.max(0, Math.min(1000, Math.round((x - origin) * 1000 / size)));
        }

        private boolean drawing, held;
        private float downX, downY;
        private final Runnable hold = () -> {
            // Held still long enough: from now on the finger draws and the page stops scrolling.
            held = true;
            drawing = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        };

        /**
         * A quick swipe scrolls the page as usual. Touch and hold for a moment, then drag, to draw the box.
         * Without this the plan would swallow every swipe that starts on it.
         */
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (lockedOn || regions.isEmpty()) return false;
            bounds();
            if (w <= 0 || h <= 0) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                x0 = norm(downX, ox, w);
                y0 = norm(downY, oy, h);
                drawing = false;
                held = false;
                postDelayed(hold, 220);
                return true;
            }
            if (a == MotionEvent.ACTION_MOVE) {
                if (!drawing) {
                    if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(8)) removeCallbacks(hold);
                    return true;
                }
                draw(e, false);
                return true;
            }
            if (a == MotionEvent.ACTION_UP) {
                removeCallbacks(hold);
                if (drawing) draw(e, true);
                else performClick();
                drawing = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) {
                removeCallbacks(hold);
                drawing = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            return false;
        }

        private void draw(MotionEvent e, boolean end) {
            int x = norm(e.getX(), ox, w), y = norm(e.getY(), oy, h);
            int l = Math.min(x0, x), r = Math.max(x0, x), t = Math.min(y0, y), b = Math.max(y0, y);
            if (r - l >= 20 && b - t >= 20) { regions.set(selected, new CaptureRegion(l, t, r, b)); update(); }
        }

        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
