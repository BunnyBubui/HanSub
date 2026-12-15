package th.hansub.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import th.hansub.live.translation.LocalTranslationEngine;

/**
 * Translates the Chinese text in one picture: a photo the person picks, an image shared into HanSub,
 * or a single screen snapshot taken by {@link th.hansub.live.capture.SnapshotService}.
 * Needs no storage permission. The picture stays in memory; a snapshot file in the cache is deleted
 * when this page closes. Translation is on the device (ML Kit), whatever cloud mode is selected.
 */
public final class ImageTranslateActivity extends Activity {
    public static final String EXTRA_SNAPSHOT = "snapshot_path";
    public static final String EXTRA_SNAPSHOT_NOTE = "snapshot_note";
    private static final int REQUEST_PICK = 31;
    private static final int REQUEST_SNAPSHOT = 32;
    /** Longest side kept in memory. Enough for OCR of screen text; keeps a 50 MP photo from causing OOM. */
    public static final int MAX_SIDE = 2048;
    private static final long MAX_BYTES = 40L * 1024 * 1024;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextRecognizer recognizer;
    private LocalTranslationEngine translator;
    private boolean translatorReady, closed;
    private LocalTranslationEngine english;
    private boolean englishReady, englishFailed;
    private final List<Runnable> englishWaiting = new ArrayList<>();
    private int generation;

    private Notice notice;
    private Ui.Screen screen;
    private CropView preview;
    private TextView status;
    private LinearLayout results;
    private Bitmap image;
    private File snapshot;
    private final List<String[]> blocks = new ArrayList<>();
    private Ui.Row viewRow;
    private boolean translatedView;
    /** What the last read used, for drawing the translated picture: the picture, the blocks and the crop. */
    private Bitmap lastSource;
    private List<Text.TextBlock> lastFound;
    private Rect lastCrop;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "แปลภาพ", "อ่านข้อความจีนหรืออังกฤษในภาพแล้วแปลเป็นไทยบนเครื่อง ไม่ต้องให้สิทธิ์คลังภาพ", true);
        notice = screen.notice;
        Glass.Column column = screen.body;

        preview = new CropView();
        preview.setAdjustViewBounds(true);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(Glass.panel(this, 14, Glass.PANEL));
        preview.setPadding(dp(6), dp(6), dp(6), dp(6));
        preview.setMinimumHeight(dp(180));
        preview.setMaxHeight(dp(360));
        preview.setContentDescription("ภาพที่จะแปล แตะค้างแล้วลากเพื่อเลือกเฉพาะบางส่วน");
        add(column, preview, 16);
        TextView hint = Glass.text(this, "แตะค้างแล้วลากบนภาพเพื่ออ่านเฉพาะบางส่วน", 12, Glass.TEXT3, false);
        hint.setPadding(dp(16), 0, dp(16), 0);
        add(column, hint, 8);

        Ui.Group tools = new Ui.Group(this);
        tools.row(IconView.UPDATE, "หมุนภาพ", "หมุนทีละหนึ่งในสี่รอบ").onTap(v -> rotate());
        tools.row(IconView.TRANSLATE, "อ่านใหม่", "อ่านและแปลอีกครั้ง").onTap(v -> recognize());
        tools.row(IconView.FRAME, "อ่านทั้งภาพ", "ล้างกรอบที่เลือกไว้").onTap(v -> {
            preview.clearSelection();
            recognize();
        });
        viewRow = tools.row(IconView.EYE, "ดูภาพแบบแปลแล้ว", "วางคำแปลทับตำแหน่งข้อความในภาพ");
        viewRow.onTap(v -> {
            translatedView = !translatedView;
            viewRow.title.setText(translatedView ? "ดูภาพต้นฉบับ" : "ดูภาพแบบแปลแล้ว");
            refreshPreview();
        });
        tools.row(IconView.COPY, "คัดลอกคำแปลทั้งหมด", null).onTap(v -> copyAll());
        tools.row(IconView.SHARE, "แชร์คำแปล", "ส่งข้อความที่แปลแล้วไปยังแอปอื่น").onTap(v -> shareAll());
        add(column, tools, 14);

        Glass.Btn snap = Ui.secondary(this, "จับหน้าจอ");
        snap.setOnClickListener(v -> askSnapshot());
        Glass.Btn pick = Ui.primary(this, "เลือกภาพ");
        pick.setOnClickListener(v -> pickImage());
        screen.actions(snap, pick);

        status = Glass.text(this, "", 14, Glass.TEXT2, false);
        status.setPadding(dp(16), 0, dp(16), 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(column, status, 12);


        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        add(column, results, 6);

        recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        prepareTranslator();
        handle(getIntent(), state == null);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent, true);
    }

    private void handle(Intent intent, boolean openPickerIfEmpty) {
        String path = intent == null ? null : intent.getStringExtra(EXTRA_SNAPSHOT);
        String snapshotNote = intent == null ? null : intent.getStringExtra(EXTRA_SNAPSHOT_NOTE);
        if (path == null && snapshotNote != null) {
            status.setText(snapshotNote);
            return;
        }
        if (path != null) {
            File file = new File(path);
            // Only files this app wrote into its own cache are accepted.
            if (!file.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) return;
            deleteSnapshot();
            snapshot = file;
            String note = intent.getStringExtra(EXTRA_SNAPSHOT_NOTE);
            load(Uri.fromFile(file), note);
            return;
        }
        Uri shared = null;
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            shared = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                    : intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }
        if (shared != null) load(shared, null);
        else if (image == null) status.setText("เลือกภาพจากเครื่อง หรือกด \"จับหน้าจอ\" แล้วไปที่หน้าที่ต้องการแปล");
    }

    private LinearLayout pair(View a, View b) {
        LinearLayout row = new LinearLayout(this);
        row.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1f);
        right.leftMargin = dp(8);
        row.addView(b, right);
        return row;
    }

    /** One screen snapshot: Android asks for screen sharing, then a floating button takes the picture. */
    private void askSnapshot() {
        if (th.hansub.live.capture.CaptureService.active || th.hansub.live.capture.SnapshotService.active
                || getSharedPreferences("hansub", MODE_PRIVATE).getBoolean("running", false)) {
            notice.show("หยุดการแปลเสียงหรือการแปลซับบนหน้าจอก่อน");
            return;
        }
        android.media.projection.MediaProjectionManager m = getSystemService(android.media.projection.MediaProjectionManager.class);
        if (m == null) {
            status.setText("อุปกรณ์นี้ไม่รองรับการจับหน้าจอ");
            return;
        }
        try {
            startActivityForResult(m.createScreenCaptureIntent(), REQUEST_SNAPSHOT);
        } catch (RuntimeException e) {
            status.setText("เปิดหน้าขอสิทธิ์จับหน้าจอไม่ได้");
        }
    }

    private void pickImage() {
        Intent pick;
        if (Build.VERSION.SDK_INT >= 33) {
            pick = new Intent(MediaStore.ACTION_PICK_IMAGES);
        } else {
            pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        }
        try {
            startActivityForResult(pick, REQUEST_PICK);
        } catch (RuntimeException e) {
            status.setText("เปิดตัวเลือกภาพไม่ได้บนเครื่องนี้");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_SNAPSHOT) {
            if (result != RESULT_OK || data == null) {
                status.setText("ไม่ได้รับสิทธิ์จับหน้าจอ");
                return;
            }
            Intent start = new Intent(this, th.hansub.live.capture.SnapshotService.class)
                    .setAction(th.hansub.live.capture.SnapshotService.START)
                    .putExtra(th.hansub.live.capture.SnapshotService.CONSENT, data)
                    .putExtra(th.hansub.live.capture.SnapshotService.RESULT, result);
            try {
                startForegroundService(start);
                notice.show(android.provider.Settings.canDrawOverlays(this)
                        ? "ไปที่หน้าที่ต้องการ แล้วกดปุ่ม \"จับภาพ\" ที่ลอยอยู่"
                        : "จะจับภาพใน 5 วินาที ไปที่หน้าที่ต้องการได้เลย");
                // Step out of the way so the person can open the app they want to translate.
                main.postDelayed(() -> moveTaskToBack(true), 900);
            } catch (RuntimeException e) {
                status.setText("เริ่มจับหน้าจอไม่ได้: " + e.getClass().getSimpleName());
            }
            return;
        }
        if (request != REQUEST_PICK) return;
        if (result == RESULT_OK && data != null && data.getData() != null) {
            deleteSnapshot();
            load(data.getData(), null);
        } else if (image == null) {
            status.setText("ยังไม่ได้เลือกภาพ");
        }
    }

    private void load(Uri uri, String note) {
        final int ticket = ++generation;
        status.setText("กำลังเปิดภาพ");
        results.removeAllViews();
        blocks.clear();
        worker.execute(() -> {
            String error = null;
            Bitmap decoded = null;
            try {
                if (!"file".equals(uri.getScheme())) {
                    String type = getContentResolver().getType(uri);
                    if (type != null && !type.startsWith("image/")) throw new IllegalArgumentException("ไฟล์นี้ไม่ใช่รูปภาพ");
                    long size = size(uri);
                    if (size > MAX_BYTES) throw new IllegalArgumentException("ภาพใหญ่เกิน 40 MB");
                }
                decoded = decode(uri);
                if (decoded == null) throw new IllegalArgumentException("เปิดภาพนี้ไม่ได้");
            } catch (OutOfMemoryError oom) {
                error = "หน่วยความจำไม่พอสำหรับภาพนี้";
            } catch (Exception e) {
                error = e instanceof IllegalArgumentException ? e.getMessage() : "เปิดภาพไม่ได้: " + e.getClass().getSimpleName();
            }
            final Bitmap ready = decoded;
            final String failed = error;
            main.post(() -> {
                if (closed || ticket != generation) {
                    if (ready != null) ready.recycle();
                    return;
                }
                if (failed != null) {
                    status.setText(failed);
                    return;
                }
                setImage(ready);
                if (note != null && !note.isEmpty()) notice.show(note);
                recognize();
            });
        });
    }

    private long size(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (RuntimeException ignored) {
        }
        return -1;
    }

    /** Decodes at a reduced sample size and applies the EXIF rotation. Runs on the worker thread. */
    private Bitmap decode(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE);
        Bitmap bitmap;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) return null;
        int degrees = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                degrees = o == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                        : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                        : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            }
        } catch (Exception ignored) {
            // PNG and screenshots have no EXIF; keep the picture as it is.
        }
        Bitmap scaled = fit(bitmap, MAX_SIDE);
        return degrees == 0 ? scaled : rotated(scaled, degrees);
    }

    /** Power-of-two sample size so the longest side is at most about {@code max}. Package-private for tests. */
    static int sampleSize(int width, int height, int max) {
        int sample = 1;
        int longest = Math.max(width, height);
        while (longest / (sample * 2) >= max) sample *= 2;
        return sample;
    }

    private static Bitmap fit(Bitmap source, int max) {
        int longest = Math.max(source.getWidth(), source.getHeight());
        if (longest <= max) return source;
        float k = max / (float) longest;
        Bitmap out = Bitmap.createScaledBitmap(source, Math.max(1, Math.round(source.getWidth() * k)),
                Math.max(1, Math.round(source.getHeight() * k)), true);
        if (out != source) source.recycle();
        return out;
    }

    private static Bitmap rotated(Bitmap source, int degrees) {
        Matrix m = new Matrix();
        m.postRotate(degrees);
        Bitmap out = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), m, true);
        if (out != source) source.recycle();
        return out;
    }

    private void setImage(Bitmap next) {
        Bitmap old = image;
        image = next;
        preview.clearSelection();
        preview.setImageBitmap(next);
        Object marked = preview.getTag();
        preview.setTag(null);
        if (marked instanceof Bitmap && marked != next) ((Bitmap) marked).recycle();
        if (old != null && old != next) old.recycle();
    }

    private void rotate() {
        if (image == null) {
            status.setText("เลือกภาพก่อน");
            return;
        }
        try {
            setImage(rotated(image.copy(Bitmap.Config.ARGB_8888, false), 90));
            recognize();
        } catch (OutOfMemoryError e) {
            status.setText("หน่วยความจำไม่พอสำหรับหมุนภาพ");
        }
    }

    private void recognize() {
        if (image == null) {
            status.setText("เลือกภาพก่อน");
            return;
        }
        final int ticket = ++generation;
        results.removeAllViews();
        blocks.clear();
        status.setText(blankImage(image)
                ? "ภาพนี้เป็นสีดำเกือบทั้งหมด แอปต้นทางอาจป้องกันการจับภาพ"
                : "กำลังอ่านข้อความในภาพ");
        final Bitmap whole = image;
        final Rect crop = preview.selection(whole.getWidth(), whole.getHeight());
        final Bitmap source;
        try {
            source = crop == null ? whole : Bitmap.createBitmap(whole, crop.left, crop.top, crop.width(), crop.height());
        } catch (RuntimeException | OutOfMemoryError e) {
            status.setText("ตัดภาพไม่สำเร็จ ลองเลือกกรอบใหม่");
            return;
        }
        if (crop != null) status.setText("กำลังอ่านเฉพาะในกรอบ");
        recognizer.process(InputImage.fromBitmap(source, 0))
                .addOnCompleteListener(task -> {
                    if (source != whole) source.recycle();
                    if (closed || ticket != generation || whole != image) return;
                    if (task.isSuccessful()) showBlocks(task.getResult(), whole, crop, ticket);
                    else status.setText("อ่านข้อความไม่สำเร็จ ลองหมุนภาพหรือเลือกภาพที่ชัดขึ้น");
                });
    }

    /** True when nearly every sampled pixel is black: what FLAG_SECURE windows look like in a capture. */
    static boolean blankImage(Bitmap b) {
        int dark = 0, total = 0;
        for (int y = 0; y < 12; y++) {
            for (int x = 0; x < 12; x++) {
                int p = b.getPixel((x * 2 + 1) * b.getWidth() / 24, (y * 2 + 1) * b.getHeight() / 24);
                int light = ((p >> 16) & 0xff) + ((p >> 8) & 0xff) + (p & 0xff);
                if (light < 24) dark++;
                total++;
            }
        }
        return dark >= total * 0.98;
    }

    private void showBlocks(Text text, Bitmap source, Rect crop, int ticket) {
        List<Text.TextBlock> found = new ArrayList<>();
        for (Text.TextBlock block : text.getTextBlocks()) {
            if (block.getText() != null && !block.getText().trim().isEmpty()) found.add(block);
        }
        if (found.isEmpty()) {
            status.setText(crop != null
                    ? "ไม่พบข้อความในกรอบ ลองลากกรอบให้กว้างขึ้น"
                    : "ไม่พบข้อความในภาพ ลองหมุนภาพ หรือใช้ภาพที่ตัวอักษรใหญ่และชัดขึ้น");
            return;
        }
        lastSource = source;
        lastFound = found;
        lastCrop = crop;
        markBoxes(source, found, crop);
        if (translatedView) refreshPreview();
        int chinese = 0;
        for (int i = 0; i < found.size(); i++) {
            String original = found.get(i).getText().trim();
            boolean han = SubText.hasHan(original);
            boolean latin = !han && latinWords(original);
            if (han) chinese++;
            String[] row = {original, han || latin ? "" : original};
            blocks.add(row);
            TextView thai = addRow(i + 1, original, han || latin ? "กำลังแปล" : "ไม่ใช่จีนหรืออังกฤษ แสดงตามต้นฉบับ");
            if (han) translate(row, thai, ticket);
            else if (latin) translateEnglish(row, thai, ticket);
        }
        status.setText("พบ " + found.size() + " ช่องข้อความ" + (chinese < found.size() ? " เป็นจีน " + chinese + " ช่อง" : ""));
        if (english != null && !englishReady) status.append(" กำลังเตรียมโมเดลอังกฤษ");
    }

    /** At least one run of two Latin letters: worth sending to the English→Thai pack. */
    static boolean latinWords(String text) {
        return text != null && text.matches("(?s).*[A-Za-z]{2}.*");
    }

    /** English blocks: the en→th pack is prepared the first time a picture has English text in it. */
    private void translateEnglish(String[] row, TextView target, int ticket) {
        if (english == null) {
            english = LocalTranslationEngine.english();
            english.prepare((unused, error) -> main.post(() -> {
                if (closed) return;
                englishReady = error == null;
                englishFailed = !englishReady;
                if (!englishReady) notice.show("เตรียมโมเดลอังกฤษไม่สำเร็จ โหลดภาษาอังกฤษในแท็บโมเดล");
                List<Runnable> waiting = new ArrayList<>(englishWaiting);
                englishWaiting.clear();
                for (Runnable r : waiting) r.run();
            }));
        }
        Runnable go = () -> {
            if (closed || ticket != generation) return;
            if (!englishReady) {
                target.setText("ยังไม่มีโมเดลอังกฤษ โหลดภาษาอังกฤษในแท็บโมเดล");
                return;
            }
            english.translate(row[0].replace('\n', ' '), (thai, error) -> main.post(() -> {
                if (closed || ticket != generation) return;
                if (error == null && thai != null) {
                    row[1] = thai;
                    target.setText(thai);
                    th.hansub.live.data.History.record(this, "image", row[0], thai);
                    if (translatedView) refreshPreview();
                } else {
                    target.setText("แปลไม่สำเร็จ");
                }
            }));
        };
        // Before the pack is ready, wait; after a failed prepare, go reports it at once.
        if (englishReady || englishFailed) go.run();
        else englishWaiting.add(go);
    }

    private void translate(String[] row, TextView target, int ticket) {
        if (!translatorReady || translator == null) {
            target.setText("ยังเตรียมโมเดลจีนไม่เสร็จ แตะอ่านใหม่อีกครั้ง หรือโหลดในแท็บโมเดล");
            return;
        }
        String source = row[0].replace('\n', ' ');
        translator.translate(source, (thai, error) -> main.post(() -> {
            if (closed || ticket != generation) return;
            if (error == null && thai != null) {
                row[1] = thai;
                target.setText(thai);
                th.hansub.live.data.History.record(this, "image", row[0], thai);
                if (translatedView) refreshPreview();
            } else {
                target.setText("แปลไม่สำเร็จ");
            }
        }));
    }

    /** Draws numbered boxes on a preview copy so each result row can be matched to its place in the picture. */
    private void markBoxes(Bitmap source, List<Text.TextBlock> found, Rect crop) {
        Bitmap marked;
        try {
            marked = source.copy(Bitmap.Config.ARGB_8888, true);
        } catch (OutOfMemoryError e) {
            return;
        }
        if (marked == null) return;
        Canvas canvas = new Canvas(marked);
        float stroke = Math.max(2f, marked.getWidth() / 360f);
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setStyle(Paint.Style.STROKE);
        box.setStrokeWidth(stroke);
        box.setColor(Glass.ACCENT);
        Paint tag = new Paint(Paint.ANTI_ALIAS_FLAG);
        tag.setColor(Glass.ACCENT);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Glass.ON_ACCENT);
        ink.setTextSize(stroke * 9);
        ink.setFakeBoldText(true);
        if (crop != null) {
            Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
            area.setStyle(Paint.Style.STROKE);
            area.setStrokeWidth(stroke);
            area.setColor(0xccffffff);
            area.setPathEffect(new android.graphics.DashPathEffect(new float[]{stroke * 4, stroke * 3}, 0));
            canvas.drawRect(crop, area);
        }
        for (int i = 0; i < found.size(); i++) {
            Rect found0 = found.get(i).getBoundingBox();
            if (found0 == null) continue;
            Rect r = new Rect(found0);
            if (crop != null) r.offset(crop.left, crop.top);
            canvas.drawRect(r, box);
            String n = String.valueOf(i + 1);
            float w = ink.measureText(n) + stroke * 4;
            float h = ink.getTextSize() + stroke * 2;
            RectF label = new RectF(r.left, Math.max(0, r.top - h), r.left + w, Math.max(h, r.top));
            canvas.drawRect(label, tag);
            canvas.drawText(n, label.left + stroke * 2, label.bottom - stroke * 1.5f, ink);
        }
        preview.setImageBitmap(marked);
        Object old = preview.getTag();
        if (old instanceof Bitmap && old != marked) ((Bitmap) old).recycle();
        preview.setTag(marked);
    }

    private TextView addRow(int number, String original, String thaiText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(Glass.panel(this, 12, Glass.PANEL));
        card.addView(Glass.text(this, number + "  " + original, 14, Glass.TEXT3, false));
        TextView thai = Glass.text(this, thaiText, 17, Glass.TEXT, true);
        thai.setTextIsSelectable(true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(6);
        card.addView(thai, tp);
        card.setOnLongClickListener(v -> {
            copy(original + "\n" + thai.getText());
            return true;
        });
        card.setContentDescription("ช่อง " + number + " กดค้างเพื่อคัดลอก");
        add(results, card, 8);
        return thai;
    }

    /** Shows either the picture with numbered boxes, or the picture with each translation drawn over its text. */
    private void refreshPreview() {
        if (lastSource == null || lastFound == null || lastSource.isRecycled()) return;
        if (!translatedView) {
            markBoxes(lastSource, lastFound, lastCrop);
            return;
        }
        Bitmap out;
        try {
            out = lastSource.copy(Bitmap.Config.ARGB_8888, true);
        } catch (OutOfMemoryError e) {
            return;
        }
        if (out == null) return;
        Canvas canvas = new Canvas(out);
        th.hansub.live.overlay.TranslationPainter painter = new th.hansub.live.overlay.TranslationPainter(this);
        painter.setTheme(Glass.LIGHT, Glass.ACCENT);
        painter.setStyle(0.96f, 1f);
        int shownWidth = Math.max(1, preview.getWidth() - preview.getPaddingLeft() - preview.getPaddingRight());
        // The picture is drawn smaller on screen than its pixels; scale text so it reads like normal text there.
        painter.setPixelScale(this, out.getWidth() / (float) shownWidth);
        for (int i = 0; i < lastFound.size() && i < blocks.size(); i++) {
            String thai = blocks.get(i)[1];
            Rect r = lastFound.get(i).getBoundingBox();
            if (r == null || thai == null || thai.isEmpty()) continue;
            Rect at = new Rect(r);
            if (lastCrop != null) at.offset(lastCrop.left, lastCrop.top);
            th.hansub.live.overlay.TranslationPainter.Laid laid = painter.layout(
                    new th.hansub.live.tracking.Box(at.left, at.top, at.right, at.bottom), thai, null, out.getWidth(), out.getHeight());
            painter.draw(canvas, laid, 1f);
        }
        preview.setImageBitmap(out);
        Object old = preview.getTag();
        if (old instanceof Bitmap && old != out && old != lastSource) ((Bitmap) old).recycle();
        preview.setTag(out);
    }

    private void shareAll() {
        StringBuilder out = new StringBuilder();
        for (String[] row : blocks) {
            if (row[1].isEmpty()) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(row[1]);
        }
        if (out.length() == 0) {
            notice.show("ยังไม่มีคำแปล");
            return;
        }
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, out.toString()), "แชร์คำแปล"));
        } catch (RuntimeException e) {
            notice.show("แชร์ไม่ได้");
        }
    }

    private void copyAll() {
        if (blocks.isEmpty()) {
            notice.show("ยังไม่มีคำแปลให้คัดลอก");
            return;
        }
        StringBuilder out = new StringBuilder();
        for (String[] row : blocks) {
            if (out.length() > 0) out.append("\n\n");
            out.append(row[1].isEmpty() ? row[0] : row[1]);
        }
        copy(out.toString());
    }

    private void copy(String value) {
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip == null) return;
        clip.setPrimaryClip(ClipData.newPlainText("HanSub", value));
        if (Build.VERSION.SDK_INT < 33) notice.show("คัดลอกแล้ว");
    }

    private void prepareTranslator() {
        String mode = getSharedPreferences("hansub", MODE_PRIVATE).getString("translation_mode", ModelCatalog.FAST);
        // Pictures are translated on the device; cloud modes fall back to the one-step local pack.
        translator = new LocalTranslationEngine(ModelCatalog.PIVOT.equals(mode) ? ModelCatalog.PIVOT : ModelCatalog.FAST);
        translator.prepare((unused, error) -> main.post(() -> {
            if (closed) return;
            translatorReady = error == null;
            if (!translatorReady) notice.show("เตรียมโมเดลแปลไม่สำเร็จ ตรวจในแท็บโมเดล");
            else if (!blocks.isEmpty()) recognize();
        }));
    }

    private void deleteSnapshot() {
        if (snapshot != null) {
            //noinspection ResultOfMethodCallIgnored
            snapshot.delete();
            snapshot = null;
        }
    }

    private void add(LinearLayout parent, View view, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        parent.addView(view, p);
    }

    private int dp(float v) {
        return Glass.dp(this, v);
    }

    @Override protected void onDestroy() {
        closed = true;
        generation++;
        worker.shutdownNow();
        if (recognizer != null) recognizer.close();
        if (translator != null) translator.close();
        if (english != null) english.close();
        deleteSnapshot();
        preview.setImageDrawable(null);
        Object marked = preview.getTag();
        if (marked instanceof Bitmap) ((Bitmap) marked).recycle();
        if (image != null) image.recycle();
        image = null;
        super.onDestroy();
    }

    /**
     * The preview. Dragging a finger draws a selection; when the finger lifts, only that part is read.
     * The selection is kept in picture pixels, so it stays right when the numbered preview replaces the picture.
     */
    // The app uses plain framework widgets throughout (no AppCompat dependency), so AppCompat's tinting is not wanted.
    @android.annotation.SuppressLint("AppCompatCustomView")
    private final class CropView extends ImageView {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shade = new Paint();
        private final Matrix inverse = new Matrix();
        private RectF picked;          // picture pixels
        private float downX, downY;

        CropView() {
            super(ImageTranslateActivity.this);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp(2));
            line.setColor(Glass.ACCENT);
            shade.setColor(0x99000000);
        }

        void clearSelection() {
            picked = null;
            invalidate();
        }

        /** Selection clamped to a {@code w}×{@code h} picture, or null for the whole picture. */
        Rect selection(int w, int h) {
            if (picked == null) return null;
            Rect r = new Rect(Math.max(0, Math.round(picked.left)), Math.max(0, Math.round(picked.top)),
                    Math.min(w, Math.round(picked.right)), Math.min(h, Math.round(picked.bottom)));
            return r.width() >= 16 && r.height() >= 16 ? r : null;
        }

        private float[] toPicture(float x, float y) {
            float[] p = {x - getPaddingLeft(), y - getPaddingTop()};
            getImageMatrix().invert(inverse);
            inverse.mapPoints(p);
            return p;
        }

        private boolean drawing;
        private final Runnable hold = () -> {
            // Held still long enough: the finger now draws a box and the page stops scrolling.
            drawing = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        };

        /** A quick swipe scrolls the page. Touch and hold, then drag, to pick part of the picture. */
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (getDrawable() == null || image == null) return false;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    drawing = false;
                    postDelayed(hold, 220);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!drawing) {
                        if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(8)) removeCallbacks(hold);
                        return true;
                    }
                    pick(e, false);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    removeCallbacks(hold);
                    if (drawing) pick(e, true);
                    else performClick();
                    drawing = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    removeCallbacks(hold);
                    drawing = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return false;
            }
        }

        private void pick(android.view.MotionEvent e, boolean end) {
            float[] a = toPicture(downX, downY), b = toPicture(e.getX(), e.getY());
            RectF next = new RectF(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]));
            boolean big = Math.abs(e.getX() - downX) > dp(12) && Math.abs(e.getY() - downY) > dp(12);
            if (big) picked = next;
            invalidate();
            if (end && big) recognize();
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (picked == null || getDrawable() == null) return;
            RectF shown = new RectF(picked);
            getImageMatrix().mapRect(shown);
            shown.offset(getPaddingLeft(), getPaddingTop());
            int w = getWidth(), h = getHeight();
            canvas.drawRect(0, 0, w, shown.top, shade);
            canvas.drawRect(0, shown.bottom, w, h, shade);
            canvas.drawRect(0, shown.top, shown.left, shown.bottom, shade);
            canvas.drawRect(shown.right, shown.top, w, shown.bottom, shade);
            canvas.drawRect(shown, line);
        }
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }
}
