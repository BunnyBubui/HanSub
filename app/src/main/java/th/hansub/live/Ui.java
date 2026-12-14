package th.hansub.live;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The app's page kit, in the iOS manner: a header that stays put, content in between that scrolls,
 * actions pinned at the bottom where a thumb reaches them, and a tab bar. Rows, groups, switches and
 * segmented controls are drawn here so every page looks and moves the same way.
 * Copy never uses decorative characters; icons and hairlines do that work.
 */
public final class Ui {
    private Ui() {}

    public static final int TAB_HOME = 0, TAB_MODELS = 1, TAB_SETTINGS = 2;

    static int dp(Context c, float v) {
        return Glass.dp(c, v);
    }

    static boolean landscape(Context c) {
        return c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    // ---- navigation --------------------------------------------------------------------------

    /** Opens a page on top: it slides in from the right while this one moves back a little, as on iOS. */
    public static void push(Activity from, Intent intent) {
        try {
            from.startActivity(intent);
            from.overridePendingTransition(R.anim.push_in, R.anim.push_out);
        } catch (RuntimeException ignored) {
            // the page could not open; stay here
        }
    }

    /** Call from finish() of a pushed page so it slides back out to the right. */
    public static void popTransition(Activity a) {
        a.overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    /** Switches tab: the page for that tab comes to the front with a short fade, without stacking a new copy. */
    public static void tab(Activity from, int tab) {
        Class<?> to = tab == TAB_MODELS ? ModelManagerActivity.class : tab == TAB_SETTINGS ? SettingsActivity.class : MainActivity.class;
        if (from.getClass() == to) return;
        try {
            from.startActivity(new Intent(from, to).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            from.overridePendingTransition(R.anim.tab_in, R.anim.tab_out);
        } catch (RuntimeException ignored) {
            // stay on this tab
        }
    }

    // ---- the page --------------------------------------------------------------------------------

    /**
     * One page: header on top, a scrolling body, then optional pinned actions and a tab bar.
     * The large title sits at the top of the body; when it scrolls away, a small title fades into the header.
     */
    public static final class Screen {
        public final Activity activity;
        public final FrameLayout root;
        public final FrameLayout header;
        public final LinearLayout trailing;
        public final ScrollView scroll;
        public final Glass.Column body;
        public final Notice notice;
        private final LinearLayout frame;
        private final TextView smallTitle;
        private final View hairline;
        private LinearLayout bar, nav;
        private View barLine;
        private TextView largeTitle, subtitle;
        private int left, top, right, bottom, ime;
        private final List<Runnable> backHandlers = new ArrayList<>();

        public Screen(Activity a, String title, String sub, boolean back) {
            activity = a;
            Context c = a;
            root = new FrameLayout(c);
            root.setBackgroundColor(Glass.BG);
            frame = new LinearLayout(c);
            frame.setOrientation(LinearLayout.VERTICAL);
            root.addView(frame, new FrameLayout.LayoutParams(-1, -1));

            header = new FrameLayout(c);
            header.setBackgroundColor(Glass.BG);
            FrameLayout inner = new FrameLayout(c);
            header.addView(inner, new FrameLayout.LayoutParams(-1, dp(c, 52)));
            if (back) {
                FrameLayout b = roundIcon(c, IconView.BACK, "กลับ");
                b.setOnClickListener(v -> a.onBackPressed());
                FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(c, 40), dp(c, 40), Gravity.START | Gravity.CENTER_VERTICAL);
                bp.leftMargin = dp(c, 12);
                inner.addView(b, bp);
            }
            smallTitle = Glass.text(c, title == null ? "" : title, 16, Glass.TEXT, true);
            smallTitle.setSingleLine(true);
            smallTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            smallTitle.setAlpha(0f);
            smallTitle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
            tp.leftMargin = dp(c, 64);
            tp.rightMargin = dp(c, 64);
            inner.addView(smallTitle, tp);
            trailing = new LinearLayout(c);
            trailing.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-2, -1, Gravity.END | Gravity.CENTER_VERTICAL);
            rp.rightMargin = dp(c, 12);
            inner.addView(trailing, rp);
            hairline = new View(c);
            hairline.setBackgroundColor(Glass.LINE);
            hairline.setAlpha(0f);
            header.addView(hairline, new FrameLayout.LayoutParams(-1, Math.max(1, dp(c, 0.6f)), Gravity.BOTTOM));
            frame.addView(header, new LinearLayout.LayoutParams(-1, -2));

            scroll = new ScrollView(c);
            scroll.setFillViewport(true);
            scroll.setClipToPadding(false);
            scroll.setVerticalScrollBarEnabled(true);
            scroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            body = new Glass.Column(c, 640);
            body.setPadding(dp(c, 20), dp(c, 2), dp(c, 20), dp(c, 32));
            scroll.addView(body, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL));
            frame.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

            if (title != null) {
                largeTitle = Glass.text(c, title, 30, Glass.TEXT, true);
                heading(largeTitle);
                body.addView(largeTitle, new LinearLayout.LayoutParams(-1, -2));
                if (sub != null) {
                    subtitle = Glass.text(c, sub, 14, Glass.TEXT2, false);
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
                    sp.topMargin = dp(c, 2);
                    body.addView(subtitle, sp);
                }
            }
            scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> onScrolled(y));

            notice = new Notice(root);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
                    ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                    ime = 0;
                }
                layoutInsets();
                return insets;
            });
            a.setContentView(root);
            root.requestApplyInsets();
        }

        public Context context() { return activity; }

        public void setSubtitle(String text) {
            if (subtitle != null) subtitle.setText(text);
        }

        private void onScrolled(int y) {
            Context c = activity;
            float t = Math.max(0f, Math.min(1f, (y - dp(c, 14)) / (float) dp(c, 26)));
            if (largeTitle != null) smallTitle.setAlpha(t);
            hairline.setAlpha(Math.max(0f, Math.min(1f, y / (float) dp(c, 8))));
            if (largeTitle != null) {
                // The large title shrinks a touch as it leaves, like the iOS navigation bar.
                float s = 1f - 0.04f * t;
                largeTitle.setPivotX(0f);
                largeTitle.setPivotY(largeTitle.getHeight());
                largeTitle.setScaleX(s);
                largeTitle.setScaleY(s);
            }
            if (barLine != null) {
                View child = scroll.getChildAt(0);
                boolean more = child != null && child.getBottom() - (y + scroll.getHeight()) > dp(c, 2);
                barLine.setAlpha(more ? 1f : 0f);
            }
        }

        private void layoutInsets() {
            Context c = activity;
            header.setPadding(left, top, right, 0);
            scroll.setPadding(left, 0, right, 0);
            int under = 0;
            boolean barShown = bar != null && bar.getVisibility() == View.VISIBLE;
            boolean navShown = nav != null && nav.getVisibility() == View.VISIBLE;
            if (navShown) {
                nav.setPadding(left, 0, right, bottom);
                under += dp(c, 56);
            }
            if (barShown) {
                bar.setPadding(left + dp(c, 20), dp(c, 12), right + dp(c, 20), dp(c, 12) + (navShown ? 0 : bottom));
                under += dp(c, 78);
            }
            // The action bar and tab bar sit below the scroll view (not over it), so the last row only needs breathing
            // room above them; without either, the content runs to the navigation bar and needs its inset.
            int pad = dp(c, barShown ? 48 : 32) + (ime > 0 ? ime : (!barShown && !navShown ? bottom : 0));
            body.setPadding(dp(c, 20), dp(c, 2), dp(c, 20), pad);
            notice.setBottomInset(bottom + under);
            scroll.post(() -> onScrolled(scroll.getScrollY()));
        }

        /** Puts actions at the bottom of the page, always reachable. In landscape they go at the end of the content instead, to keep room for it. */
        public void actions(View... views) {
            Context c = activity;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < views.length; i++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(c, 54), 1f);
                if (i > 0) p.leftMargin = dp(c, 10);
                row.addView(views[i], p);
            }
            if (landscape(c)) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                p.topMargin = dp(c, 22);
                body.addView(row, p);
                return;
            }
            if (bar == null) {
                LinearLayout wrap = new LinearLayout(c);
                wrap.setOrientation(LinearLayout.VERTICAL);
                barLine = new View(c);
                barLine.setBackgroundColor(Glass.LINE);
                wrap.addView(barLine, new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 0.6f))));
                bar = new LinearLayout(c);
                bar.setOrientation(LinearLayout.VERTICAL);
                bar.setBackgroundColor(Glass.BG);
                wrap.addView(bar, new LinearLayout.LayoutParams(-1, -2));
                int at = nav != null ? frame.indexOfChild(nav) : frame.getChildCount();
                frame.addView(wrap, at, new LinearLayout.LayoutParams(-1, -2));
            }
            bar.removeAllViews();
            bar.addView(row, new LinearLayout.LayoutParams(-1, -2));
            layoutInsets();
        }

        /** The tab bar along the bottom: translate, models, settings. */
        public void tabs(int selected) {
            Context c = activity;
            nav = new LinearLayout(c);
            nav.setBackgroundColor(Glass.PANEL);
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            View line = new View(c);
            line.setBackgroundColor(Glass.LINE);
            wrap.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 0.6f))));
            LinearLayout items = new LinearLayout(c);
            int[] icons = {IconView.CAPTIONS, IconView.UPDATE, IconView.SLIDERS};
            String[] names = {"แปล", "โมเดล", "ตั้งค่า"};
            for (int i = 0; i < 3; i++) {
                final int tab = i;
                LinearLayout t = new LinearLayout(c);
                t.setOrientation(LinearLayout.VERTICAL);
                t.setGravity(Gravity.CENTER);
                t.setClickable(true);
                t.setContentDescription(names[i]);
                t.setSelected(i == selected);
                int ink = i == selected ? Glass.ACCENT_INK : Glass.TEXT3;
                IconView icon = new IconView(c, icons[i]);
                icon.setTint(ink);
                t.addView(icon, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
                TextView label = Glass.text(c, names[i], 11, ink, i == selected);
                label.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.topMargin = dp(c, 2);
                t.addView(label, lp);
                t.setOnClickListener(v -> {
                    Motion.pop(icon);
                    tab(activity, tab);
                });
                Motion.touchable(t);
                items.addView(t, new LinearLayout.LayoutParams(0, dp(c, 56), 1f));
            }
            nav.addView(items, new LinearLayout.LayoutParams(-1, -2));
            wrap.addView(nav, new LinearLayout.LayoutParams(-1, -2));
            frame.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
            layoutInsets();
        }

        /** Adds a block to the body with a top gap. */
        public <T extends View> T add(T v, int topDp) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(activity, topDp);
            body.addView(v, p);
            return v;
        }

        /** A section name above a group, small and grey, like iOS settings. */
        public TextView section(String name) {
            TextView t = Glass.text(activity, name, 13, Glass.TEXT2, true);
            t.setPadding(dp(activity, 16), 0, dp(activity, 16), 0);
            heading(t);
            return add(t, 26);
        }

        public Group group() {
            Group g = new Group(activity);
            return add(g, 8);
        }

        /** A grey note under a group. */
        public TextView footnote(String text) {
            TextView t = Glass.text(activity, text, 12, Glass.TEXT3, false);
            t.setPadding(dp(activity, 16), 0, dp(activity, 16), 0);
            return add(t, 8);
        }

        /** Content rises into place, one block after another. Call once, on a fresh start. */
        public void reveal() {
            if (Motion.reduced(activity)) return;
            int n = Math.min(body.getChildCount(), 10);
            for (int i = 0; i < n; i++) Motion.rise(body.getChildAt(i), i * 26L, dp(activity, 16), 460);
        }

        /** A sheet or other layer takes the back press first. */
        public void onBack(Runnable handler) {
            backHandlers.add(handler);
        }

        /** True when an open sheet closed itself. */
        public boolean handleBack() {
            for (Runnable r : backHandlers) {
                if (r instanceof Sheet.Closer && ((Sheet.Closer) r).isOpen()) {
                    r.run();
                    return true;
                }
            }
            return false;
        }
    }

    /** A round icon button for a header, such as back or the theme switch. */
    public static FrameLayout roundIcon(Context c, int icon, String description) {
        FrameLayout b = new FrameLayout(c);
        b.setBackground(Glass.oval(Glass.FILL_STRONG));
        b.setClickable(true);
        b.setContentDescription(description);
        IconView glyph = new IconView(c, icon);
        glyph.setTint(Glass.TEXT);
        glyph.setWeight(2.2f);
        b.addView(glyph, new FrameLayout.LayoutParams(dp(c, 20), dp(c, 20), Gravity.CENTER));
        Motion.touchable(b);
        return b;
    }

    // ---- buttons -------------------------------------------------------------------------------

    public static Glass.Btn primary(Context c, String label) {
        Glass.Btn b = Glass.button(c, label, Glass.ACCENT, Glass.ON_ACCENT);
        b.setTextSize(16);
        b.setMinHeight(dp(c, 54));
        return b;
    }

    public static Glass.Btn secondary(Context c, String label) {
        Glass.Btn b = Glass.button(c, label, Glass.FILL_STRONG, Glass.TEXT);
        b.setTextSize(16);
        b.setMinHeight(dp(c, 54));
        return b;
    }

    /** A small pill for the end of a row, such as Download or Fix. */
    public static Glass.Btn pill(Context c, String label, boolean strong) {
        Glass.Btn b = Glass.button(c, label, strong ? Glass.ACCENT : Glass.FILL_STRONG, strong ? Glass.ON_ACCENT : Glass.TEXT);
        b.setTextSize(14);
        b.setMinHeight(dp(c, 36));
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        return b;
    }

    public static void setPill(Glass.Btn b, String label, boolean strong) {
        Glass.setButton(b, label, strong ? Glass.ACCENT : Glass.FILL_STRONG, strong ? Glass.ON_ACCENT : Glass.TEXT);
    }

    /** A plain card with padding. */
    public static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 16));
        card.setBackground(Glass.panel(c, 14, Glass.PANEL));
        return card;
    }

    // ---- groups and rows -----------------------------------------------------------------------

    /** Rows in one rounded card, with hairlines between them. */
    public static final class Group extends LinearLayout {
        public Group(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setBackground(Glass.panel(c, 14, Glass.PANEL));
            setClipToOutline(true);
        }

        public <T extends View> T add(T row) {
            if (getChildCount() > 0) {
                View line = new View(getContext());
                line.setBackgroundColor(Glass.LINE);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, dp(getContext(), 0.6f)));
                p.leftMargin = dp(getContext(), row instanceof Row && ((Row) row).hasIcon ? 62 : 16);
                addView(line, p);
            }
            addView(row, new LinearLayout.LayoutParams(-1, -2));
            return row;
        }

        public Row row(int icon, String title, String sub) {
            return add(new Row(getContext(), icon, title, sub));
        }

        /** A row with an iOS switch. Tapping anywhere on the row flips it. */
        public Row toggle(String title, String sub, boolean on, Consumer<Boolean> changed) {
            Row r = row(-1, title, sub);
            Toggle t = new Toggle(getContext());
            t.setOn(on, false);
            r.trailing(t, dp(getContext(), 51), dp(getContext(), 31));
            r.switchOf = t;
            r.onTap(v -> {
                t.setOn(!t.isOn(), true);
                changed.accept(t.isOn());
            });
            return r;
        }

        /** A list of choices where one is picked; the picked row shows a check mark. */
        public Choice choice(String[][] options, int selected, IntConsumer picked) {
            Choice ch = new Choice();
            for (int i = 0; i < options.length; i++) {
                final int index = i;
                Row r = row(-1, options[i][0], options[i].length > 1 ? options[i][1] : null);
                r.checkable();
                r.onTap(v -> {
                    if (ch.selected == index) return;
                    ch.select(index, true);
                    picked.accept(index);
                });
                ch.rows.add(r);
            }
            ch.select(selected, false);
            return ch;
        }
    }

    /** The rows of one choice list. */
    public static final class Choice {
        final List<Row> rows = new ArrayList<>();
        int selected = -1;

        public void select(int index, boolean animate) {
            selected = index;
            for (int i = 0; i < rows.size(); i++) rows.get(i).setChecked(i == index, animate);
        }

        public int selected() { return selected; }
    }

    /** One row: optional icon in a tinted square, title and note, then a value, a switch, a check or a chevron. */
    public static final class Row extends LinearLayout {
        public final TextView title, sub, value;
        final boolean hasIcon;
        private final FrameLayout end;
        private IconView check;
        Toggle switchOf;
        private boolean checkable, checked;

        public Row(Context c, int icon, String titleText, String subText) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(c, 56));
            setPadding(dp(c, 16), dp(c, 10), dp(c, 14), dp(c, 10));
            hasIcon = icon >= 0;
            if (hasIcon) {
                FrameLayout square = new FrameLayout(c);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Glass.ACCENT_SOFT);
                bg.setCornerRadius(dp(c, 9));
                square.setBackground(bg);
                IconView glyph = new IconView(c, icon);
                glyph.setTint(Glass.ACCENT_INK);
                glyph.setWeight(2.1f);
                square.addView(glyph, new FrameLayout.LayoutParams(dp(c, 19), dp(c, 19), Gravity.CENTER));
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(c, 32), dp(c, 32));
                sp.rightMargin = dp(c, 14);
                addView(square, sp);
            }
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(VERTICAL);
            title = Glass.text(c, titleText, 16, Glass.TEXT, false);
            words.addView(title);
            sub = Glass.text(c, subText == null ? "" : subText, 13, Glass.TEXT2, false);
            sub.setVisibility(subText == null || subText.isEmpty() ? GONE : VISIBLE);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
            sp.topMargin = dp(c, 1);
            words.addView(sub, sp);
            addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            value = Glass.text(c, "", 15, Glass.TEXT3, false);
            value.setVisibility(GONE);
            value.setGravity(Gravity.END);
            value.setMaxWidth(dp(c, 160));
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-2, -2);
            vp.leftMargin = dp(c, 10);
            addView(value, vp);
            end = new FrameLayout(c);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-2, -2);
            ep.leftMargin = dp(c, 8);
            addView(end, ep);
        }

        public Row value(String text) {
            value.setText(text == null ? "" : text);
            value.setVisibility(text == null || text.isEmpty() ? GONE : VISIBLE);
            return this;
        }

        public Row note(String text) {
            sub.setText(text == null ? "" : text);
            sub.setVisibility(text == null || text.isEmpty() ? GONE : VISIBLE);
            return this;
        }

        public Row noteColor(int color) {
            sub.setTextColor(color);
            return this;
        }

        public Row chevron() {
            IconView arrow = new IconView(getContext(), IconView.CHEVRON);
            arrow.setTint(Glass.TEXT3);
            arrow.setWeight(2.2f);
            trailing(arrow, dp(getContext(), 18), dp(getContext(), 18));
            return this;
        }

        /** The view at the end of the row (button, switch, check or chevron). */
        public View trailingView() { return end; }

        public Row trailing(View v, int w, int h) {
            end.removeAllViews();
            end.addView(v, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
            return this;
        }

        public Row onTap(View.OnClickListener l) {
            setClickable(true);
            setOnClickListener(l);
            Motion.highlight(this, Glass.alpha(Glass.TEXT, Glass.LIGHT ? 0x0f : 0x14));
            return this;
        }

        void checkable() {
            checkable = true;
            check = new IconView(getContext(), IconView.CHECK);
            check.setTint(Glass.ACCENT_INK);
            check.setWeight(2.6f);
            trailing(check, dp(getContext(), 20), dp(getContext(), 20));
        }

        void setChecked(boolean on, boolean animate) {
            checked = on;
            if (check == null) return;
            check.setVisibility(on ? VISIBLE : INVISIBLE);
            if (on && animate) Motion.pop(check);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (switchOf != null) {
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(switchOf.isOn());
            } else if (checkable) {
                info.setClassName(android.widget.RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(checked);
            }
        }
    }

    // ---- controls ------------------------------------------------------------------------------

    /** An iOS switch: the knob slides across and stretches a little while it moves; the track fades to the accent. */
    public static final class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final ArgbEvaluator argb = new ArgbEvaluator();
        private boolean on;
        private float pos, stretch;
        private ValueAnimator anim;

        public Toggle(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public boolean isOn() { return on; }

        public void setOn(boolean value, boolean animate) {
            on = value;
            float target = value ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (!animate || Motion.reduced(getContext())) {
                pos = target;
                stretch = 0f;
                invalidate();
                return;
            }
            final float from = pos;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(340);
            anim.setInterpolator(Motion.EASE);
            anim.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                pos = from + (target - from) * t;
                stretch = (float) Math.sin(Math.PI * Math.min(1f, a.getAnimatedFraction() * 1.3f));
                invalidate();
            });
            anim.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = h / 2f;
            paint.setColor((int) argb.evaluate(pos, Glass.FILL_STRONG, Glass.ACCENT));
            rect.set(0f, 0f, w, h);
            canvas.drawRoundRect(rect, r, r, paint);
            float inset = h * 0.08f;
            float knob = h - inset * 2f;
            float grow = knob * 0.28f * stretch;
            float travel = w - inset * 2f - knob - grow;
            float x = inset + travel * pos;
            paint.setColor(0x26000000);
            rect.set(x, inset + h * 0.03f, x + knob + grow, inset + knob + h * 0.03f);
            canvas.drawRoundRect(rect, knob / 2f, knob / 2f, paint);
            paint.setColor(0xffffffff);
            rect.set(x, inset, x + knob + grow, inset + knob);
            canvas.drawRoundRect(rect, knob / 2f, knob / 2f, paint);
        }
    }

    /** iOS segmented control: the white thumb slides to the picked option. */
    public static final class Segmented extends FrameLayout {
        private final View thumb;
        private final LinearLayout items;
        private final List<TextView> labels = new ArrayList<>();
        private int selected;
        private IntConsumer listener;

        public Segmented(Context c, String[] options, int initial) {
            super(c);
            int pad = dp(c, 3);
            setPadding(pad, pad, pad, pad);
            GradientDrawable track = new GradientDrawable();
            track.setColor(Glass.FILL_STRONG);
            track.setCornerRadius(dp(c, 12));
            setBackground(track);
            thumb = new View(c);
            GradientDrawable t = new GradientDrawable();
            t.setColor(Glass.LIGHT ? 0xffffffff : 0xff3a3d44);
            t.setCornerRadius(dp(c, 9));
            // A hairline instead of elevation: in a FrameLayout a raised child is drawn above its siblings, so the
            // white light-theme thumb (elevation 1dp) covered the selected label. That was the "blank selected chip".
            t.setStroke(Math.max(1, dp(c, 0.8f)), Glass.LIGHT ? 0x1f000000 : 0x26ffffff);
            thumb.setBackground(t);
            thumb.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(thumb, new FrameLayout.LayoutParams(0, -1));
            items = new LinearLayout(c);
            for (int i = 0; i < options.length; i++) {
                final int index = i;
                TextView label = Glass.text(c, options[i], 14, Glass.TEXT2, false);
                label.setGravity(Gravity.CENTER);
                label.setClickable(true);
                label.setMinHeight(dp(c, 38));
                label.setSingleLine(true);
                label.setPadding(dp(c, 10), 0, dp(c, 10), 0);
                label.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.setClassName("android.widget.RadioButton");
                        info.setCheckable(true);
                        info.setChecked(host.isSelected());
                    }
                });
                label.setOnClickListener(v -> {
                    if (index == selected) return;
                    select(index, true);
                    Motion.tick(v);
                    if (listener != null) listener.accept(index);
                });
                labels.add(label);
                items.addView(label, new LinearLayout.LayoutParams(0, -1, 1f));
            }
            addView(items, new FrameLayout.LayoutParams(-1, -1));
            selected = initial;
            styleLabels();
        }

        public Segmented onPick(IntConsumer l) {
            listener = l;
            return this;
        }

        public int selected() { return selected; }

        /** Width every label needs on one line, padding included. */
        int naturalWidth() {
            int sum = getPaddingLeft() + getPaddingRight();
            int widest = 0;
            for (TextView l : labels) widest = Math.max(widest, (int) Math.ceil(l.getPaint().measureText(l.getText().toString())) + l.getPaddingLeft() + l.getPaddingRight());
            // Equal segments, so the widest label decides.
            return sum + widest * labels.size();
        }

        @Override protected void onMeasure(int w, int h) {
            // Inside a horizontal scroller the width is open: take what the labels need.
            if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) w = MeasureSpec.makeMeasureSpec(naturalWidth(), MeasureSpec.EXACTLY);
            super.onMeasure(w, h);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            int inner = getWidth() - getPaddingLeft() - getPaddingRight();
            int each = labels.isEmpty() ? 0 : inner / labels.size();
            if (thumb.getLayoutParams().width != each) {
                thumb.getLayoutParams().width = each;
                thumb.post(thumb::requestLayout);
            }
            if (!moving) thumb.setTranslationX(each * selected);
        }

        private boolean moving;

        public void select(int index, boolean animate) {
            selected = index;
            styleLabels();
            int each = thumb.getLayoutParams().width;
            if (!animate || Motion.reduced(getContext()) || each == 0) {
                thumb.setTranslationX(each * index);
                return;
            }
            moving = true;
            thumb.animate().translationX(each * index).setDuration(320).setInterpolator(Motion.EASE)
                    .withEndAction(() -> moving = false).start();
            thumb.setScaleY(0.94f);
            thumb.animate().scaleY(1f);
        }

        private void styleLabels() {
            for (int i = 0; i < labels.size(); i++) {
                TextView l = labels.get(i);
                boolean on = i == selected;
                l.setTextColor(on ? (Glass.LIGHT ? Glass.ACCENT_INK : Glass.TEXT) : Glass.TEXT2);
                l.setTypeface(android.graphics.Typeface.create(on ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
                l.setSelected(on);
            }
        }
    }

    /**
     * Wraps a segmented control so it scrolls sideways when its labels do not fit (many languages, long tab names,
     * large font scale) instead of squeezing or cutting them. When they fit it simply fills the width. The edges
     * fade to show there is more, and the selected option is scrolled into view.
     */
    public static View scrolling(Segmented seg, int heightPx) {
        Context c = seg.getContext();
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setFillViewport(true);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(dp(c, 24));
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(seg, new FrameLayout.LayoutParams(-2, heightPx));
        hs.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int n = seg.labels.size();
            if (n == 0 || seg.getWidth() <= hs.getWidth()) return;
            int each = seg.getWidth() / n;
            int want = each * seg.selected - (hs.getWidth() - each) / 2;
            hs.scrollTo(Math.max(0, want), 0);
        });
        return hs;
    }

    /** A thin progress line that eases to each new value, or sweeps while the size is not known. */
    public static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float shown, target, sweep;
        private boolean busy;
        private ValueAnimator anim, loop;

        public Bar(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void set(float fraction) {
            busy = false;
            stopLoop();
            target = Math.max(0f, Math.min(1f, fraction));
            if (anim != null) anim.cancel();
            if (Motion.reduced(getContext())) {
                shown = target;
                invalidate();
                return;
            }
            final float from = shown;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(360);
            anim.setInterpolator(Motion.EASE);
            anim.addUpdateListener(a -> {
                shown = from + (target - from) * (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        public void busy() {
            if (busy) return;
            busy = true;
            if (Motion.reduced(getContext())) {
                invalidate();
                return;
            }
            loop = ValueAnimator.ofFloat(0f, 1f);
            loop.setDuration(1200);
            loop.setRepeatCount(ValueAnimator.INFINITE);
            loop.setInterpolator(Motion.EASE);
            loop.addUpdateListener(a -> {
                sweep = (float) a.getAnimatedValue();
                invalidate();
            });
            loop.start();
        }

        private void stopLoop() {
            if (loop != null) {
                loop.cancel();
                loop = null;
            }
        }

        @Override protected void onDetachedFromWindow() {
            stopLoop();
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            paint.setColor(Glass.FILL_STRONG);
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, r, r, paint);
            paint.setColor(Glass.ACCENT);
            if (busy) {
                float len = w * 0.3f, x = -len + (w + len) * sweep;
                rect.set(Math.max(0, x), 0, Math.min(w, x + len), h);
            } else {
                rect.set(0, 0, w * shown, h);
            }
            if (rect.width() > 0) canvas.drawRoundRect(rect, r, r, paint);
        }
    }

    // ---- bottom sheet --------------------------------------------------------------------------

    /**
     * A sheet that slides up from the bottom over a dimmed page. Drag it down or tap outside to close it.
     * Its bottom corners sit below the screen edge, so only the top is rounded.
     */
    public static final class Sheet {
        private final Screen screen;
        private final FrameLayout layer;
        private final View scrim;
        private final Glass.Column panel;
        public final LinearLayout content;
        private final TextView titleView;
        private boolean open;
        private VelocityTracker tracker;
        private float downY;
        private boolean dragging;

        interface Closer extends Runnable { boolean isOpen(); }

        public Sheet(Screen s, String title) {
            screen = s;
            Context c = s.activity;
            layer = new FrameLayout(c);
            layer.setVisibility(View.GONE);
            scrim = new View(c);
            scrim.setBackgroundColor(0xff000000);
            scrim.setAlpha(0f);
            scrim.setContentDescription("ปิด");
            scrim.setOnClickListener(v -> close(null));
            layer.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

            panel = new Glass.Column(c, 560);
            panel.setBackground(Glass.panel(c, 20, Glass.FILL_POP));
            panel.setClickable(true);
            int over = dp(c, 40);
            panel.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 20) + over);

            View grip = new View(c);
            grip.setBackground(Glass.oval(Glass.alpha(Glass.TEXT, 0x38)));
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 5));
            gp.gravity = Gravity.CENTER_HORIZONTAL;
            panel.addView(grip, gp);

            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            titleView = Glass.text(c, title, 19, Glass.TEXT, true);
            heading(titleView);
            head.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
            FrameLayout x = roundIcon(c, IconView.CLOSE, "ปิด");
            x.setOnClickListener(v -> close(null));
            head.addView(x, new LinearLayout.LayoutParams(dp(c, 34), dp(c, 34)));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
            hp.topMargin = dp(c, 10);
            panel.addView(head, hp);

            ScrollView inner = new MaxScroll(c);
            content = new LinearLayout(c);
            content.setOrientation(LinearLayout.VERTICAL);
            inner.addView(content, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
            ip.topMargin = dp(c, 12);
            panel.addView(inner, ip);

            FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            pp.bottomMargin = -over;
            layer.addView(panel, pp);
            s.root.addView(layer, new FrameLayout.LayoutParams(-1, -1));

            View.OnTouchListener drag = this::onDrag;
            head.setOnTouchListener(drag);
            grip.setOnTouchListener(drag);
            s.onBack(new Closer() {
                @Override public void run() { close(null); }
                @Override public boolean isOpen() { return open; }
            });
        }

        public void setTitle(String t) { titleView.setText(t); }

        public boolean isOpen() { return open; }

        public void open() {
            if (open) return;
            open = true;
            Context c = screen.activity;
            int bottom = screen.bottom;
            panel.setPadding(panel.getPaddingLeft(), panel.getPaddingTop(), panel.getPaddingRight(), dp(c, 20) + dp(c, 40) + bottom);
            layer.setVisibility(View.VISIBLE);
            if (Motion.reduced(c)) {
                scrim.setAlpha(0.4f);
                panel.setTranslationY(0f);
                return;
            }
            panel.setTranslationY(dp(c, 900));
            panel.post(() -> {
                panel.setTranslationY(panel.getHeight());
                scrim.animate().alpha(0.4f).setDuration(300).setInterpolator(Motion.EASE).start();
                panel.animate().translationY(0f).setDuration(460).setInterpolator(Motion.EASE).withLayer().start();
            });
        }

        public void close(Runnable after) {
            if (!open) return;
            open = false;
            Context c = screen.activity;
            if (Motion.reduced(c)) {
                layer.setVisibility(View.GONE);
                if (after != null) after.run();
                return;
            }
            scrim.animate().alpha(0f).setDuration(240).setInterpolator(Motion.EASE).start();
            panel.animate().translationY(panel.getHeight()).setDuration(260).setInterpolator(Motion.EXIT).withLayer()
                    .withEndAction(() -> {
                        layer.setVisibility(View.GONE);
                        if (after != null) after.run();
                    }).start();
        }

        private boolean onDrag(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = e.getRawY();
                    dragging = true;
                    tracker = VelocityTracker.obtain();
                    tracker.addMovement(e);
                    panel.animate().cancel();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) return false;
                    tracker.addMovement(e);
                    float dy = e.getRawY() - downY;
                    // Pulling up resists, like a rubber band.
                    panel.setTranslationY(dy > 0 ? dy : dy / 6f);
                    scrim.setAlpha(0.4f * (1f - Math.max(0f, Math.min(1f, dy / Math.max(1f, panel.getHeight())))));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (!dragging) return false;
                    dragging = false;
                    tracker.addMovement(e);
                    tracker.computeCurrentVelocity(1000);
                    float vy = tracker.getYVelocity();
                    tracker.recycle();
                    tracker = null;
                    float moved = panel.getTranslationY();
                    if (moved > panel.getHeight() * 0.25f || vy > dp(screen.activity, 900)) {
                        close(null);
                    } else {
                        if (Math.abs(moved) < dp(screen.activity, 4) && e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                        scrim.animate().alpha(0.4f).setDuration(260).start();
                        panel.animate().translationY(0f).setDuration(420).setInterpolator(Motion.SPRING).start();
                    }
                    return true;
                }
                default:
                    return false;
            }
        }

        /** The sheet's list scrolls once it would cover most of the screen. */
        private static final class MaxScroll extends ScrollView {
            MaxScroll(Context c) {
                super(c);
                setVerticalScrollBarEnabled(false);
            }

            @Override protected void onMeasure(int w, int h) {
                int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        }
    }

    /** True while the view tree of {@code v} can still take a touch (it is shown and enabled). */
    static boolean live(View v) {
        return v != null && v.isShown() && v.isEnabled();
    }

    /** Marks a title as a heading for screen readers (Android 9 and later). */
    static void heading(View v) {
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
    }

    static void removeFromParent(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }
}
