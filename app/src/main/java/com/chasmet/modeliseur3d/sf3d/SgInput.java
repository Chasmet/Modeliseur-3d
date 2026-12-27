package com.chasmet.modeliseur3d.sf3d;

/** Foreground registration for the SG encoder. No face crop, no sharpening.
 * Respect real alpha; only infer a white background when the border is white. */
public final class SgInput {
    private SgInput(){}
    public static final class Bounds {
        public final int left,top,right,bottom;
        Bounds(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
        public int width(){return right-left;}
        public int height(){return bottom-top;}
        public float aspect(){return (float)height()/width();}
    }
    private static boolean white(int p){return ((p>>>16)&255)>=245&&((p>>>8)&255)>=245&&(p&255)>=245;}
    public static Bounds bounds(int[] argb,int w,int h){
        if(w<1||h<1||argb.length!=w*h)throw new IllegalArgumentException("Image SG invalide");
        int transparent=0,opaque=0,edge=0,whiteEdge=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int p=argb[y*w+x],a=p>>>24;
            if(a<24)transparent++;if(a>=224)opaque++;
            if(x==0||x==w-1||y==0||y==h-1){edge++;if(white(p))whiteEdge++;}
        }
        // Ignore the low-opacity IS-Net halo when isolating the subject.
        boolean alpha=transparent>=Math.max(1,argb.length/100)&&opaque>=Math.max(1,argb.length/100);
        boolean white=!alpha&&whiteEdge>=edge*.85f;
        if(!alpha&&!white){
            if(opaque==0)throw new IllegalArgumentException("Détourage SG vide.");
            return new Bounds(0,0,w,h);
        }
        int[] rows=new int[h],cols=new int[w];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int p=argb[y*w+x];if(alpha?(p>>>24)>=32:!white(p)){rows[y]++;cols[x]++;}
        }
        // Suppress isolated fringe pixels without clipping narrow limbs.
        int l=w,r=-1,t=h,b=-1;
        for(int x=0;x<w;x++)if(cols[x]>=Math.max(1,h/500)){l=Math.min(l,x);r=Math.max(r,x);}
        for(int y=0;y<h;y++)if(rows[y]>=Math.max(1,w/500)){t=Math.min(t,y);b=Math.max(b,y);}
        if(r<l||b<t)throw new IllegalArgumentException("Détourage SG vide.");
        // Restore a small margin around the actual contour.
        int margin=Math.max(1,Math.round(Math.max(r-l+1,b-t+1)*.008f));
        return new Bounds(Math.max(0,l-margin),Math.max(0,t-margin),Math.min(w,r+1+margin),Math.min(h,b+1+margin));
    }
}
