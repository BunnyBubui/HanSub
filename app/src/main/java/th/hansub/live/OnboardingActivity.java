package th.hansub.live;

import android.Manifest;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import th.hansub.live.motion.BubbleChoreography;
import th.hansub.live.motion.MotionSpec;
import th.hansub.live.studio.OverlayProfiles;

/**
 * First-run guide in four pages: Welcome, Screen and OCR, Subtitles and customising, Ready. Moving bubbles above
 * the text travel and morph between pages (the same bubble keeps its identity) and drift slowly while a page rests.
 * Swiping, Next, Back and Skip all drive one page position, so they never disagree. The Ready page shows real
 * status (drawing over apps, notifications, language packs) with buttons to fix each. Everything can be skipped;
 * skipping never leaves the app stuck, items are asked for again when needed.
 */
public class OnboardingActivity extends Activity {
    public static final String DONE = "onboarded";
    /** Opened again from Settings: same guide, no first-run side effects beyond marking it seen. */
    public static final String EXTRA_REPLAY = "replay";
    private static final int REQUEST_NOTIFY = 501;
    private static final int PAGES = 4;

    private static final String[] TEXTS = {"你好", "สวัสดี", "中", "ไทย", "文字", "อ่านข้อความบนจอ", "OCR", "แปล",
            "师父，出发吧", "อาจารย์ ไปกันเถอะ", "Aa", "ปรับได้", "พร้อมแล้ว"};

    private Ui.Screen screen;
    private MotionSpec motion;
    private BubbleStage stage;
    private Dots dots;
    private FrameLayout textHost;
    private final View[] pages = new View[PAGES];
    private int shown = -1;
    private float pos;
    private int target;
    private ValueAnimator settle;
    private Glass.Btn next, back;
    private TextView skip;
    private Ui.Row overlayRow, notifyRow, packRow;
    private boolean downloading;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        motion = Motion.spec(this);
        screen = new Ui.Screen(this, null, null, false);

        skip = Glass.text(this, "ข้าม", 15, Glass.ACCENT_INK, true);
        skip.setPadding(Glass.dp(this, 14), Glass.dp(this, 10), Glass.dp(this, 14), Glass.dp(this, 10));
        skip.setContentDescription("ข้ามบทแนะนำ");
        skip.setOnClickListener(v -> finishGuide());
        Motion.touchable(skip);
        screen.trailing.addView(skip);

        stage = new BubbleStage(this, choreography(), TEXTS);
        boolean land = Ui.landscape(this);
        Swipe swipe = new Swipe(this);
        swipe.setOrientation(LinearLayout.VERTICAL);
        swipe.addView(stage, new LinearLayout.LayoutParams(-1, Glass.dp(this, land ? 170 : 250)));
        dots = new Dots(this);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, Glass.dp(this, 20));
        dp.topMargin = Glass.dp(this, 10);
        swipe.addView(dots, dp);
        textHost = new FrameLayout(this);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Glass.dp(this, 18);
        swipe.addView(textHost, tp);
        screen.add(swipe, 4);

        back = Ui.secondary(this, "ย้อนกลับ");
        back.setOnClickListener(v -> go(target - 1));
        next = Ui.primary(this, "ถัดไป");
        next.setOnClickListener(v -> {
            if (target + 1 >= PAGES) finishGuide();
            else go(target + 1);
        });
        screen.actions(back, next);

        target = state == null ? 0 : Math.max(0, Math.min(PAGES - 1, state.getInt("step", 0)));
        pos = target;
        applyMotion();
        render(true);
    }

    private void applyMotion() {
        motion = Motion.spec(this);
        stage.setMotion(motion, getSharedPreferences("hansub", MODE_PRIVATE).getBoolean(OverlayProfiles.MOTION_ONBOARDING, true));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", target);
    }

    // ---- the bubble storyboard ------------------------------------------------------------------------------

    private static BubbleChoreography choreography() {
        int g = BubbleStage.GLASS, a = BubbleStage.ACCENT, f = BubbleStage.FRAME, s = BubbleStage.SOFT;
        BubbleChoreography.Key[][] k = {
                // Welcome: the language pair, with two small chips around them.
                {key(0.32f, 0.40f, 0.30f, 0.24f, 1f, 0, g), key(0.66f, 0.62f, 0.40f, 0.26f, 1f, 1, a),
                        key(0.16f, 0.80f, 0.12f, 0.15f, 0.7f, 2, s), key(0.84f, 0.20f, 0.16f, 0.15f, 0.7f, 3, s)},
                // Screen and OCR: a frame around detected text, the translation right under it.
                {key(0.40f, 0.30f, 0.40f, 0.22f, 1f, 4, f), key(0.54f, 0.60f, 0.62f, 0.22f, 1f, 5, a),
                        key(0.84f, 0.16f, 0.16f, 0.15f, 0.8f, 6, s), key(0.16f, 0.84f, 0.14f, 0.15f, 0.7f, 7, s)},
                // Subtitles and customising: a two-line subtitle low on the screen, tools above.
                {key(0.50f, 0.62f, 0.56f, 0.18f, 1f, 8, g), key(0.50f, 0.84f, 0.70f, 0.20f, 1f, 9, a),
                        key(0.20f, 0.22f, 0.14f, 0.18f, 0.9f, 10, s), key(0.74f, 0.22f, 0.26f, 0.17f, 0.9f, 11, s)},
                // Ready: the bubbles gather around one accent pill.
                {key(0.24f, 0.22f, 0.18f, 0.16f, 0.55f, 0, g), key(0.50f, 0.50f, 0.46f, 0.28f, 1f, 12, a),
                        key(0.80f, 0.76f, 0.14f, 0.15f, 0.55f, 2, s), key(0.22f, 0.78f, 0.16f, 0.15f, 0.55f, 3, s)}};
        BubbleChoreography.Key[] swap = {key(0.64f, 0.40f, 0.30f, 0.24f, 1f, 0, g), key(0.36f, 0.62f, 0.40f, 0.26f, 1f, 1, a), null, null};
        return new BubbleChoreography(k, swap);
    }

    private static BubbleChoreography.Key key(float x, float y, float w, float h, float alpha, int text, int role) {
        return new BubbleChoreography.Key(x, y, w, h, alpha, text, role);
    }

    // ---- page position: one state for swipe, buttons and back -------------------------------------------------

    private void go(int page) {
        page = Math.max(0, Math.min(PAGES - 1, page));
        animateTo(page, 0f);
    }

    private void animateTo(int page, float velocity) {
        target = page;
        if (settle != null) settle.cancel();
        long ms = motion.duration(MotionSpec.NAV + 80);
        if (ms <= 0 || pos == page) {
            setPos(page);
            render(false);
            return;
        }
        float from = pos;
        settle = ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(ms);
        settle.setInterpolator(Motion.SOFT);
        settle.addUpdateListener(an -> setPos(from + (page - from) * (float) an.getAnimatedValue()));
        settle.start();
        render(false);
    }

    private void setPos(float p) {
        pos = p;
        stage.setPage(p);
        dots.invalidate();
        int near = Math.round(p);
        if (near != shown) showText(near);
        View v = pages[near];
        if (v != null) {
            float off = p - near;
            float k = Math.min(1f, Math.abs(off) * 2f);
            v.setAlpha(1f - 0.85f * k);
            v.setTranslationX(-off * Glass.dp(this, 48) * motion.amplitude());
        }
    }

    private void render(boolean first) {
        boolean last = target + 1 >= PAGES;
        next.setText(last ? "เริ่มใช้งาน" : "ถัดไป");
        back.setEnabled(target > 0);
        back.setAlpha(target > 0 ? 1f : 0.45f);
        skip.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        stage.setContentDescription(describe(target));
        if (first) setPos(pos);
        refreshStatus();
    }

    private void showText(int page) {
        if (shown >= 0 && pages[shown] != null) pages[shown].setVisibility(View.GONE);
        shown = page;
        if (pages[page] == null) {
            pages[page] = buildPage(page);
            textHost.addView(pages[page], new FrameLayout.LayoutParams(-1, -2));
        }
        pages[page].setVisibility(View.VISIBLE);
        pages[page].announceForAccessibility("หน้า " + (page + 1) + " จาก " + PAGES);
        refreshStatus();
    }

    private static String describe(int page) {
        switch (page) {
            case 0: return "ภาพประกอบ ฟองภาษาจีนและภาษาไทย";
            case 1: return "ภาพประกอบ กรอบข้อความจีนกับคำแปลไทยด้านล่าง";
            case 2: return "ภาพประกอบ ซับสองบรรทัดกับเครื่องมือปรับแต่ง";
            default: return "ภาพประกอบ พร้อมใช้งาน";
        }
    }

    // ---- page content -----------------------------------------------------------------------------------------

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private void line(LinearLayout col, View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Glass.dp(this, top);
        col.addView(v, p);
    }

    private TextView title(String s) {
        TextView t = Glass.text(this, s, 28, Glass.TEXT, true);
        Ui.heading(t);
        return t;
    }

    private TextView body(String s) { return Glass.text(this, s, 16, Glass.TEXT2, false); }

    private View buildPage(int page) {
        LinearLayout col = column();
        switch (page) {
            case 0:
                line(col, title("แปลจีนเป็นไทย ตรงที่คุณดูอยู่"), 0);
                line(col, body("HanSub อ่านข้อความและซับบนหน้าจอ หรือฟังเสียง แล้วแปลเป็นไทยในเครื่อง "
                        + "ใช้ได้กับวิดีโอ เว็บ การ์ตูน แชต และรูปภาพ"), 10);
                break;
            case 1:
                line(col, title("อ่านหน้าจอ แปลทับที่เดิม"), 0);
                line(col, body("การอ่านข้อความในแอปอื่นใช้การแชร์หน้าจอของ Android ระบบถามคุณทุกครั้งที่เริ่ม "
                        + "ภาพอยู่ในหน่วยความจำเท่านั้น ไม่บันทึก ไม่ส่งออกจากเครื่อง หยุดได้จากแถบลอยหรือแถบแจ้งเตือน "
                        + "แอปที่ห้ามจับภาพ เช่น แอปธนาคาร จะไม่ถูกอ่าน"), 10);
                line(col, body("คำแปลวางทับข้อความเดิม หรือเลือกเป็นกล่องข้างต้นฉบับหรือแผงรวมก็ได้ "
                        + "ทุกกล่องอยู่ในพื้นที่ปลอดภัยของจอ ไม่ทับแถบระบบหรือรอยบาก ทั้งแนวตั้งและแนวนอน"), 10);
                break;
            case 2: {
                line(col, title("ซับลอยที่ปรับได้ทุกอย่าง"), 0);
                line(col, body("ซับจากจอหรือจากเสียงลากย้ายได้ กดค้างเพื่อปรับขนาดบนจอจริง "
                        + "ตั้งตัวอักษร สี พื้นหลัง ตำแหน่ง และเลือกพรีเซ็ตได้ในหน้าปรับแต่งการแสดงผล"), 10);
                Glass.Btn open = Ui.secondary(this, "เปิดหน้าปรับแต่ง");
                open.setOnClickListener(v -> Ui.push(this, new Intent(this, OverlayStudioActivity.class)));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Glass.dp(this, 50));
                p.topMargin = Glass.dp(this, 16);
                col.addView(open, p);
                break;
            }
            default: {
                line(col, title("พร้อมเริ่มแล้ว"), 0);
                line(col, body("ตรวจรายการด้านล่าง แตะเพื่ออนุญาตหรือโหลด ข้ามได้ แล้วจะถามอีกครั้งเมื่อจำเป็น"), 10);
                Ui.Group g = new Ui.Group(this);
                overlayRow = g.row(IconView.WINDOW, "แสดงทับแอปอื่น", "วางคำแปลและแถบควบคุมเหนือแอปที่ดูอยู่");
                overlayRow.onTap(v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } catch (RuntimeException e) {
                        screen.notice.show("ไปที่ตั้งค่า เลือกแอป HanSub แล้วเปิดแสดงทับแอปอื่น");
                    }
                });
                notifyRow = g.row(IconView.BELL, "การแจ้งเตือน", "ไม่บังคับ มีปุ่มพักและหยุดในแถบแจ้งเตือน");
                notifyRow.onTap(v -> {
                    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY);
                });
                packRow = g.row(IconView.TRANSLATE, "ชุดภาษาจีนและไทย", "ประมาณ 30 MB ต่อภาษา โหลดครั้งเดียว แปลออฟไลน์ได้");
                packRow.onTap(v -> download());
                line(col, g, 16);
                TextView more = Glass.text(this, "โมเดลถอดเสียงและตัวแปลละเอียดโหลดเพิ่มได้ในแท็บโมเดล", 13, Glass.TEXT3, false);
                more.setPadding(Glass.dp(this, 16), 0, Glass.dp(this, 16), 0);
                line(col, more, 8);
                break;
            }
        }
        return col;
    }

    private void refreshStatus() {
        if (overlayRow == null) return;
        boolean overlay = Settings.canDrawOverlays(this);
        overlayRow.value(overlay ? "อนุญาตแล้ว" : "แตะเพื่ออนุญาต");
        boolean notify = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        notifyRow.value(notify ? "อนุญาตแล้ว" : "แตะเพื่ออนุญาต");
        if (downloading) {
            packRow.value("กำลังโหลด");
            return;
        }
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class).addOnSuccessListener(found -> {
            boolean zh = false, th = false;
            for (TranslateRemoteModel m : found) {
                zh |= TranslateLanguage.CHINESE.equals(m.getLanguage());
                th |= TranslateLanguage.THAI.equals(m.getLanguage());
            }
            if (!isDestroyed() && !downloading && packRow != null) packRow.value(zh && th ? "พร้อมแล้ว" : "แตะเพื่อโหลด");
        });
    }

    private void download() {
        if (downloading) return;
        downloading = true;
        packRow.value("กำลังโหลด");
        DownloadConditions.Builder b = new DownloadConditions.Builder();
        if (getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("wifi_only", false)) b.requireWifi();
        DownloadConditions c = b.build();
        RemoteModelManager mm = RemoteModelManager.getInstance();
        mm.download(new TranslateRemoteModel.Builder(TranslateLanguage.CHINESE).build(), c)
                .continueWithTask(t -> mm.download(new TranslateRemoteModel.Builder(TranslateLanguage.THAI).build(), c))
                .addOnCompleteListener(t -> {
                    downloading = false;
                    if (isDestroyed()) return;
                    if (!t.isSuccessful()) screen.notice.show("โหลดไม่สำเร็จ ตรวจอินเทอร์เน็ตแล้วลองใหม่");
                    refreshStatus();
                });
    }

    private void finishGuide() {
        getSharedPreferences("hansub", MODE_PRIVATE).edit().putBoolean(DONE, true).putBoolean("perm_prompted", true).apply();
        finish();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        refreshStatus();
    }

    @Override protected void onResume() {
        super.onResume();
        applyMotion();
        refreshStatus();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        stage.setWindowFocused(hasFocus);
    }

    @Override public void onBackPressed() {
        if (screen.handleBack()) return;
        if (target > 0) go(target - 1);
        else finishGuide();
    }

    @Override public void finish() {
        super.finish();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_REPLAY, false)) Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        if (settle != null) settle.cancel();
        screen.notice.cancel();
        super.onDestroy();
    }

    // ---- swipe ------------------------------------------------------------------------------------------------

    /** Takes horizontal drags from anywhere on the stage and text; vertical drags still scroll the page. */
    private final class Swipe extends LinearLayout {
        private final int slop;
        private float downX, downY, startPos;
        private boolean dragging;
        private VelocityTracker velocity;

        Swipe(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    dragging = false;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        begin(e);
                        return true;
                    }
                    return false;
                }
                default:
                    return false;
            }
        }

        private void begin(MotionEvent e) {
            dragging = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            if (settle != null) settle.cancel();
            startPos = pos;
            downX = e.getX();
            if (velocity != null) velocity.recycle();
            velocity = VelocityTracker.obtain();
            velocity.addMovement(e);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        if (Math.abs(e.getX() - downX) > slop) begin(e);
                        else return true;
                    }
                    velocity.addMovement(e);
                    float p = startPos - (e.getX() - downX) / Math.max(1, getWidth());
                    // Past the first or last page it resists instead of moving freely.
                    if (p < 0) p = p * 0.3f;
                    if (p > PAGES - 1) p = PAGES - 1 + (p - (PAGES - 1)) * 0.3f;
                    setPos(p);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (!dragging) return true;
                    dragging = false;
                    float v = 0f;
                    if (velocity != null) {
                        velocity.addMovement(e);
                        velocity.computeCurrentVelocity(1000);
                        v = -velocity.getXVelocity() / Math.max(1, getWidth());
                        velocity.recycle();
                        velocity = null;
                    }
                    animateTo(BubbleChoreography.settle(pos, v, PAGES), v);
                    return true;
                }
                default:
                    return true;
            }
        }
    }

    /** Page indicator: the current page is a wide pill; dots stretch and shrink continuously with the swipe. */
    private final class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Dots(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, dot = 7 * d, gap = 7 * d;
            float total = 0;
            for (int i = 0; i < PAGES; i++) total += dot * BubbleChoreography.dotWidth(i, pos) + (i > 0 ? gap : 0);
            float x = (getWidth() - total) / 2, y = getHeight() / 2f;
            for (int i = 0; i < PAGES; i++) {
                float w = dot * BubbleChoreography.dotWidth(i, pos);
                float on = Math.max(0f, 1f - Math.abs(pos - i));
                paint.setColor(Glass.mix(Glass.TEXT3, Glass.ACCENT, on));
                r.set(x, y - dot / 2, x + w, y + dot / 2);
                c.drawRoundRect(r, dot / 2, dot / 2, paint);
                x += w + gap;
            }
        }
    }
}
