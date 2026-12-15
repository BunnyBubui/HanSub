package th.hansub.live.capture;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** Local named profiles, with independent portrait and landscape ROI sets. */
public final class CaptureProfiles {
    private final SharedPreferences prefs;
    public CaptureProfiles(Context context) {
        prefs=context.getSharedPreferences("hansub_capture",Context.MODE_PRIVATE);
    }
    public String selected(){return prefs.getString("selected","Default");}
    public void select(String profile){prefs.edit().putString("selected",profile).apply();}
    private String key(String name,boolean landscape){return "roi:"+name+":"+(landscape?"land":"port");}
    public List<CaptureRegion> load(String name,boolean landscape){
        List<CaptureRegion> out=new ArrayList<>();
        String raw=prefs.getString(key(name,landscape),"");
        for(String s:raw.split(";")){
            if(out.size()>=4) break;
            try{out.add(CaptureRegion.decode(s));}catch(IllegalArgumentException ignored){}
        }
        if(out.isEmpty()) out.add(new CaptureRegion(80,700,920,950));
        return out;
    }
    public void save(String name,boolean landscape,List<CaptureRegion> regions){
        if(regions.isEmpty() || regions.size()>4) throw new IllegalArgumentException("1-4 regions required");
        StringBuilder b=new StringBuilder();
        for(CaptureRegion r:regions){if(b.length()>0)b.append(';');b.append(r.encode());}
        prefs.edit().putString(key(name,landscape),b.toString()).apply();
    }
}
