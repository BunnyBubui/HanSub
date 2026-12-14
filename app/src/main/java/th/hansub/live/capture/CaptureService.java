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
import th.hansub.live.ModelCatalog;
import th.hansub.live.DialogueContext;
import th.hansub.live.RemoteContextTranslator;
import th.hansub.live.core.SegmentCoordinator;
import th.hansub.live.security.CredentialStore;
import th.hansub.live.translation.LocalTranslationEngine;
import th.hansub.live.overlay.SubtitleWindow;

/** Screen capture and local OCR. Frames and recognized text remain in RAM. */
public final class CaptureService extends Service {
    public static final String START="th.hansub.live.capture.START",STOP="th.hansub.live.capture.STOP";
    public static final String CONSENT="consent",RESULT="result";
    /** Reopens the on-screen caption-box placer while capture runs. */
    public static final String PLACE="th.hansub.live.capture.PLACE";
    /** Opens edit mode on the floating subtitle (move and resize it on screen). */
    public static final String EDIT_SUBTITLE="th.hansub.live.capture.EDIT_SUBTITLE";
    /** Boolean extra on START: open the placer over the video app before reading captions. */
    public static final String EXTRA_PLACE_ON_SCREEN="place_on_screen";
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
    /** English captions (en→th, on the device only); Chinese otherwise. */
    private boolean english;
    /** Floating Thai subtitle for screen OCR. Null when overlay permission is missing. */
    private SubtitleWindow subtitles;
    private int nextRegion;
    private volatile String latestText="",latestThai="";
    private volatile int captureEpoch;
    private final SegmentCoordinator segments=new SegmentCoordinator();
    private DialogueContext[] contexts;
    private LocalTranslationEngine translator;
    private RemoteContextTranslator remote;
    private String mode,endpoint,token;
    private boolean translationReady;
    private int pendingRegion=-1;
    private String pendingText;
    /** True while the user draws the box on screen: frames are skipped so the box is never read. */
    private volatile boolean placing;
    private int transcriptSeq;
    /** Captions that grow a few characters at a time update one line instead of adding new ones. */
    private final th.hansub.live.tracking.SubtitleMerger merger=new th.hansub.live.tracking.SubtitleMerger();
    private th.hansub.live.translation.Glossary glossary=th.hansub.live.translation.Glossary.EMPTY;
    private boolean glossaryLocal;
    private String lastLineKey;
    private RoiPlacer placer;

    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){status="ระบบหยุดการแชร์หน้าจอแล้ว";stopSelf();}
        @Override public void onCapturedContentResize(int w,int h){
            if(!closing && display!=null && w>0 && h>0) resize(w,h);
        }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null || STOP.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(PLACE.equals(intent.getAction())){if(active)openPlacer();return START_NOT_STICKY;}
        if(EDIT_SUBTITLE.equals(intent.getAction())){if(active && subtitles!=null)subtitles.startEdit();return START_NOT_STICKY;}
        if(active)return START_NOT_STICKY;
        if(!START.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        Intent consent=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(CONSENT,Intent.class):intent.getParcelableExtra(CONSENT);
        if(consent==null || intent.getIntExtra(RESULT,0)!=android.app.Activity.RESULT_OK){
            status="ไม่ได้รับสิทธิ์จับภาพ";stopSelf();return START_NOT_STICKY;
        }
        if(SnapshotService.active || LiveScreenService.active()){
            status="กำลังจับภาพครั้งเดียวอยู่ ลองใหม่อีกครั้ง";stopSelf();return START_NOT_STICKY;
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
            english="en".equals(getSharedPreferences("hansub",MODE_PRIVATE).getString("ocr_language","zh"));
            ocr=new th.hansub.live.ocr.ScreenOcr(english);
            openSubtitles();
            setupTranslation();
            configure(size[0],size[1],true);
            active=true;
            th.hansub.live.Transcript.begin(SystemClock.elapsedRealtime());
            status="กำลังจับภาพ "+width+"×"+height;
            if(intent.getBooleanExtra(EXTRA_PLACE_ON_SCREEN,false))openPlacer();
        }catch(RuntimeException e){status="เปิดจับภาพไม่ได้: "+e.getClass().getSimpleName();stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,CaptureService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,CaptureActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("HanSub กำลังอ่านซับบนจอ").setContentText("อ่านเฉพาะพื้นที่ที่เลือก")
            .setContentIntent(open).setOngoing(true)
            .addAction(R.drawable.ic_notification,"ปรับกรอบ",PendingIntent.getService(this,3,new Intent(this,CaptureService.class).setAction(PLACE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(R.drawable.ic_notification,"ปรับซับ",PendingIntent.getService(this,4,new Intent(this,CaptureService.class).setAction(EDIT_SUBTITLE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(R.drawable.ic_notification,"หยุด",stop).build();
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
                loadRegions();
                next.setOnImageAvailableListener(this::onImage,worker);
            }catch(RuntimeException e){
                if(reader!=next)next.close();
                throw e;
            }
        }
    }
    /** Reads the boxes for the current orientation and starts reading captions afresh. Hold {@code gate}. */
    private void loadRegions(){
        for(FrameSampler s:samplers)s.clear();samplers.clear();
        regions=new CaptureProfiles(this).load(profile,sourceW>sourceH);
        for(CaptureRegion ignored:regions)samplers.add(new FrameSampler());
        lastSample=0;interval=250;nextRegion=0;
        captureEpoch++;segments.invalidate();pendingRegion=-1;pendingText=null;merger.reset();lastLineKey=null;
        latestText="";latestThai="";resetContexts();if(ocr!=null)ocr.reset();
    }
    /** Shows the box over the app being watched. Saving replaces the first box of that orientation. */
    private void openPlacer(){
        if(closing)return;
        if(placer!=null && placer.isOpen())return;
        CaptureRegion first;
        boolean wide;
        synchronized(gate){wide=sourceW>sourceH;first=new CaptureProfiles(this).load(profile,true).get(0);}
        placer=new RoiPlacer(this,new RoiPlacer.Listener(){
            @Override public void onSaved(CaptureRegion region,boolean landscape){
                CaptureProfiles store=new CaptureProfiles(CaptureService.this);
                List<CaptureRegion> list=store.load(profile,landscape);
                list.set(0,region);
                store.save(profile,landscape,list);
                synchronized(gate){if(!closing)loadRegions();}
                placing=false;
                showThai(landscape?"บันทึกกรอบแล้ว กำลังรอซับจีน":"บันทึกกรอบแนวตั้งแล้ว กำลังรอซับจีน");
            }
            @Override public void onCancelled(){placing=false;}
        });
        placing=true;
        if(!placer.open(first)){
            placing=false;placer=null;
            status="วางกรอบบนจอไม่ได้: ต้องอนุญาต \"แสดงทับแอปอื่น\"";
            return;
        }
        if(!wide)showThai("หมุนจอเป็นแนวนอนแล้ววางกรอบบนซับ");
    }
    private void onImage(ImageReader from){
        synchronized(gate){
            if(closing || from!=reader)return;
            try(Image image=from.acquireLatestImage()){
                if(image==null || placing)return;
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
                    int epoch=captureEpoch;
                    if(ocr!=null && sampler.width()>0 && ocr.offer(i,sampler.pixels(),sampler.width(),sampler.height(),(region,text)->main.post(()->{
                        if(!closing && epoch==captureEpoch) translateOcr(region,text);
                    }))) nextRegion=(i+1)%regions.size();
                }
                interval=changed?250:Math.min(900,interval+100);
                status="จับภาพ "+width+"×"+height+" กรอบ "+regions.size()+" เฟรม "+frames+" อัปเดต "+changes+(latestText.isEmpty()?"":" OCR: "+latestText+(latestThai.isEmpty()?"":" ไทย: "+latestThai));
            }catch(RuntimeException e){
                status="อ่านภาพไม่สำเร็จ: "+e.getClass().getSimpleName();
                main.post(this::stopSelf);
            }
        }
    }
    private void resetContexts(){
        contexts=new DialogueContext[4];
        String names=getSharedPreferences("hansub",MODE_PRIVATE).getString("character_names","");
        for(int i=0;i<contexts.length;i++){contexts[i]=new DialogueContext(6);contexts[i].parseNames(names);}
    }
    private void setupTranslation(){
        android.content.SharedPreferences prefs=getSharedPreferences("hansub",MODE_PRIVATE);
        mode=ModelCatalog.normalizeMode(prefs.getString("translation_mode",ModelCatalog.FAST));
        endpoint=prefs.getString("proxy_url","");
        token=CredentialStore.read(this);
        resetContexts();
        glossary=th.hansub.live.translation.Glossaries.load(this);
        glossaryLocal=th.hansub.live.translation.Glossaries.applyLocally(this);
        translator=english?LocalTranslationEngine.english():new LocalTranslationEngine(mode);
        // The cloud backend is built for Chinese; English captions stay on the device.
        if(ModelCatalog.isCloud(mode) && !english)remote=new RemoteContextTranslator();
        translator.prepare((v,error)->{
            if(closing)return;
            translationReady=error==null;
            if(!translationReady){latestThai="เตรียมโมเดลแปลไม่สำเร็จ";return;}
            if(pendingText!=null){String text=pendingText;int region=pendingRegion;pendingText=null;translateOcr(region,text);}
        });
    }
    private void openSubtitles(){
        if(!android.provider.Settings.canDrawOverlays(this))return;
        subtitles=new SubtitleWindow(this,th.hansub.live.studio.OverlayTarget.SUBTITLE_OCR);
        if(!subtitles.open()){subtitles=null;return;}
        subtitles.show("","กำลังรอซับจีนในพื้นที่ที่เลือก");
    }
    /**
     * True when the floating subtitle covers a box being read. Then the Chinese line is not drawn in it:
     * OCR would read HanSub's own copy back and loop.
     */
    private boolean subtitleOverRegions(){
        th.hansub.live.tracking.Box b=subtitles==null?null:subtitles.bounds();
        if(b==null || sourceW<=0 || sourceH<=0)return false;
        List<CaptureRegion> list;
        synchronized(gate){list=new ArrayList<>(regions);}
        for(CaptureRegion r:list){
            th.hansub.live.tracking.Box rb=new th.hansub.live.tracking.Box(r.left*sourceW/1000,r.top*sourceH/1000,r.right*sourceW/1000,r.bottom*sourceH/1000);
            if(rb.intersects(b))return true;
        }
        return false;
    }
    /** Thai only: showing the Chinese line on screen could be read back by OCR and loop. */
    private void showThai(String thai){showLine("",thai);}
    private void showLine(String source,String thai){
        main.post(()->{if(!closing && subtitles!=null)subtitles.show(subtitleOverRegions()?"":source,thai);});
    }
    private void translateOcr(int region,String text){
        if(closing || text==null || text.trim().isEmpty() || region<0 || region>=4)return;
        if(text.length()>400)text=text.substring(0,400);
        latestText=text;
        latestThai="";
        if(!translationReady){pendingText=text;pendingRegion=region;return;}
        final String source=text;
        final SegmentCoordinator.Ticket ticket=segments.issue(true);
        final String lineKey=merger.continues(source) && lastLineKey!=null ? lastLineKey : "o"+(++transcriptSeq);
        lastLineKey=lineKey;
        DialogueContext context=contexts[region];
        List<String> history=context.previous();context.record(source);
        String input=glossaryLocal && !english ? glossary.apply(source) : source;
        translator.translate(input,(thai,error)->{
            if(!closing && segments.acceptLocal(ticket) && error==null && thai!=null){latestThai=thai;showLine(source,thai);
                th.hansub.live.Transcript.put(lineKey,source,thai,SystemClock.elapsedRealtime());
                th.hansub.live.data.History.record(this,"subtitle",source,thai);}
        });
        if(remote!=null && endpoint.startsWith("https://") && token!=null && !token.trim().isEmpty()){
            remote.translate(endpoint,token,mode,source,history,context.glossary(),(thai,error)->{
                if(!closing && thai!=null && segments.acceptCloud(ticket)){latestThai=thai;showLine(source,thai);
                    th.hansub.live.Transcript.put(lineKey,source,thai,SystemClock.elapsedRealtime());}
            });
        }
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(Build.VERSION.SDK_INT<34 && active && display!=null){int[] size=screenSize();resize(size[0],size[1]);}
        if(subtitles!=null)subtitles.requestLayout();
    }
    @Override public void onDestroy(){
        closing=true;active=false;segments.invalidate();captureEpoch++;
        if(placer!=null){placer.close();placer=null;}placing=false;
        if(subtitles!=null){subtitles.close();subtitles=null;}
        if(translator!=null){translator.close();translator=null;}
        if(remote!=null){remote.close();remote=null;}
        contexts=null;pendingText=null;latestThai="";token=null;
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
