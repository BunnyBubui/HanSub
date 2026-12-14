import th.hansub.live.geometry.*;
import th.hansub.live.motion.*;
import th.hansub.live.tracking.Box;
import java.util.*;
public class GeoMicroBench { static long sink;
  static double[] run(Runnable r, int n){ double[] t=new double[n]; for(int i=0;i<n;i++){long s=System.nanoTime(); r.run(); t[i]=(System.nanoTime()-s)/1000.0;} Arrays.sort(t); return new double[]{t[n/2], t[(int)(n*0.95)]}; }
  public static void main(String[] a){
    ViewportMetrics m=ViewportMetrics.fullScreen(2400,1080,90,0,126,0,2.75f,0);
    Box safe=SafeBoundsResolver.resolve(m,m.dp(8));
    OverlayGeometry g=new OverlayGeometry(7,0.5f,0.92f,0.8f,0f,8,true);
    List<Box> occ=new ArrayList<>(); for(int i=0;i<20;i++) occ.add(new Box(200+i*90,100+i*40,500+i*90,160+i*40));
    BubbleChoreography.Key[][] k=new BubbleChoreography.Key[4][4];
    for(int p=0;p<4;p++)for(int b=0;b<4;b++)k[p][b]=new BubbleChoreography.Key(0.2f+b*0.2f,0.3f+p*0.1f,0.2f,0.2f,1f,b,b%4);
    BubbleChoreography c=new BubbleChoreography(k,null); BubbleChoreography.Frame f=new BubbleChoreography.Frame();
    Runnable place=()->{for(int i=0;i<1000;i++)sink+=OverlayLayoutResolver.place(g,safe,200,300,80).left;};
    Runnable callout=()->{for(int i=0;i<1000;i++)sink+=OverlayLayoutResolver.callout(occ.get(i%20),420,90,safe,occ,true,8).top;};
    Runnable frame=()->{for(int i=0;i<1000;i++)for(int b=0;b<4;b++)sink+=(long)c.at(b,1.4f,i*0.016,1f,f).x;};
    for(int w=0;w<200;w++){place.run();callout.run();frame.run();}
    double[] p=run(place,500),co=run(callout,500),fr=run(frame,500);
    System.out.printf("place x1000: p50 %.1f us p95 %.1f us%ncallout(20 occupied) x1000: p50 %.1f us p95 %.1f us%nbubble frame(4) x1000: p50 %.1f us p95 %.1f us%n",p[0],p[1],co[0],co[1],fr[0],fr[1]);
    System.out.println(sink+" "+System.getProperty("java.version")+" "+Runtime.getRuntime().availableProcessors()+" cpu");
  }
}
