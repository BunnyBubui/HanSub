package th.hansub.live.share;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import th.hansub.live.capture.CaptureActivity;

/**
 * Receives text shared from other apps. Other text goes to the text translation page. A YouTube link is
 * handled as before. It downloads nothing and calls no
 * YouTube API: it opens the screen-OCR page with the cleaned link, and the video is opened in YouTube
 * only after the person has chosen the caption area and allowed screen sharing.
 */
public final class ShareLinkActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent in = getIntent();
        String text = in != null && Intent.ACTION_SEND.equals(in.getAction()) ? in.getStringExtra(Intent.EXTRA_TEXT) : null;
        String url = YouTubeLink.clean(text);
        if (url == null) {
            // Not a video link: translate the shared text instead.
            if (text != null && !text.trim().isEmpty()) {
                startActivity(new Intent(this, th.hansub.live.TextTranslateActivity.class)
                        .setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text));
            } else {
                Toast.makeText(this, "ไม่มีข้อความให้แปล", Toast.LENGTH_LONG).show();
            }
        } else {
            startActivity(new Intent(this, CaptureActivity.class).putExtra(CaptureActivity.EXTRA_OPEN_URL, url));
        }
        finish();
    }
}
