package th.hansub.live.capture;

/** Coordinates in thousandths of captured content, independent of resolution. */
public final class CaptureRegion {
    public final int left,top,right,bottom;
    public CaptureRegion(int l,int t,int r,int b) {
        if(l<0 || t<0 || r>1000 || b>1000 || r-l<20 || b-t<20 || l>980 || t>980)
            throw new IllegalArgumentException("Invalid region");
        left=l;top=t;right=r;bottom=b;
    }
    public int[] pixels(int w,int h) {
        if(w<=0 || h<=0) throw new IllegalArgumentException("Invalid dimensions");
        int l=Math.min(w-1,(int)((long)left*w/1000));
        int t=Math.min(h-1,(int)((long)top*h/1000));
        int r=Math.max(l+1,(int)(((long)right*w+999)/1000));
        int b=Math.max(t+1,(int)(((long)bottom*h+999)/1000));
        return new int[]{l,t,Math.min(w,r),Math.min(h,b)};
    }
    public String encode(){return left+","+top+","+right+","+bottom;}
    public static CaptureRegion decode(String s) {
        String[] v=s.split(",",-1);
        if(v.length!=4) throw new IllegalArgumentException("Invalid region");
        return new CaptureRegion(Integer.parseInt(v[0]),Integer.parseInt(v[1]),
                Integer.parseInt(v[2]),Integer.parseInt(v[3]));
    }
}
