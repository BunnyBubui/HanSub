package th.hansub.live.overlay;

import android.content.SharedPreferences;
import android.text.Editable;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.widget.TextView;

import java.util.function.Supplier;

/**
 * Keeps a long subtitle readable without cutting it silently: the text first shrinks (down to 72% of its size)
 * to fit the chosen number of lines, and if it still does not fit, the box gets the extra lines it needs.
 */
public final class SubtitleFit {
    private SubtitleFit() {}

    /** Subtitle settings shared by both floating subtitle boxes. */
    public static int lines(SharedPreferences p) { return Math.max(1, Math.min(6, p.getInt("sub_lines", 3))); }

    public static float scale(SharedPreferences p) { return Math.max(0.7f, Math.min(1.6f, p.getInt("sub_text", 100) / 100f)); }

    /** Background alpha 0..255 from the opacity setting in percent. */
    public static int alpha(SharedPreferences p) { return Math.round(255 * Math.max(40, Math.min(100, p.getInt("sub_opacity", 88))) / 100f); }

    public static void fit(TextView tv, float baseSp, int maxLines) {
        int w = tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight();
        if (w <= 0) {
            tv.post(() -> {
                if (tv.getWidth() > 0) fit(tv, baseSp, maxLines);
            });
            return;
        }
        CharSequence t = tv.getText();
        if (t == null || t.length() == 0) {
            tv.setTextSize(baseSp);
            tv.setMaxLines(maxLines);
            return;
        }
        float scaled = tv.getResources().getDisplayMetrics().scaledDensity;
        TextPaint p = new TextPaint(tv.getPaint());
        float sp = baseSp, min = baseSp * 0.72f;
        while (true) {
            p.setTextSize(sp * scaled);
            int lines = StaticLayout.Builder.obtain(t, 0, t.length(), p, w).setLineSpacing(0f, 1.08f).build().getLineCount();
            if (lines <= maxLines || sp - 1f < min) {
                tv.setTextSize(sp);
                tv.setMaxLines(Math.max(maxLines, lines));
                return;
            }
            sp -= 1f;
        }
    }

    /** Refits {@code tv} every time its text changes. */
    public static void watch(TextView tv, Supplier<Float> baseSp, int maxLines) {
        tv.setLineSpacing(0f, 1.08f);
        tv.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { fit(tv, baseSp.get(), maxLines); }
        });
    }
}
