package com.chasmet.modeliseur3d.model;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/**
 * Fit a relative face surface to TripoSR without grafting a second mesh.
 * Positions are expressed in the exact coordinate frame of the close-up UVs.
 * Input and output keep the same XY projection, topology and vertex order.
 */
public final class TripoFaceRelief {
    public static final String METHOD="Face Mesh · 468 repères";
    private static final int GRID=160;
    private final float[] depth = new float[GRID*GRID];
    private final float[] support = new float[GRID*GRID];
    private final float span;
    private final float[] landmarks;
    private final boolean allowHead;

    private TripoFaceRelief(float span,float[] xyz,boolean allowHead) {
        this.span=span;
        landmarks=xyz.clone();
        this.allowHead=allowHead;
    }

    /** A face recovered from a tighter crop is not evidence about the skull. */
    public boolean allowsHeadCompletion() { return allowHead; }

    /** A few visual anchors only. Never hand the private model array to the UI. */
    public float[] previewPoints(){
        int[] anchors={10,234,454,33,133,362,263,1,61,291,152};
        float[] points=new float[anchors.length*2];
        for(int i=0;i<anchors.length;i++){
            points[2*i]=u(anchors[i]);points[2*i+1]=v(anchors[i]);
        }
        return points;
    }

    float u(int landmark) { return landmarks[landmark*3]; }
    float v(int landmark) { return landmarks[landmark*3+1]; }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    static TripoFaceRelief create(float[] xyz, byte[] triangles) {
        return create(xyz,triangles,true);
    }

    static TripoFaceRelief create(float[] xyz, byte[] triangles,boolean allowHead) {
        check();
        if (xyz.length!=468*3 || triangles.length!=898*6) return null;
        for (float v : xyz) if (!Float.isFinite(v) || Math.abs(v)>2) return null;
        // Reject profiles, tiny subjects and implausible predictions before changing anything.
        float eyes=xyz[263*3]-xyz[33*3], nose=(xyz[3]-xyz[33*3])/Math.max(.001f,eyes);
        float span=xyz[454*3]-xyz[234*3];
        if (eyes<.17f || eyes>.90f || span<.30f || span>1.3f ||
                Math.abs(xyz[263*3+1]-xyz[33*3+1])>eyes*.4f ||
                nose<.20f || nose>.80f || xyz[4]<.16f || xyz[4]>.77f ||
                xyz[152*3+1]-xyz[10*3+1]<.31f ||
                xyz[5] <= (xyz[33*3+2]+xyz[263*3+2])*.5f) return null;
        TripoFaceRelief face=new TripoFaceRelief(span,xyz,allowHead);
        Arrays.fill(face.depth,Float.NEGATIVE_INFINITY);
        ByteBuffer indices=ByteBuffer.wrap(triangles);
        while (indices.hasRemaining()) {
            int a=indices.getShort()&65535,b=indices.getShort()&65535,c=indices.getShort()&65535;
            if (Math.max(a,Math.max(b,c))>=468) return null;
            face.draw(xyz,3*a,3*b,3*c);
        }
        return face.complete() ? face : null;
    }

    private void draw(float[] p,int a,int b,int c) {
        float ax=p[a]*(GRID-1), bx=p[b]*(GRID-1), cx=p[c]*(GRID-1);
        float ay=p[a+1]*(GRID-1), by=p[b+1]*(GRID-1), cy=p[c+1]*(GRID-1);
        float det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy);
        if (Math.abs(det)<.00001f) return;
        int left=Math.max(0,(int)Math.min(ax,Math.min(bx,cx)));
        int right=Math.min(GRID-1,(int)Math.max(ax,Math.max(bx,cx)));
        int top=Math.max(0,(int)Math.min(ay,Math.min(by,cy)));
        int bottom=Math.min(GRID-1,(int)Math.max(ay,Math.max(by,cy)));
        for(int y=top;y<=bottom;y++) for(int x=left;x<=right;x++) {
            float u=((by-cy)*(x-cx)+(cx-bx)*(y-cy))/det;
            float v=((cy-ay)*(x-cx)+(ax-cx)*(y-cy))/det;
            float w=1-u-v;
            if (Math.min(u,Math.min(v,w)) < -.0001f) continue;
            int at=y*GRID+x;
            depth[at]=Math.max(depth[at],p[a+2]*u+p[b+2]*v+p[c+2]*w);
        }
    }

    private static float smooth(float t) {
        t=Math.min(1,Math.max(0,t));
        return t*t*(3-2*t);
    }

    private boolean complete() {
        // Fill only the internal gaps (eyes and mouth). Never extend outside the face.
        int count=0;
        for (int y=1;y<GRID-1;y++) {
            int last=-1;
            for (int x=1;x<GRID-1;x++) {
                int i=y*GRID+x;
                if (!Float.isFinite(depth[i])) continue;
                if (last>=0) for(int j=last+1;j<i;j++)
                    depth[j]=depth[last]+(depth[i]-depth[last])*(j-last)/(i-last);
                last=i; count++;
            }
        }
        if (count < GRID*GRID/16) return false;
        // Feather at the boundary, including the edges of a partially clipped crop.
        for(int i=GRID+1;i<depth.length-GRID-1;i++)
            if (i%GRID>0 && i%GRID<GRID-1 && Float.isFinite(depth[i]))
                support[i]=1+Math.min(support[i-1],support[i-GRID]);
        for(int i=depth.length-GRID-2;i>GRID;i--)
            support[i]=Math.min(support[i],1+Math.min(support[i+1],support[i+GRID]));
        for(int i=0;i<depth.length;i++) {
            support[i]=smooth((support[i]-1)/(span*GRID*.21f));
            if (!Float.isFinite(depth[i])) depth[i]=0;
        }
        float[] temp=new float[depth.length];
        for(int pass=0;pass<3;pass++) {
            for(int i=GRID+1;i<depth.length-GRID-1;i++) {
                temp[i]=(4*depth[i]+depth[i-1]+depth[i+1]+depth[i-GRID]+depth[i+GRID])*.125f;
            }
            System.arraycopy(temp,0,depth,0,depth.length);
        }
        return true;
    }

    private static float sample(float[] values,float u,float v) {
        float x=u*(GRID-1),y=v*(GRID-1);
        int x0=Math.min(GRID-2,(int)x),y0=Math.min(GRID-2,(int)y);
        float dx=x-x0,dy=y-y0;
        int at=y0*GRID+x0;
        return (values[at]*(1-dx)+values[at+1]*dx)*(1-dy)
                +(values[at+GRID]*(1-dx)+values[at+GRID+1]*dx)*dy;
    }

    /** uv contains -1 for excluded, hidden or rear vertices. A failed fit leaves
     * the input untouched. Only a fully validated solution is committed. */
    boolean fit(float[] p, int[] ids, float[] uv, float width, float strength) {
        check();
        if (!Float.isFinite(width) || width<=0 || !Float.isFinite(strength) ||
                strength<=0 || strength>1 || uv.length!=p.length/3*2) return false;
        // A tight crop on coarse geometry can be valid at a smaller displacement.
        // Each attempt starts from the original mesh and keeps every safety check.
        if (fitOnce(p,ids,uv,width,strength)) return true;
        if (allowHead || strength<.1f) return false;
        return fitOnce(p,ids,uv,width,.5f*strength) || fitOnce(p,ids,uv,width,.25f*strength);
    }

    private boolean fitOnce(float[] p,int[] ids,float[] uv,float width,float strength) {
        check();
        int n=p.length/3, hits=0;
        float[] dz=new float[n], weights=new float[n], offsets=new float[n];
        float scale=.87f*width;
        for(int j=0;j<n;j++) {
            if ((j&4095)==0) check();
            float u=uv[2*j],v=uv[2*j+1];
            if (!(u>0 && v>0 && u<1 && v<1)) continue;
            float weight=sample(support,u,v);
            if (weight<=0) continue;
            weights[j]=weight;
            dz[j]=scale*sample(depth,u,v)-p[3*j+2];
            if(weight>.75f) offsets[hits++]=-dz[j];
        }
        if (hits<24) return false;
        Arrays.sort(offsets,0,hits);
        float origin=offsets[hits/2];
        if (offsets[hits*9/10]-offsets[hits/10] > .50f*span*width) return false;
        float limit=.22f*width*span;
        for(int j=0;j<n;j++) if(weights[j]>0) {
            dz[j]=Math.max(-limit,Math.min(limit,dz[j]+origin))*weights[j]*smooth(Math.min(1,1.08f*strength));
        }
        return constrain(p,ids,weights,dz,limit*strength);
    }

    // With XY held fixed, the dot product between old and new triangle normals
    // is linear in the three Z offsets. Project violations onto that half space
    // together, so arbitrarily small triangles can move as a group.
    private static boolean constrain(float[] p,int[] ids,float[] weights,float[] dz,float cap) {
        int[] active=new int[ids.length/3];
        int count=0;
        for (int i=0;i<ids.length;i+=3)
            if (weights[ids[i]]+weights[ids[i+1]]+weights[ids[i+2]]>0) active[count++]=i;
        for(int j=0;j<dz.length;j++) dz[j]=Math.max(-cap,Math.min(cap,dz[j]));
        float[] next=p.clone();
        for (int pass=0;pass<88;pass++) {
            check();
            // A difficult crop can fall back to a smaller, still coherent warp.
            if(pass>=36 && pass%8==4)
                for(int j=0;j<dz.length;j++) dz[j]*=.90f;
            int bad=0;
            for(int k=0;k<count;k++) {
                int t=active[k],a=ids[t],b=ids[t+1],c=ids[t+2];
                double ux=(double)p[b*3]-p[a*3],uy=(double)p[b*3+1]-p[a*3+1],uz=(double)p[b*3+2]-p[a*3+2];
                double vx=(double)p[c*3]-p[a*3],vy=(double)p[c*3+1]-p[a*3+1],vz=(double)p[c*3+2]-p[a*3+2];
                bad+=boundEdge(p,dz,weights,cap,a,b,ux*ux+uy*uy+uz*uz);
                bad+=boundEdge(p,dz,weights,cap,a,c,vx*vx+vy*vy+vz*vz);
                double wx=vx-ux,wy=vy-uy,wz=vz-uz;
                bad+=boundEdge(p,dz,weights,cap,b,c,wx*wx+wy*wy+wz*wz);
                double nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
                double area=nx*nx+ny*ny+nz*nz;
                double gb=ny*vx-nx*vy,gc=nx*uy-ny*ux,ga=-gb-gc;
                // Check the actual rounded positions to be written to the GLB.
                double dot=area+ga*((double)(p[3*a+2]+dz[a])-p[3*a+2])
                        +gb*((double)(p[3*b+2]+dz[b])-p[3*b+2])
                        +gc*((double)(p[3*c+2]+dz[c])-p[3*c+2]);
                if (dot>=.08*area) continue;
                bad++;
                double den=ga*ga*weights[a]+gb*gb*weights[b]+gc*gc*weights[c];
                if(den<=0) return false;
                double step=(.28*area-dot)/den;
                dz[a]=bounded(dz[a]+step*ga*weights[a],cap);
                dz[b]=bounded(dz[b]+step*gb*weights[b],cap);
                dz[c]=bounded(dz[c]+step*gc*weights[c],cap);
            }
            if (bad==0) {
                for(int j=0;j<dz.length;j++) next[3*j+2]+=dz[j];
                System.arraycopy(next,0,p,0,next.length);
                return true;
            }
        }
        return false;
    }

    // An outward-facing triangle can still become a long needle. Limit the
    // change of depth across each edge relative to its original length.
    private static int boundEdge(float[] p,float[] dz,float[] weights,float cap,int a,int b,double length2) {
        double delta=((double)(p[3*a+2]+dz[a])-p[3*a+2])-((double)(p[3*b+2]+dz[b])-p[3*b+2]);
        if(delta*delta<=1.35*1.35*length2 || weights[a]+weights[b]==0)return 0;
        double step=(delta-Math.copySign(1.05*Math.sqrt(length2),delta))/(weights[a]+weights[b]);
        dz[a]=bounded(dz[a]-step*weights[a],cap);
        dz[b]=bounded(dz[b]+step*weights[b],cap);
        return 1;
    }

    private static float bounded(double delta,float cap) {
        return (float)Math.max(-cap,Math.min(cap,delta));
    }
}
