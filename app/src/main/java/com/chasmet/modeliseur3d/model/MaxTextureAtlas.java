package com.chasmet.modeliseur3d.model;

import java.util.Arrays;
import java.util.concurrent.CancellationException;

/**
 * SF3D has a continuous 3D colour field. Bake it on the actual triangle, even
 * behind a leg or between fingers, instead of reading the closest surface of
 * a depth map. Chart assignment uses the triangle plane, not a smooth normal.
 */
final class MaxTextureAtlas {
    static final class Capacity extends IllegalStateException { private static final long serialVersionUID=1; }
    interface Shader { int color(float x,float y,float z,float nz); }
    interface Detail { boolean project(float x,float y,float z,float[] uv); }
    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }

    // Test the three oriented half planes of A. Touching along an edge is OK.
    private static boolean separated(float[] uv,int a,int b){
        double ax=uv[a],ay=uv[a+1];
        boolean positive=((double)uv[a+2]-ax)*(uv[a+5]-ay)>((double)uv[a+3]-ay)*(uv[a+4]-ax);
        for(int i=0;i<6;i+=2){
            int k=a+i,j=a+(i+2)%6;
            double x=uv[k],y=uv[k+1],dx=uv[j]-x,dy=uv[j+1]-y;
            if(!positive){dx=-dx;dy=-dy;}
            if(dx*(uv[b+1]-y)<=dy*(uv[b]-x)
                    &&dx*(uv[b+3]-y)<=dy*(uv[b+2]-x)
                    &&dx*(uv[b+5]-y)<=dy*(uv[b+4]-x))return true;
        }
        return false;
    }
    static boolean overlap(float[] uv,int a,int b){
        return !separated(uv,a,b)&&!separated(uv,b,a);
    }

    /** Spatial bins for the current chart only. Bound the scratch space even on malformed meshes. */
    private static final class Bins {
        static final int SIDE=64;
        final int[] heads=new int[SIDE*SIDE];
        int[] next=new int[4096],face=new int[4096];
        int size;
        void reset(){Arrays.fill(heads,-1);size=0;}
        boolean claim(float[] uv,int t,int columns,int chart){
            int x0=SIDE-1,y0=SIDE-1,x1=0,y1=0;
            for(int j=t;j<t+6;j+=2){
                int x=(int)((uv[j]*columns-chart%columns)*SIDE);
                int y=(int)((uv[j+1]*2-chart/columns)*SIDE);
                x0=Math.min(x,x0);x1=Math.max(x,x1);y0=Math.min(y,y0);y1=Math.max(y,y1);
            }
            int need=size+(x1-x0+1)*(y1-y0+1);
            if(need>1048576)return false;
            for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)
                for(int l=heads[y*SIDE+x];l!=-1;l=next[l])
                    if(overlap(uv,t,face[l]))return false;
            if(need>next.length){
                next=Arrays.copyOf(next,2*next.length);face=Arrays.copyOf(face,next.length);
            }
            for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
                int k=y*SIDE+x;next[size]=heads[k];face[size]=t;heads[k]=size++;
            }
            return true;
        }
    }

    final int cell,columns;
    final MeshData mesh;
    final byte[] charts;
    final int isolated;
    final int[] source;
    private static final int[] HORIZONTAL={0,0,2,2,0,0};
    private static final int[] VERTICAL={1,1,1,1,2,2};

    MaxTextureAtlas(MeshData body,float[] bounds,int cell,Detail detail){
        this.cell=cell;columns=detail==null?3:4;
        float[] p=body.getPositions(),n=body.getNormals();
        int[] tri=body.getIndices();
        charts=new byte[tri.length/3];
        float[] flat=new float[tri.length*2],q=new float[2];
        for(int f=0;f<charts.length;f++){
            if((f&1023)==0)check();
            int a=3*tri[3*f],b=3*tri[3*f+1],c=3*tri[3*f+2];
            double ux=p[b]-p[a],uy=p[b+1]-p[a+1],uz=p[b+2]-p[a+2];
            double vx=p[c]-p[a],vy=p[c+1]-p[a+1],vz=p[c+2]-p[a+2];
            double x=uy*vz-uz*vy,y=uz*vx-ux*vz,z=ux*vy-uy*vx;
            double ax=Math.abs(x),ay=Math.abs(y),az=Math.abs(z);
            // Give near-frontal faces one continuous photographic island.
            int v=az>=Math.max(ax,ay)*(z>0?.36:1)?(z>=0?0:1):ax>=ay?(x>0?2:3):(y>0?4:5);
            if(v==0&&detail!=null){
                v=6;
                for(int j=0;j<3;j++){
                    int k=3*tri[3*f+j];
                    if(!detail.project(p[k],p[k+1],p[k+2],q)){v=0;break;}
                    put(flat,6*f+2*j,6,q[0],q[1]);
                }
            }
            if(v!=6){
                int h=HORIZONTAL[v],r=VERTICAL[v];
                for(int j=0;j<3;j++){
                    int k=3*tri[3*f+j];
                    float u=(p[k+h]-bounds[h])/(bounds[h+3]-bounds[h]);
                    float w=(p[k+r]-bounds[r])/(bounds[r+3]-bounds[r]);
                    put(flat,6*f+2*j,v,v==1||v==2?1-u:u,v==4?w:1-w);
                }
            }
            charts[f]=(byte)v;
        }
        // Overlapping projected layers and collapsed triangles get private
        // padded slots. No triangle leaves the mesh or changes winding.
        Bins bins=new Bins();int extra=0;
        for(int v=0;v<=6;v++){
            bins.reset();
            for(int f=0;f<charts.length;f++)if(charts[f]==v){
                if((f&1023)==0)check();
                int t=6*f;
                double u=(double)flat[t+2]-flat[t],w=(double)flat[t+3]-flat[t+1];
                double area=u*(flat[t+5]-flat[t+1])-w*(flat[t+4]-flat[t]);
                if(Math.abs(area)<1e-13||!bins.claim(flat,t,columns,v)){
                    charts[f]=7;extra++;
                }
            }
        }
        isolated=extra;
        int rows=columns==4?cell:cell/2;
        int side=(int)Math.ceil(Math.sqrt((double)extra*cell/rows));
        int pitch=extra==0?cell:Math.min(cell/side,rows/((extra+side-1)/side));
        if(extra>0&&(pitch<3||side*(rows/pitch)<extra))
            throw new Capacity();
        float[] uv=new float[flat.length];int[] ids=new int[tri.length],src=new int[tri.length];
        int count=0,slot=0;MeshEdgeMap remap=new MeshEdgeMap();
        for(int f=0;f<charts.length;f++){
            if((f&1023)==0)check();
            int v=charts[f];
            for(int j=0;j<3;j++){
                int at=3*f+j,index=tri[at];
                if(v==7){
                    int x=(columns-1)*cell+(slot%side)*pitch;
                    int y=2*cell-rows+(slot/side)*pitch;
                    float pad=pitch>=6?1.5f:.75f;
                    uv[2*count]=(x+(j==1?pitch-pad:pad))/(columns*cell);
                    uv[2*count+1]=(y+(j==2?pitch-pad:pad))/(2*cell);
                }else{
                    long key=1+(((long)index<<3)|v);
                    int old=remap.putIfAbsent(key,count);
                    if(old>=0){ids[at]=old;continue;}
                    uv[2*count]=flat[2*at];uv[2*count+1]=flat[2*at+1];
                }
                src[count]=index;ids[at]=count++;
            }
            if(v==7)slot++;
        }
        float[] out=new float[3*count],normals=new float[3*count];
        for(int i=0;i<count;i++){
            System.arraycopy(p,3*src[i],out,3*i,3);
            System.arraycopy(n,3*src[i],normals,3*i,3);
        }
        mesh=new MeshData(out,normals,Arrays.copyOf(uv,2*count),ids);
        source=Arrays.copyOf(src,count);
    }

    private void put(float[] uv,int i,int v,float x,float y){
        int height=v==5&&columns==3?cell/2:cell;
        uv[i]=(v%columns*cell+2.5f+x*(cell-5))/(columns*cell);
        uv[i+1]=(v/columns*cell+2.5f+y*(height-5))/(cell*2);
    }

    static final class Seams {
        final MaxTextureAtlas layout;
        final int[] edges;
        final float[] samples;
        Seams(MaxTextureAtlas layout,int[] edges){
            this.layout=layout;this.edges=edges;samples=new float[edges.length/2*3];
        }
        void sample(int tile,int[] pixels){
            float[] uv=layout.mesh.getTexCoords();
            int cell=layout.cell,columns=layout.columns;
            for(int i=0;i<edges.length;i+=2){
                int a=2*edges[i],b=2*edges[i+1];
                double x=(uv[a]+(double)uv[b])*.5*cell*columns-.5-tile%columns*cell;
                double y=(uv[a+1]+(double)uv[b+1])*cell-.5-tile/columns*cell;
                if(x<0||y<0||x>=cell-1||y>=cell-1)continue;
                int at=(int)y*cell+(int)x;
                x-=(int)x;y-=(int)y;
                for(int c=0;c<3;c++){
                    int shift=c*8;
                    double lo=(1-x)*((pixels[at]>>>shift)&255)+x*((pixels[at+1]>>>shift)&255);
                    double hi=(1-x)*((pixels[at+cell]>>>shift)&255)+x*((pixels[at+cell+1]>>>shift)&255);
                    samples[3*(i/2)+c]=(float)((1-y)*lo+y*hi);
                }
            }
        }
        int strong(){
            int count=0;
            for(int i=0;i<samples.length;i+=6)for(int c=0;c<3;c++)
                if(Math.abs(samples[i+c]-samples[i+3+c])>50f){count++;break;}
            return count;
        }
    }

    /** Rasterise one cell at a time. At island boundaries, extend the closest
     * surface for bilinear filtering. Coverage always wins over a gutter. */
    void paint(int tile,int[] pixels,byte[] distances,Shader shader){
        Arrays.fill(pixels,0xff303030);Arrays.fill(distances,(byte)255);
        float[] p=mesh.getPositions(),n=mesh.getNormals(),uv=mesh.getTexCoords();
        int[] ids=mesh.getIndices();
        float[] x=new float[3],y=new float[3],w=new float[3];
        for(int f=0;f<charts.length;f++){
            if((f&255)==0)check();
            if((charts[f]==7?2*columns-1:charts[f])!=tile)continue;
            int a=3*ids[3*f],b=3*ids[3*f+1],c=3*ids[3*f+2];
            for(int j=0;j<3;j++){
                int i=2*ids[3*f+j];
                x[j]=uv[i]*columns*cell-tile%columns*cell-.5f;
                y[j]=uv[i+1]*2*cell-tile/columns*cell-.5f;
            }
            int left=Math.max(0,(int)Math.min(x[0],Math.min(x[1],x[2]))-2);
            int right=Math.min(cell-1,(int)Math.max(x[0],Math.max(x[1],x[2]))+2);
            int top=Math.max(0,(int)Math.min(y[0],Math.min(y[1],y[2]))-2);
            int bottom=Math.min(cell-1,(int)Math.max(y[0],Math.max(y[1],y[2]))+2);
            float dx=x[1]-x[0],dy=y[1]-y[0],ex=x[2]-x[0],ey=y[2]-y[0];
            float det=dx*ey-dy*ex;
            for(int py=top;py<=bottom;py++){
                if((py&127)==0)check();
                for(int px=left;px<=right;px++){
                    int k=py*cell+px;
                    if(distances[k]==0)continue;
                    float u=px-x[0],v=py-y[0];
                    w[1]=(u*ey-v*ex)/det;w[2]=(v*dx-u*dy)/det;w[0]=1-w[1]-w[2];
                    if(w[0]>=0&&w[1]>=0&&w[2]>=0)distances[k]=0;
                    else{
                        float best=4;int near=-1;float factor=0;
                        for(int j=0;j<3;j++){
                            int h=(j+1)%3;
                            float du=x[h]-x[j],dv=y[h]-y[j],s=px-x[j],r=py-y[j];
                            float t=Math.max(0,Math.min(1,(du*s+dv*r)/Math.max(1e-16f,du*du+dv*dv)));
                            s-=t*du;r-=t*dv;float d=s*s+r*r;
                            if(d<best){best=d;near=j;factor=t;}
                        }
                        int rank=1+Math.round(best*62);
                        if(near<0||rank>=(distances[k]&255))continue;
                        distances[k]=(byte)rank;
                        w[near]=1-factor;w[(near+1)%3]=factor;w[(near+2)%3]=0;
                    }
                    pixels[k]=shader.color(w[0]*p[a]+w[1]*p[b]+w[2]*p[c],
                            w[0]*p[a+1]+w[1]*p[b+1]+w[2]*p[c+1],
                            w[0]*p[a+2]+w[1]*p[b+2]+w[2]*p[c+2],
                            w[0]*n[a+2]+w[1]*n[b+2]+w[2]*n[c+2]);
                }
            }
        }
    }
}
