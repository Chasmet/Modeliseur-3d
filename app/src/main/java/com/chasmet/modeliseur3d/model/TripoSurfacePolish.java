package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/**
 * Local relaxation on a consistently wound, welded triangle mesh.
 * Run before UV splitting, then recompute normals. No geometry is committed
 * until every modified face has passed the orientation and area checks.
 */
public final class TripoSurfacePolish {
    private TripoSurfacePolish() {}

    private static void check(int k) {
        if ((k & 4095) == 0 && Thread.currentThread().isInterrupted())
            throw new CancellationException();
    }

    /** Active range 0..1. Returns the number of vertices that actually moved. */
    public static int apply(float[] positions, int[] indices, float strength) {
        if (!(strength > 0) || strength > 1 || positions.length == 0 || indices.length == 0) return 0;
        int n = positions.length / 3;
        if (positions.length % 3 != 0 || indices.length % 3 != 0)
            throw new IllegalArgumentException("Maillage incomplet");
        check(0);
        int[] offsets = new int[n + 1];
        for (int i = 0; i < indices.length; i++) {
            check(i);
            int v = indices[i];
            if (v < 0 || v >= n) throw new IllegalArgumentException("Indice de sommet invalide");
            offsets[v]++;
        }
        for (int i = 0; i < n; i++) {
            check(i);
            if (!(Math.abs(positions[3*i]) <= Float.MAX_VALUE && Math.abs(positions[3*i+1]) <= Float.MAX_VALUE &&
                    Math.abs(positions[3*i+2]) <= Float.MAX_VALUE))
                throw new IllegalArgumentException("Coordonnée non finie");
            offsets[i + 1] += offsets[i];
        }
        int[] corners = new int[indices.length];
        for (int i = 0; i < indices.length; i++) {
            check(i);
            corners[--offsets[indices[i]]] = i;
        }
        float[] p = positions, q = positions.clone(), scratch = new float[p.length], limits = new float[n];
        final int passes = 5;
        for (int pass = 0; pass < passes; pass++) {
            for (int i = 0; i < n; i++) {
                check(i);
                int v = 3*i;
                if (pass > 0 && limits[i] == 0) continue;
                double nx=0, ny=0, nz=0, dx=0, dy=0, dz=0, lengths=0, area=0, sw=0;
                int degree = offsets[i+1] - offsets[i], sum = 0, parity = 0;
                for (int j=offsets[i]; j<offsets[i+1]; j++) {
                    int k = corners[j], local = k % 3;
                    int a = 3*indices[k + (local == 2 ? -2 : 1)];
                    int b = 3*indices[k + (local == 0 ? 2 : -1)];
                    double x=p[a]-p[v], y=p[a+1]-p[v+1], z=p[a+2]-p[v+2];
                    double u=p[b]-p[v], w=p[b+1]-p[v+1], r=p[b+2]-p[v+2];
                    double ax=y*r-z*w, ay=z*u-x*r, az=x*w-y*u;
                    nx+=ax; ny+=ay; nz+=az;
                    // Inverse squared distance keeps close samples together
                    // without an absolute scene-unit threshold.
                    double wt = 1 / (x*x+y*y+z*z+1e-40);
                    sw+=wt; dx+=wt*x; dy+=wt*y; dz+=wt*z;
                    if (pass == 0) {
                        area += Math.sqrt(ax*ax+ay*ay+az*az);
                        lengths += x*x+y*y+z*z;
                        sum += a-b; parity ^= a^b;
                    }
                }
                double nn=nx*nx+ny*ny+nz*nz;
                if (pass == 0) {
                    // In a closed fan the two directed edge lists cancel. Pin
                    // open boundaries, sharp corners and isolated vertices.
                    double coherence = area > 0 ? Math.sqrt(nn)/area : 0;
                    // A tiny reversed face can be invisible in the area
                    // average. Check each cone angle separately.
                    boolean regular = true;
                    for (int j=offsets[i]; j<offsets[i+1]; j++) {
                        int k = corners[j], local = k % 3;
                        int a = 3*indices[k + (local == 2 ? -2 : 1)];
                        int b = 3*indices[k + (local == 0 ? 2 : -1)];
                        double x=p[a]-p[v], y=p[a+1]-p[v+1], z=p[a+2]-p[v+2];
                        double u=p[b]-p[v], w=p[b+1]-p[v+1], r=p[b+2]-p[v+2];
                        double ax=y*r-z*w, ay=z*u-x*r, az=x*w-y*u;
                        double dot=nx*ax+ny*ay+nz*az;
                        if (!(dot > 0 && dot*dot > .12 * nn*(ax*ax+ay*ay+az*az))) {
                            regular = false;
                            break;
                        }
                    }
                    if (regular && degree >= 3 && sum == 0 && parity == 0 && coherence > .72) {
                        double soft = Math.min(1, (coherence-.72)/.18);
                        limits[i] = (float)(.63 * Math.sqrt(lengths/degree) * soft * strength);
                    }
                }
                double limit = limits[i];
                if (limit == 0 || !(nn > 0)) {
                    q[v]=p[v]; q[v+1]=p[v+1]; q[v+2]=p[v+2];
                    continue;
                }
                // Move only along the local area normal so the photograph
                // does not slide sideways over the surface.
                double step = .77*strength*(dx*nx+dy*ny+dz*nz)/(sw*nn);
                double x=(p[v]-positions[v])+nx*step;
                double y=(p[v+1]-positions[v+1])+ny*step;
                double z=(p[v+2]-positions[v+2])+nz*step;
                double length2=x*x+y*y+z*z;
                double gain = length2 > limit*limit ? limit/Math.sqrt(length2) : 1;
                q[v]=(float)(positions[v]+gain*x);
                q[v+1]=(float)(positions[v+1]+gain*y);
                q[v+2]=(float)(positions[v+2]+gain*z);
            }
            float[] swap=p; p=q; q=pass==0?scratch:swap;
            if (pass==0) {
                // Keep hard boundaries fixed. Their first ring must still be
                // able to relax a little, otherwise a visible stair survives
                // along every narrow triangle from tetrahedral extraction.
                taperRing(positions, p, indices, limits);
                System.arraycopy(positions,0,q,0,q.length);
            }
        }
        // Tetrahedral extraction can leave nearly coincident vertices.
        // Transfer displacement between them rather than collapsing an edge.
        for (int pass=0; pass<30; pass++) {
            boolean valid = true;
            for (int t=0; t<indices.length; t+=3) {
                check(t);
                int k=(pass&1)==0?t:indices.length-3-t;
                int a=indices[k]*3, b=indices[k+1]*3, c=indices[k+2]*3;
                if (safe(positions,p,a,b,c)) continue;
                valid=false;
                for (int d=0; d<3; d++) {
                    float avg = pass<14 ? ((p[a+d]-positions[a+d])+(p[b+d]-positions[b+d])+
                            (p[c+d]-positions[c+d]))/3f : 0;
                    p[a+d]=positions[a+d]+(limits[a/3]>0?avg:0);
                    p[b+d]=positions[b+d]+(limits[b/3]>0?avg:0);
                    p[c+d]=positions[c+d]+(limits[c/3]>0?avg:0);
                }
            }
            if (valid) {
                int moved=0;
                for (int v=0; v<p.length; v+=3) {
                    if (p[v]!=positions[v] || p[v+1]!=positions[v+1] || p[v+2]!=positions[v+2]) moved++;
                }
                check(0);
                System.arraycopy(p,0,positions,0,p.length);
                return moved;
            }
        }
        return 0;
    }

    private static void taperRing(float[] positions, float[] p, int[] indices, float[] limits) {
        for(int i=0;i<indices.length;i+=3) {
            check(i);
            int a=indices[i],b=indices[i+1],c=indices[i+2];
            if(limits[a]==0 || limits[b]==0 || limits[c]==0) {
                // A distinct temporary mark keeps this independent of triangle order.
                if(limits[a]>0) limits[a]*=-1;
                if(limits[b]>0) limits[b]*=-1;
                if(limits[c]>0) limits[c]*=-1;
            }
        }
        for(int i=0;i<limits.length;i++) if(limits[i]<0) {
            // Undo the temporary mark and cap displacement at 15% of
            // the normal limit. Restart this ring from its original sample.
            limits[i]*=-.15f;
            int k=3*i;
            p[k]=positions[k]; p[k+1]=positions[k+1]; p[k+2]=positions[k+2];
        }
    }

    private static boolean safe(float[] p,float[] q,int a,int b,int c) {
        double x=p[b]-p[a],y=p[b+1]-p[a+1],z=p[b+2]-p[a+2];
        double u=p[c]-p[a],v=p[c+1]-p[a+1],w=p[c+2]-p[a+2];
        double nx=y*w-z*v,ny=z*u-x*w,nz=x*v-y*u;
        double X=q[b]-q[a],Y=q[b+1]-q[a+1],Z=q[b+2]-q[a+2];
        double U=q[c]-q[a],V=q[c+1]-q[a+1],W=q[c+2]-q[a+2];
        double mx=Y*W-Z*V,my=Z*U-X*W,mz=X*V-Y*U;
        double before=nx*nx+ny*ny+nz*nz, after=mx*mx+my*my+mz*mz, dot=nx*mx+ny*my+nz*mz;
        if (!(before>0)) return before==0 && after==0;
        return dot>0 && dot*dot>.35*before*after && after>.10*before && after<9*before &&
                lengthOk(x,y,z,X,Y,Z) && lengthOk(u,v,w,U,V,W) && lengthOk(x-u,y-v,z-w,X-U,Y-V,Z-W);
    }

    private static boolean lengthOk(double x,double y,double z,double X,double Y,double Z) {
        double before=x*x+y*y+z*z, after=X*X+Y*Y+Z*Z;
        return after<4*before && after>.16*before;
    }

    /** Finish recomputed vertex normals, respecting hard creases and disconnected parts. */
    public static void shade(float[] positions,int[] indices,float[] normals,float strength) {
        if (!(strength>0) || strength>1 || indices.length==0) return;
        if (normals.length!=positions.length || normals.length%3!=0 || indices.length%3!=0)
            throw new IllegalArgumentException("Normales ou indices incomplets");
        check(0);
        float[] next=new float[positions.length], src=normals.clone();
        for (int pass=0;pass<4;pass++) {
            java.util.Arrays.fill(next,0f);
            for (int i=0;i<indices.length;i++) {
                check(i);
                int u=indices[i], v=indices[i%3==2?i-2:i+1];
                if (u<0 || v<0 || u>=src.length/3 || v>=src.length/3)
                    throw new IllegalArgumentException("Indice de sommet invalide");
                int a=u*3,b=v*3;
                float dot=src[a]*src[b]+src[a+1]*src[b+1]+src[a+2]*src[b+2];
                float f=Math.max(0,Math.min(1,(dot-.42f)*3));
                next[a]+=f*src[b]; next[a+1]+=f*src[b+1]; next[a+2]+=f*src[b+2];
            }
            for (int i=0;i<next.length;i+=3) {
                float gain=.78f*strength;
                float x=next[i]*gain+6*(1-gain)*src[i];
                float y=next[i+1]*gain+6*(1-gain)*src[i+1];
                float z=next[i+2]*gain+6*(1-gain)*src[i+2];
                float len=(float)Math.sqrt(x*x+y*y+z*z);
                if(len>0 && x*normals[i]+y*normals[i+1]+z*normals[i+2]>.65f*len) {
                    next[i]=x/len; next[i+1]=y/len; next[i+2]=z/len;
                } else {
                    next[i]=src[i]; next[i+1]=src[i+1]; next[i+2]=src[i+2];
                }
            }
            float[] swap=src; src=next; next=swap;
        }
        check(0);
        System.arraycopy(src,0,normals,0,normals.length);
    }
}
