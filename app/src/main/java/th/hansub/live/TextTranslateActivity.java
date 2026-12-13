package th.hansub.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import th.hansub.live.data.History;
import th.hansub.live.translation.Glossaries;
import th.hansub.live.translation.LanguageRouter;
import th.hansub.live.translation.MlKitProvider;
import th.hansub.live.translation.TranslationRouter;

/**
 * Translate typed, pasted or shared text. Opens from the home page, from "share" in other apps and from the
 * text-selection menu ("HanSub แปล"). Uses the same on-device router as the screen modes (glossary, cache,
 * fallback through English), so it works offline once the language packs are on the phone.
 */
public class TextTranslateActivity extends Activity {
    private static final String[] SOURCES = {LanguageRouter.AUTO, LanguageRouter.ZH, LanguageRouter.EN, LanguageRouter.JA,
            LanguageRouter.KO, LanguageRouter.TH};
    private static final String[] TARGETS = {LanguageRouter.TH, LanguageRouter.EN, LanguageRouter.ZH, LanguageRouter.JA, LanguageRouter.KO};

    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui.Screen screen;
    private EditText input;
    private TextView output, status;
    private LinearLayout resultCard;
    private Ui.Segmented sourceSeg, targetSeg;
    private String source, target;
    private MlKitProvider direct, pivot;
    private TranslationRouter router;
    private int ticket;

    private SharedPreferences prefs() { return getSharedPreferences("hansub", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        source = prefs().getString("text_source", LanguageRouter.AUTO);
        target = prefs().getString("text_target", LanguageRouter.TH);
        boolean wifiOnly = prefs().getBoolean("wifi_only", false);
        direct = new MlKitProvider(false, wifiOnly);
        pivot = new MlKitProvider(true, wifiOnly);
        router = new TranslationRouter(direct, pivot, SystemClock::elapsedRealtime, (task, delay) -> {
            main.postDelayed(task, delay);
            return () -> main.removeCallbacks(task);
        }, 15000);
        router.setGlossary(Glossaries.load(this), Glossaries.applyLocally(this));
        screen = new Ui.Screen(this, "แปลข้อความ", "พิมพ์ วาง หรือแชร์ข้อความมาจากแอปอื่น", true);
        build();
        String incoming = incoming(getIntent());
        if (incoming != null) {
            input.setText(incoming);
            translate();
        }
        if (state == null) screen.reveal();
    }

    private static String incoming(Intent i) {
        if (i == null) return null;
        CharSequence t = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null) return null;
        String s = t.toString().trim();
        return s.isEmpty() ? null : s.length() > 4000 ? s.substring(0, 4000) : s;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String incoming = incoming(intent);
        if (incoming != null) {
            input.setText(incoming);
            translate();
        }
    }

    private void build() {
        LinearLayout langs = new LinearLayout(this);
        langs.setOrientation(LinearLayout.VERTICAL);
        sourceSeg = segment(SOURCES, source, i -> {
            source = SOURCES[i];
            prefs().edit().putString("text_source", source).apply();
        });
        targetSeg = segment(TARGETS, target, i -> {
            target = TARGETS[i];
            prefs().edit().putString("text_target", target).apply();
        });
        langs.addView(Glass.text(this, "จาก", 13, Glass.TEXT2, false));
        langs.addView(sourceSeg, segParams(6));
        LinearLayout swapRow = new LinearLayout(this);
        swapRow.setGravity(Gravity.CENTER_VERTICAL);
        swapRow.addView(Glass.text(this, "เป็น", 13, Glass.TEXT2, false), new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout swap = Ui.roundIcon(this, IconView.SWAP, "สลับภาษา");
        swap.setOnClickListener(v -> swap());
        swapRow.addView(swap, new LinearLayout.LayoutParams(Glass.dp(this, 48), Glass.dp(this, 48)));
        langs.addView(swapRow, segParams(4));
        langs.addView(targetSeg, segParams(2));
        screen.add(langs, 4);

        input = new EditText(this);
        input.setHint("วางหรือพิมพ์ข้อความที่นี่");
        input.setTextColor(Glass.TEXT);
        input.setHintTextColor(Glass.TEXT3);
        input.setTextSize(17);
        input.setMinLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        int p = Glass.dp(this, 14);
        input.setPadding(p, p, p, p);
        input.setBackground(Glass.panel(this, 14, Glass.PANEL));
        input.setHighlightColor(Glass.alpha(Glass.ACCENT, 0x55));
        screen.add(input, 14);

        status = Glass.text(this, "", 13, Glass.TEXT2, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.add(status, 10);

        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setPadding(p, p, p, Glass.dp(this, 10));
        resultCard.setBackground(Glass.panel(this, 14, Glass.PANEL));
        output = Glass.text(this, "", 19, Glass.TEXT, false);
        output.setTextIsSelectable(true);
        resultCard.addView(output);
        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.END);
        Glass.Btn copy = Ui.pill(this, "คัดลอก", false);
        copy.setOnClickListener(v -> copy(output.getText().toString()));
        Glass.Btn share = Ui.pill(this, "แชร์", false);
        share.setOnClickListener(v -> share(output.getText().toString()));
        tools.addView(copy);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.leftMargin = Glass.dp(this, 8);
        tools.addView(share, sp);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Glass.dp(this, 10);
        resultCard.addView(tools, tp);
        resultCard.setVisibility(View.GONE);
        screen.add(resultCard, 6);
        screen.footnote("แปลในเครื่องด้วย ML Kit เมื่อโหลดชุดภาษาแล้วใช้ได้แม้ไม่มีเน็ต ข้อความไม่ถูกส่งออกจากเครื่อง ถ้าเปิดประวัติไว้ จะบันทึกในเครื่องเท่านั้น");

        Glass.Btn go = Ui.primary(this, "แปล");
        go.setOnClickListener(v -> translate());
        Glass.Btn clear = Ui.secondary(this, "ล้าง");
        clear.setOnClickListener(v -> {
            input.setText("");
            output.setText("");
            status.setText("");
            resultCard.setVisibility(View.GONE);
            ticket++;
        });
        screen.actions(clear, go);
    }

    private Ui.Segmented segment(String[] ids, String selected, java.util.function.IntConsumer picked) {
        String[] names = new String[ids.length];
        int at = 0;
        for (int i = 0; i < ids.length; i++) {
            names[i] = LanguageRouter.label(ids[i]);
            if (ids[i].equals(selected)) at = i;
        }
        Ui.Segmented s = new Ui.Segmented(this, names, at);
        s.onPick(picked);
        return s;
    }

    private LinearLayout.LayoutParams segParams(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Glass.dp(this, top);
        return p;
    }

    private static int indexOf(String[] all, String v) {
        for (int i = 0; i < all.length; i++) if (all[i].equals(v)) return i;
        return -1;
    }

    private void swap() {
        String from = LanguageRouter.AUTO.equals(source) ? detected(input.getText().toString()) : source;
        if (indexOf(SOURCES, target) < 0 || indexOf(TARGETS, from) < 0) {
            screen.notice.show("สลับคู่ภาษานี้ไม่ได้");
            return;
        }
        String old = target;
        target = from;
        source = old;
        sourceSeg.select(indexOf(SOURCES, source), true);
        targetSeg.select(indexOf(TARGETS, target), true);
        prefs().edit().putString("text_source", source).putString("text_target", target).apply();
        String result = output.getText().toString();
        if (resultCard.getVisibility() == View.VISIBLE && !result.isEmpty()) {
            input.setText(result);
            translate();
        }
    }

    private static String detected(String text) {
        String d = LanguageRouter.detect(text);
        return LanguageRouter.UNKNOWN.equals(d) ? LanguageRouter.ZH : d;
    }

    private void translate() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            screen.notice.show("ใส่ข้อความก่อน");
            return;
        }
        String src = LanguageRouter.AUTO.equals(source) ? detected(text) : source;
        int mine = ++ticket;
        status.setText(LanguageRouter.AUTO.equals(source) ? "ตรวจพบภาษา" + LanguageRouter.label(src) + " กำลังแปล" : "กำลังแปล");
        router.translate(text, src, target, r -> main.post(() -> {
            if (isDestroyed() || mine != ticket) return;
            switch (r.status) {
                case OK:
                case CACHED:
                    show(r.text);
                    status.setText("แปลจาก" + LanguageRouter.label(src) + "เป็น" + LanguageRouter.label(target)
                            + (r.engine.endsWith("pivot") ? " ผ่านภาษาอังกฤษ" : ""));
                    History.record(this, "text", text, r.text);
                    break;
                case SAME_LANGUAGE:
                    show(r.text);
                    status.setText("ต้นทางและปลายทางเป็นภาษาเดียวกัน แสดงตามต้นฉบับ");
                    break;
                case UNTRANSLATED:
                    show(r.text);
                    status.setText("ตัวแปลส่งข้อความเดิมกลับมา อาจยังไม่มีชุดภาษา ลองโหลดในแท็บโมเดล");
                    break;
                default:
                    resultCard.setVisibility(View.GONE);
                    status.setText("แปลไม่สำเร็จ ถ้ายังไม่เคยโหลดชุดภาษา" + LanguageRouter.label(src) + " ต้องต่อเน็ตครั้งแรก");
                    break;
            }
        }));
    }

    private void show(String text) {
        output.setText(text);
        if (resultCard.getVisibility() != View.VISIBLE) {
            resultCard.setVisibility(View.VISIBLE);
            Motion.rise(resultCard, 0, Glass.dp(this, 12), 360);
        }
    }

    private void copy(String text) {
        if (text.isEmpty()) return;
        ClipboardManager clip = getSystemService(ClipboardManager.class);
        if (clip != null) {
            clip.setPrimaryClip(ClipData.newPlainText("HanSub", text));
            screen.notice.show("คัดลอกแล้ว");
        }
    }

    private void share(String text) {
        if (text.isEmpty()) return;
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "แชร์คำแปล"));
        } catch (RuntimeException e) {
            screen.notice.show("แชร์ไม่ได้");
        }
    }

    @Override public void onBackPressed() {
        if (!screen.handleBack()) super.onBackPressed();
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        router.close();
        direct.close();
        pivot.close();
        screen.notice.cancel();
        super.onDestroy();
    }
}
