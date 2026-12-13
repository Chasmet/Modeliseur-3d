package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/**
 * Local frame measured from a confirmed, nearly frontal face and the
 * surrounding TripoSR volume. All distances scale with the detected face.
 */
final class TripoHeadFrame {
    final float cx,cy,cz,rx,ry,rz;
    private final float leftEar,rightEar;
    // A verified face can guide colour independently of an unsafe shell warp.
    boolean textureOnly;
    TripoSRPhotoTexture.FrontProjection projection;
    TripoHeadFrame(float cx,float cy,float cz,float rx,float ry,float rz,float leftEar,float rightEar) {
        this.cx=cx; this.cy=cy; this.cz=cz;
        this.rx=rx; this.ry=ry; this.rz=rz;
        this.leftEar=leftEar; this.rightEar=rightEar;
    }

    private static boolean locate(TripoFaceRelief face, int index, TripoDetailRegion region,
            TripoSRPhotoTexture.FrontProjection projection, float[] out) {
        return projection.unproject(region.left+face.u(index)*(region.right-region.left),
                region.top+face.v(index)*(region.bottom-region.top),out);
    }

    static TripoHeadFrame measure(float[] p, TripoFaceRelief face, TripoDetailRegion region,
            TripoSRPhotoTexture.FrontProjection projection) {
        if(face==null || !face.allowsHeadCompletion()) return null;
        float[] left=new float[2],right=new float[2],a=new float[2],b=new float[2];
        if (!locate(face,234,region,projection,left)||!locate(face,454,region,projection,right)
                ||!locate(face,33,region,projection,a)||!locate(face,263,region,projection,b))return null;
        float radius=(right[0]-left[0])*.5f,x=(right[0]+left[0])*.5f,y=(a[1]+b[1])*.5f;
        // Don't infer ears for turned or tilted faces.
        if (!(radius>0) || Math.abs(a[1]-b[1])>.25f*radius
                ||Math.abs((a[0]+b[0])*.5f-x)>.19f*radius
                ||Math.abs(face.u(1)-(face.u(234)+face.u(454))*.5f)>.105f)return null;
        TripoHeadFrame result=estimate(p,x,y,radius);
        if(result!=null)result.projection=projection;
        return result;
    }

    static TripoHeadFrame estimate(float[] p,float x,float y,float radius) {
        if(!(radius>0)||!Float.isFinite(radius))return null;
        float front=-Float.MAX_VALUE,back=Float.MAX_VALUE;
        int samples=0;
        for(int i=0;i<p.length;i+=3) {
            if ((i&8191)==0 && Thread.currentThread().isInterrupted())throw new CancellationException();
            if(Math.abs(p[i]-x)>.48f*radius || Math.abs(p[i+1]-y)>.23f*radius)continue;
            front=Math.max(front,p[i+2]);back=Math.min(back,p[i+2]);samples++;
        }
        float z=(front+back)*.5f,depth=(front-back)*.5f;
        if(samples<20 || !(depth>.70f*radius && depth<1.70f*radius))return null;
        float top=y,lo=x,hi=x;
        int l=0,r=0;
        for(int i=0;i<p.length;i+=3) {
            float u=(p[i]-x)/radius,v=(p[i+1]-y)/radius,w=(p[i+2]-z)/depth;
            if(Math.abs(u)<.60f&&Math.abs(w)<.75f)top=Math.max(top,p[i+1]);
            if(Math.abs(w)>.40f||Math.abs(v+.1f)>.31f||Math.abs(u)>1.65f)continue;
            if(u<-.58f){l++;lo=Math.min(lo,p[i]);}
            if(u> .58f){r++;hi=Math.max(hi,p[i]);}
        }
        float height=top-y,rl=(x-lo)/radius,rr=(hi-x)/radius;
        if(l<12||r<12||Math.min(rl,rr)<.72f||Math.max(rl,rr)>1.5f||
                !(height>.73f*radius && height<1.82f*radius))return null;
        // Keep the frame near the visible face if hair extends beyond it.
        float width=radius*(.6f+.4f*Math.min(1.14f,(rl+rr)*.5f));
        return new TripoHeadFrame(x,y,z,width,height,depth,
                1-smooth((rl-1.11f)/.22f),1-smooth((rr-1.11f)/.22f));
    }

    static float smooth(float t) {
        t=Math.min(1,Math.max(0,t));return t*t*(3-2*t);
    }

    // Coordinates below are local radii, +Y up, +Z forward. Attenuate the
    // relief on protruding sides (for example hair or a headset).
    float earWeight(float x,float y,float z) {
        if(Math.abs(y+.18f)>.42f||Math.abs(z-.08f)>.31f)return 0;
        float h=(y+.18f)/.29f;
        float w=(z-.08f+.030f*h)/(.16f+.026f*h);
        float ax=Math.abs(x);
        return (x<0?leftEar:rightEar)*smooth((ax-.68f)/.18f)*smooth((1.28f-ax)/.18f)
                *smooth((1.55f-h*h-w*w)/.84f);
    }

    float ear(float x,float y,float z) {
        float weight=earWeight(x,y,z);
        if(weight<=0)return 0;
        float h=(y+.18f)/.29f,w=(z-.08f+.030f*h)/(.16f+.026f*h);
        float distance=(float)Math.sqrt(h*h+w*w);
        // A broken helix is open toward the front of the ear. The
        // antihelix branches above the concha and softens into the lobe.
        float ridge=smooth((h+.70f)*2.9f)*smooth((h+.93f-w)*2.3f);
        double rim=(distance-.78)/.25;
        double fold=(w+.30-.18*h)/.29;
        double fork=(w-.08-.42*h)/.27;
        double bowl=(h+.10)*(h+.10)+(w-.18)*(w-.18);
        double tragus=(h+.19)*(h+.19)+(w-.67)*(w-.67);
        return weight*(float)(.041+.099*Math.exp(-rim*rim)*ridge
                +.049*Math.exp(-fold*fold)*smooth((h+.60f)*2.4f)*smooth((.68f-h)*3)
                +.032*Math.exp(-fork*fork)*smooth(h*5)*smooth((.71f-h)*3)
                -.060*Math.exp(-bowl*6.5)+.047*Math.exp(-tragus*20)
                +.064*Math.exp(-6*((h+.74)*(h+.74)+w*w)));
    }
}
