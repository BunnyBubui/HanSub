package th.hansub.live.ocr;

import android.graphics.Bitmap;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.util.concurrent.Executor;

/** One in-flight crop; owns its bitmap until ML Kit completes. */
public final class ScreenOcr implements AutoCloseable {
    public interface Listener { void onText(int region, String text); }
    private final TextRecognizer recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
    private final Executor direct=Runnable::run;
    private boolean busy, closed;
    private int generation;
    private final TextConsensus[] consensus=new TextConsensus[4];
    public ScreenOcr(){this(false);}
    /** The Chinese recognizer also reads Latin script, so English captions use the same model. */
    public ScreenOcr(boolean english){for(int i=0;i<4;i++)consensus[i]=new TextConsensus(english);}
    public synchronized boolean offer(int region,int[] pixels,int w,int h,Listener listener){
        if(closed||busy||region<0||region>=4)return false;
        Bitmap bitmap=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
        int epoch=generation;
        busy=true;
        try{
            recognizer.process(InputImage.fromBitmap(bitmap,0))
                .addOnCompleteListener(direct, task -> {
                    try{
                        synchronized(this){
                            if(!closed && epoch==generation && task.isSuccessful()){
                                String text=consensus[region].accept(task.getResult().getText());
                                if(text!=null)listener.onText(region,text);
                            }
                        }
                    } finally {
                        bitmap.recycle();
                        synchronized(this){busy=false;if(closed)recognizer.close();}
                    }
                });
            return true;
        }catch(RuntimeException e){bitmap.recycle();busy=false;return false;}
    }
    public synchronized void reset(){generation++;for(TextConsensus c:consensus)c.reset();}
    @Override public synchronized void close(){if(closed)return;closed=true;reset();if(!busy)recognizer.close();}
}
