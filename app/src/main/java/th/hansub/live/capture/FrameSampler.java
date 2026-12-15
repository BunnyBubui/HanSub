package th.hansub.live.capture;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Reads RGBA planes by their declared strides, never assuming padded rows exist. */
public final class FrameSampler {
    private int[] pixels=new int[0];
    private long previousHash;
    private boolean first=true;
    private long lastCopied;
    private int width,height;
    public boolean sample(ByteBuffer bytes,int rowStride,int pixelStride,int[] rect,long now) {
        if(pixelStride<4 || rowStride<=0) throw new IllegalArgumentException("Unsupported pixel layout");
        int w=rect[2]-rect[0],h=rect[3]-rect[1];
        if(w<=0 || h<=0 || rect[0]<0 || rect[1]<0) throw new IllegalArgumentException("Invalid crop");
        long hash=0xcbf29ce484222325L;
        for(int y=0;y<8;y++) for(int x=0;x<16;x++){
            int px=rect[0]+(int)((long)x*w/16),py=rect[1]+(int)((long)y*h/8);
            int i=index(bytes,rowStride,pixelStride,px,py);
            // coarse RGB buckets tolerate small visual noise
            int rgb=((bytes.get(i)&255)>>3)<<10 | ((bytes.get(i+1)&255)>>3)<<5 | ((bytes.get(i+2)&255)>>3);
            hash=(hash^rgb)*0x100000001b3L;
        }
        if(!first && hash==previousHash && width==w && height==h && now-lastCopied<1500) return false;
        int size=Math.multiplyExact(w,h);
        if(pixels.length!=size){Arrays.fill(pixels,0);pixels=new int[size];}
        for(int y=0;y<h;y++) for(int x=0;x<w;x++){
            int i=index(bytes,rowStride,pixelStride,rect[0]+x,rect[1]+y);
            pixels[y*w+x]=0xff000000 | ((bytes.get(i)&255)<<16) | ((bytes.get(i+1)&255)<<8) | (bytes.get(i+2)&255);
        }
        previousHash=hash;first=false;lastCopied=now;width=w;height=h;
        return true;
    }
    private static int index(ByteBuffer b,int row,int stride,int x,int y) {
        long i=(long)b.position()+(long)y*row+(long)x*stride;
        if(i<0 || i+2>=b.limit())throw new IllegalArgumentException("Crop exceeds image plane");
        return (int)i;
    }
    public int width(){return width;}
    public int height(){return height;}
    /** Borrowed buffer; consume synchronously and do not retain it. */
    public int[] pixels(){return pixels;}
    public void clear(){Arrays.fill(pixels,0);pixels=new int[0];first=true;lastCopied=0;width=height=0;}
}
