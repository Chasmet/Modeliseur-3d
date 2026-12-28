package com.chasmet.modeliseur3d.sf3d;

import java.util.Locale;

/** Orthographic front-view check, before duplication of vertices at UV seams.
 * This only verifies a silhouette. It does not evaluate depth, color or anatomy. */
public final class SgSilhouette {
    private static final int N=96, ACTIVE=N-4;
    private SgSilhouette(){}
    public static final class Mask {
        private final boolean[] bits;
        private final int count,l,r,t,b;
        // Same orthographic registration as evaluate. Positive y points up.
        boolean contains(float x,float y){
            int col=(int)Math.floor(N*.5f+x*ACTIVE),row=(int)Math.floor(N*.5f-y*ACTIVE);
            return col>=0&&col<N&&row>=0&&row<N&&bits[row*N+col];
        }
        private Mask(boolean[] bits,int count,int l,int r,int t,int b){
            this.bits=bits;this.count=count;this.l=l;this.r=r;this.t=t;this.b=b;
        }
    }
    public static final class Report {
        public final boolean measured;
        public final float iou,recall,precision,left,right,top,bottom;
        private Report(boolean measured,float iou,float recall,float precision,float[] outer){
            this.measured=measured;this.iou=iou;this.recall=recall;this.precision=precision;
            left=outer[0];right=outer[1];top=outer[2];bottom=outer[3];
        }
        /** Engineering thresholds for rejecting clearly missing visible parts. */
        public boolean rejected(){
            return measured && (iou<.46f || recall<.60f || precision<.55f ||
                Math.min(Math.min(left,right),Math.min(top,bottom))<.20f);
        }
        public String summary(){
            if(!measured)return "Silhouette non mesurable";
            return String.format(Locale.ROOT,"IoU %.3f, recall %.3f, precision %.3f, L/R/T/B %.3f %.3f %.3f %.3f",iou,recall,precision,left,right,top,bottom);
        }
    }
    private static boolean white(int p){return (p>>>16&255)>=245&&(p>>>8&255)>=245&&(p&255)>=245;}
    /** Use the unsharpened input. Return null if no reasonably reliable mask is available. */
    public static Mask prepare(int[] argb,int w,int h,SgInput.Bounds b){
        if(w<=0||h<=0||argb.length!=(long)w*h||b==null||b.width()<=0||b.height()<=0||
            b.left<0||b.top<0||b.right>w||b.bottom>h)throw new IllegalArgumentException("Invalid SG image");
        int clear=0,solid=0,edge=0,whiteEdge=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int p=argb[y*w+x],a=p>>>24;
            if(a<24)clear++;if(a>=224)solid++;
            if(x==0||x==w-1||y==0||y==h-1){edge++;if(white(p))whiteEdge++;}
        }
        int limit=Math.max(1,argb.length/100);
        boolean alpha=clear>=limit&&solid>=limit;
        if(!alpha && whiteEdge<.85f*edge)return null;
        float scale=(float)ACTIVE/Math.max(b.width(),b.height());
        int count=0,l=N,r=-1,t=N,d=-1;
        boolean[] bits=new boolean[N*N];
        for(int y=0;y<N;y++){
            int sy=(int)Math.floor((y+.5f-N*.5f)/scale+(b.top+b.bottom)*.5f);
            if(sy<b.top||sy>=b.bottom)continue;
            for(int x=0;x<N;x++){
                int sx=(int)Math.floor((x+.5f-N*.5f)/scale+(b.left+b.right)*.5f);
                if(sx<b.left||sx>=b.right)continue;
                int p=argb[sy*w+sx];
                if(alpha?(p>>>24)>=96:!white(p)){
                    bits[y*N+x]=true;count++;
                    l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);d=Math.max(d,y);
                }
            }
        }
        return count>=80&&r-l>=6&&d-t>=6?new Mask(bits,count,l,r,t,d):null;
    }
    private static int root(int[] parent,int x){
        while(x!=parent[x]){parent[x]=parent[parent[x]];x=parent[x];}return x;
    }
    private static void join(int[] parent,int[] size,int a,int b){
        a=root(parent,a);b=root(parent,b);if(a==b)return;
        if(size[a]<size[b]){int t=a;a=b;b=t;}parent[b]=a;size[a]+=size[b];
    }
    /** positions are in final GLB XYZ axes (Y up). Use unseamed, indexed triangles.
     * SgMeshQuality.check must already have validated finite coordinates and indices. */
    public static Report evaluate(float[] positions,int[] indices,Mask source,Runnable cancel){
        if(source==null)return new Report(false,0,0,0,new float[4]);
        int n=positions.length/3,main=-1;
        int[] parents=new int[n],size=new int[n];
        for(int i=0;i<n;i++){parents[i]=i;size[i]=1;}
        for(int i=0;i<indices.length;i+=3){
            if((i&4095)==0)cancel.run();
            join(parents,size,indices[i],indices[i+1]);join(parents,size,indices[i],indices[i+2]);
        }
        double[] areas=new double[n];
        for(int i=0;i<indices.length;i+=3){
            if((i&4095)==0)cancel.run();
            int a=indices[i]*3,b=indices[i+1]*3,c=indices[i+2]*3,k=root(parents,indices[i]);
            double ux=positions[b]-positions[a],uy=positions[b+1]-positions[a+1],uz=positions[b+2]-positions[a+2];
            double vx=positions[c]-positions[a],vy=positions[c+1]-positions[a+1],vz=positions[c+2]-positions[a+2];
            double x=uy*vz-uz*vy,y=uz*vx-ux*vz,z=ux*vy-uy*vx;
            areas[k]+=Math.sqrt(x*x+y*y+z*z);
            if(main<0||areas[k]>areas[main])main=k;
        }
        return evaluate(positions,indices,parents,main,areas,source,cancel);
    }
    /** Alternative entry point to reuse the existing union-find and areas in SgMeshQuality. */
    static Report evaluate(float[] v,int[] f,int[] parents,int main,double[] areas,Mask source,Runnable cancel){
        if(source==null)return new Report(false,0,0,0,new float[4]);
        if(main<0||!(areas[main]>0))return new Report(true,0,0,0,new float[4]);
        float minX=Float.POSITIVE_INFINITY,maxX=-minX,minY=minX,maxY=-minX;
        // Anchor to the whole meaningful model: centering on a headless torso alone can hide a missing head.
        for(int i=0;i<v.length;i+=3){
            if((i&4095)==0)cancel.run();
            if(areas[root(parents,i/3)]<.005*areas[main])continue;
            minX=Math.min(minX,v[i]);maxX=Math.max(maxX,v[i]);
            minY=Math.min(minY,v[i+1]);maxY=Math.max(maxY,v[i+1]);
        }
        float extent=Math.max(maxX-minX,maxY-minY);
        if(!(extent>0))return new Report(true,0,0,0,new float[4]);
        float scale=ACTIVE/extent,dx=N*.5f-(minX+maxX)*.5f*scale,dy=N*.5f+(minY+maxY)*.5f*scale;
        boolean[] raster=new boolean[N*N];
        for(int i=0;i<f.length;i+=3){
            if((i&4095)==0)cancel.run();
            if(root(parents,f[i])!=main)continue;
            int a=f[i]*3,b=f[i+1]*3,c=f[i+2]*3;
            triangle(raster,dx+scale*v[a],dy-scale*v[a+1],dx+scale*v[b],dy-scale*v[b+1],dx+scale*v[c],dy-scale*v[c+1]);
        }
        int matched=0,drawn=0;int[] covered=new int[4],possible=new int[4];
        int bw=Math.max(1,(source.r-source.l+1)/5),bh=Math.max(1,(source.b-source.t+1)/6);
        for(int y=0;y<N;y++)for(int x=0;x<N;x++){
            int i=y*N+x;boolean hit=raster[i];
            if(hit)drawn++;
            if(!source.bits[i])continue;
            if(hit)matched++;
            int col=x<source.l+bw?0:x>source.r-bw?1:-1;
            int row=y<source.t+bh?2:y>source.b-bh?3:-1;
            if(col>=0){possible[col]++;if(hit)covered[col]++;}
            if(row>=0){possible[row]++;if(hit)covered[row]++;}
        }
        float[] outer=new float[4];
        for(int k=0;k<4;k++)outer[k]=possible[k]>=Math.max(16,source.count/50)?(float)covered[k]/possible[k]:1f;
        return new Report(true,(float)matched/(drawn+source.count-matched),(float)matched/source.count,(float)matched/Math.max(1,drawn),outer);
    }
    private static void triangle(boolean[] bits,float ax,float ay,float bx,float by,float cx,float cy){
        float abx=bx-ax,aby=by-ay,bcx=cx-bx,bcy=cy-by,cax=ax-cx,cay=ay-cy;
        float s=abx*(cy-ay)-aby*(cx-ax);
        if(Math.abs(s)<1e-8f)return;
        float sign=s>0?1:-1;
        int l=Math.max(0,(int)Math.ceil(Math.min(ax,Math.min(bx,cx))-.5f));
        int r=Math.min(N-1,(int)Math.floor(Math.max(ax,Math.max(bx,cx))-.5f));
        int t=Math.max(0,(int)Math.ceil(Math.min(ay,Math.min(by,cy))-.5f));
        int b=Math.min(N-1,(int)Math.floor(Math.max(ay,Math.max(by,cy))-.5f));
        for(int y=t;y<=b;y++)for(int x=l;x<=r;x++){
            if(bits[y*N+x])continue;
            float px=x+.5f,py=y+.5f;
            if(sign*(abx*(py-ay)-aby*(px-ax))>=-1e-6f&&sign*(bcx*(py-by)-bcy*(px-bx))>=-1e-6f&&
                sign*(cax*(py-cy)-cay*(px-cx))>=-1e-6f)bits[y*N+x]=true;
        }
    }
}
