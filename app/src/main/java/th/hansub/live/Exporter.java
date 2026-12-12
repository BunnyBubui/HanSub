package th.hansub.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * The "export subtitles" sheet. Lines live only in memory (see {@link Transcript}); nothing is written
 * anywhere unless the person picks a format here and chooses where to save it.
 */
final class Exporter {
    static final int REQUEST = 105;

    private final Activity activity;
    private final Ui.Screen screen;
    private final Ui.Sheet sheet;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private String pending;

    Exporter(Activity a, Ui.Screen s, Runnable onChange) {
        activity = a;
        screen = s;
        changed = onChange;
        sheet = new Ui.Sheet(s, "ส่งออกซับ");
        Ui.Group g = new Ui.Group(a);
        sheet.content.addView(g, new android.widget.LinearLayout.LayoutParams(-1, -2));
        g.row(IconView.FILE, "SRT เฉพาะไทย", "ไฟล์ซับสำหรับเครื่องเล่นวิดีโอ")
                .onTap(v -> save(lines -> Transcript.srt(lines, false), ".srt", "application/x-subrip"));
        g.row(IconView.FILE, "SRT จีนและไทย", "สองบรรทัดต่อซับ")
                .onTap(v -> save(lines -> Transcript.srt(lines, true), "-zh-th.srt", "application/x-subrip"));
        g.row(IconView.FILE, "VTT เฉพาะไทย", "สำหรับเว็บและเบราว์เซอร์")
                .onTap(v -> save(lines -> Transcript.vtt(lines, false), ".vtt", "text/vtt"));
        g.row(IconView.FILE, "TXT จีนและไทย", "ข้อความล้วน อ่านง่าย")
                .onTap(v -> save(lines -> Transcript.txt(lines, true), ".txt", "text/plain"));
        g.row(IconView.COPY, "คัดลอกทั้งหมด", "ไปวางในแอปอื่น").onTap(v -> copy());
        Ui.Row clear = g.row(IconView.TRASH, "ล้างข้อความ", "ลบออกจากหน่วยความจำทันที");
        clear.title.setTextColor(Glass.WARN);
        clear.onTap(v -> {
            Transcript.clear();
            sheet.close(() -> screen.notice.show("ล้างข้อความแล้ว"));
            if (changed != null) changed.run();
        });
    }

    /** A short line for the row that opens this sheet. */
    static String summary() {
        int n = Transcript.size();
        return n == 0 ? "ยังไม่มีข้อความ" : n + " บรรทัด";
    }

    void open() {
        int n = Transcript.size();
        if (n == 0) {
            screen.notice.show("ยังไม่มีข้อความที่แปล เริ่มแปลก่อนแล้วค่อยกลับมาส่งออก");
            return;
        }
        sheet.setTitle("ส่งออกซับ " + n + " บรรทัด");
        sheet.open();
    }

    interface Format { String make(List<Transcript.Line> lines); }

    private void save(Format f, String suffix, String mime) {
        List<Transcript.Line> lines = Transcript.snapshot();
        if (lines.isEmpty()) return;
        pending = f.make(lines);
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(new java.util.Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, "hansub-" + stamp + suffix);
        sheet.close(() -> {
            try {
                activity.startActivityForResult(i, REQUEST);
            } catch (RuntimeException e) {
                pending = null;
                screen.notice.show("เปิดหน้าบันทึกไฟล์ไม่ได้ ใช้คัดลอกทั้งหมดแทนได้");
            }
        });
    }

    private void copy() {
        List<Transcript.Line> lines = Transcript.snapshot();
        ClipboardManager cm = activity.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("HanSub", Transcript.txt(lines, true)));
        sheet.close(() -> screen.notice.show("คัดลอกแล้ว " + lines.size() + " บรรทัด"));
    }

    /** Forward onActivityResult here; true when it was the save-file result. */
    boolean onResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST) return false;
        String content = pending;
        pending = null;
        Uri uri = resultCode == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri == null || content == null) return true;
        new Thread(() -> {
            boolean ok;
            try (java.io.OutputStream out = activity.getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new java.io.IOException("no stream");
                out.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            final boolean done = ok;
            handler.post(() -> screen.notice.show(done ? "บันทึกไฟล์ซับแล้ว" : "บันทึกไฟล์ไม่ได้"));
        }, "hansub-export").start();
        return true;
    }
}
