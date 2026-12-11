package th.hansub.live.capture;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Capture permission and visual normalized ROI editor. No screenshot is displayed or saved. */
public final class CaptureActivity extends Activity {
    private static final int REQUEST=205;
    /** A cleaned YouTube link from ShareLinkActivity: opened in YouTube once capture has started. */
    public static final String EXTRA_OPEN_URL="open_url";
    private String openUrl;
    private final Handler main=new Handler(Looper.getMainLooper());
    private CaptureProfiles profiles;
    private EditText profile;
    private TextView status,regionLabel;
    private CheckBox landscape,locked;
    private RoiView editor;
    private List<CaptureRegion> regions=new ArrayList<>();
    private int selected=0;
    private String loadedProfile;
    private boolean loadedLandscape;
    private final Runnable refresh=new Runnable(){public void run(){
        if(status!=null)status.setText(CaptureService.status);
        main.postDelayed(this,1000);
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);profiles=new CaptureProfiles(this);
        ScrollView scroll=new ScrollView(this);LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,36,24,24);scroll.addView(root);setContentView(scroll);
        TextView title=new TextView(this);title.setText("แปลซับบนหน้าจอ (OCR)");title.setTextSize(24);root.addView(title);
        TextView help=new TextView(this);help.setText("เลือกโปรไฟล์และแนวหน้าจอ ลากกรอบบนแผนผังให้ครอบบริเวณซับจีน (แผนผัง ไม่ใช่ภาพจริง) บันทึก แล้วกดเริ่ม • คำแปลไทยจะขึ้นเป็นซับลอยด้านบนจอ ต้องอนุญาต \"แสดงทับแอปอื่น\" • ไม่บันทึกภาพหน้าจอ");root.addView(help);
        profile=new EditText(this);profile.setSingleLine(true);profile.setHint("ชื่อโปรไฟล์ / เกม");profile.setText(profiles.selected());root.addView(profile);
        landscape=new CheckBox(this);landscape.setText("แก้ไขพื้นที่แนวนอน");root.addView(landscape);
        button(root,"โหลดโปรไฟล์ / แนวที่เลือก",v->load());
        locked=new CheckBox(this);locked.setText("ล็อกการลากกรอบ");root.addView(locked);
        regionLabel=new TextView(this);root.addView(regionLabel);
        editor=new RoiView();root.addView(editor,new LinearLayout.LayoutParams(-1,400));
        LinearLayout row=new LinearLayout(this);root.addView(row);
        button(row,"พื้นที่ถัดไป",v->{selected=(selected+1)%regions.size();update();});
        button(row,"เพิ่ม",v->{if(regions.size()<4){regions.add(new CaptureRegion(100,100,900,300));selected=regions.size()-1;update();}});
        button(row,"ลบ",v->{if(regions.size()>1){regions.remove(selected);selected=Math.min(selected,regions.size()-1);update();}});
        button(root,"บันทึกพื้นที่และเลือกโปรไฟล์",v->save());
        status=new TextView(this);root.addView(status);
        button(root,"เริ่มจับภาพหน้าจอ",v->startCapture());
        button(root,"หยุดจับภาพ",v->{stopService(new Intent(this,CaptureService.class));});
        button(root,"กลับหน้าหลัก",v->finish());
        openUrl=getIntent().getStringExtra(EXTRA_OPEN_URL);
        if(openUrl!=null){
            TextView link=new TextView(this);
            link.setText("ลิงก์ที่แชร์มา: "+openUrl+"\nตั้งพื้นที่ซับแล้วกดเริ่ม แอปจะเปิดวิดีโอใน YouTube ให้ อย่าลืมเปิดคำบรรยาย (CC) ภาษาจีน");
            root.addView(link,1);
        }
        load();
    }
    private void button(LinearLayout parent,String label,View.OnClickListener click){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(click);parent.addView(b);
    }
    private String name(){String s=profile.getText().toString().trim();return s.isEmpty()?"Default":s.substring(0,Math.min(80,s.length()));}
    private void load(){loadedProfile=name();loadedLandscape=landscape.isChecked();regions=profiles.load(loadedProfile,loadedLandscape);selected=0;update();}
    private void update(){regionLabel.setText("พื้นที่ "+(selected+1)+"/"+regions.size()+" • "+(loadedLandscape?"แนวนอน":"แนวตั้ง")+" • "+regions.get(selected).encode());editor.invalidate();}
    private boolean save(){
        if(!name().equals(loadedProfile)||landscape.isChecked()!=loadedLandscape){Toast.makeText(this,"โหลดโปรไฟล์และแนวที่เลือกก่อนแก้ไข",Toast.LENGTH_SHORT).show();return false;}
        profiles.save(loadedProfile,loadedLandscape,regions);profiles.select(loadedProfile);
        Toast.makeText(this,"บันทึกแล้ว • ใช้ในการจับภาพครั้งถัดไป",Toast.LENGTH_SHORT).show();return true;
    }
    private void startCapture(){
        if(CaptureService.active||SnapshotService.active){Toast.makeText(this,"หยุดรอบเดิมก่อน",Toast.LENGTH_SHORT).show();return;}
        if(getSharedPreferences("hansub",MODE_PRIVATE).getBoolean("running",false)){Toast.makeText(this,"หยุดโหมดไมโครโฟนก่อน",Toast.LENGTH_SHORT).show();return;}
        if(!save())return;
        MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
        if(m==null){status.setText("อุปกรณ์ไม่รองรับ MediaProjection");return;}
        startActivityForResult(m.createScreenCaptureIntent(),REQUEST);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=REQUEST)return;
        if(result!=RESULT_OK||data==null){status.setText("ไม่ได้รับสิทธิ์จับภาพ");return;}
        Intent i=new Intent(this,CaptureService.class).setAction(CaptureService.START)
            .putExtra(CaptureService.CONSENT,data).putExtra(CaptureService.RESULT,result);
        try{startForegroundService(i);}catch(RuntimeException e){status.setText("เริ่มจับภาพไม่ได้: "+e.getClass().getSimpleName());return;}
        if(openUrl!=null){
            String url=openUrl;openUrl=null;
            main.postDelayed(()->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
                catch(RuntimeException e){status.setText("เปิดวิดีโอไม่ได้ ไปที่ YouTube เองได้เลย");}
            },600);
        }
    }
    @Override protected void onResume(){super.onResume();main.removeCallbacks(refresh);main.post(refresh);}
    @Override protected void onPause(){main.removeCallbacks(refresh);super.onPause();}
    private final class RoiView extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int x0,y0;
        private float ox,oy,w,h;
        RoiView(){super(CaptureActivity.this);}
        private void bounds(){
            float aspect=loadedLandscape?16f/9f:9f/16f;
            w=Math.min(getWidth()-12,(getHeight()-12)*aspect);h=w/aspect;
            ox=(getWidth()-w)/2;oy=(getHeight()-h)/2;
        }
        @Override protected void onDraw(Canvas c){
            bounds();if(w<=0||h<=0)return;
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xff20252d);c.drawRect(ox,oy,ox+w,oy+h,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);
            for(int i=0;i<regions.size();i++){
                CaptureRegion r=regions.get(i);paint.setColor(i==selected?0xfff4bd7e:0xff8d99aa);
                c.drawRect(ox+r.left*w/1000,oy+r.top*h/1000,ox+r.right*w/1000,oy+r.bottom*h/1000,paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
        private int norm(float x,float origin,float size){return Math.max(0,Math.min(1000,Math.round((x-origin)*1000/size)));}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(locked.isChecked()||regions.isEmpty())return false;
            bounds();if(w<=0||h<=0)return false;
            int x=norm(e.getX(),ox,w),y=norm(e.getY(),oy,h);
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                x0=x;y0=y;getParent().requestDisallowInterceptTouchEvent(true);return true;
            }
            if(e.getActionMasked()==MotionEvent.ACTION_MOVE||e.getActionMasked()==MotionEvent.ACTION_UP){
                int l=Math.min(x0,x),r=Math.max(x0,x),t=Math.min(y0,y),b=Math.max(y0,y);
                if(r-l>=20 && b-t>=20){regions.set(selected,new CaptureRegion(l,t,r,b));update();}
                if(e.getActionMasked()==MotionEvent.ACTION_UP){getParent().requestDisallowInterceptTouchEvent(false);performClick();}
                return true;
            }
            if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){getParent().requestDisallowInterceptTouchEvent(false);return true;}
            return false;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
