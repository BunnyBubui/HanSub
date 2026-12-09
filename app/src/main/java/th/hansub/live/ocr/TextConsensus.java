package th.hansub.live.ocr;

import java.text.Normalizer;

/** Two observations before emission; suppress near-identical repeat captions. */
public final class TextConsensus {
    private String pending="", emitted="";
    private int count;
    public String accept(String raw){
        String text=Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC).replaceAll("\\s+"," ").trim();
        if(text.length()>512)text=text.substring(0,512);
        if(!text.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)){
            pending="";count=0;return null;
        }
        if(text.equals(pending))count++;else{pending=text;count=1;}
        if(count<2||text.equals(emitted))return null;
        if(text.length()>=12 && emitted.length()>=12 && distance(text,emitted)<=1)return null;
        emitted=text;return text;
    }
    public void reset(){pending="";emitted="";count=0;}
    static int distance(String a,String b){
        int[] row=new int[b.length()+1];
        for(int j=0;j<row.length;j++)row[j]=j;
        for(int i=1;i<=a.length();i++){
            int prev=row[0];row[0]=i;
            for(int j=1;j<=b.length();j++){
                int old=row[j];
                row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),prev+(a.charAt(i-1)==b.charAt(j-1)?0:1));
                prev=old;
            }
        }
        return row[b.length()];
    }
}
