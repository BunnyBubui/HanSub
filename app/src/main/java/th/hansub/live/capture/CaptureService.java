package th.hansub.live.capture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.List;
import th.hansub.live.R;

/** Screen capture and local OCR. Frames and recognized text remain in RAM. */
public final class CaptureService extends Service {
    public static final String START="th.hansub.live.capture.START",STOP="th.hansub.live.capture.STOP";
    public static final String CONSENT="consent",RESULT="result";
    private static final String CHANNEL="hansub_screen";
    private static final int ID=202;
    public static volatile boolean active;
    public static volatile String status="ยังไม่ได้จับภาพ";
    private final Object gate=new Object();
    private final Handler main=new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private final List<FrameSampler> samplers=new ArrayList<>();
    private List<CaptureRegion> regions=new ArrayList<>();
    private int width,height,density,sourceW,sourceH;
    private long lastSample,frames,changes,interval=250;
    private String profile;
    private volatile boolean closing;
    private th.hansub.live.ocr.ScreenOcr ocr;
    private int nextRegion;
    private volatile String latestText="";

    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){status="ระบบหยุดการแชร์หน้าจอแล้ว";stopSelf();}
        @Override public void onCapturedContentResize(int w,int h){
            if(!closing && display!=null && w>0 && h>0) resize(w,h);
        }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null || STOP.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(active)return START_NOT_STICKY;
        if(!START.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        Intent consent=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(CONSENT,Intent.class):intent.getParcelableExtra(CONSENT);
        if(consent==null || intent.getIntExtra(RESULT,0)!=android.app.Activity.RESULT_OK){
            status="ไม่ได้รับสิทธิ์จับภาพ";stopSelf();return START_NOT_STICKY;
        }
        if(getSharedPreferences("hansub",MODE_PRIVATE).getBoolean("running",false)){
            status="กรุณาหยุดโหมดไมโครโฟนก่อน";stopSelf();return START_NOT_STICKY;
        }
        try {
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm!=null)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"HanSub screen capture",NotificationManager.IMPORTANCE_LOW));
            if(Build.VERSION.SDK_INT>=29)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(ID,notification());
            MediaProjectionManager pm=getSystemService(MediaProjectionManager.class);
            if(pm==null)throw new IllegalStateException("MediaProjection unavailable");
            projection=pm.getMediaProjection(android.app.Activity.RESULT_OK,consent);
            if(projection==null)throw new IllegalStateException("Projection unavailable");
            projection.registerCallback(callback,main);
            thread=new HandlerThread("HanSubScreen");thread.start();worker=new Handler(thread.getLooper());
            profile=new CaptureProfiles(this).selected();
            density=getResources().getDisplayMetrics().densityDpi;
            int[] size=screenSize();
            ocr=new th.hansub.live.ocr.ScreenOcr();
            configure(size[0],size[1],true);
            active=true;
            status="กำลังจับภาพ • "+width+"×"+height;
        }catch(RuntimeException e){status="เปิดจับภาพไม่ได้: "+e.getClass().getSimpleName();stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,CaptureService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,CaptureActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("HanSub • กำลังจับภาพหน้าจอ").setContentText("เฉพาะพื้นที่ที่เลือก • OCR ภาษาจีน")
            .setContentIntent(open).setOngoing(true).addAction(R.drawable.ic_notification,"หยุด",stop).build();
    }
    private int[] screenSize(){
        WindowManager wm=getSystemService(WindowManager.class);
        if(Build.VERSION.SDK_INT>=30 && wm!=null){
            android.graphics.Rect bounds=wm.getMaximumWindowMetrics().getBounds();
            return new int[]{bounds.width(),bounds.height()};
        }
        DisplayMetrics dm=new DisplayMetrics();
        if(wm!=null)wm.getDefaultDisplay().getRealMetrics(dm);else dm.setTo(getResources().getDisplayMetrics());
        return new int[]{dm.widthPixels,dm.heightPixels};
    }
    private void resize(int w,int h){
        if(w==sourceW && h==sourceH)return;
        try{configure(w,h,false);}catch(RuntimeException e){status="ปรับขนาดการจับภาพไม่สำเร็จ";stopSelf();}
    }
    private void configure(int sw,int sh,boolean initial){
        synchronized(gate){
            if(closing || sw<=0 || sh<=0)throw new IllegalStateException("Invalid capture state");
            sourceW=sw;sourceH=sh;
            double scale=Math.min(1.0,1600.0/Math.max(sw,sh));
            int w=Math.max(1,(int)Math.round(sw*scale)),h=Math.max(1,(int)Math.round(sh*scale));
            ImageReader next=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
            try{
                if(initial){
                    display=projection.createVirtualDisplay("HanSub",w,h,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,next.getSurface(),null,main);
                    if(display==null)throw new IllegalStateException("Virtual display unavailable");
                }else{
                    display.setSurface(null);
                    display.resize(w,h,density);
                    display.setSurface(next.getSurface());
                }
                if(reader!=null){reader.setOnImageAvailableListener(null,null);reader.close();}
                reader=next;width=w;height=h;
                for(FrameSampler s:samplers)s.clear();samplers.clear();
                regions=new CaptureProfiles(this).load(profile,sw>sh);
                for(CaptureRegion ignored:regions)samplers.add(new FrameSampler());
                lastSample=0;interval=250;nextRegion=0;latestText="";if(ocr!=null)ocr.reset();
                next.setOnImageAvailableListener(this::onImage,worker);
            }catch(RuntimeException e){
                if(reader!=next)next.close();
                throw e;
            }
        }
    }
    private void onImage(ImageReader from){
        synchronized(gate){
            if(closing || from!=reader)return;
            try(Image image=from.acquireLatestImage()){
                if(image==null)return;
                long now=SystemClock.elapsedRealtime();
                if(now-lastSample<interval)return;
                lastSample=now;frames++;
                Image.Plane plane=image.getPlanes()[0];
                boolean changed=false;
                for(int offset=0,start=nextRegion;offset<regions.size();offset++){
                    int i=(start+offset)%regions.size();
                    FrameSampler sampler=samplers.get(i);
                    if(sampler.sample(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),regions.get(i).pixels(image.getWidth(),image.getHeight()),now)){
                        changes++;changed=true;
                        
                    }
                    if(ocr!=null && sampler.width()>0 && ocr.offer(i,sampler.pixels(),sampler.width(),sampler.height(),(region,text)->latestText=text)) nextRegion=(i+1)%regions.size();
                }
                interval=changed?250:Math.min(900,interval+100);
                status="จับภาพ "+width+"×"+height+" • ROI "+regions.size()+" • เฟรม "+frames+" • ROI ที่อัปเดต "+changes+(latestText.isEmpty()?"":" • OCR: "+latestText);
            }catch(RuntimeException e){
                status="อ่านภาพไม่สำเร็จ: "+e.getClass().getSimpleName();
                main.post(this::stopSelf);
            }
        }
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(Build.VERSION.SDK_INT<34 && active && display!=null){int[] size=screenSize();resize(size[0],size[1]);}
    }
    @Override public void onDestroy(){
        closing=true;active=false;
        if(ocr!=null){ocr.close();ocr=null;}latestText="";
        synchronized(gate){
            if(display!=null){display.release();display=null;}
            if(reader!=null){reader.setOnImageAvailableListener(null,null);reader.close();reader=null;}
            for(FrameSampler s:samplers)s.clear();samplers.clear();regions.clear();
        }
        if(projection!=null){projection.unregisterCallback(callback);projection.stop();projection=null;}
        if(thread!=null){thread.quitSafely();thread=null;worker=null;}
        main.removeCallbacksAndMessages(null);
        stopForeground(STOP_FOREGROUND_REMOVE);
        if(status.startsWith("จับภาพ")||status.startsWith("กำลังจับภาพ"))status="หยุดจับภาพแล้ว";
        super.onDestroy();
    }
}
