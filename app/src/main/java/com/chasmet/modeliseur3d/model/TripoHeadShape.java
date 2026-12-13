package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/** Bounded, local surface relaxation after the front has been fitted.
 * Uses the existing incident triangle index. No welding or change of topology. */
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
        return smooth((Math.max(Math.abs(x),Math.abs(y))-.57f)*4+smooth((.55f-z)*5))*Math.max(side,crown)*smooth((y+.86f)/.38f)*smooth((1.0f-y)/.10f)
                *smooth((1.36f+z)/.20f)*smooth((radius-.19f)/.34f)*smooth((2.02f-radius)/.51f);
    }

    static boolean apply(TripoHeadFrame h,float[] p,int[] ids,int[] offsets,int[] incident,
                         float strength,boolean smoothSurface) {
        if(h==null||!(strength>0&&strength<=1))return false;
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
            float fwd=.10f*hTop;
            float radius=(float)Math.sqrt(x*x+(z-fwd)*(z-fwd)+hTop*hTop);
            if(radius<.45f)continue;
            float w=weights[j];
            if(smoothSurface){
                float error=(float)(.185*Math.tanh((1-radius)/.185));
                float a=w*.34f*error/radius;
                goal[i]+=a*x*h.rx;
                goal[i+1]+=a*hTop*h.ry*smooth((1-y)/.15f);
                goal[i+2]+=a*(z-fwd)*h.rz;
            }
            goal[i]+=Math.copySign(1f,x)*h.ear(x,y,z)*h.rx*w;
        }
        if(smoothSurface){
            float[] tmp=goal.clone();
            for(int pass=0;pass<8;pass++){
                check();
                for(int k=0;k<active;k++){
                    int v=list[k],i=v*3;
                    double sx=0,sy=0,sz=0,sw=0;
                    for(int it=offsets[v];it<offsets[v+1];it++){
                        int t=incident[it];
                        int u=3*(ids[t]==v?ids[t+1]:ids[t+1]==v?ids[t+2]:ids[t]);
                        double dx=goal[u]-goal[i],dy=goal[u+1]-goal[i+1],dz=goal[u+2]-goal[i+2];
                        double w=1.0/Math.sqrt(dx*dx+dy*dy+dz*dz+1e-20);
                        sx+=w*dx;sy+=w*dy;sz+=w*dz;sw+=w;
                    }
                    if(sw==0)continue;
                    float x=(p[i]-h.cx)/h.rx,y=(p[i+1]-h.cy)/h.ry,z=(p[i+2]-h.cz)/h.rz;
                    float a=weights[v]*.55f*(1-.65f*h.earWeight(x,y,z));
                    tmp[i]=goal[i]+a*(float)(sx/sw);
                    tmp[i+1]=goal[i+1]+a*(float)(sy/sw);
                    tmp[i+2]=goal[i+2]+a*(float)(sz/sw);
                }
                float[] swap=tmp;tmp=goal;goal=swap;
            }
        }
        // A damped least-squares projection keeps adjacent points moving
        // together even on skinny triangles at the face subdivision boundary.
        for(int pass=0;pass<20;pass++){
            check();
            int failures=0;
            for(int k=0;k<nt;k++){
                int t=activeTriangles[(pass&1)==0?k:nt-k-1];
                int a=3*ids[t],b=3*ids[t+1],c=3*ids[t+2];
                if(safe(p,goal,a,b,c))continue;
                failures++;
                relax(goal,p,weights,a,b,c,.50f);
            }
            if(failures==0)break;
        }
        // Final deterministic local rollback. Every changing triangle is
        // checked again after neighbouring corrections, before publishing.
        for(int pass=0;pass<24;pass++){
            check();
            int bad=0;
            for(int k=0;k<nt;k++){
                int t=activeTriangles[k],a=3*ids[t],b=3*ids[t+1],c=3*ids[t+2];
                if(safe(p,goal,a,b,c))continue;
                bad++;
                for(int l=0;l<3;l++) {
                    int i=3*ids[t+l];
                    for(int d=i;d<i+3;d++)goal[d]=pass<12?.78f*goal[d]+.22f*p[d]:p[d];
                }
            }
            if(bad==0){
                if(smoothSurface)polish(h,goal,p,weights,list,active,offsets,incident,ids);
                boolean moved=false;
                for(int k=0;k<active;k++){
                    int i=3*list[k];
                    for(int j=i;j<i+3;j++){moved|=goal[j]!=p[j];p[j]=goal[j];}
                }
                return moved;
            }
        }
        return false;
    }

    // Reduce residual folds after the constrained warp. Each pass projects
    // the local centroid onto the area normal to avoid tangential shrinkage.
    private static void polish(TripoHeadFrame h,float[] q,float[] base,float[] weights,
            int[] list,int active,int[] offsets,int[] incident,int[] ids){
        for(int pass=0;pass<7;pass++){
            check();
            for(int j=0;j<active;j++){
                int v=list[(pass&1)==0?j:active-1-j],i=v*3;
                float px=q[i],py=q[i+1],pz=q[i+2];
                float x=(px-h.cx)/h.rx,y=(py-h.cy)/h.ry,z=(pz-h.cz)/h.rz;
                float gain=weights[v]*(1-.95f*h.earWeight(x,y,z));
                if(gain<.03f)continue;
                double sx=0,sy=0,sz=0,sw=0,nx=0,ny=0,nz=0;
                for(int k=offsets[v];k<offsets[v+1];k++){
                    int t=incident[k],c=ids[t]==v?0:ids[t+1]==v?1:2;
                    int a=3*ids[t+(c+1)%3],b=3*ids[t+(c+2)%3];
                    double u=q[a]-px,r=q[a+1]-py,w=q[a+2]-pz;
                    double f=q[b]-px,g=q[b+1]-py,l=q[b+2]-pz;
                    nx+=r*l-w*g;ny+=w*f-u*l;nz+=u*g-r*f;
                    double wt=1.0/Math.sqrt(u*u+r*r+w*w+1e-20);
                    sx+=wt*u;sy+=wt*r;sz+=wt*w;sw+=wt;
                }
                double d=sw*(nx*nx+ny*ny+nz*nz);
                if(d<1e-28)continue;
                double scale=.89*gain*(nx*sx+ny*sy+nz*sz)/d;
                for(int trial=0;trial<5;trial++){
                    q[i]=(float)(px+nx*scale);q[i+1]=(float)(py+ny*scale);q[i+2]=(float)(pz+nz*scale);
                    boolean ok=true;
                    for(int k=offsets[v];k<offsets[v+1];k++){
                        int t=incident[k];
                        if(!safe(base,q,3*ids[t],3*ids[t+1],3*ids[t+2])){ok=false;break;}
                    }
                    if(ok)break;
                    q[i]=px;q[i+1]=py;q[i+2]=pz;scale*=.5;
                }
            }
        }
    }

    private static void relax(float[] q,float[] p,float[] weights,int a,int b,int c,float step){
        for(int k=0;k<3;k++){
            float mean=((q[a+k]-p[a+k])+(q[b+k]-p[b+k])+(q[c+k]-p[c+k]))/3;
            if(weights[a/3]>.0001f)q[a+k]+=step*(mean-(q[a+k]-p[a+k]));
            if(weights[b/3]>.0001f)q[b+k]+=step*(mean-(q[b+k]-p[b+k]));
            if(weights[c/3]>.0001f)q[c+k]+=step*(mean-(q[c+k]-p[c+k]));
        }
    }

    /** Angle-weighted normals from marching tetrahedra can retain isolated
     * quantisation bands. Average only on connected neighbours of the shell. */
    static void shade(TripoHeadFrame h,MeshData mesh,int[] offsets,int[] incident,float strength) {
        float[] p=mesh.getPositions(),normals=mesh.getNormals();
        int[] ids=mesh.getIndices();
        int n=p.length/3,active=0;
        int[] vertices=new int[n];
        float[] amount=new float[n];
        for(int i=0;i<n;i++){
            int at=3*i;
            float x=(p[at]-h.cx)/h.rx,y=(p[at+1]-h.cy)/h.ry,z=(p[at+2]-h.cz)/h.rz;
            float w=mask(x,y,z);
            if(w<=0)continue;
            amount[i]=smooth(w*2.7f)*.84f*smooth(strength*1.25f)*(1-.95f*h.earWeight(x,y,z));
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
        if(normals!=mesh.getNormals())System.arraycopy(normals,0,mesh.getNormals(),0,normals.length);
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
