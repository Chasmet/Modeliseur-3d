package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;

/**
 * Builds a closed mesh from an observed cutout and optional relative depth.
 * The visible outline is measured. The hidden half is a rounded estimate.
 * X points right, Y points up and the original camera looks toward -Z.
 */
public final class ExpressVolume {
    private static final int CUT = 80;
    private static final float DIAGONAL = 1.414214f;
    private ExpressVolume() {}

    public static MeshData build(Bitmap image, OfflineDepthField depth, boolean fine,
                                 boolean smooth, Runnable check) {
        check.run();
        if (image == null || image.isRecycled() || image.getWidth() < 3 || image.getHeight() < 3)
            throw new IllegalArgumentException("Détourage absent ou trop petit.");
        int w = image.getWidth(), h = image.getHeight();
        if ((long) w * h > 2048L * 2048L)
            throw new IllegalArgumentException("Image trop grande pour le volume rapide.");
        int[] pixels = new int[w*h];
        image.getPixels(pixels, 0, w, 0, 0, w, h);
        boolean low = Runtime.getRuntime().maxMemory() < 256L * 1024 * 1024;
        int target = low ? 80000 : fine ? 156000 : 106000;
        int side = Math.min(Math.max(w,h), low ? 320 : fine ? 464 : 352);
        // Budget the exact triangle count before allocating the mesh.
        while (true) {
            check.run();
            float scale = (float) side / Math.max(w,h);
            Grid grid = new Grid(Math.max(4,Math.round(w*scale)), Math.max(4,Math.round(h*scale)));
            grid.sample(pixels, w, h, check);
            grid.keepSubject(check);
            int triangles = grid.countFaces();
            if (triangles <= target) {
                grid.shape(depth, smooth, check);
                return grid.mesh(triangles, check);
            }
            side = Math.max(8, (int) (side * .96 * Math.sqrt((double) target / triangles)));
        }
    }

    private static final class Grid {
        final int width, height, stride, count;
        final int[] alpha;
        int occupied;
        float[] center, radius;
        Grid(int width,int height) {
            this.width=width; this.height=height; stride=width+2; count=stride*(height+2);
            alpha=new int[count]; // empty outer ring closes cropped edges too
        }
        void sample(int[] pixels,int w,int h,Runnable check) {
            for(int y=0;y<height;y++) {
                if ((y&15)==0) check.run();
                for(int x=0;x<width;x++) {
                    int sum=0;
                    for(int j=0;j<3;j++) {
                        int row=((6*y+2*j+1)*h/(6*height))*w;
                        for(int i=0;i<3;i++) sum+=pixels[row+(6*x+2*i+1)*w/(6*width)]>>>24;
                    }
                    alpha[(y+1)*stride+x+1]=sum/9;
                }
            }
        }
        void keepSubject(Runnable check) {
            int[] labels=new int[count], queue=new int[count];
            int best=0;
            for(int start=stride;start<count-stride;start++) {
                if ((start&8191)==0) check.run();
                if (alpha[start]<CUT || labels[start]!=0) continue;
                int tail=1; queue[0]=start; labels[start]=start;
                for(int head=0;head<tail;head++) {
                    if ((head&8191)==0) check.run();
                    int k=queue[head];
                    for(int row=k-stride;row<=k+stride;row+=stride) {
                        for(int p=row-1;p<=row+1;p++) {
                            if (labels[p]==0 && alpha[p]>=CUT) {
                                labels[p]=start; queue[tail++]=p;
                            }
                        }
                    }
                }
                if (tail>occupied) {best=start;occupied=tail;}
            }
            if (occupied<8) throw new IllegalArgumentException("Silhouette trop petite ou vide.");
            for(int i=0;i<count;i++) if (labels[i]!=0 && labels[i]!=best) alpha[i]=0;
        }
        int countFaces() {
            int faces=0;
            for(int y=0;y<=height;y++) for(int x=0;x<=width;x++) {
                int i=y*stride+x;
                int a=alpha[i]>=CUT?1:0, b=alpha[i+stride]>=CUT?1:0;
                int c=alpha[i+stride+1]>=CUT?1:0, d=alpha[i+1]>=CUT?1:0;
                int corners=a+b+c+d;
                if(corners!=0) faces+=2*(corners+(a^b)+(b^c)+(c^d)+(d^a)-2);
            }
            return faces;
        }
        // Local radii from the widths of horizontal runs. Split arms, fingers and
        // legs have their own thickness instead of inheriting the torso's width.
        void shape(OfflineDepthField depth, boolean smooth, Runnable check) {
            center=new float[count];radius=new float[count];
            float[] distance=new float[count], temp=new float[count];
            float unit=2f/Math.max(width,height);
            float maxRadius=width<height*.83f ? .148f : .32f;
            float mean=0;
            for(int y=1;y<=height;y++) {
                check.run();
                int end=y*stride+width;
                for(int i=y*stride+1;i<=end;) {
                    if(alpha[i]<CUT) {i++; continue;}
                    int from=i;
                    while(alpha[i]>=CUT) i++;
                    float r=Math.min(maxRadius,Math.max(unit*.65f,(i-from)*unit*.48f));
                    for(int k=from;k<i;k++) {
                        radius[k]=r;
                        distance[k]=Math.min(1+Math.min(distance[k-1],distance[k-stride]),
                            DIAGONAL+Math.min(distance[k-stride-1],distance[k-stride+1]));
                        if(depth!=null) {
                            center[k]=depth.sample((k%stride-.5f)/width,(y-.5f)/height);
                            mean+=center[k];
                        }
                    }
                }
            }
            mean/=occupied;
            for(int k=count-stride-1;k>=stride;k--) if(alpha[k]>=CUT) {
                distance[k]=Math.min(distance[k],Math.min(1+Math.min(distance[k+1],distance[k+stride]),
                    DIAGONAL+Math.min(distance[k+stride-1],distance[k+stride+1])));
                center[k]=(center[k]-mean)*.115f;
            }
            // Blend shoulder and wrist transitions, never diffuse across the background.
            filter(radius,temp,6,check);
            if(depth!=null) filter(center,temp,smooth?4:2,check);
            for(int k=stride;k<count-stride;k++) if(alpha[k]>=CUT) {
                float r=radius[k], u=Math.min(1f,(distance[k]-.5f)*unit/r);
                radius[k]=r*(float)Math.sqrt(u*(2-u));
            }
            if(smooth) filter(radius,temp,2,check);
        }
        void filter(float[] values,float[] temp,int passes,Runnable check) {
            for(int pass=0;pass<passes;pass++) {
                check.run();
                for(int i=stride;i<count-stride;i++) if(alpha[i]>=CUT) {
                    float sum=values[i]*2;int n=2;
                    if(alpha[i-1]>=CUT){sum+=values[i-1];n++;}
                    if(alpha[i+1]>=CUT){sum+=values[i+1];n++;}
                    if(alpha[i-stride]>=CUT){sum+=values[i-stride];n++;}
                    if(alpha[i+stride]>=CUT){sum+=values[i+stride];n++;}
                    temp[i]=sum/n;
                }
                System.arraycopy(temp,0,values,0,count);
            }
        }
        int[] horizontal,vertical,inner;
        float[] pos;
        int next;
        int vertex(float x,float y,float z) {
            float u=2f/Math.max(width,height);
            int k=next++;
            pos[3*k]=(x-.5f-width*.5f)*u;
            pos[3*k+1]=(.5f+height*.5f-y)*u;
            pos[3*k+2]=z;
            return k;
        }
        // The two sides share a single interpolated contour vertex per crossed edge.
        int rim(int a,int b) {
            int k=Math.min(a,b);
            int[] cache=Math.abs(a-b)==1?horizontal:vertical;
            if(cache[k]!=0) return cache[k];
            float t=Math.max(.10f,Math.min(.90f,(CUT-alpha[a])/(float)(alpha[b]-alpha[a])));
            return cache[k]=vertex((1-t)*(a%stride)+t*(b%stride),(1-t)*(a/stride)+t*(b/stride),
                                   alpha[a]>=CUT?center[a]:center[b]);
        }
        MeshData mesh(int faces,Runnable check) {
            int edges=0;
            for(int i=stride;i<count-stride;i++) if(alpha[i]>=CUT) {
                if(alpha[i-1]<CUT)edges++;
                if(alpha[i+1]<CUT)edges++;
                if(alpha[i-stride]<CUT)edges++;
                if(alpha[i+stride]<CUT)edges++;
            }
            pos=new float[(2*occupied+edges)*3];
            horizontal=new int[count];vertical=new int[count];inner=new int[count];
            for(int i=stride;i<count-stride;i++) if(alpha[i]>=CUT) {
                inner[i]=vertex(i%stride,i/stride,center[i]+radius[i]);
                vertex(i%stride,i/stride,center[i]-radius[i]);
            }
            int[] ids=new int[faces*3], corners=new int[4], f=new int[6], b=new int[6];
            int cursor=0;
            for(int y=0;y<=height;y++) {
                if ((y&15)==0) check.run();
                for(int x=0;x<=width;x++) {
                    int i=y*stride+x;
                    corners[0]=i;corners[1]=i+stride;corners[2]=i+stride+1;corners[3]=i+1;
                    int first=0;
                    while(first<4 && alpha[corners[first]]<CUT)first++;
                    if(first==4)continue;
                    // Inside corners and edge intersections form a convex polygon.
                    // An alternating cell joins both foreground corners, consistently
                    // with the 8-connected selection. Fan from an interior vertex
                    // so front and back cannot overlap in a narrow fingertip.
                    int n=0;
                    for(int j=first;j<first+4;j++) {
                        int a=corners[j&3],c=corners[(j+1)&3];
                        if(alpha[a]>=CUT) {f[n]=inner[a];b[n++]=inner[a]+1;}
                        if((alpha[a]>=CUT)!=(alpha[c]>=CUT)) {f[n]=b[n]=rim(a,c);n++;}
                    }
                    for(int j=1;j<n-1;j++) {
                        ids[cursor++]=f[0];ids[cursor++]=f[j];ids[cursor++]=f[j+1];
                        ids[cursor++]=b[0];ids[cursor++]=b[j+1];ids[cursor++]=b[j];
                    }
                }
            }
            check.run();
            if(cursor!=ids.length || next*3!=pos.length)throw new IllegalStateException("Maillage rapide incomplet.");
            return new MeshData(pos,OfflineMeshFinisher.normals(pos,ids),new float[next*2],ids);
        }
    }
}
