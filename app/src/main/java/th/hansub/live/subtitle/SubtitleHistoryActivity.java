package th.hansub.live.subtitle;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.LinearLayout;

import th.hansub.live.Glass;
import th.hansub.live.IconView;
import th.hansub.live.Motion;
import th.hansub.live.OverlayStudioActivity;
import th.hansub.live.Ui;

/**
 * Screen-subtitle history inside the app: the running session, or the last one after capture stopped. Same list as
 * the floating panel. Memory only; nothing here is written to disk.
 */
public class SubtitleHistoryActivity extends Activity {
    private LinearLayout root;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Glass.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Glass.dp(this, 4), Glass.dp(this, 4), Glass.dp(this, 8), 0);
        IconView back = new IconView(this, IconView.BACK);
        back.setTint(Glass.TEXT);
        int pad = Glass.dp(this, 12);
        back.setPadding(pad, pad, pad, pad);
        back.setContentDescription("กลับ");
        back.setImportantForAccessibility(IconView.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setOnClickListener(v -> finish());
        Motion.touchable(back);
        bar.addView(back, new LinearLayout.LayoutParams(Glass.dp(this, 48), Glass.dp(this, 48)));
        bar.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        IconView settings = new IconView(this, IconView.SLIDERS);
        settings.setTint(Glass.TEXT2);
        settings.setPadding(pad, pad, pad, pad);
        settings.setContentDescription("ตั้งค่าประวัติซับ");
        settings.setImportantForAccessibility(IconView.IMPORTANT_FOR_ACCESSIBILITY_YES);
        settings.setOnClickListener(v -> Ui.push(this, new Intent(this, OverlayStudioActivity.class)
                .putExtra(OverlayStudioActivity.EXTRA_TARGET, "SUBTITLE_OCR")
                .putExtra(OverlayStudioActivity.EXTRA_TAB, "history")));
        Motion.touchable(settings);
        bar.addView(settings, new LinearLayout.LayoutParams(Glass.dp(this, 48), Glass.dp(this, 48)));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        HistoryListView list = new HistoryListView(this, null, false);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        // Edge to edge (Android 15 always is): keep the list clear of the status and navigation bars.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = i.left; t = i.top; r = i.right; b = i.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, b);
            return insets;
        });
        root.requestApplyInsets();
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }
}
