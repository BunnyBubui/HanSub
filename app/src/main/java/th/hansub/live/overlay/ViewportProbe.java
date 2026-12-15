package th.hansub.live.overlay;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

import th.hansub.live.geometry.ViewportMetrics;

/**
 * An invisible, untouchable, full-screen overlay window whose only job is to tell the floating boxes how much of
 * the screen they may use: it is laid out by the system exactly like an overlay, so its size, position and
 * reported insets are the real ones, in every rotation, with cutouts, gesture or button navigation and split screen.
 * Window alpha is 0 and it never takes touches, so it blocks nothing. Changes are reported once per layout pass.
 */
public final class ViewportProbe {
    public interface Listener { void changed(ViewportMetrics metrics); }

    private final Context context;
    private final List<Listener> listeners = new ArrayList<>();
    private WindowManager windows;
    private View view;
    private ViewportMetrics last;

    public ViewportProbe(Context context) { this.context = context; }

    public ViewportMetrics metrics() { return last; }

    public void listen(Listener l) {
        listeners.add(l);
        if (last != null) l.changed(last);
    }

    public boolean open() {
        if (view != null) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        windows = context.getSystemService(WindowManager.class);
        if (windows == null) return false;
        view = new View(context) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                post(ViewportProbe.this::measure);
            }

            @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
                post(ViewportProbe.this::measure);
                return super.onApplyWindowInsets(insets);
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.alpha = 0f;
        if (Build.VERSION.SDK_INT >= 30) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        p.setTitle("HanSub viewport");
        try {
            windows.addView(view, p);
            return true;
        } catch (RuntimeException e) {
            view = null;
            return false;
        }
    }

    private void measure() {
        if (view == null) return;
        ViewportMetrics m = Viewports.read(view);
        if (m == null || m.equals(last)) return;
        last = m;
        for (Listener l : new ArrayList<>(listeners)) l.changed(m);
    }

    public void close() {
        listeners.clear();
        if (view != null && windows != null) {
            try {
                windows.removeView(view);
            } catch (RuntimeException ignored) {
                // already gone
            }
        }
        view = null;
    }
}
