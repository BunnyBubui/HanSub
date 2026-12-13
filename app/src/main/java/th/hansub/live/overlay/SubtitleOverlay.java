package th.hansub.live.overlay;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import th.hansub.live.core.PipelineContracts;

/** Main-thread-owned original floating subtitle UI. */
public final class SubtitleOverlay implements PipelineContracts.SubtitleOutput {
    private final Context context;
    private WindowManager windows;
    private LinearLayout overlay;
    private TextView zhView,thView;
    private WindowManager.LayoutParams params;
    private boolean top;
    public SubtitleOverlay(Context context) {this.context=context;}
    /** Opens near the top of the screen, away from the bottom captions that screen OCR reads. */
    public boolean openAtTop() {top=true; return open();}
    public boolean open() {
        try {
            windows=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);
            overlay=new LinearLayout(context);
            overlay.setOrientation(LinearLayout.VERTICAL);
            overlay.setGravity(Gravity.CENTER);
            overlay.setPadding(dp(13),dp(10),dp(13),dp(11));
            android.content.SharedPreferences prefs=context.getSharedPreferences("hansub",Context.MODE_PRIVATE);
            GradientDrawable bg=new GradientDrawable();
            bg.setColor((SubtitleFit.alpha(prefs)<<24)|0x11151a);
            bg.setCornerRadius(dp(15));
            bg.setStroke(dp(1),0x775cc8b8);
            overlay.setBackground(bg);
            zhView=new TextView(context);
            zhView.setGravity(Gravity.CENTER);
            zhView.setTextSize(14);
            zhView.setMaxLines(2);
            zhView.setTextColor(0xffb4c8c5);
            overlay.addView(zhView,new LinearLayout.LayoutParams(-1,-2));
            thView=new TextView(context);
            thView.setGravity(Gravity.CENTER);
            float base=20f*SubtitleFit.scale(prefs);
            thView.setTextSize(base);
            thView.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            thView.setMaxLines(SubtitleFit.lines(prefs));
            SubtitleFit.watch(thView,()->base,SubtitleFit.lines(prefs));
            thView.setTextColor(Color.WHITE);
            LinearLayout.LayoutParams thaiParams=new LinearLayout.LayoutParams(-1,-2);
            thaiParams.topMargin=dp(4);
            overlay.addView(thView,thaiParams);
            params=new WindowManager.LayoutParams(
                    context.getResources().getDisplayMetrics().widthPixels-dp(26),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        |WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            params.gravity=(top?Gravity.TOP:Gravity.BOTTOM)|Gravity.CENTER_HORIZONTAL;
            params.y=dp(top?56:85);
            overlay.setOnTouchListener(new android.view.View.OnTouchListener(){
                float previousY;
                @Override public boolean onTouch(android.view.View view,MotionEvent event) {
                    if (event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                        previousY=event.getRawY();return true;
                    }
                    if (event.getActionMasked()==MotionEvent.ACTION_MOVE) {
                        int delta=Math.round(event.getRawY()-previousY);
                        previousY=event.getRawY();
                        params.y=Math.max(dp(12),Math.min(
                            context.getResources().getDisplayMetrics().heightPixels-dp(120),top?params.y+delta:params.y-delta));
                        if (windows!=null) windows.updateViewLayout(overlay,params);
                        return true;
                    }
                    return event.getActionMasked()==MotionEvent.ACTION_UP;
                }
            });
            windows.addView(overlay,params);
            return true;
        } catch (RuntimeException error) {
            close(); return false;
        }
    }

    public void onConfigurationChanged(Configuration config) {
        if (windows!=null && overlay!=null && params!=null) {
            params.width=context.getResources().getDisplayMetrics().widthPixels-dp(26);
            try {windows.updateViewLayout(overlay,params);}
            catch (RuntimeException ignored) {}
        }
    }

    @Override public void show(String chinese,String thai) {
        if(overlay!=null && zhView!=null && thView!=null) {
            zhView.setText(chinese);
            zhView.setVisibility(chinese==null || chinese.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            thView.setText(thai);
        }
    }
    @Override public void close() {
        if(windows!=null && overlay!=null) {
            try {windows.removeViewImmediate(overlay);} catch(RuntimeException ignored) {}
        }
        overlay=null; zhView=null; thView=null; params=null; windows=null;
    }

    private int dp(float value) {return Math.round(value*context.getResources().getDisplayMetrics().density);}

}
