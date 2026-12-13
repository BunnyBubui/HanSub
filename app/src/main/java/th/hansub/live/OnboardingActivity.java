package th.hansub.live;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

/**
 * First-run guide, one thing per page: what HanSub does, why it asks to share the screen, drawing over other
 * apps, notifications, and the Chinese and Thai language packs. Every page can be skipped; skipping never
 * leaves the app stuck, it only means the item is asked for again when it is needed.
 */
public class OnboardingActivity extends Activity {
    public static final String DONE = "onboarded";
    private static final int REQUEST_NOTIFY = 501;
    private static final int STEPS = 5;

    private Ui.Screen screen;
    private LinearLayout page;
    private Glass.Btn next, skip;
    private int step;
    private TextView stepStatus;
    private boolean downloading;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, null, null, false);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        screen.add(page, 8);
        skip = Ui.secondary(this, "ข้าม");
        skip.setOnClickListener(v -> finishGuide());
        next = Ui.primary(this, "ถัดไป");
        next.setOnClickListener(v -> {
            if (step + 1 >= STEPS) finishGuide();
            else show(step + 1);
        });
        screen.actions(skip, next);
        step = state == null ? 0 : state.getInt("step", 0);
        show(step);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", step);
    }

    private TextView title(String s) {
        TextView t = Glass.text(this, s, 26, Glass.TEXT, true);
        Ui.heading(t);
        return t;
    }

    private void add(android.view.View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Glass.dp(this, top);
        page.addView(v, p);
    }

    private void show(int s) {
        step = s;
        page.removeAllViews();
        stepStatus = null;
        TextView count = Glass.text(this, "ขั้นที่ " + (s + 1) + " จาก " + STEPS, 13, Glass.ACCENT_INK, false);
        add(count, 0);
        switch (s) {
            case 0: {
                LogoView logo = new LogoView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Glass.dp(this, 72), Glass.dp(this, 72));
                lp.topMargin = Glass.dp(this, 16);
                page.addView(logo, lp);
                add(title("แปลจีนเป็นไทยบนหน้าจอ"), 16);
                add(Glass.text(this, "HanSub อ่านข้อความและซับบนหน้าจอ แปลในเครื่อง แล้ววางคำแปลไว้ตรงที่ข้อความอยู่ "
                        + "ใช้ได้กับวิดีโอ เว็บ การ์ตูน แชต และรูปภาพ", 16, Glass.TEXT2, false), 10);
                add(demo(), 18);
                break;
            }
            case 1:
                add(title("แชร์หน้าจอ ทีละครั้ง"), 12);
                add(Glass.text(this, "การอ่านข้อความในแอปอื่นต้องใช้การแชร์หน้าจอของ Android ระบบจะถามคุณทุกครั้งที่เริ่ม "
                        + "ภาพอยู่ในหน่วยความจำเท่านั้น ไม่บันทึก ไม่ส่งออกจากเครื่อง หยุดได้จากแถบลอยหรือแถบแจ้งเตือน "
                        + "แอปที่ห้ามจับภาพ เช่น แอปธนาคาร จะไม่ถูกอ่าน", 16, Glass.TEXT2, false), 10);
                break;
            case 2: {
                add(title("แสดงทับแอปอื่น"), 12);
                add(Glass.text(this, "ใช้วางคำแปลและแถบควบคุมเหนือแอปที่คุณดูอยู่ แตะผ่านคำแปลไปยังแอปด้านล่างได้ตามปกติ "
                        + "ถ้าไม่อนุญาต ยังแปลภาพหน้าจอครั้งเดียวและแปลข้อความในแอปนี้ได้", 16, Glass.TEXT2, false), 10);
                stepStatus = Glass.text(this, "", 15, Glass.TEXT, true);
                add(stepStatus, 14);
                Glass.Btn grant = Ui.primary(this, "เปิดหน้าอนุญาต");
                grant.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } catch (RuntimeException e) {
                        screen.notice.show("ไปที่ตั้งค่า เลือกแอป HanSub แล้วเปิดแสดงทับแอปอื่น");
                    }
                });
                add(grant, 12);
                break;
            }
            case 3: {
                add(title("การแจ้งเตือน"), 12);
                add(Glass.text(this, "ไม่บังคับ แต่ช่วยให้มีปุ่มพักและหยุดในแถบแจ้งเตือน และรู้ว่า HanSub ทำงานอยู่", 16, Glass.TEXT2, false), 10);
                stepStatus = Glass.text(this, "", 15, Glass.TEXT, true);
                add(stepStatus, 14);
                if (Build.VERSION.SDK_INT >= 33) {
                    Glass.Btn grant = Ui.primary(this, "อนุญาตการแจ้งเตือน");
                    grant.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY));
                    add(grant, 12);
                }
                break;
            }
            default: {
                add(title("ชุดภาษาสำหรับแปลออฟไลน์"), 12);
                add(Glass.text(this, "โหลดชุดภาษาจีนและไทยครั้งเดียว ประมาณ 30 MB ต่อภาษา หลังจากนั้นแปลได้แม้ไม่มีเน็ต "
                        + "โมเดลถอดเสียงและตัวแปลละเอียดโหลดเพิ่มได้ในแท็บโมเดล", 16, Glass.TEXT2, false), 10);
                stepStatus = Glass.text(this, "", 15, Glass.TEXT, true);
                add(stepStatus, 14);
                Glass.Btn get = Ui.primary(this, "โหลดจีนและไทย");
                get.setOnClickListener(v -> download());
                add(get, 12);
                break;
            }
        }
        boolean last = step + 1 >= STEPS;
        next.setText(last ? "เริ่มใช้งาน" : "ถัดไป");
        skip.setText(last ? "ไปแท็บโมเดล" : "ข้าม");
        skip.setOnClickListener(v -> {
            finishGuide();
            if (last) Ui.tab(this, Ui.TAB_MODELS);
        });
        refreshStatus();
        Motion.rise(page, 0, Glass.dp(this, 14), 380);
    }

    /** The caption sample: small Chinese above large Thai, on black like real subtitles. */
    private LinearLayout demo() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setPadding(Glass.dp(this, 18), Glass.dp(this, 16), Glass.dp(this, 18), Glass.dp(this, 17));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff0a0b0d);
        bg.setCornerRadius(Glass.dp(this, 18));
        strip.setBackground(bg);
        strip.setGravity(Gravity.START);
        strip.addView(Glass.text(this, "师父，我们明天出发吧", 14, 0xffb4c8c5, false));
        strip.addView(Glass.text(this, "อาจารย์ พรุ่งนี้เราออกเดินทางกันเถอะ", 20, 0xffffffff, true));
        strip.setContentDescription("ตัวอย่างซับ จีนบรรทัดบน ไทยบรรทัดล่าง");
        return strip;
    }

    private void refreshStatus() {
        if (stepStatus == null) return;
        if (step == 2) {
            boolean ok = Settings.canDrawOverlays(this);
            stepStatus.setText(ok ? "อนุญาตแล้ว" : "ยังไม่ได้อนุญาต");
            stepStatus.setTextColor(ok ? Glass.GOOD : Glass.TEXT2);
        } else if (step == 3) {
            boolean ok = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            stepStatus.setText(ok ? "อนุญาตแล้ว" : "ยังไม่ได้อนุญาต");
            stepStatus.setTextColor(ok ? Glass.GOOD : Glass.TEXT2);
        } else if (step == 4 && !downloading) {
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class).addOnSuccessListener(found -> {
                boolean zh = false, th = false;
                for (TranslateRemoteModel m : found) {
                    zh |= TranslateLanguage.CHINESE.equals(m.getLanguage());
                    th |= TranslateLanguage.THAI.equals(m.getLanguage());
                }
                if (stepStatus != null && step == 4 && !downloading) {
                    stepStatus.setText(zh && th ? "พร้อมแล้ว" : "ยังไม่ได้โหลด");
                    stepStatus.setTextColor(zh && th ? Glass.GOOD : Glass.TEXT2);
                }
            });
        }
    }

    private void download() {
        if (downloading) return;
        downloading = true;
        stepStatus.setText("กำลังโหลด อาจใช้เวลาสักครู่");
        stepStatus.setTextColor(Glass.TEXT2);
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
        refreshStatus();
    }

    @Override public void onBackPressed() {
        if (step > 0) show(step - 1);
        else finishGuide();
    }

    @Override protected void onDestroy() {
        screen.notice.cancel();
        super.onDestroy();
    }
}
