package com.chasmet.modeliseur3d.model;

import java.util.Arrays;
import java.util.concurrent.CancellationException;

/**
 * For closed, consistently wound, welded TripoSR meshes. Detect proper transverse
 * edge/face intersections. Does not certify coplanar overlaps or tangencies.
 * The input and proposed positions must be distinct arrays with identical indexing.
 * Run before recomputing normals and projecting the UV atlas.
 */
public final class TripoSurfaceCrossings {
    private static final int LEAF = 8, MAX_CONTACTS = 192;
    private static final double EPS = 1e-7;
    private final float[] src, p, boxes;
    private final float[] fittedFace;
    private final int[] tri;
    private final long[] keys;
    private final int leaves;
    private final int[] contacts = new int[MAX_CONTACTS*3];
    private int count, before, added, stored;
    private boolean batch;
    private final int[] stack = new int[48];
    private int[] offsets,adj;
    private boolean[] reset;
    private float scale;
    private static final Report SKIPPED = new Report(-1, -1, -1);
    private final long start = System.nanoTime();
    private long work;
    private static final class Limit extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
    private void budget() {
        cancel();
        if (work < 0 || System.nanoTime()-start>18_000_000_000L) throw new Limit();
    }

    public static final class Report {
        /** False if the original geometry had to be restored without a full scan. */
        public final boolean verified;
        public final int original, detected, remaining;
        Report(int base, int fresh, int total) {
            verified=base>=0;
            original=base; detected=fresh; remaining=total;
        }
    }

    /** Revert new crossings. Return the count before rollback, or -1 on fallback. */
    public static int guard(float[] original,float[] candidate,int[] triangles) {
        return run(original,candidate,triangles,false).detected;
    }

    /** Also try to remove old crossings. Best effort, with no global remeshing. */
    public static Report repair(float[] original,float[] candidate,int[] triangles) {
        return run(original,candidate,triangles,true);
    }

    static Report repairShell(float[] fitted,float[] candidate,int[] triangles){
        if(fitted.length!=candidate.length||fitted==candidate)throw new IllegalArgumentException("Profils invalides.");
        return run(candidate.clone(),candidate,triangles,true,fitted);
    }
    private static Report run(float[] src,float[] p,int[] tri,boolean repair) {
        return run(src,p,tri,repair,null);
    }
    private static Report run(float[] src,float[] p,int[] tri,boolean repair,float[] fitted) {
        cancel();
        if (src==p || src.length!=p.length || p.length%3!=0 || tri.length%3!=0)
            throw new IllegalArgumentException("Deux géométries distinctes de même taille sont requises.");
        try {
            if(tri.length==0 || tri.length>3*520000 || p.length>3*600000)throw new Limit();
            Runtime runtime=Runtime.getRuntime();
            long available=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory());
            if(available<24L*tri.length+8L*p.length+4L*1024*1024)throw new Limit();
            validate(src,p,tri);
            return new TripoSurfaceCrossings(src,p,tri,fitted).process(repair);
        } catch(Limit | OutOfMemoryError ex) {
            System.arraycopy(src,0,p,0,p.length);
            return SKIPPED;
        }
    }

    // The scan visits each directed edge in ascending order. Verify that
    // every edge is paired exactly once in the opposite direction first.
    private static void validate(float[] src,float[] p,int[] tri) {
        for(int i=0;i<p.length;i++) {
            if(!(Math.abs(src[i])<=Float.MAX_VALUE && Math.abs(p[i])<=Float.MAX_VALUE))throw new Limit();
        }
        long[] edges=new long[tri.length];
        for(int i=0;i<tri.length;i++) {
            if((i&4095)==0)cancel();
            int a=tri[i],b=tri[i+(i%3==2?-2:1)];
            if(a<0||a>=p.length/3||a==b)throw new Limit();
            edges[i]=((long)Math.min(a,b)<<32)|((long)Math.max(a,b)<<1)|(a>b?1:0);
        }
        if((edges.length&1)!=0)throw new Limit();
        Arrays.sort(edges);
        for(int i=0;i<edges.length;i+=2) {
            if((edges[i]^edges[i+1])!=1L || (edges[i]&1L)!=0L)throw new Limit();
        }
    }

    private static void cancel() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    private TripoSurfaceCrossings(float[] src,float[] p,int[] tri,float[] fitted) {
        this.fittedFace=fitted;
        cancel();
        work=3_000_000L+500L*tri.length;
        this.src=src; this.p=p; this.tri=tri;
        keys=new long[tri.length/3];
        int n=1;
        while((long)n*LEAF<keys.length)n<<=1;
        leaves=n;
        boxes=new float[12*n];
        build();
    }

    private static int spread(int n) {
        n=(n|(n<<16))&0x030000ff;
        n=(n|(n<<8))&0x0300f00f;
        n=(n|(n<<4))&0x030c30c3;
        return (n|(n<<2))&0x09249249;
    }

    // Morton order groups nearby triangles. Bounds contain both meshes so
    // reverting any subset of vertices never invalidates the search tree.
    private void build() {
        float x=Float.MAX_VALUE,y=x,z=x,u=-x,v=-x,w=-x;
        for(int i=0;i<p.length;i+=3) {
            x=Math.min(x,p[i]);y=Math.min(y,p[i+1]);z=Math.min(z,p[i+2]);
            u=Math.max(u,p[i]);v=Math.max(v,p[i+1]);w=Math.max(w,p[i+2]);
        }
        scale=Math.max(u-x,Math.max(v-y,w-z));
        if(!(scale>0&&scale<=Float.MAX_VALUE))throw new Limit();
        double factor=1023.0/Math.max(scale,1e-15);
        for(int t=0;t<tri.length;t+=3) {
            if ((t&4095)==0) cancel();
            int a=3*tri[t], b=3*tri[t+1], c=3*tri[t+2];
            int i=spread((int)(((p[a]+p[b]+(double)p[c])/3-x)*factor));
            int j=spread((int)(((p[a+1]+p[b+1]+(double)p[c+1])/3-y)*factor));
            int k=spread((int)(((p[a+2]+p[b+2]+(double)p[c+2])/3-z)*factor));
            keys[t/3]=((long)(i|(j<<1)|(k<<2))<<32)|t;
        }
        Arrays.sort(keys);
        for(int i=leaves;i<2*leaves;i++) {
            int o=i*6;
            for(int d=0;d<3;d++){boxes[o+d]=Float.MAX_VALUE; boxes[o+3+d]=-Float.MAX_VALUE;}
            int end=Math.min((i-leaves+1)*LEAF,keys.length);
            for(int j=(i-leaves)*LEAF;j<end;j++){
                int t=(int)keys[j];
                include(i,tri[t]);include(i,tri[t+1]);include(i,tri[t+2]);
            }
        }
        for(int i=leaves-1;i>0;i--) {
            for(int d=0;d<3;d++) {
                boxes[6*i+d]=Math.min(boxes[12*i+d],boxes[12*i+6+d]);
                boxes[6*i+3+d]=Math.max(boxes[12*i+3+d],boxes[12*i+9+d]);
            }
        }
    }

    private void include(int leaf,int vertex) {
        int base=leaf*6;
        for (int d=0;d<3;d++) {
            int j=vertex*3+d;
            boxes[base+d]=Math.min(boxes[base+d],Math.min(src[j],p[j]));
            boxes[base+3+d]=Math.max(boxes[base+3+d],Math.max(src[j],p[j]));
        }
    }

    // Oriented Möller-Trumbore test. Only proper interior intersections count.
    private boolean hit(float[] points,int a,int b,int t) {
        int i=tri[t],j=tri[t+1],k=tri[t+2];
        if(a==i||a==j||a==k||b==i||b==j||b==k)return false;
        int A=3*a,B=3*b,I=3*i,J=3*j,K=3*k;
        for(int d=0;d<3;d++) {
            float l=points[A+d],r=points[B+d],m=points[I+d],n=points[J+d],s=points[K+d];
            if((l<m&&r<m&&l<n&&r<n&&l<s&&r<s)||(l>m&&r>m&&l>n&&r>n&&l>s&&r>s))return false;
        }
        double x=points[A],y=points[A+1],z=points[A+2];
        double dx=points[B]-x,dy=points[B+1]-y,dz=points[B+2]-z;
        double X=points[I],Y=points[I+1],Z=points[I+2];
        double ux=points[J]-X,uy=points[J+1]-Y,uz=points[J+2]-Z;
        double vx=points[K]-X,vy=points[K+1]-Y,vz=points[K+2]-Z;
        double hx=dy*vz-dz*vy,hy=dz*vx-dx*vz,hz=dx*vy-dy*vx;
        double det=ux*hx+uy*hy+uz*hz;
        if(det*det<=1e-24*(ux*ux+uy*uy+uz*uz)*(vx*vx+vy*vy+vz*vz)*(dx*dx+dy*dy+dz*dz))return false;
        x-=X; y-=Y; z-=Z;
        double f=(x*hx+y*hy+z*hz)/det;
        if(!(f>EPS&&f<1-EPS))return false;
        double qx=y*uz-z*uy,qy=z*ux-x*uz,qz=x*uy-y*ux;
        double g=(dx*qx+dy*qy+dz*qz)/det;
        if(!(g>EPS&&g+f<1-EPS))return false;
        double pos=(vx*qx+vy*qy+vz*qz)/det;
        return pos>EPS&&pos<1-EPS;
    }

    private void scan(boolean both) {
        count=added=stored=0;
        if(both)before=0;
        for(int l=0;l<tri.length;l++) {
            if((l&127)==0)budget();
            int a=tri[l],b=tri[l+(l%3==2?-2:1)];
            // Exactly one of the two opposite half-edges on a closed mesh.
            if(a>=b)continue;
            int A=3*a,B=3*b;
            float x=Math.min(p[A],p[B]),y=Math.min(p[A+1],p[B+1]),z=Math.min(p[A+2],p[B+2]);
            float X=Math.max(p[A],p[B]),Y=Math.max(p[A+1],p[B+1]),Z=Math.max(p[A+2],p[B+2]);
            if(both) {
                x=Math.min(x,Math.min(src[A],src[B]));y=Math.min(y,Math.min(src[A+1],src[B+1]));z=Math.min(z,Math.min(src[A+2],src[B+2]));
                X=Math.max(X,Math.max(src[A],src[B]));Y=Math.max(Y,Math.max(src[A+1],src[B+1]));Z=Math.max(Z,Math.max(src[A+2],src[B+2]));
            }
            int top=1;stack[0]=1;
            while(top>0) {
                if(--work<0)throw new Limit();
                int i=stack[--top],o=i*6;
                if(x>boxes[o+3]||X<boxes[o]||y>boxes[o+4]||Y<boxes[o+1]||z>boxes[o+5]||Z<boxes[o+2])continue;
                if(i<leaves) {stack[top++]=i*2;stack[top++]=i*2+1;continue;}
                int end=Math.min((i-leaves+1)*LEAF,keys.length);
                for(int q=(i-leaves)*LEAF;q<end;q++) {
                    int t=(int)keys[q];
                    boolean now=hit(p,a,b,t);
                    boolean old=(both||now)&&hit(src,a,b,t);
                    if(both&&old)before++;
                    if(!now)continue;
                    count++;
                    if(!old) {
                        if(reset==null)reset=new boolean[p.length/3];
                        reset[a]=reset[b]=reset[tri[t]]=reset[tri[t+1]]=reset[tri[t+2]]=true;
                        added++;
                    }
                    if ((old||batch) && stored<MAX_CONTACTS) {
                        int k=3*stored++;
                        contacts[k]=a;contacts[k+1]=b;contacts[k+2]=t;
                    }
                }
            }
        }
    }
    private static double distance(float[] v,int i,int j) {
        double x=(double)v[i]-v[j],y=(double)v[i+1]-v[j+1],z=(double)v[i+2]-v[j+2];
        return x*x+y*y+z*z;
    }

    private boolean safe(int t) {
        int a=3*tri[t],b=3*tri[t+1],c=3*tri[t+2];
        double x=(double)src[b]-src[a],y=(double)src[b+1]-src[a+1],z=(double)src[b+2]-src[a+2];
        double u=(double)src[c]-src[a],v=(double)src[c+1]-src[a+1],w=(double)src[c+2]-src[a+2];
        double nx=y*w-z*v,ny=z*u-x*w,nz=x*v-y*u;
        double X=(double)p[b]-p[a],Y=(double)p[b+1]-p[a+1],Z=(double)p[b+2]-p[a+2];
        double U=(double)p[c]-p[a],V=(double)p[c+1]-p[a+1],W=(double)p[c+2]-p[a+2];
        double mx=Y*W-Z*V,my=Z*U-X*W,mz=X*V-Y*U;
        double l=nx*nx+ny*ny+nz*nz,r=mx*mx+my*my+mz*mz,d=nx*mx+ny*my+nz*mz;
        if(!(d>0&&d*d>.13*l*r&&r>.10*l&&r<9*l))return false;
        for(int i=0;i<3;i++) {
            int s=3*tri[t+i],e=3*tri[t+(i+1)%3];
            double d0=distance(src,s,e),d1=distance(p,s,e);
            if(!(d1>.16*d0&&d1<4*d0))return false;
        }
        // A correction must also respect the shape before the optional skull warp.
        return fittedFace==null||TripoHeadShape.safe(fittedFace,p,a,b,c);
    }

    private void rollback() {
        for(int pass=0;pass<16;pass++) {
            cancel();
            for(int i=0;i<reset.length;i++) if(reset[i]) {
                int a=3*i;
                p[a]=src[a];p[a+1]=src[a+1];p[a+2]=src[a+2];
            }
            boolean good=true;
            for(int t=0;t<tri.length;t+=3) {
                int a=tri[t],b=tri[t+1],c=tri[t+2];
                if((reset[a]||reset[b]||reset[c])&&!safe(t)) {
                    good=false;
                    reset[a]=reset[b]=reset[c]=true;
                }
            }
            if(good)return;
        }
        System.arraycopy(src,0,p,0,p.length);
    }

    private int[] owners;
    private void prepare() {
        offsets=new int[p.length/3+1];
        for(int v:tri)if(++offsets[v]>192)throw new Limit();
        for(int i=1;i<offsets.length;i++)offsets[i]+=offsets[i-1];
        adj=new int[tri.length];
        for(int i=0;i<tri.length;i++)adj[--offsets[tri[i]]]=i-i%3;
        owners=new int[keys.length];
        for(int i=0;i<keys.length;i++)owners[(int)keys[i]/3]=leaves+i/LEAF;
    }
    private int changed;
    private float oldX,oldY,oldZ;

    private boolean fresh(int a,int b,int t) {
        if(!hit(p,a,b,t))return false;
        int v=3*changed;
        float x=p[v],y=p[v+1],z=p[v+2];
        p[v]=oldX;p[v+1]=oldY;p[v+2]=oldZ;
        boolean old=hit(p,a,b,t);
        p[v]=x;p[v+1]=y;p[v+2]=z;
        return !old;
    }
    // Query a trial face against the rest of the mesh, in both directions.
    // The path to a triangle can be stale only if it also contains changed.
    // Those pairs are explicitly checked in the local fan.
    private boolean conflict(int t,int q) {
        if(q==t)return false;
        int a=tri[t],b=tri[t+1],c=tri[t+2],x=tri[q],y=tri[q+1],z=tri[q+2];
        return fresh(a,b,q)||fresh(b,c,q)||fresh(c,a,q)||fresh(x,y,t)||fresh(y,z,t)||fresh(z,x,t);
    }
    private boolean clear(int t) {
        int a=3*tri[t],b=3*tri[t+1],c=3*tri[t+2];
        float x=Math.min(p[a],Math.min(p[b],p[c])),y=Math.min(p[a+1],Math.min(p[b+1],p[c+1]));
        float z=Math.min(p[a+2],Math.min(p[b+2],p[c+2]));
        float X=Math.max(p[a],Math.max(p[b],p[c])),Y=Math.max(p[a+1],Math.max(p[b+1],p[c+1]));
        float Z=Math.max(p[a+2],Math.max(p[b+2],p[c+2]));
        for(int k=offsets[changed];k<offsets[changed+1];k++)if(conflict(t,adj[k]))return false;
        int top=1;stack[0]=1;
        while(top>0) {
            if(--work<0)throw new Limit();
            int i=stack[--top],o=i*6;
            if(x>boxes[o+3]||X<boxes[o]||y>boxes[o+4]||Y<boxes[o+1]||z>boxes[o+5]||Z<boxes[o+2])continue;
            if(i<leaves) {stack[top++]=i*2;stack[top++]=i*2+1;continue;}
            int end=Math.min((i-leaves+1)*LEAF,keys.length);
            for(int j=(i-leaves)*LEAF;j<end;j++)if(conflict(t,(int)keys[j]))return false;
        }
        return true;
    }

    // A transverse edge-face pair changes state only if one of five tetrahedra
    // becomes coplanar. Test small, local single-vertex steps through those planes.
    private boolean fix(int a,int b,int t) {
        int[] vs={a,b,tri[t],tri[t+1],tri[t+2]};
        double best=1e40;
        int winner=-1;float wx=0,wy=0,wz=0;
        for(int move=0;move<5;move++) {
            budget();
            changed=vs[move];int v=changed*3;
            oldX=p[v];oldY=p[v+1];oldZ=p[v+2];
            for(int omitted=0;omitted<5;omitted++) {
                if(omitted==move)continue;
                int i=-1,j=-1,k=-1;
                for(int l=0;l<5;l++) if(l!=move&&l!=omitted) {
                    if(i<0)i=vs[l]*3;else if(j<0)j=vs[l]*3;else k=vs[l]*3;
                }
                double x=(double)p[j]-p[i],y=(double)p[j+1]-p[i+1],z=(double)p[j+2]-p[i+2];
                double u=(double)p[k]-p[i],r=(double)p[k+1]-p[i+1],s=(double)p[k+2]-p[i+2];
                double nx=y*s-z*r,ny=z*u-x*s,nz=x*r-y*u;
                double length=Math.sqrt(nx*nx+ny*ny+nz*nz);
                if(length<=1e-18)continue;
                nx/=length;ny/=length;nz/=length;
                double d=((double)p[i]-oldX)*nx+((double)p[i+1]-oldY)*ny+((double)p[i+2]-oldZ)*nz;
                if(Math.abs(d)<1e-14)continue;
                for(int trial=0;trial<54;trial++) {
                    double gx=nx,gy=ny,gz=nz;
                    if(trial>=3) {
                        gz=(trial-2.5)/51.;
                        double az=(trial-3)*2.399963229728653;
                        double polar=Math.sqrt(1-gz*gz);
                        gx=polar*Math.cos(az);gy=polar*Math.sin(az);
                    }
                    double weight=gx*nx+gy*ny+gz*nz;
                    if(Math.abs(weight)<.04)continue;
                    double extra=trial==0?.08:trial==1?.42:trial==2?1.25:.03;
                    double step=(d*(1+extra)+Math.copySign(2e-7*scale,d))/weight;
                    if(step*step>=best || Math.abs(step)>.003*scale)continue;
                    p[v]=(float)(oldX+gx*step);p[v+1]=(float)(oldY+gy*step);p[v+2]=(float)(oldZ+gz*step);
                    boolean good=!hit(p,a,b,t);
                    for(int e=offsets[changed];good&&e<offsets[changed+1];e++)good=safe(adj[e]);
                    if(!batch)for(int e=offsets[changed];good&&e<offsets[changed+1];e++)good=clear(adj[e]);
                    if(good) {
                        winner=changed;wx=p[v];wy=p[v+1];wz=p[v+2];best=step*step;
                    }
                    p[v]=oldX;p[v+1]=oldY;p[v+2]=oldZ;
                }
            }
        }
        if(winner<0)return false;
        int v=winner*3;p[v]=wx;p[v+1]=wy;p[v+2]=wz;
        for(int e=offsets[winner];e<offsets[winner+1];e++) {
            for(int leaf=owners[adj[e]/3];leaf>0;leaf>>=1)include(leaf,winner);
        }
        return true;
    }

    // A very thin fold can cross a row of adjacent triangles at once.
    // Moving a single vertex simply transfers the contact to its neighbour.
    // Separate the two sides along their oriented normals in tiny increments.
    // All changes are provisional until a full scan and local conflict checks.
    private void liftFold() {
        int n=0;
        int[] vertices=new int[5*stored];
        for(int i=0;i<stored;i++) {
            int k=3*i,a=contacts[k],b=contacts[k+1],t=contacts[k+2];
            if(!hit(p,a,b,t))continue;
            vertices[n++]=a;vertices[n++]=b;vertices[n++]=tri[t];
            vertices[n++]=tri[t+1];vertices[n++]=tri[t+2];
        }
        Arrays.sort(vertices,0,n);
        for(int l=0;l<n;l++) {
            if(l>0&&vertices[l]==vertices[l-1])continue;
            budget();
            int id=vertices[l],v=3*id;
            double x=0,y=0,z=0;
            for(int j=offsets[id];j<offsets[id+1];j++) {
                int t=adj[j],a=3*tri[t],b=3*tri[t+1],c=3*tri[t+2];
                double u=p[b]-p[a],w=p[b+1]-p[a+1],r=p[b+2]-p[a+2];
                double m=p[c]-p[a],o=p[c+1]-p[a+1],s=p[c+2]-p[a+2];
                x+=w*s-r*o;y+=r*m-u*s;z+=u*o-w*m;
            }
            double len=Math.sqrt(x*x+y*y+z*z);
            if(!(len>0))continue;
            float xx=p[v],yy=p[v+1],zz=p[v+2];
            double d=scale*5e-6/len;
            for(int j=0;j<6;j++,d*=.5) {
                p[v]=(float)(xx+x*d);p[v+1]=(float)(yy+y*d);p[v+2]=(float)(zz+z*d);
                boolean good=true;
                for(int k=offsets[id];good&&k<offsets[id+1];k++)good=safe(adj[k]);
                if(good)break;
                p[v]=xx;p[v+1]=yy;p[v+2]=zz;
            }
            for(int e=offsets[id];e<offsets[id+1];e++)
                for(int leaf=owners[adj[e]/3];leaf>0;leaf>>=1)include(leaf,id);
        }
    }

    private boolean fixContacts() {
        boolean moved=false;
        for(int i=0;i<stored;i++) {
            cancel();
            int k=3*i,a=contacts[k],b=contacts[k+1],t=contacts[k+2];
            if(hit(p,a,b,t)&&fix(a,b,t))moved=true;
        }
        return moved;
    }

    private int unresolved() {
        int n=0;
        for(int i=0;i<stored;i++)
            if(hit(p,contacts[3*i],contacts[3*i+1],contacts[3*i+2]))n++;
        return n;
    }

    private Report process(boolean repair) {
        scan(repair);
        int fresh=added;
        for(int pass=0;pass<3&&added>0;pass++) {
            rollback();
            scan(false);
        }
        if(added>0) {
            System.arraycopy(src,0,p,0,p.length);
            return new Report(before,fresh,before);
        }
        if(repair&&stored>0&&stored==count) {
            prepare();
            for(int pass=0;pass<4;pass++)if(!fixContacts())break;
            count=unresolved();
        }
        budget();
        // One repair can push a crossing onto an adjacent edge. Keep these
        // trials private until every original and new transverse crossing
        // has disappeared in a full rescan. Reuse the time and work limits.
        if (repair && count>0 && count<=60 && adj!=null && System.nanoTime()-start<10_000_000_000L) {
            float[] backup=p.clone();
            // In a dense cluster, a normal step is cheaper than tracing
            // each crossing around the same fold. Reserve the more costly
            // local searches for isolated or residual contacts.
            int base=count;batch=true;
            boolean fold=base>=12;
            try {
                for(int iteration=0;iteration<3;iteration++) {
                    if(fold) {
                        for(int step=0;step<3;step++)liftFold();
                    } else if(!fixContacts())break;
                    scan(false);
                    if(count==0 || count>stored)break;
                    if(fold && count<=20) {
                        // Only accept single vertex adjustments that introduce
                        // no new intersections in either direction.
                        batch=false;
                        fixContacts();
                        batch=true;
                        count=unresolved();
                        if(count==0)break;
                    }
                }
            } catch(Limit ex) {
                count=base;
            }
            if(count>0) {
                System.arraycopy(backup,0,p,0,p.length);
                count=base;
            }
        }
        cancel();
        return new Report(before,fresh,count);
    }
}
