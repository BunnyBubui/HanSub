package th.hansub.live.overlay;

import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import th.hansub.live.geometry.ViewportMetrics;
import th.hansub.live.tracking.Box;

/**
 * Reads real screen metrics for overlays: the display size from WindowManager, the window's actual place on the
 * display, and the bars and cutout the system reports for that window. Uses the API each Android version offers
 * (WindowInsets.Type on 30+, system window insets plus DisplayCutout on 28-29, system window insets on 26-27).
 */
public final class Viewports {
    private Viewports() {}

    private static int revision;

    public static int[] displaySize(Context c) {
        WindowManager wm = c.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            return new int[]{b.width(), b.height()};
        }
        DisplayMetrics dm = new DisplayMetrics();
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
        else dm.setTo(c.getResources().getDisplayMetrics());
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    @SuppressWarnings("deprecation")
    static Box insets(View v) {
        WindowInsets wi = v.getRootWindowInsets();
        if (wi == null) return new Box(0, 0, 0, 0);
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            return new Box(i.left, i.top, i.right, i.bottom);
        }
        int l = wi.getSystemWindowInsetLeft(), t = wi.getSystemWindowInsetTop(), r = wi.getSystemWindowInsetRight(), b = wi.getSystemWindowInsetBottom();
        if (Build.VERSION.SDK_INT >= 28) {
            DisplayCutout cut = wi.getDisplayCutout();
            if (cut != null) {
                l = Math.max(l, cut.getSafeInsetLeft());
                t = Math.max(t, cut.getSafeInsetTop());
                r = Math.max(r, cut.getSafeInsetRight());
                b = Math.max(b, cut.getSafeInsetBottom());
            }
        }
        return new Box(l, t, r, b);
    }

    /** Metrics for a laid-out view that fills its window, or null before layout. */
    public static ViewportMetrics read(View v) {
        if (v.getWidth() <= 0 || v.getHeight() <= 0) return null;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        int[] d = displaySize(v.getContext());
        Box window = new Box(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        return new ViewportMetrics(d[0], d[1], window, insets(v), v.getResources().getDisplayMetrics().density, ++revision);
    }
}
