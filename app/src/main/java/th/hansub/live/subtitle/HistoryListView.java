package th.hansub.live.subtitle;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

import th.hansub.live.Glass;
import th.hansub.live.IconView;
import th.hansub.live.Motion;

/**
 * The subtitle history list, used by the floating panel and by the in-app page. Lines are in the order OCR saw them;
 * a translation that arrives late updates its own row in place. The list follows new lines only while the person is
 * at the bottom; once they scroll up it stays put and a "back to latest (N)" button counts what came in.
 * Rows show the translation first, then the source (optional), detection time from the start of capture (optional)
 * and the real status. Tapping a row expands it: full text, copy translation, copy source, and "translate again" for
 * failed or skipped lines. Clearing asks first.
 */
@SuppressLint("ViewConstructor")
public final class HistoryListView extends LinearLayout implements SubtitleSession.Listener, HistoryHub.Watcher {
    public interface Closer { void close(); }

    private final Context ctx;
    private final ListView list;
    private final Adapter adapter = new Adapter();
    private final TextView count, empty, jump, note;
    private final LinearLayout confirm;
    private final Set<Long> expanded = new HashSet<>();
    private SubtitleSession session;
    private int seenCount, unseen;
    private boolean atBottom = true, updatePosted, hideSource;

    public HistoryListView(Context c, Closer closer, boolean compact) {
        super(c);
        ctx = c;
        setOrientation(VERTICAL);

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(16), dp(compact ? 8 : 4), dp(6), dp(6));
        TextView title = Glass.text(c, "ประวัติซับ", compact ? 16 : 18, Glass.TEXT, true);
        head.addView(title, new LayoutParams(0, -2, 1f));
        count = Glass.text(c, "", 13, Glass.ACCENT_INK, true);
        count.setPadding(dp(8), 0, dp(8), 0);
        head.addView(count);
        head.addView(iconButton(IconView.TRASH, "ล้างประวัติ", v -> showConfirm(true)));
        if (closer != null) head.addView(iconButton(IconView.CLOSE, "ปิดแผงประวัติ", v -> closer.close()));
        addView(head, new LayoutParams(-1, -2));

        note = Glass.text(c, "", 12, Glass.TEXT2, false);
        note.setPadding(dp(16), 0, dp(16), dp(4));
        addView(note, new LayoutParams(-1, -2));

        confirm = new LinearLayout(c);
        confirm.setGravity(Gravity.CENTER_VERTICAL);
        confirm.setPadding(dp(16), dp(4), dp(10), dp(8));
        TextView ask = Glass.text(c, "ล้างประวัติทั้งหมด? ซับที่แสดงอยู่ยังทำงานต่อ", 13, Glass.TEXT, false);
        confirm.addView(ask, new LayoutParams(0, -2, 1f));
        confirm.addView(textButton("ยกเลิก", false, v -> showConfirm(false)));
        confirm.addView(textButton("ล้าง", true, v -> {
            showConfirm(false);
            if (session != null) session.clear();
            else HistoryHub.forget();
        }));
        confirm.setVisibility(GONE);
        addView(confirm, new LayoutParams(-1, -2));

        View line = new View(c);
        line.setBackgroundColor(Glass.LINE);
        addView(line, new LayoutParams(-1, Math.max(1, dp(0.6f))));

        FrameLayout body = new FrameLayout(c);
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(56));
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) { }

            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                boolean bottom = total == 0 || first + visible >= total;
                if (bottom && !atBottom) {
                    unseen = 0;
                    refreshJump();
                }
                atBottom = bottom;
            }
        });
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Glass.text(c, "", 14, Glass.TEXT2, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(24), dp(24), dp(24));
        body.addView(empty, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        jump = Glass.text(c, "", 14, Glass.ON_ACCENT, true);
        jump.setGravity(Gravity.CENTER);
        jump.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Glass.ACCENT);
        pill.setCornerRadius(dp(22));
        jump.setBackground(pill);
        jump.setElevation(dp(3));
        jump.setOnClickListener(v -> toBottom());
        jump.setVisibility(GONE);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(-2, dp(44), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        jp.bottomMargin = dp(8);
        body.addView(jump, jp);
        addView(body, new LayoutParams(-1, 0, 1f));
    }

    private int dp(float v) { return Glass.dp(ctx, v); }

    private View iconButton(int kind, String description, OnClickListener l) {
        IconView icon = new IconView(ctx, kind);
        icon.setTint(Glass.TEXT2);
        icon.setPadding(dp(12), dp(12), dp(12), dp(12));
        icon.setContentDescription(description);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        icon.setOnClickListener(l);
        Motion.touchable(icon);
        icon.setLayoutParams(new LayoutParams(dp(44), dp(44)));
        return icon;
    }

    private TextView textButton(String label, boolean strong, OnClickListener l) {
        TextView t = Glass.text(ctx, label, 14, strong ? Glass.ON_ACCENT : Glass.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setMinWidth(dp(56));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(strong ? Glass.ACCENT : Glass.FILL_STRONG);
        t.setBackground(g);
        t.setOnClickListener(l);
        Motion.touchable(t);
        LayoutParams p = new LayoutParams(-2, dp(40));
        p.leftMargin = dp(6);
        t.setLayoutParams(p);
        return t;
    }

    /**
     * Hides the Chinese source in rows. Used when the floating panel has to sit over an area that screen OCR reads,
     * so OCR does not read HanSub's own copy of a line back in.
     */
    public void setHideSource(boolean on) {
        if (hideSource == on) return;
        hideSource = on;
        adapter.notifyDataSetChanged();
    }

    private void showConfirm(boolean on) {
        confirm.setVisibility(on ? VISIBLE : GONE);
        if (on) confirm.announceForAccessibility("ล้างประวัติทั้งหมดหรือไม่");
    }

    // ---- binding ----------------------------------------------------------------------------------------------

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        HistoryHub.watch(this);
        bind(HistoryHub.session());
    }

    @Override protected void onDetachedFromWindow() {
        HistoryHub.unwatch(this);
        bind(null);
        super.onDetachedFromWindow();
    }

    @Override public void sessionChanged(SubtitleSession s) { bind(s); }

    private void bind(SubtitleSession s) {
        if (session == s) {
            refresh();
            return;
        }
        if (session != null) session.removeListener(this);
        session = s;
        expanded.clear();
        unseen = 0;
        seenCount = 0;
        if (session != null) session.addListener(this);
        refresh();
        list.post(this::toBottom);
    }

    private void toBottom() {
        unseen = 0;
        int n = adapter.getCount();
        if (n > 0) list.setSelection(n - 1);
        atBottom = true;
        if (session != null) session.markSeen();
        refreshJump();
    }

    @Override public void changed(SubtitleEvent e) { post(); }

    @Override public void cleared() {
        expanded.clear();
        unseen = 0;
        post();
    }

    @Override public void live(SubtitleEvent current) { }

    /** Coalesces bursts of updates into one list refresh per frame. */
    private void post() {
        if (updatePosted) return;
        updatePosted = true;
        postOnAnimation(() -> {
            updatePosted = false;
            refresh();
        });
    }

    private void refresh() {
        int n = adapter.getCount();
        if (n > seenCount && !atBottom) unseen += n - seenCount;
        seenCount = n;
        // Keep the reading position: remember the first row and its offset, update, restore.
        int first = list.getFirstVisiblePosition();
        View top = list.getChildAt(0);
        int offset = top == null ? 0 : top.getTop() - list.getPaddingTop();
        adapter.notifyDataSetChanged();
        if (atBottom) {
            if (n > 0) list.setSelection(n - 1);
            if (session != null) session.markSeen();
        } else {
            list.setSelectionFromTop(first, offset);
        }
        int waiting = 0, late = 0;
        if (session != null) {
            for (SubtitleEvent e : session.events()) {
                if (!e.status().terminal()) waiting++;
                if (e.late()) late++;
            }
        }
        count.setText(waiting > 0 ? "รอแปล " + waiting : "");
        StringBuilder sb = new StringBuilder();
        if (HistoryPrefs.showTime(ctx)) sb.append("เวลานับจากเริ่มจับภาพ");
        if (late > 0) sb.append(sb.length() > 0 ? " · " : "").append("แปลย้อนหลังแล้ว ").append(late).append(" บรรทัด");
        if (session != null && session.draining() && !HistoryHub.running() && waiting > 0) sb.append(sb.length() > 0 ? " · " : "").append("กำลังแปลรายการที่เหลือ");
        note.setText(sb);
        note.setVisibility(sb.length() > 0 ? VISIBLE : GONE);
        if (n == 0) {
            empty.setText(session == null ? "ยังไม่มีประวัติ เริ่มซับวิดีโอแล้วซับที่อ่านได้จะมาอยู่ที่นี่"
                    : !HistoryPrefs.keep(ctx) ? "ปิดการเก็บประวัติอยู่ เปิดได้ในปรับแต่งการแสดงผล > ซับจากจอ > ประวัติ"
                    : "รอซับบรรทัดแรก");
            empty.setVisibility(VISIBLE);
        } else {
            empty.setVisibility(GONE);
        }
        refreshJump();
    }

    private void refreshJump() {
        boolean show = !atBottom && adapter.getCount() > 0;
        jump.setText(unseen > 0 ? "กลับไปล่าสุด (" + unseen + ")" : "กลับไปล่าสุด");
        jump.setVisibility(show ? VISIBLE : GONE);
    }

    private void copy(String label, String text) {
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || text == null) return;
        cm.setPrimaryClip(ClipData.newPlainText(label, text));
        announceForAccessibility("คัดลอกแล้ว");
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return session == null ? 0 : session.events().size(); }

        @Override public SubtitleEvent getItem(int i) { return session.events().get(i); }

        @Override public long getItemId(int i) { return getItem(i).id; }

        @Override public boolean hasStableIds() { return true; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            Row row = reuse instanceof Row ? (Row) reuse : new Row();
            row.bind(getItem(position));
            return row;
        }
    }

    /** One line in the list. Views are reused as the list scrolls. */
    private final class Row extends LinearLayout {
        final TextView meta, thai, src;
        final LinearLayout actions;
        SubtitleEvent event;

        Row() {
            super(ctx);
            setOrientation(VERTICAL);
            setPadding(dp(16), dp(10), dp(16), dp(10));
            meta = Glass.text(ctx, "", 12, Glass.TEXT2, false);
            addView(meta);
            thai = Glass.text(ctx, "", 16, Glass.TEXT, false);
            LayoutParams tp = new LayoutParams(-1, -2);
            tp.topMargin = dp(2);
            addView(thai, tp);
            src = Glass.text(ctx, "", 13, Glass.TEXT2, false);
            addView(src);
            actions = new LinearLayout(ctx);
            actions.setPadding(0, dp(8), 0, 0);
            addView(actions);
            setOnClickListener(v -> {
                if (event == null) return;
                if (!expanded.remove(event.id)) expanded.add(event.id);
                bind(event);
            });
            setLayoutParams(new AbsListView.LayoutParams(-1, -2));
        }

        void bind(SubtitleEvent e) {
            event = e;
            boolean open = expanded.contains(e.id);
            String when = HistoryPrefs.showTime(ctx) ? SubtitleEvent.clock(e.detectedAt) + "  " : "";
            meta.setText(when + e.statusLabel());
            boolean done = e.status() == SubtitleEvent.Status.TRANSLATED;
            meta.setTextColor(done ? Glass.TEXT2 : e.status() == SubtitleEvent.Status.FAILED ? Glass.WARN : Glass.ACCENT_INK);
            String t = done ? e.translated() : e.status() == SubtitleEvent.Status.TRANSLATING ? "กำลังแปล…" : "";
            thai.setText(t);
            thai.setVisibility(t.isEmpty() ? GONE : VISIBLE);
            thai.setTextColor(done ? Glass.TEXT : Glass.TEXT2);
            boolean showSrc = !hideSource && (HistoryPrefs.showSource(ctx) || !done);
            src.setText(e.source());
            src.setVisibility(showSrc ? VISIBLE : GONE);
            int lines = open ? Integer.MAX_VALUE : 3;
            thai.setMaxLines(lines);
            src.setMaxLines(open ? Integer.MAX_VALUE : 2);
            thai.setEllipsize(open ? null : TextUtils.TruncateAt.END);
            src.setEllipsize(open ? null : TextUtils.TruncateAt.END);
            actions.removeAllViews();
            if (open) {
                if (done) actions.addView(textButton("คัดลอกคำแปล", false, v -> copy("คำแปล", e.translated())));
                actions.addView(textButton("คัดลอกต้นฉบับ", false, v -> copy("ต้นฉบับ", e.source())));
                if (e.retryable() && session != null && !session.closed()) {
                    actions.addView(textButton("แปลใหม่", true, v -> {
                        if (!session.retry(e.id)) announceForAccessibility("คิวเต็ม ลองอีกครั้งภายหลัง");
                    }));
                }
            }
            actions.setVisibility(open ? VISIBLE : GONE);
            setContentDescription((when.isEmpty() ? "" : "เวลา " + SubtitleEvent.clock(e.detectedAt) + " ") + e.statusLabel()
                    + (t.isEmpty() ? "" : " " + t) + (showSrc ? " ต้นฉบับ " + e.source() : "")
                    + (open ? "" : " แตะเพื่อขยาย"));
        }
    }
}
