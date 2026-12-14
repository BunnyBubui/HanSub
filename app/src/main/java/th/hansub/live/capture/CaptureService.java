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
    /** Opens or closes the floating subtitle history. */
    public static final String HISTORY="th.hansub.live.capture.HISTORY";
    /** Stops capture and cancels lines still waiting for translation (plain STOP lets them finish first). */
    public static final String STOP_ALL="th.hansub.live.capture.STOP_ALL";
    /** True while capture has stopped but waiting lines are still being translated. */
    public static volatile boolean finishing;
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
    private DialogueContext[] contexts;
    private LocalTranslationEngine translator;
    private RemoteContextTranslator remote;
    private String mode,endpoint,token;
    private boolean translationReady;
    /** True while the user draws the box on screen: frames are skipped so the box is never read. */
    private volatile boolean placing;
    /** Captions that grow a few characters at a time update one line instead of adding new ones. */
    private th.hansub.live.translation.Glossary glossary=th.hansub.live.translation.Glossary.EMPTY;
    private boolean glossaryLocal;
    private RoiPlacer placer;
    /** Every confirmed line and its translation job; see {@link th.hansub.live.subtitle.SubtitleSession}. */
    private th.hansub.live.subtitle.SubtitleSession session;
    private th.hansub.live.subtitle.HistoryOverlay historyOverlay;
    private final java.util.Map<Long,List<String>> contextFor=new java.util.HashMap<>();
    private final java.util.Set<Long> recorded=new java.util.HashSet<>(),cloudAsked=new java.util.HashSet<>();
    private boolean stopping;
    private long stopAt;
    private final Runnable translatingNote=this::renderLive;
    private final Runnable drainCheck=this::checkDrain;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener historyPrefs=(p,key)->{
        if(key!=null && key.startsWith("subhist_"))applyHistorySettings();
    };

    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){status="ระบบหยุดการแชร์หน้าจอแล้ว";stopSelf();}
        @Override public void onCapturedContentResize(int w,int h){
            if(!closing && display!=null && w>0 && h>0) resize(w,h);
        }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null || STOP_ALL.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(STOP.equals(intent.getAction())){
            // Capture stops now; lines OCR already confirmed finish translating unless catching up is off.
            if(active && session!=null && session.settings.catchUp && session.remaining()>0)beginDrain();
            else stopSelf();
            return START_NOT_STICKY;
        }
        if(HISTORY.equals(intent.getAction())){
            if(historyOverlay!=null)historyOverlay.toggle();
            else startActivity(new Intent(this,th.hansub.live.subtitle.SubtitleHistoryActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return START_NOT_STICKY;
        }
        if(PLACE.equals(intent.getAction())){if(active)openPlacer();return START_NOT_STICKY;}
        if(EDIT_SUBTITLE.equals(intent.getAction())){if(active && subtitles!=null)subtitles.startEdit();return START_NOT_STICKY;}
        if(active)return START_NOT_STICKY;
        if(!START.equals(intent.getAction())){if(!stopping)stopSelf();return START_NOT_STICKY;}
        if(stopping)abandonDrain();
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
        startedWall=System.currentTimeMillis();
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
            openSession();
            setupTranslation();
            configure(size[0],size[1],true);
            active=true;
            th.hansub.live.Transcript.begin(SystemClock.elapsedRealtime());
            status="กำลังจับภาพ "+width+"×"+height;
            if(intent.getBooleanExtra(EXTRA_PLACE_ON_SCREEN,false))openPlacer();
        }catch(RuntimeException e){status="เปิดจับภาพไม่ได้: "+e.getClass().getSimpleName();stopSelf();}
        return START_NOT_STICKY;
    }
    private long startedWall;
    private int drainTotal;
    private boolean alertPending;
    /** What the notification says right now, from the session; never any subtitle text. */
    private th.hansub.live.subtitle.AlertText.State alertState(){
        th.hansub.live.subtitle.AlertText.State st=new th.hansub.live.subtitle.AlertText.State();
        st.draining=stopping;st.drainTotal=drainTotal;
        st.loading=active && !translationReady;
        synchronized(gate){st.noRegion=regions.isEmpty();}
        if(session!=null){
            st.waiting=session.remaining();
            th.hansub.live.subtitle.SubtitleSession.Metrics m=session.metrics();
            st.late=m.late;st.skipped=m.skipped;st.failed=m.failed;st.translated=m.translated;
        }
        return st;
    }
    /**
     * The ongoing notification, also the "live alert" on phones that promote it to the status bar: one clear title,
     * one line of numbers, a short chip text, the time running, and three actions. Text comes from {@link th.hansub.live.subtitle.AlertText}.
     */
    private Notification notification(){
        th.hansub.live.subtitle.AlertText.State st=alertState();
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,CaptureService.class).setAction(STOP),flags);
        PendingIntent all=PendingIntent.getService(this,5,new Intent(this,CaptureService.class).setAction(STOP_ALL),flags);
        PendingIntent history=PendingIntent.getActivity(this,6,new Intent(this,th.hansub.live.subtitle.SubtitleHistoryActivity.class),flags);
        PendingIntent place=PendingIntent.getService(this,3,new Intent(this,CaptureService.class).setAction(PLACE),flags);
        PendingIntent edit=PendingIntent.getService(this,4,new Intent(this,CaptureService.class).setAction(EDIT_SUBTITLE),flags);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(th.hansub.live.subtitle.AlertText.title(st)).setContentText(th.hansub.live.subtitle.AlertText.text(st))
            .setStyle(new Notification.BigTextStyle().bigText(th.hansub.live.subtitle.AlertText.text(st)+"\n"+th.hansub.live.subtitle.AlertText.detail(st)))
            .setContentIntent(history).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .setColor(0xff1f7a68);
        if(!st.draining)b.setWhen(startedWall>0?startedWall:System.currentTimeMillis()).setShowWhen(true).setUsesChronometer(true);
        int[] progress=th.hansub.live.subtitle.AlertText.progress(st);
        if(progress!=null)b.setProgress(progress[0],progress[1],false);
        if(st.draining){
            b.addAction(R.drawable.ic_notification,"ประวัติ",history).addAction(R.drawable.ic_notification,"หยุดทั้งหมด",all);
        }else{
            b.addAction(R.drawable.ic_notification,"ปรับกรอบ",place).addAction(R.drawable.ic_notification,"ปรับซับ",edit).addAction(R.drawable.ic_notification,"หยุด",stop);
        }
        // Android 16 "live updates" (shown as a live alert chip on ColorOS): ignored by older versions.
        android.os.Bundle extras=new android.os.Bundle();
        extras.putBoolean("android.requestPromotedOngoing",true);
        extras.putString("android.shortCriticalText",th.hansub.live.subtitle.AlertText.chip(st));
        b.addExtras(extras);
        return b.build();
    }
    /** Refreshes the notification at most once a second while numbers change. */
    private void scheduleAlert(){
        if(alertPending || closing)return;
        alertPending=true;
        main.postDelayed(()->{
            alertPending=false;
            if(closing)return;
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm==null)return;
            try{nm.notify(ID,notification());}catch(RuntimeException ignored){}
        },1000);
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
        captureEpoch++;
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
        if(session!=null)session.setPaused(true);
        translator.prepare((v,error)->main.post(()->{
            if(closing)return;
            translationReady=error==null;
            if(!translationReady){latestThai="เตรียมโมเดลแปลไม่สำเร็จ";if(subtitles!=null)subtitles.show("","เตรียมโมเดลแปลไม่สำเร็จ");return;}
            // Lines seen while the model was loading waited in the queue instead of only the last one being kept.
            if(session!=null)session.setPaused(false);
        }));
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
    /**
     * A line OCR confirmed. It becomes an event at once (so it can't be lost to a newer frame) and joins the
     * translation queue; see {@link th.hansub.live.subtitle.SubtitleSession} for ordering and limits.
     */
    private void translateOcr(int region,String text){
        if(closing || stopping || session==null || text==null || text.trim().isEmpty() || region<0 || region>=4)return;
        if(text.length()>400)text=text.substring(0,400);
        latestText=text;
        th.hansub.live.subtitle.SubtitleEvent e=session.observe(region,text);
        if(e==null || contexts==null)return;
        DialogueContext context=contexts[region];
        if(e.revision()==0){contextFor.put(e.id,context.previous());context.record(text);}
    }
    /** Runs one queued job on the translator chosen for this session; the answer goes back by event id. */
    private void runTranslation(th.hansub.live.subtitle.SubtitleSession.Job job){
        final th.hansub.live.subtitle.SubtitleSession s=session;
        if(s==null)return;
        if(translator==null){main.post(()->s.complete(job,null,new IllegalStateException("closed")));return;}
        String input=glossaryLocal && !english ? glossary.apply(job.source) : job.source;
        // Long lines go sentence by sentence, so a caption that grows only translates its new sentence.
        th.hansub.live.translation.SentenceChain.translate(translator,input,(thai,error)->main.post(()->{if(!s.closed())s.complete(job,thai,error);}));
        th.hansub.live.subtitle.SubtitleEvent e=s.find(job.eventId);
        // The cloud is asked once per line (not per retry), when the person set it up; its answer replaces the local one.
        if(e!=null && remote!=null && endpoint.startsWith("https://") && token!=null && !token.trim().isEmpty() && cloudAsked.add(job.eventId*31+job.revision)){
            List<String> history=contextFor.get(job.eventId);
            remote.translate(endpoint,token,mode,job.source,history==null?new ArrayList<>():history,contexts[e.region].glossary(),(thai,error)->main.post(()->{
                if(thai!=null && !s.closed())s.improve(job.eventId,job.revision,thai);
            }));
        }
    }
    private void openSession(){
        th.hansub.live.subtitle.SubtitleSession.Host host=new th.hansub.live.subtitle.SubtitleSession.Host(){
            @Override public long now(){return SystemClock.elapsedRealtime();}
            @Override public void translate(th.hansub.live.subtitle.SubtitleSession.Job job){runTranslation(job);}
            @Override public void postDelayed(Runnable r,long ms){main.postDelayed(r,ms);}
            @Override public boolean transientError(Throwable error){return !(error instanceof IllegalStateException);}
        };
        session=new th.hansub.live.subtitle.SubtitleSession(host,th.hansub.live.subtitle.HistoryPrefs.settings(this));
        session.addListener(new th.hansub.live.subtitle.SubtitleSession.Listener(){
            @Override public void changed(th.hansub.live.subtitle.SubtitleEvent e){onEventChanged(e);}
            @Override public void cleared(){contextFor.clear();renderLive();}
            @Override public void live(th.hansub.live.subtitle.SubtitleEvent current){onLive(current);}
        });
        contextFor.clear();recorded.clear();cloudAsked.clear();
        th.hansub.live.subtitle.HistoryHub.begin(session);
        th.hansub.live.subtitle.HistoryPrefs.prefs(this).registerOnSharedPreferenceChangeListener(historyPrefs);
        if(subtitles!=null){
            historyOverlay=new th.hansub.live.subtitle.HistoryOverlay(this,()->subtitles==null?null:subtitles.safeArea(),this::overCapture);
            historyOverlay.setChipVisible(chipWanted());
            subtitles.onPlaced(b->{if(historyOverlay!=null)historyOverlay.follow(subtitles.bounds());});
            if(th.hansub.live.subtitle.HistoryPrefs.keep(this) && th.hansub.live.subtitle.HistoryPrefs.view(this)==th.hansub.live.subtitle.HistoryPrefs.VIEW_PANEL)
                main.post(()->{if(historyOverlay!=null)historyOverlay.openPanel();});
        }
    }
    /** The floating clock button only appears when the person chose the history panel; otherwise it would sit over other apps. */
    private boolean chipWanted(){
        return th.hansub.live.subtitle.HistoryPrefs.keep(this) && th.hansub.live.subtitle.HistoryPrefs.view(this)==th.hansub.live.subtitle.HistoryPrefs.VIEW_PANEL;
    }
    /** Settings changed in the Studio while running: apply to the queue, the clock button and the subtitle. */
    private void applyHistorySettings(){
        if(session==null)return;
        th.hansub.live.subtitle.SubtitleSession.Settings next=th.hansub.live.subtitle.HistoryPrefs.settings(this);
        session.settings.keepHistory=next.keepHistory;session.settings.catchUp=next.catchUp;
        session.settings.historyCap=next.historyCap;session.settings.minKeep=next.minKeep;
        if(historyOverlay!=null){
            historyOverlay.setChipVisible(chipWanted() && !stopping);
            if(!next.keepHistory)historyOverlay.closePanel();
            else if(th.hansub.live.subtitle.HistoryPrefs.view(this)==th.hansub.live.subtitle.HistoryPrefs.VIEW_PANEL)historyOverlay.openPanel();
        }
        renderLive();
    }
    private void onEventChanged(th.hansub.live.subtitle.SubtitleEvent e){
        if(e.status().terminal())contextFor.remove(e.id);
        if(e.status()==th.hansub.live.subtitle.SubtitleEvent.Status.TRANSLATED && !e.fragment()){
            // Export and saved history get every translated line, late ones included, once (a cloud answer replaces the text).
            th.hansub.live.Transcript.put("o"+e.id,e.source(),e.translated(),SystemClock.elapsedRealtime());
            if(recorded.add(e.id))th.hansub.live.data.History.record(this,"subtitle",e.source(),e.translated());
            if(e.late())renderLive();
        }else if(e.fragment() && e.status()==th.hansub.live.subtitle.SubtitleEvent.Status.TRANSLATED)renderLive();
        scheduleAlert();
    }
    private void onLive(th.hansub.live.subtitle.SubtitleEvent current){
        main.removeCallbacks(translatingNote);
        if(current==null)return;
        if(current.status()==th.hansub.live.subtitle.SubtitleEvent.Status.TRANSLATED){latestThai=current.translated();renderLive();}
        // A short grace period, so a fast translation does not flash "translating" first.
        else main.postDelayed(translatingNote,600);
    }
    /**
     * Draws the live subtitle from the session: the newest line with its own translation, or a quiet
     * "translating" note for it; never an older line's translation passed off as the new one.
     */
    private void renderLive(){
        if(closing || subtitles==null || session==null)return;
        th.hansub.live.subtitle.SubtitleEvent c=session.current();
        if(c==null)return;
        List<String> earlier=new ArrayList<>();
        if(th.hansub.live.subtitle.HistoryPrefs.keep(this) && th.hansub.live.subtitle.HistoryPrefs.view(this)==th.hansub.live.subtitle.HistoryPrefs.VIEW_PREVIOUS){
            for(th.hansub.live.subtitle.SubtitleEvent p:session.previous(th.hansub.live.subtitle.HistoryPrefs.previous(this)))earlier.add(p.translated());
        }
        boolean done=c.status()==th.hansub.live.subtitle.SubtitleEvent.Status.TRANSLATED;
        // While the new line is still translating, the last finished line stays readable above it, smaller and
        // separated, so it is clearly the previous line and not the translation of the new one.
        if(!done && earlier.isEmpty())for(th.hansub.live.subtitle.SubtitleEvent p:session.previous(1))earlier.add(p.translated());
        String thai=done?c.translated():c.status()==th.hansub.live.subtitle.SubtitleEvent.Status.FAILED?"แปลไม่สำเร็จ":"กำลังแปล…";
        subtitles.show(subtitleOverRegions()?"":c.source(),thai,!done,earlier);
    }
    private boolean overCapture(th.hansub.live.tracking.Box b){
        if(b==null || sourceW<=0 || sourceH<=0)return false;
        List<CaptureRegion> list;
        synchronized(gate){list=new ArrayList<>(regions);}
        for(CaptureRegion r:list){
            th.hansub.live.tracking.Box rb=new th.hansub.live.tracking.Box(r.left*sourceW/1000,r.top*sourceH/1000,r.right*sourceW/1000,r.bottom*sourceH/1000);
            if(rb.intersects(b))return true;
        }
        return false;
    }
    // ---- stopping ---------------------------------------------------------------------------------------------
    /** Stops capture and OCR now; keeps the translator until the waiting lines are done (at most 45 s). */
    private void beginDrain(){
        stopping=true;finishing=true;stopAt=SystemClock.elapsedRealtime();drainTotal=session==null?0:session.remaining();
        session.stopCapture();
        releaseCapture();
        active=false;
        if(historyOverlay!=null)historyOverlay.setChipVisible(false);
        status="หยุดจับภาพแล้ว กำลังแปลรายการที่เหลือ";
        refreshDrainNotification();
        main.postDelayed(drainCheck,500);
    }
    private void checkDrain(){
        if(!stopping)return;
        if(session==null || session.remaining()==0 || SystemClock.elapsedRealtime()-stopAt>45_000){stopSelf();return;}
        main.postDelayed(drainCheck,500);
    }
    private void refreshDrainNotification(){
        if(!stopping || session==null)return;
        scheduleAlert();
    }
    /** A new capture starts while the last one was still finishing: cancel the leftovers and start clean. */
    private void abandonDrain(){
        main.removeCallbacks(drainCheck);
        stopping=false;finishing=false;
        closeSession(false);
        if(translator!=null){translator.close();translator=null;}
        if(remote!=null){remote.close();remote=null;}
        if(subtitles!=null){subtitles.close();subtitles=null;}
        closing=false;
    }
    private void closeSession(boolean ending){
        main.removeCallbacks(translatingNote);
        th.hansub.live.subtitle.HistoryPrefs.prefs(this).unregisterOnSharedPreferenceChangeListener(historyPrefs);
        if(historyOverlay!=null){historyOverlay.close();historyOverlay=null;}
        if(session!=null){
            session.close();
            th.hansub.live.subtitle.HistoryHub.end(session,ending && th.hansub.live.subtitle.HistoryPrefs.keep(this) && th.hansub.live.subtitle.HistoryPrefs.afterStop(this));
            session=null;
        }
        contextFor.clear();cloudAsked.clear();
    }
    /** Releases the screen capture, OCR and region boxes (not the translator or the subtitle window). */
    private void releaseCapture(){
        captureEpoch++;
        if(placer!=null){placer.close();placer=null;}placing=false;
        if(ocr!=null){ocr.close();ocr=null;}
        synchronized(gate){
            if(display!=null){display.release();display=null;}
            if(reader!=null){reader.setOnImageAvailableListener(null,null);reader.close();reader=null;}
            for(FrameSampler s:samplers)s.clear();samplers.clear();regions.clear();
        }
        if(projection!=null){projection.unregisterCallback(callback);projection.stop();projection=null;}
        if(thread!=null){thread.quitSafely();thread=null;worker=null;}
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(Build.VERSION.SDK_INT<34 && active && display!=null){int[] size=screenSize();resize(size[0],size[1]);}
        if(subtitles!=null)subtitles.requestLayout();
    }
    @Override public void onDestroy(){
        closing=true;active=false;captureEpoch++;
        stopping=false;finishing=false;main.removeCallbacks(drainCheck);
        closeSession(true);
        if(placer!=null){placer.close();placer=null;}placing=false;
        if(subtitles!=null){subtitles.close();subtitles=null;}
        if(translator!=null){translator.close();translator=null;}
        if(remote!=null){remote.close();remote=null;}
        contexts=null;latestThai="";token=null;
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
