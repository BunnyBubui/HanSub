package th.hansub.live.share;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import th.hansub.live.capture.CaptureActivity;

/**
 * Receives a YouTube link shared from the YouTube app or a browser. It downloads nothing and calls no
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
            Toast.makeText(this, "ลิงก์นี้ไม่ใช่วิดีโอ YouTube", Toast.LENGTH_LONG).show();
        } else {
            startActivity(new Intent(this, CaptureActivity.class).putExtra(CaptureActivity.EXTRA_OPEN_URL, url));
        }
        finish();
    }
}
