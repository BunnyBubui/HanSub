package th.hansub.live;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;


import java.util.ArrayList;
import th.hansub.live.core.SegmentCoordinator;
import th.hansub.live.translation.LocalTranslationEngine;
import th.hansub.live.overlay.SubtitleOverlay;
import th.hansub.live.security.CredentialStore;

/**
 * Source: microphone through the system recognizer. Does not capture other applications'
 * internal/protected audio. The recognizer itself may use network services in default mode.
 */
public class LiveTranslateService extends Service implements RecognitionListener {
    public static final String ACTION_START="th.hansub.live.START";
    public static final String ACTION_STOP="th.hansub.live.STOP";
    private static final String CHANNEL="hansub_live_mic";
    private static final int NOTIFICATION_ID=201;
    private final Handler main=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private LocalTranslationEngine local;
    private final SegmentCoordinator segments=new SegmentCoordinator();
    private String mode=ModelCatalog.FAST;
    private boolean running,modelsReady;
    private int retries;
    private long lastPartialAt;
    private String lastPartial="";
    private final DialogueContext dialogue=new DialogueContext(6);
    private RemoteContextTranslator contextual;
    private String remoteUrl="", clientToken="";
    private SubtitleOverlay subtitleOverlay;

    @Override public IBinder onBind(Intent intent) {return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent!=null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED
                || !Settings.canDrawOverlays(this)) {
            stopSelf();return START_NOT_STICKY;
        }
        try {
            NotificationManager manager=getSystemService(NotificationManager.class);
            if (manager!=null) manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL,"HanSub microphone",NotificationManager.IMPORTANCE_LOW));
            startForeground(NOTIFICATION_ID,notification());
        } catch (RuntimeException e) {
            stopSelf();return START_NOT_STICKY;
        }
        running=true;
        getSharedPreferences("hansub",MODE_PRIVATE).edit().putBoolean("running",true).apply();
        subtitleOverlay=new SubtitleOverlay(this);
        if (!subtitleOverlay.open()) {stopSelf();return START_NOT_STICKY;}
        mode=ModelCatalog.normalizeMode(
                getSharedPreferences("hansub",MODE_PRIVATE).getString("translation_mode",ModelCatalog.FAST));
        dialogue.parseNames(getSharedPreferences("hansub",MODE_PRIVATE).getString("character_names",""));
        remoteUrl=getSharedPreferences("hansub",MODE_PRIVATE).getString("proxy_url","");
        clientToken=CredentialStore.read(this);
        if (ModelCatalog.isCloud(mode)) contextual=new RemoteContextTranslator();
        caption("中文 → ไทย","กำลังเตรียมโมเดล…");
        prepareTranslation();
        return START_NOT_STICKY;
    }

    private Notification notification() {
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,LiveTranslateService.class)
                .setAction(ACTION_STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("HanSub Live • กำลังฟังเสียงจีน")
                .setContentText("ใช้ไมโครโฟน • แตะเพื่อเปิดแอป")
                .setContentIntent(open)
                .addAction(R.drawable.ic_notification,"หยุด",stop)
                .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).build();
    }

    private void prepareTranslation() {
        local=new LocalTranslationEngine(mode);
        local.prepare((unused,error)->{
            if(!running) return;
            if(error==null) readyForSpeech();
            else modelFailed(error instanceof Exception ? (Exception)error : new RuntimeException(error));
        });
    }

    private void modelFailed(Exception error) {
        if (!running) return;
        caption("MODEL ERROR","โมเดลแปลภาษาไม่พร้อม โปรดดาวน์โหลดใน Model Manager");
        main.postDelayed(this::stopSelf,4500);
    }

    private void readyForSpeech() {
        if (!running) return;
        modelsReady=true;
        caption("中文 → ไทย",ModelCatalog.PIVOT.equals(mode)
                ?"กำลังฟัง (โหมด Pivot)…":ModelCatalog.isCloud(mode)
                ?"กำลังฟัง (Cloud + ML Kit fallback)…":"กำลังฟัง (โหมด Fast)…");
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            failure("ไม่พบบริการรู้จำเสียงในอุปกรณ์");return;
        }
        try {
            String speech=getSharedPreferences("hansub",MODE_PRIVATE).getString(
                    "speech_mode",ModelCatalog.SPEECH_DEFAULT);
            if (ModelCatalog.isOfflineSpeech(speech)) {
                if (Build.VERSION.SDK_INT<31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                    failure("เครื่องนี้ไม่รองรับ On-device Speech โปรดเลือกโหมดปกติ");return;
                }
                recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            } else {
                recognizer=SpeechRecognizer.createSpeechRecognizer(this);
            }
            recognizer.setRecognitionListener(this);
            startListening();
        } catch (RuntimeException error) {
            failure("เปิดระบบเสียงไม่ได้: "+error.getClass().getSimpleName());
        }
    }

    private void failure(String message) {
        caption("SPEECH ERROR",message);
        main.postDelayed(this::stopSelf,5500);
    }

    private Intent recognizerIntent() {
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        return i;
    }

    private void startListening() {
        if (!running || !modelsReady || recognizer==null) return;
        try {recognizer.startListening(recognizerIntent());}
        catch (RuntimeException e) {restart(1400);}
    }

    private void restart(long delay) {
        if (running) main.postDelayed(this::startListening,delay);
    }

    private void speech(Bundle data,boolean finalResult) {
        if (!running || !modelsReady || data==null) return;
        ArrayList<String> guesses=data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (guesses==null || guesses.isEmpty()) return;
        String chinese=guesses.get(0).trim();
        if (chinese.isEmpty()) return;
        long now=SystemClock.elapsedRealtime();
        if (!finalResult) {
            if (chinese.equals(lastPartial) || now-lastPartialAt<750) return;
            lastPartial=chinese;
            lastPartialAt=now;
            translate(chinese,false,null);
        } else {
            // Always process final results, even when identical to the last partial.
            java.util.List<String> previous=dialogue.previous();
            dialogue.record(chinese);
            translate(chinese,true,previous);
        }
    }

    private void translate(String chinese,boolean finalResult,java.util.List<String> previous) {
        if (!running) return;
        final SegmentCoordinator.Ticket ticket=segments.issue(finalResult);
        final long startedAt=SystemClock.elapsedRealtime();
        // Keep the last readable caption until the next translation arrives.
        if (finalResult && ModelCatalog.isCloud(mode) && contextual!=null
                && remoteUrl.startsWith("https://") && !clientToken.trim().isEmpty()) {
            // Optimistic fast caption while the contextual model works online.
            translateOffline(ticket,chinese,startedAt,true,ModelCatalog.FAST);
            contextual.translate(remoteUrl,clientToken,mode,chinese,previous,dialogue.glossary(),
                (thai,error)->{
                    if (!running || !segments.isCurrent(ticket)) return;
                    if (thai!=null && !thai.trim().isEmpty() && segments.acceptCloud(ticket)) {
                        display(ticket,chinese,thai,mode,startedAt,true);
                    }
                    // On failure keep the already displayed ML Kit subtitle.
                });
            return;
        }
        String localMode=ModelCatalog.PIVOT.equals(mode)?ModelCatalog.PIVOT:ModelCatalog.FAST;
        translateOffline(ticket,chinese,startedAt,finalResult,localMode);
    }

    private void translateOffline(SegmentCoordinator.Ticket ticket,String chinese,long startedAt,
                                  boolean finalResult,String localMode) {
        if(!running || !segments.isCurrent(ticket) || local==null) return;
        local.translate(chinese,(thai,error)->{
            if(!running || !segments.acceptLocal(ticket)) return;
            if(error==null && thai!=null) display(ticket,chinese,thai,localMode,startedAt,finalResult);
            else translationFailed(ticket,chinese);
        });
    }

    private void display(SegmentCoordinator.Ticket ticket,String chinese,String thai,String effectiveMode,
                         long startedAt,boolean finalResult) {
        if(!running || !segments.isCurrent(ticket)) return;
        caption(chinese,thai);
        if(finalResult) TranslationStats.record(this,effectiveMode,SystemClock.elapsedRealtime()-startedAt);
    }

    private void translationFailed(SegmentCoordinator.Ticket ticket,String chinese) {
        if(running && segments.acceptLocal(ticket)) caption(chinese,"แปลไม่สำเร็จ โปรดลองใหม่");
    }

    @Override public void onReadyForSpeech(Bundle data) {retries=0;}
    @Override public void onBeginningOfSpeech() {retries=0;}
    @Override public void onRmsChanged(float rms) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onPartialResults(Bundle b) {speech(b,false);}
    @Override public void onResults(Bundle b) {
        speech(b,true);
        lastPartial="";
        retries=0;
        restart(330);
    }
    @Override public void onError(int code) {
        if (!running) return;
        lastPartial="";
        segments.abandonPartial();
        if (code==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            failure("ไม่มีสิทธิ์ไมโครโฟน");return;
        }
        if (Build.VERSION.SDK_INT>=31 &&
                (code==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                    || code==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
            failure("บริการเสียงไม่มีโมเดลภาษาจีน โปรดดาวน์โหลดชุด Speech หรือเปลี่ยนโหมด");
            return;
        }
        if (code==SpeechRecognizer.ERROR_NETWORK || code==SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
            caption("NETWORK","บริการรู้จำเสียงเชื่อมต่อไม่ได้ กำลังลองใหม่…");
        }
        retries=Math.min(retries+1,6);
        restart(code==SpeechRecognizer.ERROR_NO_MATCH ||
                code==SpeechRecognizer.ERROR_SPEECH_TIMEOUT?900:Math.min(850L*retries,5000));
    }
    @Override public void onEvent(int eventType,Bundle data) {}

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if(subtitleOverlay!=null) subtitleOverlay.onConfigurationChanged(config);
    }

    private void caption(String chinese,String thai) {
        main.post(()->{if(running && subtitleOverlay!=null) subtitleOverlay.show(chinese,thai);});
    }

    @Override public void onDestroy() {
        running=false;
        modelsReady=false;
        segments.invalidate();
        getSharedPreferences("hansub",MODE_PRIVATE).edit().putBoolean("running",false).apply();
        main.removeCallbacksAndMessages(null);
        if (recognizer!=null) {recognizer.cancel();recognizer.destroy();recognizer=null;}
        if(local!=null){local.close();local=null;}
        if (contextual!=null) {contextual.close();contextual=null;}
        if(subtitleOverlay!=null){subtitleOverlay.close();subtitleOverlay=null;}
        super.onDestroy();
    }
}
