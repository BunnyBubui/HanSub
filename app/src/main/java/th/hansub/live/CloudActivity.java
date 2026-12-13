package th.hansub.live;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;

import th.hansub.live.security.CredentialStore;

/** The cloud translation server and the list of character names, on a page of their own. */
public class CloudActivity extends Activity {
    private Ui.Screen screen;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Glass.apply(this);
        screen = new Ui.Screen(this, "เซิร์ฟเวอร์คลาวด์", "ใช้บริบทก่อนหน้าได้สูงสุด 6 ประโยค ถ้าเน็ตล่มจะกลับไปแปลในเครื่อง", true);
        SharedPreferences prefs = getSharedPreferences("hansub", MODE_PRIVATE);

        screen.section("ที่อยู่เซิร์ฟเวอร์");
        EditText endpoint = field("https://ชื่อเซิร์ฟเวอร์ของคุณ/translate", false);
        endpoint.setText(prefs.getString("proxy_url", ""));
        screen.add(endpoint, 8);
        EditText token = field("รหัสของแอป อย่างน้อย 16 ตัว", true);
        token.setText(CredentialStore.read(this));
        screen.add(token, 8);
        screen.footnote("ใส่รหัสของแอปเท่านั้น ห้ามใส่คีย์ของผู้ให้บริการ AI ในแอป ข้อความจีนและบริบทจะถูกส่งไปที่อยู่นี้ ใช้เซิร์ฟเวอร์ที่เชื่อถือได้");

        screen.section("ชื่อตัวละคร");
        EditText names = field("张总=ประธานจาง\n小雨=เสี่ยวอวี่", false);
        names.setSingleLine(false);
        names.setMinLines(4);
        names.setText(th.hansub.live.translation.Glossaries.load(this).format());
        screen.add(names, 8);
        screen.footnote("หนึ่งชื่อต่อบรรทัด เขียนชื่อจีน เครื่องหมายเท่ากับ แล้วชื่อไทย รายการนี้คือหน้าคำศัพท์และชื่อเฉพาะ ใช้กับทุกโหมด");

        Glass.Btn save = Ui.primary(this, "บันทึก");
        save.setOnClickListener(v -> {
            String url = endpoint.getText().toString().trim();
            String secret = token.getText().toString().trim();
            if ((!url.isEmpty() && (!url.startsWith("https://") || !url.endsWith("/translate")))
                    || (url.length() > 0 && secret.length() < 16)) {
                screen.notice.show("ที่อยู่ต้องขึ้นต้น https และลงท้าย translate และรหัสต้องยาวอย่างน้อย 16 ตัว");
                return;
            }
            if (!CredentialStore.save(this, secret)) {
                screen.notice.show("บันทึกรหัสแบบเข้ารหัสไม่สำเร็จ ลองใหม่อีกครั้ง");
                return;
            }
            prefs.edit().putString("proxy_url", url).apply();
            // Character names are glossary terms; saving here updates the glossary every mode uses.
            th.hansub.live.translation.Glossaries.save(this, th.hansub.live.translation.Glossary.parse(names.getText().toString()));
            Motion.pop(save);
            screen.notice.show("บันทึกแล้ว ใช้กับการแปลครั้งถัดไป");
        });
        screen.actions(save);
        if (state == null) screen.reveal();
    }

    private EditText field(String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Glass.TEXT);
        e.setHintTextColor(Glass.TEXT3);
        e.setTextSize(15);
        int p = Glass.dp(this, 14);
        e.setPadding(p, Glass.dp(this, 13), p, Glass.dp(this, 13));
        e.setBackground(Glass.panel(this, 12, Glass.PANEL));
        e.setHighlightColor(Glass.alpha(Glass.ACCENT, 0x55));
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    @Override public void finish() {
        super.finish();
        Ui.popTransition(this);
    }

    @Override protected void onDestroy() {
        screen.notice.cancel();
        super.onDestroy();
    }
}
