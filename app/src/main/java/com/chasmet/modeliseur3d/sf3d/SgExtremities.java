package com.chasmet.modeliseur3d.sf3d;

/** Bounded adjustment of existing SG extremities in the registered front view.
 * Source alpha selects the outer spans. No extra mesh or invented fingers.
 * Only for confirmed standing figures. Coordinates in the SG field: Z,X,Y. */
final class SgExtremities {
    private static final int N=384,M=N/2;
    private final boolean[] photo=new boolean[N*N],shape=new boolean[N*N];
    private final float[] shift=new float[N*N],smoothed=new float[N*N];
    private final float cx,top,scale;
    private static float clamp(float a,float lo,float hi){return Math.max(lo,Math.min(hi,a));}
    private SgExtremities(float[] p,int[] pixels,int w,SgInput.Bounds b){
        float l=Float.POSITIVE_INFINITY,r=-l,t=-l,d=l;
        for(int i=0;i<p.length;i+=3){
            l=Math.min(l,p[i+1]);r=Math.max(r,p[i+1]);
            t=Math.max(t,p[i+2]);d=Math.min(d,p[i+2]);
        }
        cx=(l+r)*.5f;top=t;scale=(N-1)/(t-d);
        for(int y=0;y<N;y++){
            int iy=b.top+Math.round(y*(b.height()-1f)/(N-1));
            for(int x=0;x<N;x++){
                int ix=Math.round((b.left+b.right-1)*.5f+(x-M+.5f)*b.height()/N);
                if(ix>=b.left&&ix<b.right)photo[y*N+x]=(pixels[iy*w+ix]>>>24)>=145;
            }
        }
    }
    private float x(float a){return (a-cx)*scale+M-.5f;}
    private float y(float a){return (top-a)*scale;}
    // Scan from the outside. Stop at a gap wide enough to separate the torso.
    private static int span(boolean[] m,int row,int side,boolean foot){
        int l=-1,r=-1;
        for(int a=0;a<M;a++){
            if(m[row*N+(side==0?a:N-1-a)]){if(l<0)l=a;r=a;}
            else if(l>=0&&a-r>(foot?4:8))break;
        }
        if(l<0||r-l<3||r>M-4||r-l>(foot?51:36))return -1;
        return l*256+r;
    }
    private boolean standing(){
        int hands=0,feet=0;
        for(int i=155;i<=215;i++)if(span(photo,i,0,false)>=0&&span(photo,i,1,false)>=0)hands++;
        for(int i=343;i<380;i++)if(span(photo,i,0,true)>=0&&span(photo,i,1,true)>=0)feet++;
        return hands>=17&&feet>=19;
    }
    private void edge(int row,int side,boolean foot){
        int a=span(shape,row,side,foot),b=span(photo,row,side,foot);
        if(a<0||b<0)return;
        int l=a>>8,r=a&255,dl=(b>>8)-l,dr=(b&255)-r;
        if(Math.abs(dl)>10||Math.abs(dr)>10)return;
        float cap=foot?4.5f:3.75f;
        for(int i=Math.max(0,l-7);i<=Math.min(M-1,r+5);i++){
            float u=clamp((float)(i-l)/(r-l),0,1);
            float gain=clamp(Math.min((i-l+7)/7f,(r+5-i)/5f),0,1);
            float adjust=clamp(dl*(1-u)+dr*u,-cap,cap);
            shift[row*N+(side==0?i:N-1-i)]=(side==0?1:-1)*gain*adjust*.84f;
        }
    }
    private void filter(){
        for(int i=N*4;i<N*(N-4);i++){
            float v=0;
            for(int k=-4;k<=4;k++)v+=(5-Math.abs(k))*shift[i+k*N];
            smoothed[i]=v/25;
        }
        for(int i=3;i<shift.length-3;i++){
            float v=0;
            for(int k=-3;k<=3;k++)v+=(4-Math.abs(k))*smoothed[i+k];
            shift[i]=v/16;
        }
    }
    static boolean adjust(Sf3dMesh mesh,int[] pixels,int w,SgInput.Bounds b,Runnable check){
        if(b.aspect()<1.45f||b.aspect()>4.5f||b.height()<320||mesh.positions.length>300000)return false;
        float[] p=mesh.positions;
        SgExtremities s=new SgExtremities(p,pixels,w,b);
        if(!s.standing())return false;
        for(int i=0;i<mesh.indices.length;i+=3){
            if((i&4095)==0)check.run();
            int a=mesh.indices[i]*3,c=mesh.indices[i+1]*3,d=mesh.indices[i+2]*3;
            float ax=s.x(p[a+1]),ay=s.y(p[a+2]),bx=s.x(p[c+1]),by=s.y(p[c+2]),cx=s.x(p[d+1]),cy=s.y(p[d+2]);
            float det=(bx-ax)*(cy-ay)-(cx-ax)*(by-ay);
            if(Math.abs(det)<1e-8f)continue;
            int lo=Math.max(0,(int)Math.ceil(Math.min(ax,Math.min(bx,cx))));
            int hi=Math.min(N-1,(int)Math.max(ax,Math.max(bx,cx)));
            int end=Math.min(N-1,(int)Math.max(ay,Math.max(by,cy)));
            for(int y=Math.max(0,(int)Math.ceil(Math.min(ay,Math.min(by,cy))));y<=end;y++)
                for(int x=lo;x<=hi;x++){
                    float u=((x-ax)*(cy-ay)-(y-ay)*(cx-ax))/det;
                    float v=((bx-ax)*(y-ay)-(by-ay)*(x-ax))/det;
                    if(u>=0&&v>=0&&u+v<=1)s.shape[y*N+x]=true;
                }
        }
        for(int side=0;side<2;side++){
            for(int y=159;y<230;y++)s.edge(y,side,false);
            for(int y=335;y<N;y++)s.edge(y,side,true);
        }
        s.filter();
        float[] candidate=p.clone();boolean moved=false;
        for(int i=0;i<p.length;i+=3){
            float x=clamp(s.x(p[i+1]),0,N-1.001f),y=clamp(s.y(p[i+2]),0,N-1.001f);
            int k=(int)y*N+(int)x;float u=x-(int)x,v=y-(int)y;
            float delta=(1-v)*((1-u)*s.shift[k]+u*s.shift[k+1])+v*((1-u)*s.shift[k+N]+u*s.shift[k+N+1]);
            candidate[i+1]+=delta/s.scale;
            if(Math.abs(delta)>.1f)moved=true;
        }
        if(!moved)return false;
        for(int iteration=0;iteration<36;iteration++){
            check.run();
            if(relaxUnsafe(p,candidate,mesh.indices)){
                boolean applied=false;
                for(int i=1;i<p.length;i+=3){
                    if(Math.abs(candidate[i]-p[i])*s.scale>.1f)applied=true;
                    p[i]=candidate[i];
                }
                return applied;
            }
        }
        return false;
    }
    // Only X changes. Verify winding agreement and local area preservation.
    private static boolean relaxUnsafe(float[] p,float[] q,int[] ids){
        boolean safe=true;
        for(int i=0;i<ids.length;i+=3){
            int a=3*ids[i],b=3*ids[i+1],c=3*ids[i+2];
            double ux=p[b]-p[a],uy=p[b+1]-p[a+1],uz=p[b+2]-p[a+2];
            double vx=p[c]-p[a],vy=p[c+1]-p[a+1],vz=p[c+2]-p[a+2];
            double x=uy*vz-uz*vy,y=uz*vx-ux*vz,z=ux*vy-uy*vx;
            double du=(q[b+1]-q[a+1]-uy),dv=(q[c+1]-q[a+1]-vy);
            double xx=x+du*vz-uz*dv,zz=z+ux*dv-du*vx;
            double area=x*x+y*y+z*z;
            if(x*xx+y*y+z*zz<.4*area||xx*xx+y*y+zz*zz>3.25*area){
                q[a+1]=p[a+1];q[b+1]=p[b+1];q[c+1]=p[c+1];
                safe=false;
            }
        }
        return safe;
    }
}
