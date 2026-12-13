package th.hansub.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.List;

import th.hansub.live.translation.Glossaries;
import th.hansub.live.translation.Glossary;

/**
 * The glossary: names of characters and places, kinship terms and set phrases that should always be translated
 * the same way. Used by every mode. Terms can be searched, added, edited and deleted, and the whole list can be
 * copied out or pasted in as "source=target" lines.
 */
public class GlossaryActivity extends Activity {
    private Ui.Screen screen;
    private Glossary glossary;
    private EditText search;
    private LinearLayout list;
    private Ui.Sheet editSheet, ioSheet;
    private EditText sourceField, targetField;
    private Glass.Btn deleteButton;
    private String editing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        glossary = Glossaries.load(this);
        screen = new Ui.Screen(this, "คำศัพท์และชื่อเฉพาะ", "ให้ทุกโหมดแปลคำเหล่านี้แบบเดียวกันเสมอ", true);
        build();
        render();
        if (state == null) screen.reveal();
    }

    private void build() {
        Ui.Group opts = screen.group();
        opts.toggle("ใช้กับตัวแปลในเครื่อง", "แทนคำก่อนแปลด้วย ML Kit ปิดได้ถ้าคำแปลออกมาแปลก",
                Glossaries.applyLocally(this), on -> getSharedPreferences("hansub", MODE_PRIVATE).edit().putBoolean("glossary_local", on).apply());
        search = field("ค้นหาคำ", false);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { render(); }
        });
        screen.add(search, 14);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        screen.add(list, 10);
        screen.footnote("ตัวอย่าง 师父=อาจารย์ หรือ 李明=หลี่หมิง คำยาวถูกแทนก่อนคำสั้น โหมดคลาวด์ได้รายการนี้เป็นอภิธานศัพท์");

        Glass.Btn add = Ui.primary(this, "เพิ่มคำ");
        add.setOnClickListener(v -> openEditor(null));
        Glass.Btn io = Ui.secondary(this, "นำเข้าและส่งออก");
        io.setOnClickListener(v -> ioSheet.open());
        screen.actions(io, add);

        editSheet = new Ui.Sheet(screen, "เพิ่มคำ");
        sourceField = field("คำต้นฉบับ เช่น 师父", false);
        targetField = field("คำแปล เช่น อาจารย์", false);
        editSheet.content.addView(sourceField, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Glass.dp(this, 10);
        editSheet.content.addView(targetField, tp);
        LinearLayout buttons = new LinearLayout(this);
        deleteButton = Ui.secondary(this, "ลบ");
        deleteButton.setOnClickListener(v -> delete());
        Glass.Btn save = Ui.primary(this, "บันทึก");
        save.setOnClickListener(v -> saveEdit());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Glass.dp(this, 52), 1f);
        buttons.addView(deleteButton, bp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Glass.dp(this, 52), 1f);
        sp.leftMargin = Glass.dp(this, 10);
        buttons.addView(save, sp);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
        wp.topMargin = Glass.dp(this, 16);
        editSheet.content.addView(buttons, wp);

        ioSheet = new Ui.Sheet(screen, "นำเข้าและส่งออก");
        Ui.Group g = new Ui.Group(this);
        g.row(IconView.COPY, "คัดลอกทั้งหมด", "เป็นบรรทัด คำต้นฉบับ=คำแปล").onTap(v -> {
            copy(glossary.format());
            ioSheet.close(null);
        });
        g.row(IconView.FILE, "วางจากคลิปบอร์ด", "เพิ่มหรือแทนคำที่ซ้ำ คำเดิมที่ไม่ซ้ำยังอยู่").onTap(v -> {
            importClipboard();
            ioSheet.close(null);
        });
        ioSheet.content.addView(g, new LinearLayout.LayoutParams(-1, -2));
    }

    private EditText field(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Glass.TEXT);
        e.setHintTextColor(Glass.TEXT3);
        e.setTextSize(16);
        e.setSingleLine(!multi);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        int p = Glass.dp(this, 14);
        e.setPadding(p, Glass.dp(this, 12), p, Glass.dp(this, 12));
        e.setBackground(Glass.panel(this, 12, Glass.PANEL));
        return e;
    }

    private void render() {
        list.removeAllViews();
        List<Glossary.Entry> shown = glossary.search(search.getText().toString());
        if (shown.isEmpty()) {
            list.addView(Glass.text(this, glossary.size() == 0 ? "ยังไม่มีคำ กดเพิ่มคำด้านล่าง" : "ไม่พบคำที่ค้นหา", 15, Glass.TEXT2, false));
            return;
        }
        Ui.Group g = new Ui.Group(this);
        int max = Math.min(shown.size(), 300);
        for (int i = 0; i < max; i++) {
            Glossary.Entry e = shown.get(i);
            g.row(-1, e.source, e.target).chevron().onTap(v -> openEditor(e));
        }
        list.addView(g, new LinearLayout.LayoutParams(-1, -2));
        screen.setSubtitle(glossary.size() + " คำ ใช้กับทุกโหมด");
    }

    private void openEditor(Glossary.Entry e) {
        editing = e == null ? null : e.source;
        editSheet.setTitle(e == null ? "เพิ่มคำ" : "แก้ไขคำ");
        sourceField.setText(e == null ? "" : e.source);
        targetField.setText(e == null ? "" : e.target);
        deleteButton.setVisibility(e == null ? View.GONE : View.VISIBLE);
        editSheet.open();
        sourceField.requestFocus();
    }

    private void saveEdit() {
        String s = sourceField.getText().toString().trim(), t = targetField.getText().toString().trim();
        try {
            Glossary next = glossary;
            if (editing != null && !editing.equals(s)) next = next.without(editing);
            next = next.with(s, t);
            commit(next);
            editSheet.close(null);
            screen.notice.show("บันทึกแล้ว ใช้กับการแปลครั้งถัดไป");
        } catch (IllegalArgumentException e) {
            screen.notice.show("ใส่ทั้งสองช่อง ไม่เกิน 64 และ 128 ตัวอักษร และห้ามมีเครื่องหมายเท่ากับ");
        } catch (IllegalStateException e) {
            screen.notice.show("มีคำครบ " + Glossary.MAX_ENTRIES + " คำแล้ว ลบคำที่ไม่ใช้ก่อน");
        }
    }

    private void delete() {
        if (editing == null) return;
        commit(glossary.without(editing));
        editSheet.close(null);
        screen.notice.show("ลบแล้ว");
    }

    private void commit(Glossary g) {
        glossary = g;
        Glossaries.save(this, g);
        render();
    }

    private void copy(String text) {
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip == null) return;
        clip.setPrimaryClip(ClipData.newPlainText("HanSub glossary", text));
        screen.notice.show(glossary.size() == 0 ? "ยังไม่มีคำให้คัดลอก" : "คัดลอก " + glossary.size() + " คำแล้ว");
    }

    private void importClipboard() {
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        ClipData data = clip == null ? null : clip.getPrimaryClip();
        if (data == null || data.getItemCount() == 0 || data.getItemAt(0).getText() == null) {
            screen.notice.show("คลิปบอร์ดว่าง");
            return;
        }
        Glossary pasted = Glossary.parse(data.getItemAt(0).getText().toString());
        if (pasted.size() == 0) {
            screen.notice.show("ไม่พบบรรทัดแบบ คำต้นฉบับ=คำแปล");
            return;
        }
        Glossary next = glossary;
        int added = 0;
        for (Glossary.Entry e : pasted.entries()) {
            try {
                next = next.with(e.source, e.target);
                added++;
            } catch (RuntimeException full) {
                break;
            }
        }
        commit(next);
        screen.notice.show("นำเข้า " + added + " คำ");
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
