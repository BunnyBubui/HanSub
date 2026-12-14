package th.hansub.live;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Locale;

import th.hansub.live.capture.CaptureService;
import th.hansub.live.geometry.OverlayGeometry;
import th.hansub.live.studio.OverlayProfile;
import th.hansub.live.studio.OverlayProfiles;
import th.hansub.live.studio.OverlayStyle;
import th.hansub.live.studio.OverlayTarget;
import th.hansub.live.studio.Presets;
import th.hansub.live.studio.StyleKeys;

/**
 * Overlay Studio: one place to customise every floating element (screen translations, screen subtitles, audio
 * subtitles, the floating bar and the edge glow). The preview at the top uses the real renderers. Changes are saved
 * a moment after each edit and running overlays pick them up at once (no need to stop a session). Undo steps back
 * through this visit's edits; Cancel restores what was there when the page opened.
 */
public class OverlayStudioActivity extends Activity {
    public static final String EXTRA_TARGET = "target";
    /** Opens a tab directly: "history" for the screen-subtitle history settings. */
    public static final String EXTRA_TAB = "tab";
    private static final int TAB_LAYOUT = 0, TAB_TEXT = 1, TAB_STYLE = 2, TAB_MOTION = 3, TAB_HISTORY = 4;
    private static final int[] SWATCHES = {0xffffffff, 0xfff2f5f4, 0xffffe14d, 0xff9fe3da, 0xff5cc8b8, 0xff75a9f8,
            0xffff8a7a, 0xffb9c2c0, 0xff5b6664, 0xff1c2628, 0xff101414, 0xff000000};

    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui.Screen screen;
    private StudioPreview preview;
    private LinearLayout presetRow, panel, targetRow;
    private HorizontalScrollView targetScroll;
    private Ui.Segmented tabs;
    private android.widget.FrameLayout tabsHost;
    private int[] tabIds = {TAB_LAYOUT, TAB_TEXT, TAB_STYLE, TAB_MOTION};
    private OverlayTarget target;
    private OverlayProfile profile, entry;
    private boolean landscape;
    private int tab;
    private final ArrayDeque<OverlayProfile> undo = new ArrayDeque<>();
    private final Runnable saveSoon = () -> OverlayProfiles.save(this, profile);

    private SharedPreferences hansub() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        target = OverlayTarget.parse(getIntent() == null ? null : getIntent().getStringExtra(EXTRA_TARGET), OverlayTarget.SUBTITLE_OCR);
        if (getIntent() != null && "history".equals(getIntent().getStringExtra(EXTRA_TAB))) tab = TAB_HISTORY;
        int[] d = th.hansub.live.overlay.Viewports.displaySize(this);
        landscape = d[0] > d[1];
        screen = new Ui.Screen(this, "ปรับแต่งการแสดงผล", "ซับ คำแปลบนจอ แถบควบคุม และการเคลื่อนไหว", true);
        build();
        load(target);
        if (state == null) screen.reveal();
    }

    private int dp(float v) { return Glass.dp(this, v); }

    private void build() {
        HorizontalScrollView targetScroll = new HorizontalScrollView(this);
        targetScroll.setHorizontalScrollBarEnabled(false);
        // More targets than fit: fade the edge so the cut-off chip reads as "scroll for more", not as a glitch.
        targetScroll.setHorizontalFadingEdgeEnabled(true);
        targetScroll.setFadingEdgeLength(dp(28));
        this.targetScroll = targetScroll;
        targetRow = new LinearLayout(this);
        for (OverlayTarget t : OverlayTarget.values()) {
            TextView chip = chip(t.label, false);
            chip.setOnClickListener(v -> {
                flush();
                load(t);
            });
            chip.setTag(t);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(40));
            p.rightMargin = dp(8);
            targetRow.addView(chip, p);
        }
        targetScroll.addView(targetRow);
        screen.add(targetScroll, 4);

        preview = new StudioPreview(this, (g, land) -> change(profile.withGeometry(land, g)));
        GradientDrawable frame = new GradientDrawable();
        frame.setCornerRadius(dp(18));
        frame.setColor(0xff0b0e10);
        preview.setBackground(frame);
        preview.setClipToOutline(true);
        screen.add(preview, 12);

        LinearLayout orient = new LinearLayout(this);
        orient.setGravity(Gravity.CENTER_VERTICAL);
        TextView hint = Glass.text(this, "ลากกล่องในตัวอย่างเพื่อย้าย แต่ละแนวจอจำแยกกัน", 12, Glass.TEXT3, false);
        orient.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Segmented o = new Ui.Segmented(this, new String[]{"แนวตั้ง", "แนวนอน"}, landscape ? 1 : 0);
        o.onPick(i -> {
            landscape = i == 1;
            preview.setProfile(profile, landscape);
            render();
        });
        orient.addView(o, new LinearLayout.LayoutParams(dp(170), dp(40)));
        screen.add(orient, 8);

        screen.section("พรีเซ็ต");
        HorizontalScrollView ps = new HorizontalScrollView(this);
        ps.setHorizontalScrollBarEnabled(false);
        presetRow = new LinearLayout(this);
        ps.addView(presetRow);
        screen.add(ps, 6);

        tabsHost = new android.widget.FrameLayout(this);
        screen.add(tabsHost, 18);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        screen.add(panel, 10);

        Glass.Btn cancel = Ui.secondary(this, "ยกเลิก");
        cancel.setOnClickListener(v -> {
            main.removeCallbacks(saveSoon);
            OverlayProfiles.save(this, entry);
            finish();
        });
        Glass.Btn back = Ui.secondary(this, "ย้อน");
        back.setOnClickListener(v -> {
            if (undo.isEmpty()) {
                screen.notice.show("ไม่มีการแก้ให้ย้อน");
                return;
            }
            profile = undo.pop();
            applyNow();
        });
        Glass.Btn done = Ui.primary(this, "เสร็จ");
        done.setOnClickListener(v -> {
            flush();
            finish();
        });
        screen.actions(cancel, back, done);
    }

    private void load(OverlayTarget t) {
        target = t;
        profile = OverlayProfiles.load(this, t);
        entry = profile;
        undo.clear();
        for (int i = 0; i < targetRow.getChildCount(); i++) {
            TextView c = (TextView) targetRow.getChildAt(i);
            styleChip(c, c.getTag() == t);
            c.setSelected(c.getTag() == t);
            if (c.getTag() == t) targetScroll.post(() -> targetScroll.smoothScrollTo(Math.max(0, c.getLeft() - dp(24)), 0));
        }
        preview.setProfile(profile, landscape);
        renderPresets();
        buildTabs();
        render();
    }

    /** Tabs for this target; screen subtitles get a History tab. Keeps the open tab when the new target has it. */
    private void buildTabs() {
        boolean history = target == OverlayTarget.SUBTITLE_OCR;
        tabIds = history ? new int[]{TAB_LAYOUT, TAB_TEXT, TAB_STYLE, TAB_HISTORY, TAB_MOTION} : new int[]{TAB_LAYOUT, TAB_TEXT, TAB_STYLE, TAB_MOTION};
        String[] names = new String[tabIds.length];
        int at = 0;
        for (int i = 0; i < tabIds.length; i++) {
            names[i] = tabName(tabIds[i]);
            if (tabIds[i] == tab) at = i;
        }
        tab = tabIds[at];
        tabs = new Ui.Segmented(this, names, at);
        tabs.onPick(i -> {
            tab = tabIds[i];
            render();
            Motion.rise(panel, 0, dp(8), th.hansub.live.motion.MotionSpec.STATE);
        });
        tabsHost.removeAllViews();
        tabsHost.addView(Ui.scrolling(tabs, dp(44)), new android.widget.FrameLayout.LayoutParams(-1, dp(44)));
    }

    private static String tabName(int id) {
        switch (id) {
            case TAB_TEXT: return "ตัวอักษร";
            case TAB_STYLE: return "พื้นผิว";
            case TAB_MOTION: return "การเคลื่อนไหว";
            case TAB_HISTORY: return "ประวัติ";
            default: return "ตำแหน่ง";
        }
    }

    /** Records an edit: undo point, preview at once, save after a short pause (debounced while sliding). */
    private void change(OverlayProfile next) {
        if (next.encode().equals(profile.encode())) return;
        undo.push(profile);
        while (undo.size() > 40) undo.removeLast();
        profile = next;
        applyNow();
    }

    private void applyNow() {
        preview.setProfile(profile, landscape);
        main.removeCallbacks(saveSoon);
        main.postDelayed(saveSoon, 250);
        if (tab == 0) refreshNumbers();
    }

    private void flush() {
        main.removeCallbacks(saveSoon);
        if (profile != null) OverlayProfiles.save(this, profile);
    }

    // ---- presets ----------------------------------------------------------------------------------------------

    private TextView chip(String label, boolean on) {
        TextView t = Glass.text(this, label, 14, Glass.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setMinWidth(dp(48));
        styleChip(t, on);
        Motion.touchable(t);
        return t;
    }

    private void styleChip(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(on ? Glass.ACCENT : Glass.FILL_STRONG);
        t.setBackground(g);
        t.setTextColor(on ? Glass.ON_ACCENT : Glass.TEXT);
    }

    private void renderPresets() {
        presetRow.removeAllViews();
        if (target == OverlayTarget.EDGE || target == OverlayTarget.CONTROLS) {
            presetRow.addView(Glass.text(this, "พรีเซ็ตใช้กับกล่องข้อความ", 13, Glass.TEXT3, false));
            return;
        }
        for (Presets.Preset p : Presets.builtIn()) addPreset(p.name, p.style, null);
        for (OverlayProfiles.UserPreset u : OverlayProfiles.userPresets(this)) addPreset(u.name, u.style, u);
        TextView add = chip("บันทึกเป็นพรีเซ็ต", false);
        add.setOnClickListener(v -> nameSheet("บันทึกพรีเซ็ต", "", name -> {
            if (!OverlayProfiles.savePreset(this, name, profile.style)) screen.notice.show("ตั้งชื่อก่อน หรือมีพรีเซ็ตครบ " + OverlayProfiles.MAX_PRESETS + " แบบแล้ว");
            renderPresets();
        }));
        presetRow.addView(add, new LinearLayout.LayoutParams(-2, dp(40)));
    }

    private void addPreset(String name, OverlayStyle style, OverlayProfiles.UserPreset user) {
        TextView c = chip(name, false);
        c.setOnClickListener(v -> {
            // Presets change the look; the box keeps its place, lines, display mode and interaction settings.
            OverlayStyle kept = Presets.defaults(target).merge(style);
            for (String k : new String[]{StyleKeys.DISPLAY, StyleKeys.MAX_LINES, StyleKeys.LOCKED, StyleKeys.TOUCH_THROUGH,
                    StyleKeys.HIDE_EMPTY, StyleKeys.HOLD, StyleKeys.SOURCE_FIRST}) {
                kept = kept.with(k, profile.style.num(k));
            }
            change(profile.withStyle(kept));
            render();
            screen.notice.show("ใช้ " + name);
        });
        if (user != null) {
            c.setOnLongClickListener(v -> {
                userPresetSheet(user);
                return true;
            });
            c.setContentDescription(name + " กดค้างเพื่อเปลี่ยนชื่อ ทำสำเนา หรือลบ");
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(40));
        p.rightMargin = dp(8);
        presetRow.addView(c, p);
    }

    private interface Named { void named(String name); }

    private void nameSheet(String title, String start, Named done) {
        Ui.Sheet sheet = new Ui.Sheet(screen, title);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(start);
        e.setHint("ชื่อพรีเซ็ต");
        e.setTextColor(Glass.TEXT);
        e.setHintTextColor(Glass.TEXT3);
        e.setBackground(Glass.panel(this, 12, Glass.PANEL));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        sheet.content.addView(e, new LinearLayout.LayoutParams(-1, -2));
        Glass.Btn ok = Ui.primary(this, "บันทึก");
        ok.setOnClickListener(v -> sheet.close(() -> done.named(e.getText().toString())));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, dp(52));
        op.topMargin = dp(14);
        sheet.content.addView(ok, op);
        sheet.open();
    }

    private void userPresetSheet(OverlayProfiles.UserPreset u) {
        Ui.Sheet sheet = new Ui.Sheet(screen, u.name);
        Ui.Group g = new Ui.Group(this);
        g.row(IconView.TEXT, "เปลี่ยนชื่อ", null).onTap(v -> sheet.close(() -> nameSheet("เปลี่ยนชื่อ", u.name, n -> {
            if (!OverlayProfiles.renamePreset(this, u.name, n)) screen.notice.show("ชื่อนี้ใช้ไม่ได้หรือซ้ำ");
            renderPresets();
        })));
        g.row(IconView.COPY, "ทำสำเนา", null).onTap(v -> sheet.close(() -> {
            String copy = OverlayProfiles.duplicatePreset(this, u.name);
            screen.notice.show(copy == null ? "ทำสำเนาไม่ได้" : "สร้าง " + copy);
            renderPresets();
        }));
        g.row(IconView.TRASH, "ลบ", null).onTap(v -> sheet.close(() -> {
            OverlayProfiles.deletePreset(this, u.name);
            renderPresets();
        }));
        sheet.content.addView(g, new LinearLayout.LayoutParams(-1, -2));
        sheet.open();
    }

    // ---- tabs -------------------------------------------------------------------------------------------------

    private TextView xField, yField, wField, hField;

    private void render() {
        panel.removeAllViews();
        xField = yField = wField = hField = null;
        switch (tab) {
            case TAB_LAYOUT: layoutTab(); break;
            case TAB_TEXT: textTab(); break;
            case TAB_STYLE: styleTab(); break;
            case TAB_HISTORY: historyTab(); break;
            default: motionTab(); break;
        }
    }

    private Ui.Group group() {
        Ui.Group g = new Ui.Group(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        panel.addView(g, p);
        return g;
    }

    private void note(String s) {
        TextView t = Glass.text(this, s, 12, Glass.TEXT3, false);
        t.setPadding(dp(16), dp(6), dp(16), 0);
        panel.addView(t);
    }

    private void layoutTab() {
        OverlayGeometry g = profile.geometry(landscape);
        boolean box = target != OverlayTarget.EDGE;
        boolean ocr = target == OverlayTarget.SCREEN_OCR;
        if (ocr) {
            Ui.Group mode = group();
            choiceRow(mode, StyleKeys.PLACEMENT, "รูปแบบการวางคำแปล");
            flagRow(mode, StyleKeys.HIGHLIGHT, "เน้นข้อความต้นฉบับ", "เส้นบางรอบข้อความที่แปล ใช้กับกล่องข้างต้นฉบับและแผงรวม");
            note("ตำแหน่งด้านล่างใช้กับแผงรวม แบบทับต้นฉบับและกล่องข้างต้นฉบับวางตามตำแหน่งข้อความจริงเสมอ ไม่ล้นพื้นที่ปลอดภัย");
        }
        if (!box) {
            note("เส้นขอบวาดรอบจอเสมอ ปรับความหนาและเปิดปิดได้ในแท็บพื้นผิว");
            return;
        }
        Ui.Group anchor = group();
        anchor.add(anchorGrid(g));
        Ui.Group pos = group();
        geoSlider(pos, "ตำแหน่ง X", g.x, v -> profile.geometry(landscape).withPosition(v, profile.geometry(landscape).y));
        geoSlider(pos, "ตำแหน่ง Y", g.y, v -> profile.geometry(landscape).withPosition(profile.geometry(landscape).x, v));
        if (target != OverlayTarget.CONTROLS) {
            geoSlider(pos, "ความกว้าง", g.width, v -> profile.geometry(landscape).withSize(v, profile.geometry(landscape).height));
            pos.toggle("ความสูงอัตโนมัติ", "สูงเท่าข้อความ ไม่เกินพื้นที่ปลอดภัย", g.autoHeight(), on -> {
                change(profile.withGeometry(landscape, profile.geometry(landscape).withSize(profile.geometry(landscape).width, on ? 0f : 0.2f)));
                main.post(this::render);
            });
            if (!g.autoHeight()) geoSlider(pos, "ความสูง", g.height, v -> profile.geometry(landscape).withSize(profile.geometry(landscape).width, v));
        }
        numberFields();
        Ui.Group more = group();
        intSlider(more, "ระยะห่างจากขอบ (dp)", g.marginDp, 4, 24, 1, v -> profile.geometry(landscape).withMargin(v));
        more.toggle("ดูดติดขอบและกึ่งกลาง", "ปล่อยใกล้ขอบแล้วชิดขอบเอง", g.snap, on ->
                change(profile.withGeometry(landscape, profile.geometry(landscape).withSnap(on))));
        if (target == OverlayTarget.SUBTITLE_OCR || target == OverlayTarget.AUDIO_SUBTITLE) {
            Ui.Group inter = group();
            flagRow(inter, StyleKeys.LOCKED, "ล็อกตำแหน่ง", "ลากไม่ได้ และแตะทะลุไปยังแอปด้านล่าง");
            flagRow(inter, StyleKeys.TOUCH_THROUGH, "แตะทะลุ", "ไม่กีดขวางแอปต้นทาง ซับจะโปร่งขึ้นเล็กน้อยตามข้อกำหนด Android");
            flagRow(inter, StyleKeys.HIDE_EMPTY, "ซ่อนเมื่อไม่มีข้อความ", null);
            flagRow(inter, StyleKeys.MINIMIZED, "ย่อเหลือปุ่มเล็ก", "แตะปุ่มเพื่อแสดงซับอีกครั้ง");
            choiceRow(inter, StyleKeys.DISPLAY, "แสดง");
            flagRow(inter, StyleKeys.SOURCE_FIRST, "ต้นฉบับอยู่บน", null);
            slider(inter, StyleKeys.MAX_LINES, "บรรทัดคำแปลสูงสุด", "");
            slider(inter, StyleKeys.HOLD, "ค้างซับไว้ (มิลลิวินาที)", "0 คือค้างจนกว่าจะมีซับใหม่");
            Ui.Group live = group();
            live.row(IconView.FRAME, "ทดสอบบนจอจริง", "เปิดโหมดแก้ไขบนซับที่กำลังแสดง ลากและปรับขนาดได้ทันที").chevron().onTap(v -> editLive());
            if (target == OverlayTarget.SUBTITLE_OCR) note("ถ้าซับลอยทับพื้นที่ตรวจจับ จะแสดงเฉพาะคำแปล เพื่อไม่ให้ OCR อ่านซับของตัวเองซ้ำ");
        }
        Ui.Group reset = group();
        reset.row(IconView.REFRESH, "กลับไปตำแหน่งเริ่มต้น", "เฉพาะแนวจอนี้").onTap(v -> {
            change(profile.withGeometry(landscape, target.defaultGeometry(landscape)));
            render();
        });
        reset.row(IconView.TRASH, "คืนค่าเริ่มต้นทั้งหมดของรายการนี้", "สไตล์และตำแหน่งทั้งสองแนว").onTap(v -> {
            change(OverlayProfile.defaults(target));
            render();
        });
    }

    private View anchorGrid(OverlayGeometry g) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(14));
        col.addView(Glass.text(this, "จุดยึด", 16, Glass.TEXT, false));
        String[] names = {"บนซ้าย", "บน", "บนขวา", "ซ้าย", "กลาง", "ขวา", "ล่างซ้าย", "ล่าง", "ล่างขวา"};
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 3; c++) {
                int a = r * 3 + c;
                TextView t = chip(names[a], a == g.anchor);
                t.setTextSize(13);
                t.setOnClickListener(v -> {
                    change(profile.withGeometry(landscape, profile.geometry(landscape).withAnchor(a)));
                    render();
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1f);
                p.setMargins(dp(3), dp(3), dp(3), dp(3));
                row.addView(t, p);
            }
            col.addView(row);
        }
        return col;
    }

    /** X, Y, width and height typed as numbers (percent of the safe area). */
    private void numberFields() {
        Ui.Group g = group();
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        xField = numField("X %");
        yField = numField("Y %");
        wField = numField("กว้าง %");
        hField = numField("สูง %");
        for (TextView f : new TextView[]{xField, yField, wField, hField}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1f);
            p.rightMargin = dp(6);
            row.addView(f, p);
        }
        Glass.Btn apply = Ui.pill(this, "ใช้", true);
        apply.setOnClickListener(v -> {
            OverlayGeometry cur = profile.geometry(landscape);
            float x = pct(xField, cur.x), y = pct(yField, cur.y), w = pct(wField, cur.width), h = pct(hField, cur.height);
            change(profile.withGeometry(landscape, cur.withPosition(x, y).withSize(target == OverlayTarget.CONTROLS ? cur.width : w, h)));
            render();
        });
        row.addView(apply, new LinearLayout.LayoutParams(-2, dp(44)));
        g.add(row);
        refreshNumbers();
    }

    private TextView numField(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setTextColor(Glass.TEXT);
        e.setHintTextColor(Glass.TEXT3);
        e.setTextSize(14);
        e.setSingleLine(true);
        e.setBackground(Glass.panel(this, 10, Glass.FILL_STRONG));
        e.setPadding(dp(8), 0, dp(8), 0);
        e.setContentDescription(hint);
        return e;
    }

    private static float pct(TextView f, float fallback) {
        try {
            return Float.parseFloat(f.getText().toString().trim()) / 100f;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void refreshNumbers() {
        if (xField == null) return;
        OverlayGeometry g = profile.geometry(landscape);
        xField.setText(String.format(Locale.US, "%.0f", g.x * 100));
        yField.setText(String.format(Locale.US, "%.0f", g.y * 100));
        wField.setText(String.format(Locale.US, "%.0f", g.width * 100));
        hField.setText(g.autoHeight() ? "" : String.format(Locale.US, "%.0f", g.height * 100));
    }

    private void textTab() {
        if (target == OverlayTarget.EDGE || target == OverlayTarget.CONTROLS) {
            note("รายการนี้ไม่มีข้อความให้ปรับ");
            return;
        }
        Ui.Group g = group();
        choiceRow(g, StyleKeys.FONT, "แบบอักษร");
        slider(g, StyleKeys.TEXT_SP, "ขนาดคำแปล (sp)", "");
        if (target != OverlayTarget.SCREEN_OCR) slider(g, StyleKeys.SOURCE_SP, "ขนาดต้นฉบับ (sp)", "");
        choiceRow(g, StyleKeys.WEIGHT, "น้ำหนัก");
        choiceRow(g, StyleKeys.ALIGN, "การจัดแนว");
        Ui.Group g2 = group();
        slider(g2, StyleKeys.LINE, "ระยะบรรทัด (เท่า)", "");
        slider(g2, StyleKeys.LETTER, "ระยะตัวอักษร (em)", "");
        slider(g2, StyleKeys.OUTLINE, "เส้นขอบตัวอักษร (dp)", "");
        flagRow(g2, StyleKeys.SHADOW, "เงาตัวอักษร", null);
        flagRow(g2, StyleKeys.AUTOFIT, "ย่อให้พอดีอัตโนมัติ", "ย่อได้ถึง 72% แล้วจึงเพิ่มบรรทัด ไม่ตัดข้อความทิ้ง");
        if (target == OverlayTarget.SCREEN_OCR) {
            choiceRow(group(), StyleKeys.DISPLAY, "แสดง");
            note("สองภาษาแสดงต้นฉบับตัวเล็กเหนือคำแปล เลือกต้นฉบับอย่างเดียวได้จากปุ่มรูปตาบนแถบลอย");
        }
    }

    private void styleTab() {
        if (target == OverlayTarget.EDGE) {
            Ui.Group g = group();
            flagRow(g, StyleKeys.GLOW_ON, "เส้นขอบจอระหว่างแปล", "สีแบรนด์ เคลื่อนไหวเบาๆ เฉพาะตอนกำลังแปล");
            slider(g, StyleKeys.GLOW_WIDTH, "ความหนา (dp)", "");
            return;
        }
        if (target == OverlayTarget.CONTROLS) {
            note("แถบควบคุมใช้สีของธีมแอปเพื่อให้อ่านง่ายเสมอ ปรับตำแหน่งได้ในแท็บตำแหน่ง");
            return;
        }
        Ui.Group s = group();
        choiceRow(s, StyleKeys.SURFACE, "พื้นผิว");
        colorRow(s, StyleKeys.TEXT_COLOR, "สีคำแปล");
        colorRow(s, StyleKeys.SOURCE_COLOR, "สีต้นฉบับ");
        colorRow(s, StyleKeys.BG_COLOR, "สีพื้นหลัง");
        slider(s, StyleKeys.BG_OPACITY, "ความทึบพื้นหลัง (%)", "");
        Ui.Group b = group();
        colorRow(b, StyleKeys.BORDER_COLOR, "สีเส้นขอบ");
        slider(b, StyleKeys.BORDER, "เส้นขอบ (dp)", "");
        slider(b, StyleKeys.RADIUS, "มุมโค้ง (dp)", "");
        slider(b, StyleKeys.PADDING, "ระยะในกล่อง (dp)", "");
        slider(b, StyleKeys.ELEVATION, "เงากล่อง", "");
    }

    // ---- subtitle history (screen subtitles) -------------------------------------------------------------------

    private void historyTab() {
        android.content.SharedPreferences h = hansub();
        boolean keep = th.hansub.live.subtitle.HistoryPrefs.keep(this);
        Ui.Group open = group();
        open.row(IconView.CLOCK, "เปิดประวัติซับ", "อ่านซับที่แปลแล้วและที่แปลย้อนหลังของรอบนี้").chevron()
                .onTap(v -> Ui.push(this, new Intent(this, th.hansub.live.subtitle.SubtitleHistoryActivity.class)));
        note("ระหว่างดูวิดีโอ แตะปุ่มนาฬิกาข้างซับ หรือ \"ประวัติ\" ในแถบแจ้งเตือน เพื่อเปิดแผงประวัติโดยไม่ต้องออกจากแอปที่ดูอยู่");

        Ui.Group g = group();
        g.toggle("เก็บประวัติระหว่างใช้งาน", "เก็บในหน่วยความจำเท่านั้น จนเริ่มรอบใหม่หรือกดล้าง", keep, on -> {
            h.edit().putBoolean(th.hansub.live.subtitle.HistoryPrefs.KEEP, on).apply();
            historyChanged();
            main.post(this::render);
        });
        g.toggle("เก็บข้อความไว้แปลเมื่อแปลไม่ทัน", th.hansub.live.subtitle.HistoryPrefs.catchUp(this)
                        ? "ซับที่อ่านได้แต่ยังไม่ได้แปลจะถูกแปลตามมา แม้มีซับใหม่"
                        : "แปลเฉพาะซับล่าสุด ซับเก่าที่ยังรอแปลจะถูกข้าม",
                th.hansub.live.subtitle.HistoryPrefs.catchUp(this), on -> {
                    h.edit().putBoolean(th.hansub.live.subtitle.HistoryPrefs.CATCH_UP, on).apply();
                    historyChanged();
                    main.post(this::render);
                });

        Ui.Group look = group();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(14));
        col.addView(Glass.text(this, "รูปแบบการแสดง", 15, Glass.TEXT, false));
        Ui.Segmented view = new Ui.Segmented(this, new String[]{"เฉพาะซับล่าสุด", "ล่าสุด + ก่อนหน้า", "แผงประวัติ"},
                keep ? th.hansub.live.subtitle.HistoryPrefs.view(this) : 0);
        view.onPick(i -> {
            if (!th.hansub.live.subtitle.HistoryPrefs.keep(this) && i != 0) {
                screen.notice.show("เปิด \"เก็บประวัติระหว่างใช้งาน\" ก่อน");
                view.select(0, true);
                return;
            }
            h.edit().putInt(th.hansub.live.subtitle.HistoryPrefs.VIEW, i).apply();
            historyChanged();
            main.post(this::render);
        });
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-1, dp(44));
        vp.topMargin = dp(10);
        col.addView(Ui.scrolling(view, dp(44)), vp);
        look.add(col);
        if (keep && th.hansub.live.subtitle.HistoryPrefs.view(this) == th.hansub.live.subtitle.HistoryPrefs.VIEW_PREVIOUS) {
            sliderView(look, "จำนวนซับก่อนหน้า", "แสดงเฉพาะบรรทัดที่แปลเสร็จแล้ว เล็กและจางกว่าซับปัจจุบัน",
                    th.hansub.live.subtitle.HistoryPrefs.previous(this), 1, 5, 1, v -> {
                        h.edit().putInt(th.hansub.live.subtitle.HistoryPrefs.PREVIOUS, Math.round(v)).apply();
                        historyChanged();
                    }, "%.0f");
        }
        if (keep) {
            look.toggle("แสดงต้นฉบับในประวัติ", null, th.hansub.live.subtitle.HistoryPrefs.showSource(this), on -> {
                h.edit().putBoolean(th.hansub.live.subtitle.HistoryPrefs.SOURCE, on).apply();
                historyChanged();
            });
            look.toggle("แสดงเวลา", "นับจากเริ่มจับภาพ ไม่ใช่เวลาของวิดีโอ", th.hansub.live.subtitle.HistoryPrefs.showTime(this), on -> {
                h.edit().putBoolean(th.hansub.live.subtitle.HistoryPrefs.TIME, on).apply();
                historyChanged();
            });

            Ui.Group size = group();
            LinearLayout cc = new LinearLayout(this);
            cc.setOrientation(LinearLayout.VERTICAL);
            cc.setPadding(dp(16), dp(12), dp(16), dp(14));
            cc.addView(Glass.text(this, "ขนาดประวัติ", 15, Glass.TEXT, false));
            int cap = th.hansub.live.subtitle.HistoryPrefs.cap(this);
            int capAt = cap == 100 ? 0 : cap == 500 ? 2 : 1;
            Ui.Segmented caps = new Ui.Segmented(this, new String[]{"100 บรรทัด", "300 บรรทัด", "500 บรรทัด"}, capAt);
            caps.onPick(i -> {
                h.edit().putInt(th.hansub.live.subtitle.HistoryPrefs.CAP, th.hansub.live.subtitle.HistoryPrefs.CAPS[i]).apply();
                historyChanged();
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(44));
            cp.topMargin = dp(10);
            cc.addView(Ui.scrolling(caps, dp(44)), cp);
            size.add(cc);
            size.toggle("ให้อ่านได้หลังหยุดแปล", "จนเริ่มรอบใหม่หรือกดล้าง ไม่บันทึกลงเครื่อง",
                    th.hansub.live.subtitle.HistoryPrefs.afterStop(this), on -> {
                        h.edit().putBoolean(th.hansub.live.subtitle.HistoryPrefs.AFTER_STOP, on).apply();
                        if (!on) th.hansub.live.subtitle.HistoryHub.forget();
                    });
            boolean saved = th.hansub.live.data.History.enabled(this);
            size.toggle("บันทึกประวัติข้ามการปิดแอป", saved
                    ? "บันทึกในพื้นที่ส่วนตัวของแอป เก็บ " + th.hansub.live.data.History.days(this) + " วัน ดูและลบได้ในหน้าประวัติการแปล"
                    : "ปิดอยู่ ซับจะหายเมื่อปิดแอป", saved, on -> {
                android.content.SharedPreferences ap = getSharedPreferences("hansub", MODE_PRIVATE);
                android.content.SharedPreferences.Editor e = ap.edit().putBoolean(th.hansub.live.data.History.ENABLED, on);
                if (on && !ap.contains(th.hansub.live.data.History.DAYS)) e.putInt(th.hansub.live.data.History.DAYS, 7);
                e.apply();
                main.post(this::render);
            });
            size.row(IconView.BOOK, "ประวัติการแปลที่บันทึกไว้", "ดู ตั้งระยะเก็บ และลบทั้งหมด").chevron()
                    .onTap(v -> Ui.push(this, new Intent(this, HistoryActivity.class)));
        }
        Ui.Group clear = group();
        clear.row(IconView.TRASH, "ล้างประวัติซับของรอบนี้", "ซับที่แสดงอยู่ยังทำงานต่อ").onTap(v -> {
            Ui.Sheet sheet = new Ui.Sheet(screen, "ล้างประวัติซับ?");
            sheet.content.addView(Glass.text(this, "รายการทั้งหมดของรอบนี้จะหายไป คำแปลที่มาช้าจะไม่สร้างรายการเก่ากลับมา", 15, Glass.TEXT2, false));
            Glass.Btn ok = Ui.primary(this, "ล้าง");
            ok.setOnClickListener(b -> sheet.close(() -> {
                th.hansub.live.subtitle.SubtitleSession s = th.hansub.live.subtitle.HistoryHub.session();
                if (s != null) s.clear();
                screen.notice.show("ล้างแล้ว");
            }));
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, dp(52));
            op.topMargin = dp(16);
            sheet.content.addView(ok, op);
            sheet.open();
        });
    }

    /** Tells the running service and the preview that history settings changed. */
    private void historyChanged() {
        OverlayProfiles.prefs(this).edit().putLong("history_changed", System.currentTimeMillis()).apply();
        preview.setProfile(profile, landscape);
    }

    private void motionTab() {
        Ui.Group g = group();
        String level = hansub().getString(OverlayProfiles.MOTION_LEVEL, "SIGNATURE");
        int at = "OFF".equals(level) ? 0 : "SUBTLE".equals(level) ? 1 : 2;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(14));
        col.addView(Glass.text(this, "ระดับการเคลื่อนไหว", 16, Glass.TEXT, false));
        Ui.Segmented seg = new Ui.Segmented(this, new String[]{"ปิด", "เบา", "เต็ม"}, at);
        seg.onPick(i -> {
            hansub().edit().putString(OverlayProfiles.MOTION_LEVEL, i == 0 ? "OFF" : i == 1 ? "SUBTLE" : "SIGNATURE").apply();
            OverlayProfiles.prefs(this).edit().putLong("motion_changed", System.currentTimeMillis()).apply();
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(44));
        sp.topMargin = dp(10);
        col.addView(Ui.scrolling(seg, dp(44)), sp);
        g.add(col);
        note("ถ้าปิดภาพเคลื่อนไหวในตั้งค่าของเครื่อง ทุกอย่างจะเปลี่ยนทันทีโดยไม่เคลื่อนไหว ไม่ว่าเลือกระดับใด");
        Ui.Group t = group();
        prefToggle(t, OverlayProfiles.MOTION_SUBTITLE, "เปลี่ยนซับแบบนุ่ม", "จางและเลื่อนขึ้นเล็กน้อย ไม่เล่นซ้ำเมื่อข้อความเดิม");
        prefToggle(t, OverlayProfiles.MOTION_BUBBLES, "แถบลอยขยายและดูดติดขอบแบบสปริง", null);
        prefToggle(t, OverlayProfiles.MOTION_ONBOARDING, "ฟองข้อความเคลื่อนไหวในบทแนะนำ", null);
        Ui.Group edge = group();
        OverlayProfile e = OverlayProfiles.load(this, OverlayTarget.EDGE);
        edge.toggle("เส้นขอบจอระหว่างแปล", "แยกเปิดปิดจากการเคลื่อนไหวอื่น", e.style.flag(StyleKeys.GLOW_ON), on ->
                OverlayProfiles.save(this, e.withStyle(e.style.with(StyleKeys.GLOW_ON, on))));
        Ui.Group intro = group();
        intro.row(IconView.PLAY, "ดูบทแนะนำอีกครั้ง", null).chevron().onTap(v -> Ui.push(this, new Intent(this, OnboardingActivity.class)));
    }

    private void prefToggle(Ui.Group g, String key, String title, String sub) {
        g.toggle(title, sub, hansub().getBoolean(key, true), on -> {
            hansub().edit().putBoolean(key, on).apply();
            OverlayProfiles.prefs(this).edit().putLong("motion_changed", System.currentTimeMillis()).apply();
        });
    }

    // ---- control builders (all driven by the StyleKeys table) -------------------------------------------------

    private interface GeoSet { OverlayGeometry at(float v); }

    private interface IntGeoSet { OverlayGeometry at(int v); }

    private void geoSlider(Ui.Group g, String title, float value, GeoSet set) {
        sliderView(g, title, null, value * 100, 0, 100, 1, v -> change(profile.withGeometry(landscape, set.at(v / 100f))), "%.0f%%");
    }

    private void intSlider(Ui.Group g, String title, int value, int min, int max, int step, IntGeoSet set) {
        sliderView(g, title, null, value, min, max, step, v -> change(profile.withGeometry(landscape, set.at(Math.round(v)))), "%.0f");
    }

    private void slider(Ui.Group g, String key, String title, String sub) {
        StyleKeys.Spec s = StyleKeys.spec(key);
        String fmt = s.step < 0.05f ? "%.2f" : s.step < 1f ? "%.1f" : "%.0f";
        sliderView(g, title, sub, profile.style.num(key), s.min, s.max, s.step, v -> change(profile.withStyle(profile.style.with(key, v))), fmt);
    }

    private interface FloatSet { void set(float v); }

    /** Title, value, −/+ steppers for exact values, and a slider. */
    private void sliderView(Ui.Group g, String title, String sub, float value, float min, float max, float step, FloatSet set, String fmt) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(10), dp(8), dp(8));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(Glass.text(this, title, 15, Glass.TEXT, false));
        if (sub != null && !sub.isEmpty()) words.addView(Glass.text(this, sub, 12, Glass.TEXT3, false));
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView val = Glass.text(this, String.format(Locale.US, fmt, value), 15, Glass.ACCENT_INK, true);
        val.setGravity(Gravity.CENTER);
        val.setMinWidth(dp(56));
        int steps = Math.max(1, Math.round((max - min) / step));
        SeekBar bar = new SeekBar(this);
        bar.setMax(steps);
        bar.setProgress(Math.round((value - min) / step));
        bar.setProgressTintList(ColorStateList.valueOf(Glass.ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(Glass.ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Glass.TEXT3));
        bar.setContentDescription(title);
        TextView minus = stepper("−", title + " ลดลง", v -> bar.setProgress(Math.max(0, bar.getProgress() - 1)));
        TextView plus = stepper("+", title + " เพิ่มขึ้น", v -> bar.setProgress(Math.min(steps, bar.getProgress() + 1)));
        top.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        top.addView(val);
        top.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        col.addView(top);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                float v = min + p * step;
                val.setText(String.format(Locale.US, fmt, v));
                set.set(v);
            }

            @Override public void onStartTrackingTouch(SeekBar s) { }

            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        col.addView(bar, new LinearLayout.LayoutParams(-1, dp(36)));
        g.add(col);
    }

    private TextView stepper(String label, String description, View.OnClickListener l) {
        TextView t = Glass.text(this, label, 20, Glass.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(description);
        t.setOnClickListener(l);
        t.setBackground(Glass.oval(Glass.FILL_STRONG));
        Motion.touchable(t);
        return t;
    }

    private void choiceRow(Ui.Group g, String key, String title) {
        StyleKeys.Spec s = StyleKeys.spec(key);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(14));
        col.addView(Glass.text(this, title, 15, Glass.TEXT, false));
        Ui.Segmented seg = new Ui.Segmented(this, s.labels, profile.style.choice(key));
        seg.onPick(i -> change(profile.withStyle(profile.style.with(key, i))));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(44));
        sp.topMargin = dp(10);
        col.addView(Ui.scrolling(seg, dp(44)), sp);
        g.add(col);
    }

    private void flagRow(Ui.Group g, String key, String title, String sub) {
        g.toggle(title, sub, profile.style.flag(key), on -> change(profile.withStyle(profile.style.with(key, on))));
    }

    private void colorRow(Ui.Group g, String key, String title) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(12));
        col.addView(Glass.text(this, title, 15, Glass.TEXT, false));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        int now = profile.style.color(key) | 0xff000000;
        for (int c : SWATCHES) {
            FrameLayout dot = new FrameLayout(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(c);
            d.setStroke(dp(c == now ? 3 : 1), c == now ? Glass.ACCENT : Glass.LINE);
            dot.setBackground(d);
            dot.setContentDescription(String.format(Locale.US, "สี #%06X%s", c & 0xffffff, c == now ? " เลือกอยู่" : ""));
            dot.setOnClickListener(v -> {
                int alpha = key.equals(StyleKeys.BORDER_COLOR) ? (profile.style.color(key) >>> 24 == 0 ? 0x66 : profile.style.color(key) >>> 24) : 0xff;
                change(profile.withStyle(profile.style.withColor(key, (alpha << 24) | (c & 0xffffff))));
                render();
            });
            Motion.touchable(dot);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(40), dp(40));
            p.setMargins(dp(4), dp(8), dp(4), 0);
            row.addView(dot, p);
        }
        hs.addView(row);
        col.addView(hs);
        g.add(col);
    }

    /** Puts the running subtitle box into edit mode, so the person can drag and resize it on the real screen. */
    private void editLive() {
        flush();
        if (target == OverlayTarget.SUBTITLE_OCR && CaptureService.active) {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.EDIT_SUBTITLE));
            moveTaskToBack(true);
        } else if (target == OverlayTarget.AUDIO_SUBTITLE && hansub().getBoolean("running", false)) {
            startService(new Intent(this, LiveTranslateService.class).setAction(LiveTranslateService.ACTION_EDIT));
            moveTaskToBack(true);
        } else {
            screen.notice.show("เริ่มแปลก่อน แล้วกดค้างที่ซับเพื่อแก้บนจอ หรือกดปรับซับในแถบแจ้งเตือน");
        }
    }

    @Override public void onBackPressed() {
        if (!screen.handleBack()) {
            flush();
            super.onBackPressed();
        }
    }

    @Override protected void onPause() {
        flush();
        super.onPause();
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        screen.notice.cancel();
        super.onDestroy();
    }
}
