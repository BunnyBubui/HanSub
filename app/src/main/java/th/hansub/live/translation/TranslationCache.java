package th.hansub.live.translation;

import java.util.LinkedHashMap;
import java.util.Map;

/** Session-only LRU cache; caller supplies a key including the engine and context. */
public final class TranslationCache<K> {
    private final int capacity;
    private final LinkedHashMap<K,String> values = new LinkedHashMap<>(16,0.75f,true);
    public TranslationCache(int capacity) { this.capacity=Math.max(1,Math.min(256,capacity)); }
    public synchronized String get(K key) { return values.get(key); }
    public synchronized void put(K key,String value) {
        if(key==null || value==null || value.trim().isEmpty() || value.length()>2000) return;
        values.put(key,value);
        while(values.size()>capacity) values.remove(values.keySet().iterator().next());
    }
    public synchronized void clear() { values.clear(); }
    /** Conservative cloud quality gate, not a semantic accuracy score. */
    public static boolean validThai(String text) {
        if(text==null || text.trim().isEmpty() || text.length()>2000) return false;
        boolean thai=false;
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(c>='\u0e01' && c<='\u0e2e') thai=true;
            if(c<32 && c!='\n' && c!='\t' && c!='\r') return false;
        }
        return thai;
    }
}
