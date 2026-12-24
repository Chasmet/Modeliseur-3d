package com.chasmet.modeliseur3d.sf3d;

/** Counts completed work, NOT elapsed time. Long indivisible ONNX calls never invent progress. */
public final class Sf3dProgress {
    public static final String[] STAGES={"Préparation photo","Analyse IA","Préparation forme","Forme 1/4","Forme 2/4","Forme 3/4","Forme 4/4","Plans 3D","Champ 3D","Maillage","Visage et détails","Couleurs","Enregistrement GLB"};
    private static final int[] WEIGHTS={5,16,5,8,8,8,8,6,14,5,4,10,3};
    private int stage=0,done=0,total=1;private long start,stepStart;
    public Sf3dProgress(long now){start=now;stepStart=now;}
    public void begin(int s,long now){if(s<stage||s>=STAGES.length)throw new IllegalArgumentException();stage=s;done=0;total=1;stepStart=now;}
    public void units(int completed,int count){if(count<1||completed<0||completed>count||(completed/(double)count)<done/(double)total)throw new IllegalArgumentException();done=completed;total=count;}
    public int percent(){int p=0;for(int i=0;i<stage;i++)p+=WEIGHTS[i];return p+(int)(WEIGHTS[stage]*(double)done/total);}
    public int stagePercent(){return (int)(100d*done/total);}
    public String label(){return (stage+1)+"/"+STAGES.length+" · "+STAGES[stage];}
    public long elapsed(long now){return Math.max(0,now-start);}
    public long stageEta(long now){return done>0&&done<total?Math.max(0,(long)((now-stepStart)*(total-done)/(double)done)):-1;}
}
