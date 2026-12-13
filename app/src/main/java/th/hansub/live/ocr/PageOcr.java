package th.hansub.live.ocr;

import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import th.hansub.live.tracking.Box;
import th.hansub.live.translation.LanguageRouter;
import th.hansub.live.translation.TextNormalizer;

/**
 * Whole-page OCR with ML Kit Text Recognition v2. The Chinese model (bundled in the APK) also reads Latin
 * script; Japanese and Korean use Google Play services models that are fetched the first time they are used.
 * ML Kit does not read Thai, so Thai on screen (including HanSub's own translations) is never recognised.
 * One recognition runs at a time; recognizers are created once and reused for the whole session.
 * Each found block keeps its box, so the translation can be drawn where the text was.
 */
public final class PageOcr implements AutoCloseable {
    public static final class Block {
        public final Box box;
        public final String text;
        public final int lines;

        Block(Box box, String text, int lines) {
            this.box = box;
            this.text = text;
            this.lines = lines;
        }
    }

    public interface Listener { void done(List<Block> blocks, long ms, Throwable error); }

    private TextRecognizer chinese, japanese, korean;
    private boolean busy, closed;

    public synchronized boolean busy() { return busy; }

    private TextRecognizer recognizer(String source) {
        if (LanguageRouter.JA.equals(source)) {
            if (japanese == null) japanese = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
            return japanese;
        }
        if (LanguageRouter.KO.equals(source)) {
            if (korean == null) korean = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
            return korean;
        }
        if (chinese == null) chinese = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        return chinese;
    }

    /** Loads the recognizer now, so the first real frame is not slowed by it. */
    public synchronized void warmUp(String source) {
        if (!closed) recognizer(source);
    }

    /**
     * Reads {@code bitmap}, which this call owns and recycles when done. Boxes are reported in frame pixels:
     * {@code dx}/{@code dy} is where the bitmap sits in the frame, {@code scale} how much it was enlarged.
     * Returns false (and recycles the bitmap) when a read is already running.
     */
    public boolean read(Bitmap bitmap, int dx, int dy, float scale, String source, Executor executor, long startedAt, Listener l) {
        TextRecognizer r;
        synchronized (this) {
            if (closed || busy) {
                bitmap.recycle();
                return false;
            }
            busy = true;
            r = recognizer(source);
        }
        try {
            r.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener(executor, task -> {
                List<Block> out = new ArrayList<>();
                Throwable error = null;
                try {
                    if (task.isSuccessful()) {
                        for (Text.TextBlock b : task.getResult().getTextBlocks()) {
                            Rect rect = b.getBoundingBox();
                            String text = TextNormalizer.normalize(b.getText());
                            if (rect == null || text.isEmpty()) continue;
                            Box box = new Box(Math.round(rect.left / scale) + dx, Math.round(rect.top / scale) + dy,
                                    Math.round(rect.right / scale) + dx, Math.round(rect.bottom / scale) + dy);
                            out.add(new Block(box, text, Math.max(1, b.getLines().size())));
                        }
                    } else {
                        error = task.getException();
                    }
                } finally {
                    bitmap.recycle();
                    synchronized (this) {
                        busy = false;
                        if (closed) release();
                    }
                }
                l.done(out, android.os.SystemClock.elapsedRealtime() - startedAt, error);
            });
            return true;
        } catch (RuntimeException e) {
            bitmap.recycle();
            synchronized (this) { busy = false; }
            return false;
        }
    }

    private void release() {
        if (chinese != null) chinese.close();
        if (japanese != null) japanese.close();
        if (korean != null) korean.close();
        chinese = japanese = korean = null;
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (!busy) release();
    }
}
