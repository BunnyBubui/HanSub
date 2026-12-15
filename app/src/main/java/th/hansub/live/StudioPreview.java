package th.hansub.live;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import th.hansub.live.geometry.OverlayGeometry;
import th.hansub.live.geometry.OverlayLayoutResolver;
import th.hansub.live.geometry.SafeBoundsResolver;
import th.hansub.live.geometry.ViewportMetrics;
import th.hansub.live.overlay.SubtitleCard;
import th.hansub.live.overlay.TranslationPainter;
import th.hansub.live.overlay.Viewports;
import th.hansub.live.studio.OverlayProfile;
import th.hansub.live.studio.OverlayTarget;
import th.hansub.live.studio.StyleKeys;
import th.hansub.live.tracking.Box;

/**
 * The Studio's live preview. It lays out a full-size copy of the phone screen (real pixels, the chosen orientation,
 * typical bar sizes) and draws the profile with the real renderers (SubtitleCard, TranslationPainter, the same
 * geometry resolver), then scales the whole screen down to fit. What it shows is therefore what the overlay will do,
 * except that the content below is a drawn demo, which the label says. Dragging the box here moves it the same way.
 */
@SuppressLint("ViewConstructor")
public final class StudioPreview extends FrameLayout {
    public interface Moved { void moved(OverlayGeometry g, boolean landscape); }

    private static final String[] DEMO_ZH = {"今天的天气真好", "这是我最后一次机会", "我们明天一早出发"};
    /** Matching pairs: each Thai line is the translation of the Chinese line at the same index. */
    private static final String[] DEMO_TH = {"วันนี้อากาศดีจริง ๆ", "นี่เป็นโอกาสสุดท้ายของฉัน", "พรุ่งนี้เช้าเราจะออกเดินทางแต่เช้า"};
    private static final String[] DEMO_TIME = {"00:12", "00:15", "00:17"};
    private final Screen screen;
    private final SubtitleCard card;
    private final TranslationPainter painter;
    private final Moved moved;
    private OverlayProfile profile;
    private boolean landscape;
    private int dispW, dispH;
    private float scale = 1f;
    private int historyView;
    private Box safe, box;

    public StudioPreview(Context c, Moved moved) {
        super(c);
        this.moved = moved;
        screen = new Screen(c);
        card = new SubtitleCard(c);
        card.setAccent(Glass.ACCENT);
        card.setTransitionMs(0);
        painter = new TranslationPainter(c);
        screen.addView(card, new FrameLayout.LayoutParams(1, 1));
        addView(screen);
        setClipChildren(true);
        setContentDescription("ตัวอย่างการแสดงผล ลากกล่องเพื่อย้าย");
    }

    public void setProfile(OverlayProfile p, boolean land) {
        profile = p;
        landscape = land;
        int[] d = Viewports.displaySize(getContext());
        int lo = Math.min(d[0], d[1]), hi = Math.max(d[0], d[1]);
        dispW = land ? hi : lo;
        dispH = land ? lo : hi;
        card.setStyle(p.style);
        card.setMinimized(false);
        boolean audio = p.target == OverlayTarget.AUDIO_SUBTITLE;
        // Screen subtitles: the current line is the last demo pair; earlier pairs show as previous lines or in the panel.
        historyView = p.target == OverlayTarget.SUBTITLE_OCR && th.hansub.live.subtitle.HistoryPrefs.keep(getContext())
                ? th.hansub.live.subtitle.HistoryPrefs.view(getContext()) : th.hansub.live.subtitle.HistoryPrefs.VIEW_LATEST;
        java.util.List<String> earlier = new java.util.ArrayList<>();
        if (historyView == th.hansub.live.subtitle.HistoryPrefs.VIEW_PREVIOUS) {
            int n = Math.min(2, th.hansub.live.subtitle.HistoryPrefs.previous(getContext()));
            for (int i = 2 - n; i < 2; i++) earlier.add(DEMO_TH[i]);
        }
        card.setEarlier(earlier);
        card.setTexts(audio ? "师父，我们明天一早出发吧" : DEMO_ZH[2], audio ? "อาจารย์ พรุ่งนี้เช้าเราออกเดินทางกันเถอะ" : DEMO_TH[2]);
        card.setVisibility(p.target == OverlayTarget.SUBTITLE_OCR || audio ? VISIBLE : GONE);
        painter.apply(p.style);
        requestLayout();
        screen.invalidate();
    }

    private ViewportMetrics metrics() {
        float d = getResources().getDisplayMetrics().density;
        int bar = Math.round(28 * d), nav = Math.round(48 * d), cut = Math.round(30 * d);
        return landscape ? ViewportMetrics.fullScreen(dispW, dispH, cut, 0, nav, 0, d, 0)
                : ViewportMetrics.fullScreen(dispW, dispH, 0, bar, 0, Math.round(20 * d), d, 0);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        if (dispW <= 0) {
            setMeasuredDimension(width, width / 2);
            return;
        }
        int maxH = Math.round(getResources().getDisplayMetrics().density * (landscape ? 220 : 380));
        scale = Math.min(width / (float) dispW, maxH / (float) dispH);
        int height = Math.round(dispH * scale);
        screen.measure(MeasureSpec.makeMeasureSpec(dispW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dispH, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (dispW <= 0) return;
        int left = Math.round(((r - l) - dispW * scale) / 2);
        screen.layout(0, 0, dispW, dispH);
        screen.setPivotX(0);
        screen.setPivotY(0);
        screen.setScaleX(scale);
        screen.setScaleY(scale);
        screen.setTranslationX(left);
        placeCard();
    }

    private void placeCard() {
        if (profile == null) return;
        ViewportMetrics m = metrics();
        OverlayGeometry g = profile.geometry(landscape);
        safe = SafeBoundsResolver.resolve(m, m.dp(g.marginDp));
        if (safe == null) return;
        int w = Math.max(Math.round(140 * m.density), Math.round(g.width * safe.width()));
        int contentH;
        if (card.getVisibility() == VISIBLE) {
            card.setMaxHeight(safe.height());
            contentH = Math.min(card.measureFor(Math.min(w, safe.width())), safe.height());
        } else {
            contentH = Math.round((profile.target == OverlayTarget.CONTROLS ? 56 : 120) * m.density);
            if (profile.target == OverlayTarget.CONTROLS) w = Math.round(280 * m.density);
        }
        box = profile.target == OverlayTarget.CONTROLS
                ? OverlayLayoutResolver.place(g.withSize(w / (float) safe.width(), 0f), safe, contentH, w, contentH)
                : OverlayLayoutResolver.place(g, safe, contentH, Math.round(140 * m.density), Math.round(40 * m.density));
        if (card.getVisibility() == VISIBLE) {
            card.measure(MeasureSpec.makeMeasureSpec(box.width(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(box.height(), MeasureSpec.EXACTLY));
            card.layout(box.left, box.top, box.right, box.bottom);
        }
        screen.invalidate();
    }

    private float downX, downY;
    private Box start;

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (profile == null || box == null || safe == null || profile.target == OverlayTarget.EDGE) return false;
        if (profile.target == OverlayTarget.SCREEN_OCR && profile.style.choice(StyleKeys.PLACEMENT) != StyleKeys.PLACE_PANEL) return false;
        float x = (e.getX() - screen.getTranslationX()) / scale, y = e.getY() / scale;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (x < box.left - 40 || x > box.right + 40 || y < box.top - 40 || y > box.bottom + 40) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = x;
                downY = y;
                start = box;
                return true;
            case MotionEvent.ACTION_MOVE: {
                Box b = OverlayLayoutResolver.clamp(start.offset(Math.round(x - downX), Math.round(y - downY)), start.width(), start.height(), safe);
                box = b;
                if (card.getVisibility() == VISIBLE) card.layout(b.left, b.top, b.right, b.bottom);
                screen.invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                OverlayGeometry g = profile.geometry(landscape);
                Box end = g.snap ? OverlayLayoutResolver.snap(box, safe, Math.round(16 * getResources().getDisplayMetrics().density)) : box;
                OverlayGeometry next = OverlayLayoutResolver.capture(g, end, safe, !g.autoHeight());
                if (profile.target == OverlayTarget.CONTROLS) next = next.withSize(g.width, 0f);
                moved.moved(next, landscape);
                return true;
            }
            default:
                return true;
        }
    }

    /** The demo phone screen, drawn at full size. */
    private final class Screen extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private SubtitleCard panelCard;
        private final RectF rect = new RectF();
        private final java.util.List<Box> taken = new java.util.ArrayList<>();
        private LinearGradient shade;
        private int shaderW, shaderH;
        private Box blocksFor;
        private Box[] blocks;
        private final TextPaint demo = new TextPaint(Paint.ANTI_ALIAS_FLAG), label = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        Screen(Context c) {
            super(c);
            setWillNotDraw(false);
            glow.setStyle(Paint.Style.STROKE);
        }

        // The card is measured and placed by placeCard() with the real resolver, not by FrameLayout.
        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            int w = getWidth(), h = getHeight();
            if (shaderW != w || shaderH != h) {
                shaderW = w;
                shaderH = h;
                shade = new LinearGradient(0, 0, w, h, 0xff23343a, 0xff0e1214, Shader.TileMode.CLAMP);
            }
            paint.setShader(shade);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // A drawn "video" with Chinese text to translate.
            demo.setColor(0xccffffff);
            demo.setTextSize(22 * d);
            ViewportMetrics m = metrics();
            Box area = SafeBoundsResolver.resolve(m, m.dp(8));
            if (area == null) return;
            if (!area.equals(blocksFor)) {
                blocksFor = area;
                blocks = new Box[]{new Box(area.left + m.dp(16), area.top + m.dp(40), area.left + m.dp(260), area.top + m.dp(74)),
                    new Box(area.right - m.dp(240), area.top + area.height() / 3, area.right - m.dp(4), area.top + area.height() / 3 + m.dp(34)),
                    new Box(area.left + m.dp(30), area.top + area.height() / 2, area.left + m.dp(300), area.top + area.height() / 2 + m.dp(34))};
            }
            String[] zh = DEMO_ZH, thai = DEMO_TH;
            boolean subtitle = profile != null && (profile.target == OverlayTarget.SUBTITLE_OCR || profile.target == OverlayTarget.AUDIO_SUBTITLE);
            if (subtitle) {
                // A subtitle burned into the "video", the same line the card translates, so the pair always matches.
                String line = profile.target == OverlayTarget.AUDIO_SUBTITLE ? "" : zh[2];
                if (!line.isEmpty()) c.drawText(line, area.centerX() - demo.measureText(line) / 2, area.bottom - m.dp(120), demo);
            } else {
                for (int i = 0; i < blocks.length; i++) c.drawText(zh[i], blocks[i].left, blocks[i].bottom - m.dp(8), demo);
            }
            if (profile != null && profile.target == OverlayTarget.SCREEN_OCR) drawOcr(c, blocks, thai, area, m);
            if (profile != null && profile.target == OverlayTarget.SUBTITLE_OCR && historyView == th.hansub.live.subtitle.HistoryPrefs.VIEW_PANEL) {
                drawHistoryPanel(c, area, m);
            }
            if (profile != null && profile.target == OverlayTarget.CONTROLS && box != null) {
                paint.setColor(Glass.PANEL);
                rect.set(box.left, box.top, box.right, box.bottom);
                c.drawRoundRect(rect, box.height() / 2f, box.height() / 2f, paint);
                label.setColor(Glass.TEXT);
                label.setTextSize(14 * d);
                c.drawText("HanSub  จีน เป็น ไทย", box.left + 20 * d, box.centerY() + 5 * d, label);
            }
            if (profile != null && profile.target == OverlayTarget.EDGE && profile.style.flag(StyleKeys.GLOW_ON)) {
                float gw = profile.style.num(StyleKeys.GLOW_WIDTH) * d;
                glow.setStrokeWidth(gw);
                glow.setColor(Glass.ACCENT);
                rect.set(gw / 2, gw / 2, w - gw / 2, h - gw / 2);
                c.drawRoundRect(rect, 22 * d, 22 * d, glow);
            }
            // Honest label: this is a drawing, not live OCR.
            label.setColor(0xccffffff);
            label.setTextSize(13 * d);
            paint.setColor(0x99000000);
            float lw = label.measureText("ตัวอย่าง") + 16 * d;
            rect.set(area.right - lw, area.top, area.right, area.top + 24 * d);
            c.drawRoundRect(rect, 12 * d, 12 * d, paint);
            c.drawText("ตัวอย่าง", area.right - lw + 8 * d, area.top + 17 * d, label);
        }

        /** The history panel as it opens beside the video: newest at the bottom, real statuses, demo text. */
        private void drawHistoryPanel(Canvas c, Box area, ViewportMetrics m) {
            float d = m.density;
            float w = Math.min(area.width() * 0.46f, 320 * d), h = Math.min(area.height() * 0.62f, 300 * d);
            float left = area.right - w, top = area.top + 32 * d;
            paint.setColor(Glass.PANEL);
            paint.setAlpha(240);
            rect.set(left, top, left + w, top + h);
            c.drawRoundRect(rect, 18 * d, 18 * d, paint);
            paint.setAlpha(255);
            label.setColor(Glass.TEXT);
            label.setTextSize(15 * d);
            c.drawText("ประวัติซับ", left + 14 * d, top + 26 * d, label);
            label.setTextSize(12 * d);
            label.setColor(Glass.ACCENT_INK);
            String waiting = "รอแปล 1";
            c.drawText(waiting, left + w - 14 * d - label.measureText(waiting), top + 26 * d, label);
            float y = top + 52 * d;
            String[] status = {"แปลแล้ว", "แปลย้อนหลังแล้ว", "กำลังแปล…"};
            for (int i = 0; i < 3 && y < top + h - 20 * d; i++) {
                label.setTextSize(11 * d);
                label.setColor(Glass.TEXT2);
                boolean showTime = th.hansub.live.subtitle.HistoryPrefs.showTime(getContext());
                c.drawText((showTime ? DEMO_TIME[i] + "  " : "") + status[i], left + 14 * d, y, label);
                y += 18 * d;
                label.setTextSize(14 * d);
                label.setColor(i == 2 ? Glass.TEXT2 : Glass.TEXT);
                String main = i == 2 ? "กำลังแปล…" : DEMO_TH[i];
                c.drawText(TextUtils.ellipsize(main, label, w - 28 * d, TextUtils.TruncateAt.END).toString(), left + 14 * d, y, label);
                y += 18 * d;
                if (th.hansub.live.subtitle.HistoryPrefs.showSource(getContext()) || i == 2) {
                    label.setTextSize(12 * d);
                    label.setColor(Glass.TEXT2);
                    c.drawText(DEMO_ZH[i], left + 14 * d, y, label);
                    y += 16 * d;
                }
                y += 10 * d;
            }
        }

        private void drawOcr(Canvas c, Box[] blocks, String[] th, Box area, ViewportMetrics m) {
            int place = profile.style.choice(StyleKeys.PLACEMENT);
            if (place == StyleKeys.PLACE_PANEL && box != null) {
                if (panelCard == null) panelCard = new SubtitleCard(getContext());
                SubtitleCard panel = panelCard;
                panel.setStyle(profile.style.with(StyleKeys.DISPLAY, StyleKeys.DISPLAY_TRANSLATION).with(StyleKeys.ALIGN, 0));
                panel.setTexts("", th[0] + "\n" + th[1] + "\n" + th[2]);
                panel.measure(MeasureSpec.makeMeasureSpec(box.width(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(box.height(), MeasureSpec.EXACTLY));
                panel.layout(0, 0, box.width(), box.height());
                c.save();
                c.translate(box.left, box.top);
                panel.draw(c);
                c.restore();
                return;
            }
            taken.clear();
            for (int i = 0; i < blocks.length; i++) {
                TranslationPainter.Laid laid = painter.layout(blocks[i], th[i], null, area);
                if (place == StyleKeys.PLACE_CALLOUT) {
                    laid = laid.moveTo(OverlayLayoutResolver.callout(blocks[i], Math.round(laid.rect.width()), Math.round(laid.rect.height()),
                            area, taken, false, m.dp(4)));
                }
                taken.add(laid.box());
                painter.draw(c, laid, 1f);
                if (profile.style.flag(StyleKeys.HIGHLIGHT) && place != StyleKeys.PLACE_INLINE) {
                    glow.setStrokeWidth(1.5f * m.density);
                    glow.setColor(Glass.ACCENT);
                    c.drawRect(blocks[i].left, blocks[i].top, blocks[i].right, blocks[i].bottom, glow);
                }
            }
        }
    }
}
