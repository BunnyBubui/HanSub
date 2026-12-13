package th.hansub.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Small line icons drawn with paths on a 24-unit grid, so the app needs no image files.
 * Strokes are round and a little heavier than hairline, in the style of Lumora's icons.
 */
public final class IconView extends View {
    public static final int MIC = 0, WINDOW = 1, BELL = 2, CHECK = 3, PLAY = 4, STOP = 5, TRANSLATE = 6,
            SHIELD = 7, CHEVRON = 8, CHIP = 9, UPDATE = 10, MOON = 11, SUN = 12, IMAGE = 13, FRAME = 14, BACK = 15,
            SPEAKER = 16, SLIDERS = 17, SHARE = 18, COPY = 19, TRASH = 20, PULSE = 21, ALERT = 22, CAPTIONS = 23,
            CLOUD = 24, FILE = 25, CLOSE = 26, BATTERY = 27,
            PAUSE = 28, EYE = 29, SWAP = 30, REFRESH = 31, TEXT = 32, BOOK = 33, CLOCK = 34, SCROLL = 35, SCREEN = 36,
            MINUS = 37;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int kind;
    private int tint = Glass.ACCENT;
    private float weight = 2f;

    public IconView(Context c, int kind) {
        super(c);
        this.kind = kind;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setKind(int kind) { this.kind = kind; invalidate(); }
    public void setTint(int tint) { this.tint = tint; invalidate(); }
    public void setWeight(float weight) { this.weight = weight; invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        if (s <= 0f) return;
        canvas.save();
        canvas.translate((getWidth() - 24f * s) / 2f, (getHeight() - 24f * s) / 2f);
        canvas.scale(s, s);
        paint.setColor(tint);
        paint.setStrokeWidth(weight);
        path.reset();
        boolean filled = false;
        switch (kind) {
            case MIC:
                path.addRoundRect(new RectF(9f, 3f, 15f, 13f), 3f, 3f, Path.Direction.CW);
                path.moveTo(18f, 11f);
                path.arcTo(new RectF(6f, 5f, 18f, 17f), 0f, 180f);
                path.moveTo(12f, 17f);
                path.lineTo(12f, 21f);
                path.moveTo(9f, 21f);
                path.lineTo(15f, 21f);
                break;
            case WINDOW:
                path.addRoundRect(new RectF(3f, 5f, 21f, 19f), 3f, 3f, Path.Direction.CW);
                path.addRoundRect(new RectF(11f, 12f, 18f, 16f), 1.5f, 1.5f, Path.Direction.CW);
                break;
            case BELL:
                path.moveTo(5f, 17f);
                path.lineTo(19f, 17f);
                path.lineTo(17.5f, 15f);
                path.lineTo(17.5f, 10.5f);
                path.cubicTo(17.5f, 7.5f, 15f, 5.5f, 12f, 5.5f);
                path.cubicTo(9f, 5.5f, 6.5f, 7.5f, 6.5f, 10.5f);
                path.lineTo(6.5f, 15f);
                path.close();
                path.moveTo(10f, 19.5f);
                path.quadTo(12f, 22f, 14f, 19.5f);
                break;
            case CHECK:
                path.moveTo(5f, 12.5f);
                path.lineTo(10f, 17.5f);
                path.lineTo(19f, 7f);
                break;
            case PLAY:
                path.moveTo(8f, 5f);
                path.lineTo(19f, 12f);
                path.lineTo(8f, 19f);
                path.close();
                filled = true;
                break;
            case STOP:
                path.addRoundRect(new RectF(6f, 6f, 18f, 18f), 2.5f, 2.5f, Path.Direction.CW);
                filled = true;
                break;
            case SHIELD:
                path.moveTo(12f, 3f);
                path.lineTo(19f, 6f);
                path.lineTo(19f, 11.5f);
                path.cubicTo(19f, 16f, 16f, 19.5f, 12f, 21f);
                path.cubicTo(8f, 19.5f, 5f, 16f, 5f, 11.5f);
                path.lineTo(5f, 6f);
                path.close();
                break;
            case CHEVRON:
                path.moveTo(9f, 6f);
                path.lineTo(15f, 12f);
                path.lineTo(9f, 18f);
                break;
            case CHIP:
                path.addRoundRect(new RectF(6f, 6f, 18f, 18f), 2.5f, 2.5f, Path.Direction.CW);
                for (float p : new float[]{9.5f, 14.5f}) {
                    path.moveTo(p, 3f);
                    path.lineTo(p, 6f);
                    path.moveTo(p, 18f);
                    path.lineTo(p, 21f);
                    path.moveTo(3f, p);
                    path.lineTo(6f, p);
                    path.moveTo(18f, p);
                    path.lineTo(21f, p);
                }
                break;
            case UPDATE:
                path.moveTo(12f, 4f);
                path.lineTo(12f, 15f);
                path.moveTo(7.5f, 10.5f);
                path.lineTo(12f, 15f);
                path.lineTo(16.5f, 10.5f);
                path.moveTo(5f, 19.5f);
                path.lineTo(19f, 19.5f);
                break;
            case MOON: {
                Path disc = new Path();
                disc.addCircle(12f, 12f, 8f, Path.Direction.CW);
                Path bite = new Path();
                bite.addCircle(16.5f, 8.5f, 7f, Path.Direction.CW);
                disc.op(bite, Path.Op.DIFFERENCE);
                path.addPath(disc);
                break;
            }
            case SUN:
                path.addCircle(12f, 12f, 4f, Path.Direction.CW);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                    path.moveTo(12f + cx * 7f, 12f + cy * 7f);
                    path.lineTo(12f + cx * 9.5f, 12f + cy * 9.5f);
                }
                break;
            case IMAGE:
                path.addRoundRect(new RectF(3.5f, 5f, 20.5f, 19f), 3f, 3f, Path.Direction.CW);
                path.addCircle(9f, 10f, 1.6f, Path.Direction.CW);
                path.moveTo(4.5f, 17.5f);
                path.lineTo(9.5f, 13f);
                path.lineTo(13f, 16f);
                path.lineTo(16f, 13.5f);
                path.lineTo(20f, 17f);
                break;
            case FRAME:
                path.moveTo(4f, 9f); path.lineTo(4f, 5f); path.lineTo(8f, 5f);
                path.moveTo(16f, 5f); path.lineTo(20f, 5f); path.lineTo(20f, 9f);
                path.moveTo(20f, 15f); path.lineTo(20f, 19f); path.lineTo(16f, 19f);
                path.moveTo(8f, 19f); path.lineTo(4f, 19f); path.lineTo(4f, 15f);
                path.moveTo(8f, 13.5f); path.lineTo(16f, 13.5f);
                path.moveTo(9.5f, 10.5f); path.lineTo(14.5f, 10.5f);
                break;
            case BACK:
                path.moveTo(15f, 5f);
                path.lineTo(8f, 12f);
                path.lineTo(15f, 19f);
                break;
            case SPEAKER:
                path.moveTo(4f, 9.5f); path.lineTo(8f, 9.5f); path.lineTo(13f, 5f); path.lineTo(13f, 19f);
                path.lineTo(8f, 14.5f); path.lineTo(4f, 14.5f); path.close();
                path.moveTo(16.5f, 9f); path.quadTo(18.5f, 12f, 16.5f, 15f);
                path.moveTo(19f, 6.5f); path.quadTo(22.5f, 12f, 19f, 17.5f);
                break;
            case SLIDERS:
                path.moveTo(4f, 7f); path.lineTo(13f, 7f); path.moveTo(17f, 7f); path.lineTo(20f, 7f);
                path.addCircle(15f, 7f, 2f, Path.Direction.CW);
                path.moveTo(4f, 17f); path.lineTo(7f, 17f); path.moveTo(11f, 17f); path.lineTo(20f, 17f);
                path.addCircle(9f, 17f, 2f, Path.Direction.CW);
                break;
            case SHARE:
                path.moveTo(12f, 15f); path.lineTo(12f, 3.5f);
                path.moveTo(8f, 7.5f); path.lineTo(12f, 3.5f); path.lineTo(16f, 7.5f);
                path.moveTo(5f, 12f); path.lineTo(5f, 20f); path.lineTo(19f, 20f); path.lineTo(19f, 12f);
                break;
            case COPY:
                path.addRoundRect(new RectF(8f, 8f, 20f, 20f), 2.5f, 2.5f, Path.Direction.CW);
                path.moveTo(16f, 7.5f); path.lineTo(16f, 4f); path.lineTo(4f, 4f); path.lineTo(4f, 16f); path.lineTo(7.5f, 16f);
                break;
            case TRASH:
                path.moveTo(4.5f, 7f); path.lineTo(19.5f, 7f);
                path.moveTo(9.5f, 7f); path.lineTo(9.5f, 4.5f); path.lineTo(14.5f, 4.5f); path.lineTo(14.5f, 7f);
                path.moveTo(6.5f, 7f); path.lineTo(7.5f, 20f); path.lineTo(16.5f, 20f); path.lineTo(17.5f, 7f);
                path.moveTo(10f, 11f); path.lineTo(10f, 16f); path.moveTo(14f, 11f); path.lineTo(14f, 16f);
                break;
            case PULSE:
                path.moveTo(3f, 12f); path.lineTo(7f, 12f); path.lineTo(10f, 6f); path.lineTo(14f, 18f);
                path.lineTo(17f, 12f); path.lineTo(21f, 12f);
                break;
            case ALERT:
                path.addCircle(12f, 12f, 9f, Path.Direction.CW);
                path.moveTo(12f, 7.5f); path.lineTo(12f, 13f);
                path.moveTo(12f, 16.4f); path.lineTo(12f, 16.6f);
                break;
            case CAPTIONS:
                path.addRoundRect(new RectF(3f, 5f, 21f, 19f), 3f, 3f, Path.Direction.CW);
                path.moveTo(7f, 11f); path.lineTo(11f, 11f); path.moveTo(13.5f, 11f); path.lineTo(17f, 11f);
                path.moveTo(7f, 15f); path.lineTo(15f, 15f);
                break;
            case CLOUD:
                path.moveTo(7f, 18f); path.lineTo(17f, 18f);
                path.cubicTo(20f, 18f, 21.5f, 15.5f, 20.5f, 13f);
                path.cubicTo(19.8f, 11f, 18f, 10f, 16.3f, 10.3f);
                path.cubicTo(15.5f, 7.5f, 13f, 6f, 10.5f, 6.5f);
                path.cubicTo(7.8f, 7f, 6.3f, 9.3f, 6.5f, 11.8f);
                path.cubicTo(4.3f, 12.2f, 3f, 14f, 3.3f, 16f);
                path.cubicTo(3.6f, 17.3f, 5f, 18f, 7f, 18f);
                path.close();
                break;
            case FILE:
                path.moveTo(6f, 3f); path.lineTo(14.5f, 3f); path.lineTo(19f, 7.5f); path.lineTo(19f, 21f);
                path.lineTo(6f, 21f); path.close();
                path.moveTo(14f, 3.5f); path.lineTo(14f, 8f); path.lineTo(18.5f, 8f);
                break;
            case CLOSE:
                path.moveTo(6.5f, 6.5f); path.lineTo(17.5f, 17.5f);
                path.moveTo(17.5f, 6.5f); path.lineTo(6.5f, 17.5f);
                break;
            case BATTERY:
                path.addRoundRect(new RectF(3f, 8f, 18f, 16f), 2f, 2f, Path.Direction.CW);
                path.moveTo(21f, 11f); path.lineTo(21f, 13f);
                path.moveTo(6.5f, 11f); path.lineTo(6.5f, 13f); path.moveTo(9.5f, 11f); path.lineTo(9.5f, 13f);
                break;
            case PAUSE:
                path.moveTo(9f, 6f); path.lineTo(9f, 18f);
                path.moveTo(15f, 6f); path.lineTo(15f, 18f);
                break;
            case EYE:
                path.moveTo(2.5f, 12f);
                path.quadTo(12f, 2.5f, 21.5f, 12f);
                path.quadTo(12f, 21.5f, 2.5f, 12f);
                path.addCircle(12f, 12f, 3f, Path.Direction.CW);
                break;
            case SWAP:
                path.moveTo(4f, 8.5f); path.lineTo(19f, 8.5f); path.moveTo(15.5f, 5f); path.lineTo(19f, 8.5f); path.lineTo(15.5f, 12f);
                path.moveTo(20f, 15.5f); path.lineTo(5f, 15.5f); path.moveTo(8.5f, 12f); path.lineTo(5f, 15.5f); path.lineTo(8.5f, 19f);
                break;
            case REFRESH:
                path.addArc(new RectF(4.5f, 4.5f, 19.5f, 19.5f), -60f, 300f);
                path.moveTo(15.8f, 3.6f); path.lineTo(16.5f, 7.6f); path.lineTo(12.5f, 8.2f);
                break;
            case TEXT:
                path.moveTo(5f, 7f); path.lineTo(5f, 5f); path.lineTo(19f, 5f); path.lineTo(19f, 7f);
                path.moveTo(12f, 5f); path.lineTo(12f, 19f);
                path.moveTo(9f, 19f); path.lineTo(15f, 19f);
                break;
            case BOOK:
                path.moveTo(12f, 6.5f); path.quadTo(8f, 4f, 3.5f, 5f); path.lineTo(3.5f, 18.5f); path.quadTo(8f, 17.5f, 12f, 20f);
                path.quadTo(16f, 17.5f, 20.5f, 18.5f); path.lineTo(20.5f, 5f); path.quadTo(16f, 4f, 12f, 6.5f);
                path.lineTo(12f, 20f);
                break;
            case CLOCK:
                path.addCircle(12f, 12f, 8.5f, Path.Direction.CW);
                path.moveTo(12f, 7.5f); path.lineTo(12f, 12f); path.lineTo(15f, 14f);
                break;
            case SCROLL:
                path.addRoundRect(new RectF(6f, 2.5f, 18f, 21.5f), 3f, 3f, Path.Direction.CW);
                path.moveTo(9f, 8f); path.lineTo(15f, 8f); path.moveTo(9f, 11.5f); path.lineTo(15f, 11.5f);
                path.moveTo(9.5f, 16f); path.lineTo(12f, 18.5f); path.lineTo(14.5f, 16f);
                break;
            case SCREEN:
                path.addRoundRect(new RectF(6f, 2.5f, 18f, 21.5f), 3f, 3f, Path.Direction.CW);
                path.moveTo(9f, 7.5f); path.lineTo(15f, 7.5f); path.moveTo(9f, 11f); path.lineTo(15f, 11f);
                path.moveTo(9f, 14.5f); path.lineTo(13f, 14.5f);
                break;
            case MINUS:
                path.moveTo(6f, 12f); path.lineTo(18f, 12f);
                break;
            default:
                break;
        }
        if (kind == TRANSLATE) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setTextSize(17f);
            canvas.drawText("文", 12f, 18f, paint);
        } else {
            paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
            canvas.drawPath(path, paint);
        }
        canvas.restore();
    }
}
