package th.hansub.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import th.hansub.live.data.History;
import th.hansub.live.data.HistoryStore;

/**
 * Translation history. Off by default: nothing is saved until the person turns it on here. Entries stay on the
 * phone (in a folder Android backup does not copy), are pruned to the chosen age, and can be searched, copied,
 * deleted one by one or all at once. Screen sessions are not recorded line by line; text, picture and
 * subtitle translations are.
 */
public class HistoryActivity extends Activity {
    private Ui.Screen screen;
    private EditText search;
    private LinearLayout list;
    private Ui.Sheet detail, confirm;
    private TextView detailSource, detailTarget;
    private HistoryStore.Entry selected;

    private SharedPreferences prefs() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "ประวัติการแปล", "เก็บในเครื่องเท่านั้น เปิดหรือปิดได้ทุกเมื่อ", true);
        build();
        render();
        if (state == null) screen.reveal();
    }

    private void build() {
        Ui.Group opts = screen.group();
        opts.toggle("บันทึกประวัติ", "ปิดอยู่จะไม่บันทึกอะไรเลย", History.enabled(this), on -> {
            prefs().edit().putBoolean(History.ENABLED, on).apply();
            screen.notice.show(on ? "เริ่มบันทึกตั้งแต่การแปลครั้งถัดไป" : "หยุดบันทึกแล้ว ประวัติเดิมยังอยู่จนกว่าจะล้าง");
        });
        LinearLayout keep = new LinearLayout(this);
        keep.setOrientation(LinearLayout.VERTICAL);
        keep.setPadding(Glass.dp(this, 16), Glass.dp(this, 12), Glass.dp(this, 16), Glass.dp(this, 14));
        keep.addView(Glass.text(this, "เก็บไว้นาน", 16, Glass.TEXT, false));
        int days = History.days(this);
        Ui.Segmented seg = new Ui.Segmented(this, new String[]{"7 วัน", "30 วัน", "จนกว่าจะลบ"}, days == 7 ? 0 : days == 30 ? 1 : 2);
        seg.onPick(i -> {
            int d = i == 0 ? 7 : i == 1 ? 30 : 0;
            prefs().edit().putInt(History.DAYS, d).apply();
            if (d > 0) History.store(this).prune(d * 86_400_000L);
            render();
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Glass.dp(this, 44));
        sp.topMargin = Glass.dp(this, 10);
        keep.addView(seg, sp);
        opts.add(keep);

        search = new EditText(this);
        search.setHint("ค้นหาในประวัติ");
        search.setTextColor(Glass.TEXT);
        search.setHintTextColor(Glass.TEXT3);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        int p = Glass.dp(this, 14);
        search.setPadding(p, Glass.dp(this, 12), p, Glass.dp(this, 12));
        search.setBackground(Glass.panel(this, 12, Glass.PANEL));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { render(); }
        });
        screen.add(search, 16);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        screen.add(list, 10);

        Glass.Btn clear = Ui.secondary(this, "ล้างประวัติทั้งหมด");
        clear.setOnClickListener(v -> confirm.open());
        screen.actions(clear);

        detail = new Ui.Sheet(screen, "รายการ");
        detailSource = Glass.text(this, "", 14, Glass.TEXT2, false);
        detailSource.setTextIsSelectable(true);
        detailTarget = Glass.text(this, "", 18, Glass.TEXT, false);
        detailTarget.setTextIsSelectable(true);
        detail.content.addView(detailSource);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Glass.dp(this, 8);
        detail.content.addView(detailTarget, tp);
        LinearLayout buttons = new LinearLayout(this);
        Glass.Btn del = Ui.secondary(this, "ลบรายการนี้");
        del.setOnClickListener(v -> {
            if (selected != null) History.store(this).delete(selected.time);
            detail.close(null);
            render();
        });
        Glass.Btn copy = Ui.primary(this, "คัดลอกคำแปล");
        copy.setOnClickListener(v -> {
            copy(detailTarget.getText().toString());
            detail.close(null);
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Glass.dp(this, 52), 1f);
        buttons.addView(del, bp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Glass.dp(this, 52), 1f);
        cp.leftMargin = Glass.dp(this, 10);
        buttons.addView(copy, cp);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
        wp.topMargin = Glass.dp(this, 16);
        detail.content.addView(buttons, wp);

        confirm = new Ui.Sheet(screen, "ล้างประวัติทั้งหมด");
        confirm.content.addView(Glass.text(this, "ลบทุกรายการออกจากเครื่องนี้ ย้อนกลับไม่ได้", 15, Glass.TEXT2, false));
        Glass.Btn yes = Ui.primary(this, "ล้างเลย");
        yes.setOnClickListener(v -> {
            History.store(this).clear();
            confirm.close(null);
            render();
            screen.notice.show("ล้างประวัติแล้ว");
        });
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(-1, Glass.dp(this, 52));
        yp.topMargin = Glass.dp(this, 16);
        confirm.content.addView(yes, yp);
    }

    private void render() {
        list.removeAllViews();
        List<HistoryStore.Entry> entries = History.store(this).list(search.getText().toString());
        if (entries.isEmpty()) {
            list.addView(Glass.text(this, History.enabled(this) ? "ยังไม่มีประวัติ" : "ประวัติปิดอยู่ เปิดด้านบนเพื่อเริ่มบันทึก", 15, Glass.TEXT2, false));
            return;
        }
        Ui.Group g = new Ui.Group(this);
        int max = Math.min(entries.size(), 200);
        for (int i = 0; i < max; i++) {
            HistoryStore.Entry e = entries.get(i);
            String when = DateUtils.getRelativeTimeSpanString(e.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
            String mode = History.modeLabel(e.mode);
            Ui.Row r = g.row(-1, oneLine(e.target), oneLine(e.source) + "\n" + (mode.isEmpty() ? "" : mode + " ") + when);
            r.title.setMaxLines(2);
            r.sub.setMaxLines(3);
            r.onTap(v -> open(e));
        }
        list.addView(g, new LinearLayout.LayoutParams(-1, -2));
    }

    private static String oneLine(String s) {
        String t = s.replace('\n', ' ');
        return t.length() > 140 ? t.substring(0, 140) : t;
    }

    private void open(HistoryStore.Entry e) {
        selected = e;
        detailSource.setText(e.source);
        detailTarget.setText(e.target);
        detail.open();
    }

    private void copy(String text) {
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip == null || text.isEmpty()) return;
        clip.setPrimaryClip(ClipData.newPlainText("HanSub", text));
        screen.notice.show("คัดลอกแล้ว");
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
}
