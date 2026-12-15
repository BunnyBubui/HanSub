package th.hansub.live.capture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

import th.hansub.live.ImageTranslateActivity;

/**
 * One screen snapshot for "แปลหน้าจอครั้งเดียว". After the person allows screen sharing, a small floating
 * "จับภาพ" button appears over whatever app they switch to. Tapping it hides the button, takes one frame,
 * stops screen sharing at once and opens {@link ImageTranslateActivity} with the frame. The frame is written
 * only to this app's cache and deleted when the result page closes. Nothing runs after the snapshot.
 */
public final class SnapshotService extends Service {
    public static final String START = "th.hansub.live.snapshot.START";
    public static final String STOP = "th.hansub.live.snapshot.STOP";
    public static final String CONSENT = "consent";
    public static final String RESULT = "result";
    /** Optional: {@link #TARGET_ROI} sends the frame to the caption-area editor instead of the image page. */
    public static final String TARGET = "target";
    public static final String TARGET_ROI = "roi";
    public static volatile boolean active;
    private static final String CHANNEL = "hansub_snapshot";
    private static final int ID = 47;
    /** Without overlay permission there is no button, so the snapshot is taken after this delay. */
    private static final long COUNTDOWN_MS = 5000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private WindowManager windows;
    /** Window root stays attached (transparent) while the button is hidden, so the app still has a visible
     *  overlay window when it opens the result page; Android 15 only lets a background app start an
     *  activity in that case. */
    private FrameLayout bubble;
    private TextView button;
    private int width, height;
    private boolean taking, finished, forRoi;

    private final MediaProjection.Callback callback = new MediaProjection.Callback() {
        @Override public void onStop() { main.post(() -> finish(null, null)); }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (active || !START.equals(intent.getAction())) return START_NOT_STICKY;
        if (LiveScreenService.active()) { stopSelf(); return START_NOT_STICKY; }
        Intent consent = Build.VERSION.SDK_INT >= 33 ? intent.getParcelableExtra(CONSENT, Intent.class) : intent.getParcelableExtra(CONSENT);
        if (consent == null || intent.getIntExtra(RESULT, 0) != android.app.Activity.RESULT_OK) { stopSelf(); return START_NOT_STICKY; }
        active = true;
        forRoi = TARGET_ROI.equals(intent.getStringExtra(TARGET));
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "HanSub จับภาพครั้งเดียว", NotificationManager.IMPORTANCE_LOW));
            // Must be a foreground service of type mediaProjection before the projection is created (Android 14+).
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(ID, notification());
            MediaProjectionManager pm = getSystemService(MediaProjectionManager.class);
            projection = pm == null ? null : pm.getMediaProjection(android.app.Activity.RESULT_OK, consent);
            if (projection == null) throw new IllegalStateException("projection");
            projection.registerCallback(callback, main);
            thread = new HandlerThread("HanSubSnapshot");
            thread.start();
            worker = new Handler(thread.getLooper());
            DisplayMetrics m = getResources().getDisplayMetrics();
            int[] size = screenSize();
            float scale = Math.min(1f, ImageTranslateActivity.MAX_SIDE / (float) Math.max(size[0], size[1]));
            width = Math.max(1, Math.round(size[0] * scale));
            height = Math.max(1, Math.round(size[1] * scale));
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            // One virtual display per projection token: Android 14 forbids reusing it.
            display = projection.createVirtualDisplay("HanSubSnapshot", width, height, m.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, worker);
            if (display == null) throw new IllegalStateException("display");
            if (!showButton()) main.postDelayed(this::take, COUNTDOWN_MS);
        } catch (RuntimeException e) {
            finish(null, "เริ่มจับภาพไม่ได้: " + e.getClass().getSimpleName());
        }
        return START_NOT_STICKY;
    }

    private int[] screenSize() {
        WindowManager wm = getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            android.graphics.Rect b = wm.getMaximumWindowMetrics().getBounds();
            return new int[]{b.width(), b.height()};
        }
        DisplayMetrics m = new DisplayMetrics();
        //noinspection deprecation
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(m);
        return new int[]{Math.max(1, m.widthPixels), Math.max(1, m.heightPixels)};
    }

    private Notification notification() {
        PendingIntent stop = PendingIntent.getService(this, 3, new Intent(this, SnapshotService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle(forRoi ? "HanSub พร้อมจับภาพเพื่อเลือกพื้นที่ซับ" : "HanSub พร้อมจับภาพหนึ่งภาพ")
                .setContentText(Settings.canDrawOverlays(this)
                        ? "เปิดหน้าที่ต้องการ แล้วกดปุ่ม \"จับภาพ\" ที่ลอยอยู่"
                        : "จะจับภาพใน 5 วินาที เปิดหน้าที่ต้องการแปลได้เลย")
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "ยกเลิก", stop).build())
                .build();
    }

    /** A draggable pill. Returns false when overlay permission is missing. */
    private boolean showButton() {
        if (!Settings.canDrawOverlays(this)) return false;
        try {
            windows = getSystemService(WindowManager.class);
            float d = getResources().getDisplayMetrics().density;
            button = new TextView(this);
            button.setText("จับภาพ");
            button.setTextSize(16);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setTextColor(0xff04211e);
            button.setGravity(Gravity.CENTER);
            button.setPadding(Math.round(18 * d), Math.round(12 * d), Math.round(18 * d), Math.round(12 * d));
            button.setMinHeight(Math.round(48 * d));
            button.setContentDescription("จับภาพหน้าจอนี้แล้วแปล");
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xf25cc8b8);
            bg.setCornerRadius(28 * d);
            button.setBackground(bg);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            p.x = Math.round(12 * d);
            button.setOnTouchListener(new View.OnTouchListener() {
                float startX, startY, lastX, lastY;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            startX = lastX = e.getRawX();
                            startY = lastY = e.getRawY();
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            p.x -= Math.round(e.getRawX() - lastX);
                            p.y += Math.round(e.getRawY() - lastY);
                            lastX = e.getRawX();
                            lastY = e.getRawY();
                            try { windows.updateViewLayout(bubble, p); } catch (RuntimeException ignored) { }
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (Math.abs(e.getRawX() - startX) < 12 * d && Math.abs(e.getRawY() - startY) < 12 * d) {
                                v.performClick();
                                take();
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            bubble = new FrameLayout(this);
            bubble.addView(button);
            windows.addView(bubble, p);
            return true;
        } catch (RuntimeException e) {
            button = null;
            bubble = null;
            return false;
        }
    }

    /** Hides the button but keeps its (now empty, transparent) window. */
    private void hideButton() {
        if (button != null) button.setVisibility(View.INVISIBLE);
    }

    private void removeBubble() {
        if (windows != null && bubble != null) {
            try { windows.removeViewImmediate(bubble); } catch (RuntimeException ignored) { }
        }
        bubble = null;
        button = null;
    }

    /** Hides the button first, waits for the screen to redraw without it, then reads the newest frame. */
    private void take() {
        if (taking || finished) return;
        taking = true;
        hideButton();
        worker.postDelayed(() -> {
            String path = null, error = null;
            try (Image image = reader.acquireLatestImage()) {
                if (image == null) {
                    error = "ยังไม่ได้รับภาพจากหน้าจอ ลองใหม่อีกครั้ง";
                } else {
                    Bitmap bitmap = toBitmap(image);
                    File dir = new File(getCacheDir(), "snapshots");
                    if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("cache");
                    File file = new File(dir, "snapshot.png");
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    } finally {
                        bitmap.recycle();
                    }
                    path = file.getAbsolutePath();
                }
            } catch (Exception | OutOfMemoryError e) {
                error = "บันทึกภาพไม่สำเร็จ: " + e.getClass().getSimpleName();
            }
            final String done = path, failed = error;
            main.post(() -> finish(done, failed));
        }, 350);
    }

    /** RGBA_8888 rows can be padded; copy row by row into a tight bitmap. */
    private static Bitmap toBitmap(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int w = image.getWidth(), h = image.getHeight();
        int pixelStride = plane.getPixelStride(), rowStride = plane.getRowStride();
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * rowStride;
            for (int x = 0; x < w; x++) {
                int i = row + x * pixelStride;
                int r = buffer.get(i) & 0xff, g = buffer.get(i + 1) & 0xff, b = buffer.get(i + 2) & 0xff;
                pixels[y * w + x] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    /** Stops sharing first, then opens the result page (or reports why there is none). */
    private void finish(String path, String error) {
        if (finished) return;
        finished = true;
        boolean hadBubble = bubble != null;
        releaseCapture();
        if (path != null || error != null) {
            Intent open = new Intent(this, forRoi ? CaptureActivity.class : ImageTranslateActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (path != null) open.putExtra(forRoi ? CaptureActivity.EXTRA_BACKGROUND : ImageTranslateActivity.EXTRA_SNAPSHOT, path);
            if (error != null) open.putExtra(forRoi ? CaptureActivity.EXTRA_BACKGROUND_NOTE : ImageTranslateActivity.EXTRA_SNAPSHOT_NOTE, error);
            try { startActivity(open); } catch (RuntimeException ignored) { }
            // Without an overlay window Android may block the page from opening; leave a tap-to-open notice.
            if (!hadBubble) notifyResult(open);
        }
        removeBubble();
        stopSelf();
    }

    private void notifyResult(Intent open) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        PendingIntent tap = PendingIntent.getActivity(this, 4, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(ID + 1, new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("HanSub จับภาพแล้ว")
                .setContentText("แตะเพื่อดูคำแปล")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build());
    }

    /** Stops screen sharing and frees the frame buffers. */
    private void releaseCapture() {
        main.removeCallbacksAndMessages(null);
        if (display != null) { display.release(); display = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (projection != null) {
            projection.unregisterCallback(callback);
            projection.stop();
            projection = null;
        }
        if (thread != null) { thread.quitSafely(); thread = null; }
    }

    @Override public void onDestroy() {
        if (!finished) { finished = true; releaseCapture(); }
        removeBubble();
        active = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
