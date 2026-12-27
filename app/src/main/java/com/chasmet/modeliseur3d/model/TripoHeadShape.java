package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/** Continuous, bounded head warp after fitting the visible face.
 * No welding or topology change. Incident triangles are used for shading. */
final class TripoHeadShape {
    private TripoHeadShape() {}
    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }
    private static float smooth(float t){return TripoHeadFrame.smooth(t);}

    // Protect the gaze, nose and lips, keep the nape attached and avoid moving
    // accessories outside the measured envelope.
    static float mask(float x,float y,float z) {
        if(Math.abs(x)>1.38f||y>1.16f||y<-.87f||Math.abs(z)>1.34f)return 0;
        float side=smooth((.72f-z)/.35f);
        float crown=smooth((y-.34f)/.46f)*smooth((.76f-z)/.33f);
        float radius=x*x+y*y+z*z;
        // The back of the skull lies on the centre line as well. Limit the
        // projected eye/nose exclusion to the front half of the head.
        float face=smooth((Math.max(Math.abs(x),Math.abs(y))-.57f)*4+smooth((.55f-z)*5));
        float rear=smooth((.16f-z)/.51f);
        return Math.max(rear,face)*Math.max(side,crown)*smooth((y+.86f)/.38f)*smooth((1.10f-y)/.22f)
                *smooth((1.36f+z)/.20f)*smooth((radius-.19f)/.34f)*smooth((2.02f-radius)/.51f);
    }

    static boolean apply(TripoHeadFrame h,float[] p,int[] ids,
                         float strength,boolean smoothSurface) {
        return apply(h,p,ids,strength,smoothSurface,1f);
    }

    static boolean apply(TripoHeadFrame h,float[] p,int[] ids,
                         float strength,boolean smoothSurface,float earScale) {
        if(h==null||!(strength>0&&strength<=1)||!(earScale>=1f&&earScale<=2.4f))return false;
        int n=p.length/3,active=0;
        int[] list=new int[n];
        float[] weights=new float[n];
        float gain=smooth(strength*1.17f);
        for(int i=0;i<n;i++) {
            if((i&4095)==0)check();
            float y=(p[3*i+1]-h.cy)/h.ry;
            if(y<-.87f||y>1.16f)continue;
            float x=(p[3*i]-h.cx)/h.rx,z=(p[3*i+2]-h.cz)/h.rz;
            weights[i]=gain*mask(x,y,z);
            if(weights[i]>.0001f)list[active++]=i; else weights[i]=0;
        }
        if(active<48)return false;
        float[] goal=p.clone();
        int[] activeTriangles=new int[ids.length/3];
        int nt=0;
        for(int i=0;i<ids.length;i+=3) {
            if(weights[ids[i]]+weights[ids[i+1]]+weights[ids[i+2]]>0)activeTriangles[nt++]=i;
        }
        // Relax the shell toward the measured oval without rounding away the
        // lower jaw. The displacement field is defined in model space, so
        // very short edges and large ones see the same continuous function.
        for(int k=0;k<active;k++){
            if((k&1023)==0)check();
            int j=list[k],i=j*3;
            float x=(p[i]-h.cx)/h.rx,y=(p[i+1]-h.cy)/h.ry,z=(p[i+2]-h.cz)/h.rz;
            float hTop=Math.max(0,y);
            // A lightly receding crown and a rounded occipital contour
            // blend into the stationary lower neck and the frontal silhouette.
            float fwd=-.065f*hTop*hTop;
            float lower=.78f*Math.max(0,-y-.06f);
            float radius=(float)Math.sqrt(x*x+(z-fwd)*(z-fwd)+hTop*hTop+lower*lower);
            if(radius<.45f){weights[j]=0;continue;}
            float w=weights[j];
            if(smoothSurface){
                float error=(float)(.185*Math.tanh((1-radius)/.185));
                float a=w*(.36f+.25f*smooth((.45f-z)/.65f))*error/radius;
                goal[i]+=a*x*h.rx;
                goal[i+1]+=a*hTop*h.ry*smooth((1-y)/.15f);
                goal[i+2]+=a*(z-fwd)*h.rz;
            }
            // The incident triangles have been collected. Reuse weights
            // for the signed ear displacement, which can dip inside the bowl.
            weights[j]=Math.copySign(1f,x)*h.ear(x,y,z)*h.rx*w*earScale;
        }
        // Find a safe gain per anatomical region. Resetting individual
        // vertices causes spikes where finely subdivided faces meet coarser
        // ones. An unsafe ear can now fade without rejecting the whole skull.
        float[] candidate=p.clone();
        float left=1,right=1,skull=1;
        for(int pass=0;pass<28;pass++){
            check();
            for(int k=0;k<active;k++){
                int i=3*list[k];
                candidate[i]=p[i]+skull*(goal[i]-p[i])+(p[i]<h.cx?left:right)*weights[list[k]];
                candidate[i+1]=p[i+1]+skull*(goal[i+1]-p[i+1]);
                candidate[i+2]=p[i+2]+skull*(goal[i+2]-p[i+2]);
            }
            boolean l=false,r=false,base=false;
            for(int k=0;k<nt;k++){
                if((k&8191)==0)check();
                int t=activeTriangles[k],a=3*ids[t],b=3*ids[t+1],c=3*ids[t+2];
                if(safe(p,candidate,a,b,c))continue;
                boolean ear=false;
                for(int u=t;u<t+3;u++){
                    int v=ids[u];
                    if(weights[v]==0)continue;
                    if(p[3*v]<h.cx) {
                        if(left>0){l=true;ear=true;}
                    }else if(right>0){r=true;ear=true;}
                }
                if(!ear)base=true;
            }
            if(!l&&!r&&!base){
                boolean moved=false;
                for(int k=0;k<active;k++){
                    int i=3*list[k];
                    for(int j=i;j<i+3;j++){moved|=candidate[j]!=p[j];p[j]=candidate[j];}
                }
                return moved;
            }
            if(l)left=reduce(left);
            if(r)right=reduce(right);
            if(base)skull=reduce(skull);
        }
        return false;
    }

    private static float reduce(float gain) {
        return gain<.04f?0:gain*.65f;
    }

    /** Angle-weighted normals from marching tetrahedra can retain isolated
     * quantisation bands. Average only on connected neighbours of the shell. */
    static void shade(TripoHeadFrame h,MeshData mesh,int[] offsets,int[] incident,float strength) {
        shade(h,mesh.getPositions(),mesh.getNormals(),mesh.getIndices(),offsets,incident,strength);
    }
    static void shade(TripoHeadFrame h,float[] p,float[] destination,int[] ids,int[] offsets,int[] incident,float strength) {
        float[] normals=destination;
        int n=p.length/3,active=0;
        int[] vertices=new int[n];
        float[] amount=new float[n];
        for(int i=0;i<n;i++){
            int at=3*i;
            float x=(p[at]-h.cx)/h.rx,y=(p[at+1]-h.cy)/h.ry,z=(p[at+2]-h.cz)/h.rz;
            float w=mask(x,y,z);
            if(w<=0)continue;
            amount[i]=smooth(w*2.7f)*.84f*smooth(strength*1.25f)*(1-.56f*h.earWeight(x,y,z));
            vertices[active++]=i;
        }
        float[] scratch=normals.clone();
        for(int pass=0;pass<8;pass++){
            check();
            for(int j=0;j<active;j++){
                int v=vertices[j],a=3*v;
                float x=normals[a],y=normals[a+1],z=normals[a+2],sx=0,sy=0,sz=0;
                for(int k=offsets[v];k<offsets[v+1];k++){
                    int t=incident[k];
                    int b=3*(ids[t]==v?ids[t+1]:ids[t+1]==v?ids[t+2]:ids[t]);
                    sx+=normals[b];sy+=normals[b+1];sz+=normals[b+2];
                }
                float f=amount[v]/Math.max(1,offsets[v+1]-offsets[v]);
                sx=x*(1-amount[v])+f*sx;sy=y*(1-amount[v])+f*sy;sz=z*(1-amount[v])+f*sz;
                float len=(float)Math.sqrt(sx*sx+sy*sy+sz*sz);
                if(len>.1f&&sx*x+sy*y+sz*z>0){
                    scratch[a]=sx/len;scratch[a+1]=sy/len;scratch[a+2]=sz/len;
                }else{scratch[a]=x;scratch[a+1]=y;scratch[a+2]=z;}
            }
            float[] swap=normals;normals=scratch;scratch=swap;
        }
        // Interpolate the derivative of the same low relief used for the ear
        // geometry to avoid a polygonal rim at mobile triangle budgets.
        for(int j=0;j<active;j++){
            int i=3*vertices[j];
            float x=(p[i]-h.cx)/h.rx,y=(p[i+1]-h.cy)/h.ry,z=(p[i+2]-h.cz)/h.rz;
            float w=h.earWeight(x,y,z)*smooth(strength*1.17f)*smooth((Math.abs(normals[i])-.4f)/.5f);
            if(w<=0)continue;
            float slopeY=(h.ear(x,y+.018f,z)-h.ear(x,y-.018f,z))*h.rx/(.036f*h.ry);
            float slopeZ=(h.ear(x,y,z+.012f)-h.ear(x,y,z-.012f))*h.rx/(.024f*h.rz);
            float a=normals[i],b=normals[i+1]-.46f*w*slopeY,c=normals[i+2]-.46f*w*slopeZ;
            float mag=(float)Math.sqrt(a*a+b*b+c*c);
            if(mag>0){normals[i]=a/mag;normals[i+1]=b/mag;normals[i+2]=c/mag;}
        }
        if(normals!=destination)System.arraycopy(normals,0,destination,0,normals.length);
    }

    static boolean safe(float[] src,float[] dst,int a,int b,int c){
        double x=src[b]-src[a],y=src[b+1]-src[a+1],z=src[b+2]-src[a+2];
        double i=src[c]-src[a],j=src[c+1]-src[a+1],k=src[c+2]-src[a+2];
        double u=dst[b]-dst[a],v=dst[b+1]-dst[a+1],w=dst[b+2]-dst[a+2];
        double r=dst[c]-dst[a],s=dst[c+1]-dst[a+1],t=dst[c+2]-dst[a+2];
        if(!edge(x,y,z,u,v,w)||!edge(i,j,k,r,s,t)||!edge(i-x,j-y,k-z,r-u,s-v,t-w))return false;
        double nx=y*k-z*j,ny=z*i-x*k,nz=x*j-y*i;
        double ox=v*t-w*s,oy=w*r-u*t,oz=u*s-v*r;
        double area=nx*nx+ny*ny+nz*nz,dot=nx*ox+ny*oy+nz*oz;
        return area>0 && dot>.12*area && dot*dot>.07*area*(ox*ox+oy*oy+oz*oz);
    }
    private static boolean edge(double x,double y,double z,double u,double v,double w) {
        double old=x*x+y*y+z*z,now=u*u+v*v+w*w;
        return now>=.12*old && now<=3.24*old;
    }
}
