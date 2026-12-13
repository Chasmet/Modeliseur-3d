package com.chasmet.modeliseur3d.model;


/**
 * Smooth the mapping, not the photo. Estimating the two edges of every scanline
 * independently makes lettering jump when a wheel, a hand or a cape ends.
 * Fit centre and horizontal scale jointly over a vertical neighbourhood.
 */
final class TripoPhotoRegistration {
    private final float[] offset, scale;
    private static float clamp(float x,float min,float max){return Math.max(min, Math.min(max,x));}
    TripoPhotoRegistration(int[] ml,int[] mr,int[] pl,int[] pr,int top,int bottom,int w) {
        int n=ml.length;
        offset=new float[n];scale=new float[n];
        float[] width=new float[n], shift=new float[n], weight=new float[n];
        for(int i=0;i<n;i++) {
            int y=top+Math.round(i*(bottom-top)/(float)(n-1));
            if(y<0||y>=pl.length)continue;
            float m=(mr[i]-ml[i])/(float)(n-1),p=(pr[y]-pl[y])/(float)(w-1);
            if(m<.04f||p<.04f)continue;
            float c=(mr[i]+ml[i])/(2f*(n-1))-.5f,d=(pr[y]+pl[y])/(2f*(w-1))-.5f;
            width[i]=clamp(p/m,.69f,1.55f);
            shift[i]=clamp(d-c*width[i],-.16f,.16f);
            // Disagreeing silhouettes at one height (a single wheel or hand)
            // are weaker correspondences than edges seen by both projections.
            float mismatch=Math.abs(p-m)+1.4f*Math.abs(d-c);
            weight[i]=Math.min(1,Math.min(m,p)*3)/(1+52*mismatch*mismatch);
        }
        // Robust local fit in normalized coordinates. A partial wheel should not
        // widen the middle of a number plate. The small prior bridges empty rows.
        int radius=Math.max(6,Math.round(n*.088f));
        for(int i=0;i<n;i++) {
            float a=1,b=0;
            for(int iter=0;iter<3;iter++){
                float sum=.25f,u=.25f,v=0;
                for(int j=Math.max(0,i-radius);j<=Math.min(n-1,i+radius);j++){
                    float t=(j-i)/(float)radius,k=(1-t*t)*(1-t*t)*weight[j];
                    if(iter>0){
                        float da=(a-width[j])/.075f,db=(b-shift[j])/.031f;
                        k/=1+da*da+db*db;
                    }
                    u+=width[j]*k;v+=shift[j]*k;sum+=k;
                }
                a=u/sum;b=v/sum;
            }
            scale[i]=a;offset[i]=b;
        }
        limit(scale,.93f/(n-1));
        limit(offset,.38f/(n-1));
    }
    private static void limit(float[] v,float slope){
        float[] hi=v.clone(),lo=v.clone();
        for(int step=1;step>=-1;step-=2){
            for(int i=step==1?1:v.length-2;i>=0&&i<v.length;i+=step){
                hi[i]=Math.max(hi[i],hi[i-step]-slope);
                lo[i]=Math.min(lo[i],lo[i-step]+slope);
            }
        }
        for(int i=0;i<v.length;i++)v[i]=(hi[i]+lo[i])*.5f;
    }
    private static float at(float[] v,float t){
        float p=clamp(t,0,1)*(v.length-1);
        int i=Math.min(v.length-2,(int)p);
        return v[i]+(p-i)*(v[i+1]-v[i]);
    }
    float horizontal(float u,float v){return .5f+(u-.5f)*at(scale,v)+at(offset,v);}
}
