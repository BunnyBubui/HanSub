package th.hansub.live.capture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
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
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import th.hansub.live.Glass;
import th.hansub.live.R;
import th.hansub.live.diagnostics.SessionMetrics;
import th.hansub.live.ocr.PageOcr;
import th.hansub.live.overlay.FloatingControls;
import th.hansub.live.overlay.InlineOverlay;
import th.hansub.live.overlay.TranslationPainter;
import th.hansub.live.session.LiveMode;
import th.hansub.live.session.SessionMachine;
import th.hansub.live.session.SessionState;
import th.hansub.live.tracking.Box;
import th.hansub.live.tracking.FrameDiffer;
import th.hansub.live.tracking.RegionTracker;
import th.hansub.live.tracking.SettleGate;
import th.hansub.live.translation.Glossaries;
import th.hansub.live.translation.LanguageRouter;
import th.hansub.live.translation.MlKitProvider;
import th.hansub.live.translation.TranslationRouter;

/**
 * Live screen translation: Screen, Scroll and Region modes. The person allows screen sharing for this one
 * session (a new consent every time); frames go through change detection, OCR when the picture has settled,
 * region tracking, the translation router, and translations are drawn where the text was.
 * <p>
 * Order of work per sampled frame (worker thread):
 * skip if not running → brightness grid with HanSub's own overlay masked out → if nothing changed, slow down →
 * if it changed, hide the translations in the changed area and wait for the page to settle → read the settled
 * frame (cropped to the region in Region mode) → reconcile with the tracked regions → translate what is new →
 * draw only results whose session generation and region version still match.
 * <p>
 * Frames, recognised text and translations stay in memory and are never logged. The session stops when the
 * person stops it (toolbar, notification, app), when Android ends the screen sharing, or when the service ends.
 */
public final class LiveScreenService extends Service implements FloatingControls.Actions {
    public static final String START = "th.hansub.live.screen.START", STOP = "th.hansub.live.screen.STOP",
            PAUSE = "th.hansub.live.screen.PAUSE", REFRESH = "th.hansub.live.screen.REFRESH";
    public static final String EXTRA_CONSENT = "consent", EXTRA_RESULT = "result";
    public static final String PREF_MODE = "live_mode", PREF_SOURCE = "live_source", PREF_TARGET = "live_target";
    private static final String CHANNEL = "hansub_live_screen";
    private static final int ID = 303;
    /** Longest wait for a page that never stops moving (a video next to text) before it is read anyway. */
    private static final long SETTLE_CEILING = 1500;
    /** Frames are captured at most this many pixels on the long side; enough for small Chinese text. */
    private static final int MAX_SIDE = 2000;
    private static final int MAX_IN_FLIGHT = 6;

    /** For the app's pages: what the session is doing now. */
    public static volatile SessionState current = SessionState.IDLE;
    public static volatile String note = "";
    public static volatile String lastMetrics = "";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SessionMachine machine = new SessionMachine();
    private final SessionMetrics metrics = new SessionMetrics();
    private final RegionTracker tracker = new RegionTracker();
    private final SettleGate gate = new SettleGate();
    private final Object frameLock = new Object(), scanLock = new Object();

    private HandlerThread thread;
    private Handler worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private int frameW, frameH, screenW, screenH, density;
    private FrameDiffer differ;
    private CoordinateMapper mapper;
    private PageOcr ocr;
    private MlKitProvider direct, pivot;
    private TranslationRouter router;
    private InlineOverlay overlay;
    private FloatingControls controls;
    private RoiPlacer placer;
    private LanguageRouter.Sticky sticky;

    private volatile LiveMode mode = LiveMode.SCROLL;
    private volatile String source = LanguageRouter.AUTO, target = LanguageRouter.TH;
    private volatile CaptureRegion region;
    private volatile boolean closing, placing, autoPaused;
    /** HanSub's own drawing (cards and toolbar) in frame pixels, refreshed on the main thread. */
    private volatile List<Box> exclusion = new ArrayList<>();
    private boolean[] regionMask;
    private long lastSample, lastChangeAt, interval = 250;
    private int blackFrames, originX, originY;
    private boolean pendingFull = true;
    private final List<Box> pendingDirty = new ArrayList<>();

    /** Translation shown for a region: the region version it belongs to and the text. Main thread only. */
    private static final class Shown {
        final int version;
        final String text;

        Shown(int version, String text) {
            this.version = version;
            this.text = text;
        }
    }

    private final Map<Long, Shown> translations = new HashMap<>();
    private final Set<String> inFlight = new HashSet<>();
    private final Map<Long, Long> firstSeen = new HashMap<>();
    /** Regions whose card was hidden because the page changed there; shown again only after the next read confirms them. */
    private final Set<Long> unverified = new HashSet<>();

    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override public void onStop() {
            main.post(() -> {
                note = "Android หยุดการแชร์หน้าจอแล้ว";
                machine.move(SessionState.PERMISSION_REVOKED);
                stopSelf();
            });
        }

        @Override public void onCapturedContentResize(int width, int height) {
            if (!closing && width > 0 && height > 0) worker().post(() -> resize(width, height));
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                if (machine.state() == SessionState.RUNNING || machine.state() == SessionState.PROTECTED_CONTENT) {
                    autoPaused = true;
                    pause();
                }
            } else if (Intent.ACTION_USER_PRESENT.equals(i.getAction()) && autoPaused) {
                autoPaused = false;
                resume();
            }
        }
    };

    public static boolean active() { return current != SessionState.IDLE; }

    @Override public IBinder onBind(Intent intent) { return null; }

    private Handler worker() { return worker != null ? worker : main; }

    private SharedPreferences prefs() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    @Override public void onCreate() {
        super.onCreate();
        machine.setListener((from, to) -> {
            current = to;
            main.post(this::refreshUi);
        });
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? STOP : intent.getAction();
        if (STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (PAUSE.equals(action)) {
            pauseOrResume();
            return START_NOT_STICKY;
        }
        if (REFRESH.equals(action)) {
            refresh();
            return START_NOT_STICKY;
        }
        if (!START.equals(action) || machine.state() != SessionState.IDLE) return START_NOT_STICKY;
        Intent consent = Build.VERSION.SDK_INT >= 33 ? intent.getParcelableExtra(EXTRA_CONSENT, Intent.class) : intent.getParcelableExtra(EXTRA_CONSENT);
        if (consent == null || intent.getIntExtra(EXTRA_RESULT, 0) != android.app.Activity.RESULT_OK) {
            fail("ไม่ได้รับสิทธิ์แชร์หน้าจอ");
            return START_NOT_STICKY;
        }
        if (CaptureService.active || SnapshotService.active || prefs().getBoolean("running", false)) {
            fail("หยุดการแปลซับหรือเสียงก่อน แล้วค่อยเริ่มแปลหน้าจอ");
            return START_NOT_STICKY;
        }
        machine.move(SessionState.STARTING);
        note = "";
        try {
            createChannel();
            // Android 14+: the service must be a mediaProjection foreground service before the projection exists.
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(ID, notification());
            MediaProjectionManager pm = getSystemService(MediaProjectionManager.class);
            projection = pm == null ? null : pm.getMediaProjection(android.app.Activity.RESULT_OK, consent);
            if (projection == null) throw new IllegalStateException("projection");
            // The callback must be registered before the virtual display is created (Android 14).
            projection.registerCallback(projectionCallback, main);
            loadSettings();
            Glass.JADE = Glass.jadeSaved(this);
            Glass.set(Glass.wantsLight(Glass.choice(this),
                    (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES));
            TranslationPainter painter = new TranslationPainter(this);
            painter.setTheme(Glass.LIGHT, Glass.ACCENT);
            overlay = new InlineOverlay(this, painter);
            if (!overlay.open()) {
                note = "ต้องอนุญาตแสดงทับแอปอื่นก่อน";
                machine.move(SessionState.ERROR);
                stopSelf();
                return START_NOT_STICKY;
            }
            controls = new FloatingControls(this, this, overlay);
            controls.open();
            applyStyle();
            th.hansub.live.studio.OverlayProfiles.prefs(this).registerOnSharedPreferenceChangeListener(studioListener);
            thread = new HandlerThread("HanSubLiveScreen");
            thread.start();
            worker = new Handler(thread.getLooper());
            density = getResources().getDisplayMetrics().densityDpi;
            int[] size = screenSize();
            ocr = new PageOcr();
            ocr.warmUp(ocrLanguage());
            setupTranslation();
            configure(size[0], size[1], true);
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenReceiver, f);
            machine.move(SessionState.RUNNING);
            gate.force(SystemClock.elapsedRealtime());
            if (mode == LiveMode.REGION && region == null) openPlacer();
        } catch (RuntimeException e) {
            fail("เริ่มแปลหน้าจอไม่ได้: " + e.getClass().getSimpleName());
        }
        return START_NOT_STICKY;
    }

    private void fail(String why) {
        note = why;
        if (machine.state() == SessionState.IDLE) machine.move(SessionState.STARTING);
        machine.move(SessionState.ERROR);
        stopSelf();
    }

    private void loadSettings() {
        SharedPreferences p = prefs();
        mode = LiveMode.parse(p.getString(PREF_MODE, LiveMode.SCROLL.name()));
        source = p.getString(PREF_SOURCE, LanguageRouter.AUTO);
        target = p.getString(PREF_TARGET, LanguageRouter.TH);
        if (LanguageRouter.TH.equals(source)) source = LanguageRouter.AUTO;
        sticky = new LanguageRouter.Sticky(source);
        region = savedRegion(isLandscape());
    }

    private boolean isLandscape() {
        int[] s = screenSize();
        return s[0] > s[1];
    }

    private CaptureRegion savedRegion(boolean landscape) {
        String v = prefs().getString(landscape ? "live_region_land" : "live_region_port", null);
        if (v == null) return null;
        try {
            return CaptureRegion.decode(v);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Takes the Overlay Studio profiles (screen translations and edge effect); called again whenever they change. */
    private void applyStyle() {
        if (overlay == null) return;
        th.hansub.live.studio.OverlayProfile screen = th.hansub.live.studio.OverlayProfiles.load(this, th.hansub.live.studio.OverlayTarget.SCREEN_OCR);
        th.hansub.live.studio.OverlayProfile edge = th.hansub.live.studio.OverlayProfiles.load(this, th.hansub.live.studio.OverlayTarget.EDGE);
        overlay.setProfiles(screen, edge);
        int fromStudio = screen.style.choice(th.hansub.live.studio.StyleKeys.DISPLAY) == th.hansub.live.studio.StyleKeys.DISPLAY_BOTH
                ? InlineOverlay.VIEW_BILINGUAL : InlineOverlay.VIEW_TRANSLATED;
        overlay.setView(prefs().getInt("overlay_view", fromStudio));
        if (controls != null) controls.setProfile(th.hansub.live.studio.OverlayProfiles.load(this, th.hansub.live.studio.OverlayTarget.CONTROLS));
        updateExclusion();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener studioListener = (p, key) -> main.post(this::applyStyle);

    private void setupTranslation() {
        boolean wifiOnly = prefs().getBoolean("wifi_only", false);
        direct = new MlKitProvider(false, wifiOnly);
        pivot = new MlKitProvider(true, wifiOnly);
        TranslationRouter.Scheduler scheduler = (task, delay) -> {
            main.postDelayed(task, delay);
            return () -> main.removeCallbacks(task);
        };
        router = new TranslationRouter(direct, pivot, SystemClock::elapsedRealtime, scheduler, 6000);
        router.setGlossary(Glossaries.load(this), Glossaries.applyLocally(this));
    }

    private String ocrLanguage() {
        return LanguageRouter.JA.equals(source) || LanguageRouter.KO.equals(source) ? source : LanguageRouter.ZH;
    }

    // ---- capture ---------------------------------------------------------------------------------------------

    private int[] screenSize() {
        WindowManager wm = getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            android.graphics.Rect b = wm.getMaximumWindowMetrics().getBounds();
            return new int[]{b.width(), b.height()};
        }
        DisplayMetrics dm = new DisplayMetrics();
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
        else dm.setTo(getResources().getDisplayMetrics());
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private void configure(int sw, int sh, boolean initial) {
        synchronized (frameLock) {
            if (closing || sw <= 0 || sh <= 0) return;
            screenW = sw;
            screenH = sh;
            double scale = Math.min(1.0, MAX_SIDE / (double) Math.max(sw, sh));
            int w = Math.max(1, (int) Math.round(sw * scale)), h = Math.max(1, (int) Math.round(sh * scale));
            ImageReader next = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
            if (initial) {
                display = projection.createVirtualDisplay("HanSubLive", w, h, density,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, next.getSurface(), null, worker);
                if (display == null) {
                    next.close();
                    throw new IllegalStateException("display");
                }
            } else {
                // Resize the display that exists; a new one would need a new consent (Android 14).
                display.setSurface(null);
                display.resize(w, h, density);
                display.setSurface(next.getSurface());
            }
            if (reader != null) {
                reader.setOnImageAvailableListener(null, null);
                reader.close();
            }
            reader = next;
            frameW = w;
            frameH = h;
            differ = FrameDiffer.forFrame(w, h, 18);
            regionMask = null;
            next.setOnImageAvailableListener(this::onImage, worker);
        }
        main.post(() -> {
            int[] o = overlay == null ? new int[2] : overlay.origin();
            originX = o[0];
            originY = o[1];
            mapper = new CoordinateMapper(frameW, frameH, screenW, screenH, originX, originY);
            if (!initial) {
                region = savedRegion(screenW > screenH);
                startOver();
                if (controls != null) controls.onRotated();
            }
        });
    }

    private void resize(int w, int h) {
        if (w == screenW && h == screenH) return;
        try {
            configure(w, h, false);
        } catch (RuntimeException e) {
            main.post(() -> fail("ปรับขนาดการจับภาพไม่สำเร็จ"));
        }
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Android 14+ reports the new size through onCapturedContentResize; older versions only through here.
        if (Build.VERSION.SDK_INT < 34 && display != null && !closing) {
            int[] s = screenSize();
            worker().post(() -> resize(s[0], s[1]));
        }
    }

    /** Thermal and battery saver slow sampling down; the starting rates are tuning points, not guarantees. */
    private long throttle(long base) {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm == null) return base;
        double k = 1;
        if (Build.VERSION.SDK_INT >= 29) {
            int t = pm.getCurrentThermalStatus();
            if (t >= PowerManager.THERMAL_STATUS_SEVERE) k = 3;
            else if (t >= PowerManager.THERMAL_STATUS_MODERATE) k = 2;
        }
        if (pm.isPowerSaveMode()) k = Math.max(k, 1.5);
        return (long) (base * k);
    }

    private void onImage(ImageReader from) {
        synchronized (frameLock) {
            if (closing || from != reader) return;
            Image image = null;
            try {
                image = from.acquireLatestImage();
                if (image == null) return;
                metrics.frame();
                if (placing || !machine.state().capturing()) return;
                long now = SystemClock.elapsedRealtime();
                if (now - lastSample < interval) return;
                lastSample = now;
                metrics.sampled();
                analyse(image, now);
            } catch (RuntimeException e) {
                main.post(() -> fail("อ่านภาพหน้าจอไม่สำเร็จ: " + e.getClass().getSimpleName()));
            } finally {
                if (image != null) image.close();
            }
        }
    }

    /** Hold {@link #frameLock}. */
    private void analyse(Image image, long now) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int rowStride = plane.getRowStride(), pixelStride = plane.getPixelStride();
        int w = image.getWidth(), h = image.getHeight();
        if (w != frameW || h != frameH) return;
        List<Box> own = exclusion;
        boolean[] mask = differ.mask(own, w, h);
        if (overlay != null && overlay.glowShown()) maskBorder(mask);
        if (mode == LiveMode.REGION && region != null) {
            if (regionMask == null) regionMask = outside(region.pixels(w, h));
            for (int i = 0; i < mask.length; i++) mask[i] |= regionMask[i];
        }
        FrameDiffer.Change c = differ.compare(differ.grid(buffer, rowStride, pixelStride, w, h), mask);
        // Protected windows (FLAG_SECURE, DRM video) arrive as black frames. A dark video scene is not black
        // everywhere for a second, so three black samples in a row are needed.
        // Only the whole screen tells this apart: a chosen region over black letterbox bars is black between captions.
        if (c.black > 0.985 && mode != LiveMode.REGION) {
            metrics.protectedFrame();
            if (++blackFrames == 3) main.post(this::enterProtected);
            return;
        }
        if (blackFrames >= 3) main.post(this::leaveProtected);
        blackFrames = 0;
        if (c.any()) {
            lastChangeAt = now;
            interval = throttle(mode.activeInterval);
            gate.changed(now);
            boolean full = c.first || c.scrolled || c.fraction > 0.35;
            List<Box> dirty = full ? null : differ.dirtyBoxes(c.dirty, w, h);
            main.post(() -> onChanged(full, dirty));
        } else {
            metrics.idle();
            if (now - lastChangeAt > 3000) interval = throttle(mode.idleInterval());
        }
        if (!gate.ready(now, mode.settle, SETTLE_CEILING)) return;
        if (ocr == null || ocr.busy()) {
            metrics.busy();
            return;
        }
        if (inFlightCount() >= MAX_IN_FLIGHT) {
            metrics.busy();
            return;
        }
        boolean full;
        List<Box> areas;
        synchronized (scanLock) {
            full = pendingFull;
            areas = new ArrayList<>(pendingDirty);
            pendingFull = false;
            pendingDirty.clear();
        }
        gate.consumed();
        scan(buffer, rowStride, pixelStride, w, h, now, full ? null : areas, own);
    }

    private int inFlightCount() {
        synchronized (inFlight) { return inFlight.size(); }
    }

    private void maskBorder(boolean[] mask) {
        int cols = differ.cols, rows = differ.rows;
        for (int x = 0; x < cols; x++) {
            mask[x] = true;
            mask[(rows - 1) * cols + x] = true;
        }
        for (int y = 0; y < rows; y++) {
            mask[y * cols] = true;
            mask[y * cols + cols - 1] = true;
        }
    }

    private boolean[] outside(int[] rect) {
        boolean[] m = new boolean[differ.cols * differ.rows];
        java.util.Arrays.fill(m, true);
        boolean[] inside = differ.mask(java.util.Collections.singletonList(new Box(rect[0], rect[1], rect[2], rect[3])), frameW, frameH);
        for (int i = 0; i < m.length; i++) m[i] = !inside[i];
        return m;
    }

    /** Copies the frame (or the chosen region) into a bitmap and hands it to OCR. Hold {@link #frameLock}. */
    private void scan(ByteBuffer buffer, int rowStride, int pixelStride, int w, int h, long now, List<Box> areas, List<Box> own) {
        Bitmap padded = null, bitmap;
        int dx = 0, dy = 0;
        float scale = 1f;
        try {
            int stridePixels = rowStride / pixelStride;
            padded = Bitmap.createBitmap(stridePixels, h, Bitmap.Config.ARGB_8888);
            buffer.rewind();
            ByteBuffer source = buffer;
            int need = rowStride * h;
            if (buffer.remaining() < need) {
                // Some devices leave out the padding after the last row; copy into a buffer of the full size.
                ByteBuffer copy = ByteBuffer.allocate(need);
                copy.put(buffer);
                copy.rewind();
                source = copy;
            }
            padded.copyPixelsFromBuffer(source);
            buffer.rewind();
            int[] crop = mode == LiveMode.REGION && region != null ? region.pixels(w, h) : new int[]{0, 0, w, h};
            dx = crop[0];
            dy = crop[1];
            int cw = crop[2] - crop[0], ch = crop[3] - crop[1];
            // Small regions are enlarged (up to 2×) so small characters reach a size ML Kit reads well.
            if (cw < 900) scale = Math.min(2f, 900f / cw);
            Bitmap cut = Bitmap.createBitmap(padded, dx, dy, cw, ch);
            if (scale > 1.01f) {
                bitmap = Bitmap.createScaledBitmap(cut, Math.round(cw * scale), Math.round(ch * scale), true);
                if (bitmap != cut) cut.recycle();
            } else {
                bitmap = cut;
                scale = 1f;
            }
            if (padded != bitmap) padded.recycle();
            padded = null;
        } catch (RuntimeException | OutOfMemoryError e) {
            if (padded != null) padded.recycle();
            metrics.busy();
            synchronized (scanLock) { pendingFull = true; }
            gate.force(now);
            return;
        }
        metrics.scan();
        long generation = machine.generation();
        boolean started = ocr.read(bitmap, dx, dy, scale, ocrLanguage(), main::post, now,
                (blocks, ms, error) -> onOcr(blocks, ms, error, generation, areas, own, now));
        if (!started) {
            synchronized (scanLock) {
                if (areas == null) pendingFull = true;
                else pendingDirty.addAll(areas);
            }
            gate.force(now);
        }
    }

    // ---- main thread: tracking, translation, drawing -----------------------------------------------------------

    /** The page changed: hide translations that may now be wrong, before the next read. */
    private void onChanged(boolean full, List<Box> dirty) {
        if (closing || mapper == null) return;
        long now = SystemClock.elapsedRealtime();
        boolean hid = false;
        synchronized (scanLock) {
            if (full) pendingFull = true;
            else pendingDirty.addAll(dirty);
        }
        for (RegionTracker.Region r : tracker.regions()) {
            boolean stale = full;
            if (!stale) for (Box d : dirty) if (d.inset(4).intersects(r.box)) { stale = true; break; }
            if (stale && (overlay.has(r.id) || translations.containsKey(r.id))) {
                overlay.removeNow(r.id);
                translations.remove(r.id);
                unverified.add(r.id);
                hid = true;
            }
        }
        if (hid) {
            // Reads and translations started before this change could land on the old place: drop them.
            machine.invalidate();
            metrics.stale();
            gate.hidden(now);
            updateExclusion();
        }
        overlay.setGlow(InlineOverlay.GLOW_WORKING);
    }

    private void onOcr(List<PageOcr.Block> blocks, long ms, Throwable error, long generation, List<Box> scanned, List<Box> own, long frameTime) {
        if (closing || mapper == null) return;
        if (!machine.current(generation)) {
            metrics.stale();
            // The read was overtaken by a change; read its areas again with the next frame.
            synchronized (scanLock) {
                if (scanned == null) pendingFull = true;
                else pendingDirty.addAll(scanned);
            }
            gate.force(SystemClock.elapsedRealtime());
            return;
        }
        metrics.ocr.add(ms);
        if (error != null) {
            note = "อ่านข้อความไม่สำเร็จ จะลองใหม่";
            return;
        }
        List<RegionTracker.Seen> seen = new ArrayList<>();
        for (PageOcr.Block b : blocks) {
            if (ownDrawing(b.box, own)) continue;
            if (!LanguageRouter.readable(b.text, source)) continue;
            seen.add(new RegionTracker.Seen(b.box, b.text));
        }
        RegionTracker.Update u = tracker.reconcile(seen, scanned, visibleFrameBoxes());
        // This read started after the last change: regions in the areas it read are now confirmed or removed.
        java.util.Iterator<Long> it = unverified.iterator();
        while (it.hasNext()) {
            RegionTracker.Region r = tracker.get(it.next());
            if (r == null || scanned == null) {
                it.remove();
                continue;
            }
            for (Box a : scanned) {
                if (a.intersects(r.box)) {
                    it.remove();
                    break;
                }
            }
        }
        for (Long id : u.removed) {
            overlay.removeNow(id);
            translations.remove(id);
            firstSeen.remove(id);
        }
        for (RegionTracker.Region r : u.needsTranslation()) firstSeen.put(r.id, frameTime);
        showAndRequest();
        overlay.setGlow(inFlightCount() > 0 ? InlineOverlay.GLOW_WORKING : InlineOverlay.GLOW_IDLE);
        if (blocks.isEmpty() && tracker.regions().isEmpty()) note = "ไม่พบข้อความที่อ่านได้บนหน้านี้";
        else note = "";
        refreshUi();
    }

    /** Text found under HanSub's own cards or toolbar is HanSub's drawing (self-capture), not the page. */
    private static boolean ownDrawing(Box b, List<Box> own) {
        for (Box o : own) if (b.coveredBy(o) >= 0.5) return true;
        return false;
    }

    private List<Box> visibleFrameBoxes() {
        List<Box> out = new ArrayList<>();
        for (Box b : overlay.drawnBoxes()) out.add(mapper.toFrame(b));
        return out;
    }

    /** Shows every tracked region that has a translation, and asks for the ones that do not. */
    private void showAndRequest() {
        syncMapper();
        for (RegionTracker.Region r : RegionTracker.readingOrder(tracker.regions())) {
            if (unverified.contains(r.id)) continue;
            Shown s = translations.get(r.id);
            if (s != null && s.version == r.version) {
                overlay.upsert(r.id, mapper.toView(r.box), s.text, r.text);
                continue;
            }
            if (inFlightCount() >= MAX_IN_FLIGHT) break;
            request(r);
        }
        updateExclusion();
    }

    private void request(RegionTracker.Region r) {
        String key = r.id + ":" + r.version;
        synchronized (inFlight) {
            if (!inFlight.add(key)) return;
            metrics.queue(inFlight.size());
        }
        long generation = machine.generation();
        String src = sticky.decide(r.text, source);
        router.translate(r.text, src, target, result -> main.post(() -> {
            synchronized (inFlight) {
                inFlight.remove(key);
                metrics.queue(inFlight.size());
            }
            if (closing) return;
            RegionTracker.Region now = tracker.get(r.id);
            if (!machine.current(generation) || now == null || now.version != r.version) {
                metrics.stale();
                showAndRequest();
                return;
            }
            if (result.status == TranslationRouter.Status.CACHED) metrics.cacheHit();
            else metrics.translated();
            metrics.translate.add(result.latencyMs);
            Long seenAt = firstSeen.remove(r.id);
            if (seenAt != null) metrics.endToEnd.add(SystemClock.elapsedRealtime() - seenAt);
            if (result.status == TranslationRouter.Status.SAME_LANGUAGE) {
                translations.put(r.id, new Shown(r.version, result.text));
            } else if (result.ok()) {
                translations.put(r.id, new Shown(r.version, result.text));
                overlay.upsert(r.id, mapper.toView(now.box), result.text, now.text);
            } else {
                note = result.status == TranslationRouter.Status.FAILED
                        ? "แปลบางส่วนไม่สำเร็จ ตรวจว่าโหลดชุดภาษาแล้ว" : "บางข้อความแปลไม่ได้";
            }
            showAndRequest();
            if (inFlightCount() == 0) overlay.setGlow(InlineOverlay.GLOW_IDLE);
            lastMetrics = metrics.summary();
        }));
    }

    /**
     * Keeps the mapping in step with where the overlay window really is. Its position is only known once the
     * window has been laid out, and some phones keep overlays below the status bar.
     */
    private void syncMapper() {
        if (overlay == null || overlay.width() == 0 || frameW == 0) return;
        int[] o = overlay.origin();
        if (mapper == null || o[0] != originX || o[1] != originY) {
            originX = o[0];
            originY = o[1];
            mapper = new CoordinateMapper(frameW, frameH, screenW, screenH, originX, originY);
        }
    }

    /** Recomputes the areas of the frame that show HanSub's own drawing. */
    private void updateExclusion() {
        syncMapper();
        if (mapper == null || overlay == null) return;
        List<Box> out = visibleFrameBoxes();
        Box bar = controls == null ? null : controls.bounds();
        if (bar != null) {
            int[] o = overlay.origin();
            out.add(mapper.toFrame(bar.offset(-o[0], -o[1])));
        }
        exclusion = out;
    }

    private void startOver() {
        machine.invalidate();
        tracker.clear();
        translations.clear();
        firstSeen.clear();
        unverified.clear();
        synchronized (inFlight) { inFlight.clear(); }
        if (overlay != null) overlay.removeAll();
        synchronized (frameLock) {
            if (differ != null) differ.reset();
            regionMask = null;
        }
        synchronized (scanLock) {
            pendingFull = true;
            pendingDirty.clear();
        }
        long now = SystemClock.elapsedRealtime();
        gate.hidden(now);
        gate.force(now);
        updateExclusion();
    }

    private void enterProtected() {
        if (machine.move(SessionState.PROTECTED_CONTENT)) {
            note = "แอปนี้ไม่อนุญาตให้จับภาพหน้าจอ HanSub จะไม่พยายามข้ามการป้องกัน";
            tracker.clear();
            translations.clear();
            overlay.removeAll();
            updateExclusion();
        }
    }

    private void leaveProtected() {
        if (machine.state() == SessionState.PROTECTED_CONTENT && machine.move(SessionState.RUNNING)) {
            note = "";
            startOver();
        }
    }

    // ---- toolbar actions ----------------------------------------------------------------------------------------

    private void pause() {
        if (machine.move(SessionState.PAUSED)) {
            // While paused nothing is checked, so translations could end up over the wrong text: hide them.
            overlay.removeAll();
            overlay.setGlow(InlineOverlay.GLOW_PAUSED);
            updateExclusion();
        }
    }

    private void resume() {
        if (machine.move(SessionState.RUNNING)) {
            overlay.setGlow(InlineOverlay.GLOW_WORKING);
            startOver();
        }
    }

    @Override public void pauseOrResume() {
        autoPaused = false;
        if (machine.state() == SessionState.PAUSED) resume();
        else pause();
    }

    @Override public void refresh() {
        if (machine.state().capturing()) startOver();
    }

    @Override public void cycleView() {
        int v = (overlay.view() + 1) % 3;
        overlay.setView(v);
        prefs().edit().putInt("overlay_view", v).apply();
        updateExclusion();
        refreshUi();
    }

    @Override public void stop() { stopSelf(); }

    @Override public void customize() {
        // The overlay is visible, so Android lets this service open the Studio over the app being translated.
        try {
            startActivity(new Intent(this, th.hansub.live.OverlayStudioActivity.class)
                    .putExtra(th.hansub.live.OverlayStudioActivity.EXTRA_TARGET, th.hansub.live.studio.OverlayTarget.SCREEN_OCR.name())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            note = "เปิดหน้าปรับแต่งไม่ได้ เปิดจากแอป HanSub แทน";
            refreshUi();
        }
    }

    @Override public void mode(LiveMode m) {
        if (m == mode && !(m == LiveMode.REGION)) return;
        mode = m;
        prefs().edit().putString(PREF_MODE, m.name()).apply();
        interval = m.activeInterval;
        if (m == LiveMode.REGION) openPlacer();
        else startOver();
        refreshUi();
    }

    @Override public void cycleSource() {
        String[] all = LanguageRouter.SOURCES;
        setLanguages(all[(indexOf(all, source) + 1) % all.length], target);
    }

    @Override public void cycleTarget() {
        String[] all = LanguageRouter.TARGETS;
        setLanguages(source, all[(indexOf(all, target) + 1) % all.length]);
    }

    @Override public void swap() {
        String newSource = target, newTarget = LanguageRouter.AUTO.equals(source) ? sticky.current() : source;
        if (LanguageRouter.TH.equals(newSource)) {
            // ML Kit text recognition does not read Thai, so Thai cannot be the screen's source language.
            note = "อ่านภาษาไทยบนหน้าจอไม่ได้ จึงสลับไม่ได้";
            refreshUi();
            return;
        }
        setLanguages(newSource, newTarget);
    }

    private static int indexOf(String[] all, String v) {
        for (int i = 0; i < all.length; i++) if (all[i].equals(v)) return i;
        return 0;
    }

    private void setLanguages(String s, String t) {
        source = s;
        target = t;
        sticky = new LanguageRouter.Sticky(s);
        prefs().edit().putString(PREF_SOURCE, s).putString(PREF_TARGET, t).apply();
        if (ocr != null) ocr.warmUp(ocrLanguage());
        startOver();
        refreshUi();
    }

    private void openPlacer() {
        if (placer != null && placer.isOpen()) return;
        boolean landscape = screenW > screenH;
        CaptureRegion start = region != null ? region : new CaptureRegion(80, 300, 920, 700);
        placer = new RoiPlacer(this, new RoiPlacer.Listener() {
            @Override public void onSaved(CaptureRegion r, boolean land) {
                prefs().edit().putString(land ? "live_region_land" : "live_region_port", r.encode()).apply();
                region = r;
                placing = false;
                controlsVisible(true);
                startOver();
            }

            @Override public void onCancelled() {
                placing = false;
                controlsVisible(true);
                if (region == null) mode(LiveMode.SCROLL);
                else startOver();
            }
        });
        placing = true;
        overlay.removeAll();
        controlsVisible(false);
        if (!placer.open(start)) {
            placing = false;
            controlsVisible(true);
            note = "วางกรอบไม่ได้ ต้องอนุญาตแสดงทับแอปอื่น";
            if (region == null) mode(LiveMode.SCROLL);
        } else {
            note = landscape ? "ลากกรอบให้ครอบข้อความที่ต้องการแปล" : "ลากกรอบให้ครอบข้อความ แล้วกดบันทึก";
        }
    }

    private void controlsVisible(boolean on) {
        if (controls == null) return;
        if (on) {
            controls.open();
            refreshUi();
        } else {
            controls.close();
        }
    }

    // ---- notification and UI -----------------------------------------------------------------------------------

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "HanSub แปลหน้าจอ", NotificationManager.IMPORTANCE_LOW));
    }

    private Notification notification() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent stop = PendingIntent.getService(this, 31, new Intent(this, LiveScreenService.class).setAction(STOP), flags);
        PendingIntent pause = PendingIntent.getService(this, 32, new Intent(this, LiveScreenService.class).setAction(PAUSE), flags);
        PendingIntent open = PendingIntent.getActivity(this, 33, new Intent(this, th.hansub.live.LiveActivity.class), flags);
        SessionState s = machine.state();
        String text = s.label() + " " + mode.label + " " + LanguageRouter.label(source) + " เป็น " + LanguageRouter.label(target);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("HanSub กำลังแปลหน้าจอ")
                .setContentText(note.isEmpty() ? text : note)
                .setContentIntent(open)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(R.drawable.ic_notification, s == SessionState.PAUSED ? "แปลต่อ" : "พัก", pause)
                .addAction(R.drawable.ic_notification, "หยุด", stop)
                .build();
    }

    private void refreshUi() {
        if (closing) return;
        if (controls != null) {
            controls.update(machine.state(), LanguageRouter.label(source), LanguageRouter.label(target), mode,
                    overlay == null ? 0 : overlay.view());
            main.post(this::updateExclusion);
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && machine.state() != SessionState.IDLE && machine.state() != SessionState.STOPPING) {
            try {
                nm.notify(ID, notification());
            } catch (RuntimeException ignored) {
                // notifications may be blocked; the toolbar still shows the state
            }
        }
        lastMetrics = metrics.summary();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW && router != null) router.clearCache();
    }

    @Override public void onDestroy() {
        closing = true;
        if (machine.state() != SessionState.IDLE) machine.move(SessionState.STOPPING);
        th.hansub.live.studio.OverlayProfiles.prefs(this).unregisterOnSharedPreferenceChangeListener(studioListener);
        try {
            unregisterReceiver(screenReceiver);
        } catch (RuntimeException ignored) {
            // was not registered
        }
        if (placer != null) {
            placer.close();
            placer = null;
        }
        if (controls != null) {
            controls.close();
            controls = null;
        }
        if (overlay != null) {
            overlay.close();
            overlay = null;
        }
        if (ocr != null) {
            ocr.close();
            ocr = null;
        }
        if (router != null) router.close();
        if (direct != null) direct.close();
        if (pivot != null) pivot.close();
        synchronized (frameLock) {
            if (display != null) {
                display.release();
                display = null;
            }
            if (reader != null) {
                reader.setOnImageAvailableListener(null, null);
                reader.close();
                reader = null;
            }
        }
        if (projection != null) {
            projection.unregisterCallback(projectionCallback);
            projection.stop();
            projection = null;
        }
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            worker = null;
        }
        tracker.clear();
        translations.clear();
        lastMetrics = metrics.summary();
        main.removeCallbacksAndMessages(null);
        stopForeground(STOP_FOREGROUND_REMOVE);
        machine.stop();
        current = SessionState.IDLE;
        super.onDestroy();
    }
}
