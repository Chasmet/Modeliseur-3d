package com.chasmet.modeliseur3d.sf3d;

/** RectifiedFlowScheduler, shift=1, 1000 training steps (TripoSG official config). */
public final class SgFlow {
    private SgFlow(){}
    public static float sigma(int step,int count){
        if(count<2||step<0||step>count)throw new IllegalArgumentException("Étape SG");
        return step==count?0f:(float)(1.0-(double)step/count);
    }
    public static void advance(float[] x,float[] unconditional,float[] conditional,int step,int count){
        if(x.length!=unconditional.length||x.length!=conditional.length)throw new IllegalArgumentException("Tenseurs SG");
        // TripoSG predicts the reverse flow; unlike FlowMatchEuler the update is positive.
        float dt=sigma(step,count)-sigma(step+1,count);
        for(int i=0;i<x.length;i++){
            float v=unconditional[i]+7f*(conditional[i]-unconditional[i]);
            x[i]+=dt*v;
            if(!Float.isFinite(x[i]))throw new IllegalStateException("Latent TripoSG non fini");
        }
    }
    // Keep every conditional evaluation. In the final denoising steps,
    // use the image prediction directly instead of amplifying its difference.
    static boolean guided(int step,int count){return count!=10||step<6;}
    static int units(int start,int end,int count){
        int sum=0;
        for(int i=start;i<end;i++)sum+=guided(i,count)?43:22;
        return sum;
    }
    public static int tokens(int grid){return grid<=64?1024:2048;}
    public static int steps(int grid){return grid<=64?10:50;}
}
