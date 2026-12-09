package th.hansub.live;

import android.os.Handler;
import th.hansub.live.translation.TranslationCache;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;

import javax.net.ssl.HttpsURLConnection;

/**
 * Optional user-configured HTTPS backend. API provider keys NEVER ship in the APK.
 * Dialogue is sent ONLY when a cloud mode is explicitly selected.
 */
public final class RemoteContextTranslator {
    public interface Callback {
        void completed(String thai, String error);
    }

    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private volatile boolean closed;
    private final TranslationCache<String> cache=new TranslationCache<>(96);
    private final Handler main=new Handler(Looper.getMainLooper());

    public void translate(String endpoint,String clientToken,String mode,String chinese,
                          List<String> history, Map<String,String> names, Callback callback) {
        if (endpoint==null || !endpoint.startsWith("https://") || clientToken==null ||
                clientToken.trim().isEmpty()) {
            main.post(()->callback.completed(null,"Cloud backend is not configured"));
            return;
        }
        if(closed) return;
        try {pool.execute(()->{
            if(closed) return;
            HttpsURLConnection connection=null;
            try {
                URL url=new URL(endpoint);
                if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo()!=null)
                    throw new IllegalArgumentException("Invalid HTTPS endpoint");
                // Build request and check the contextual cache before opening a socket.
                JSONObject body=new JSONObject();
                body.put("text",chinese);
                body.put("mode",mode);
                body.put("context",new JSONArray(history));
                body.put("glossary",new JSONObject(new java.util.TreeMap<>(names)));
                String key=endpoint+"\n"+body.toString();
                String cached=cache.get(key);
                if(cached!=null){main.post(()->{if(!closed) callback.completed(cached,null);});return;}
                connection=(HttpsURLConnection)url.openConnection();
                connection.setRequestMethod("POST");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(1800);
                connection.setReadTimeout(4200);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                connection.setRequestProperty("Accept","application/json");
                connection.setRequestProperty("Authorization","Bearer "+clientToken.trim());

                byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(payload.length);
                try(OutputStream output=connection.getOutputStream()) {output.write(payload);}
                int status=connection.getResponseCode();
                if(status!=200) throw new IllegalStateException("Proxy HTTP "+status);
                StringBuilder json=new StringBuilder();
                try(BufferedReader input=new BufferedReader(new InputStreamReader(
                        connection.getInputStream(),StandardCharsets.UTF_8))) {
                    String line;
                    while((line=input.readLine())!=null) {
                        json.append(line);
                        if (json.length()>8192) throw new IllegalStateException("Oversize response");
                    }
                }
                String thai=new JSONObject(json.toString()).optString("thai","").trim();
                if (!TranslationCache.validThai(thai)) throw new IllegalStateException("Invalid Thai output");
                if(!closed) cache.put(key,thai);
                main.post(()->{if(!closed) callback.completed(thai,null);});
            } catch(Exception failure) {
                // Do not expose backend keys or transcript in UI/logs.
                String reason=failure.getClass().getSimpleName();
                main.post(()->{if(!closed) callback.completed(null,reason);});
            } finally {
                if (connection!=null) connection.disconnect();
            }
        });} catch(RejectedExecutionException e) {if(!closed) main.post(()->callback.completed(null,"Cloud queue unavailable"));}
    }

    public void close() {closed=true;pool.shutdownNow();cache.clear();}
}
