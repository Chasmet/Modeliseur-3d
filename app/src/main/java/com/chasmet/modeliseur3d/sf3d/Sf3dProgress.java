package com.chasmet.modeliseur3d.sf3d;

/** Completed work and timing for one generation. All UI reads use one immutable snapshot. */
public final class Sf3dProgress {
    public static final String[] STAGES={"Préparation photo","Analyse IA","Préparation forme","Forme 1/4","Forme 2/4","Forme 3/4","Forme 4/4","Plans 3D","Champ 3D","Maillage","Visage et détails","Texture HD","Enregistrement GLB"};
    public static final String[] SG_STAGES={"Préparation photo","Analyse DINOv2","Latents SG","Diffusion SG 1/4","Diffusion SG 2/4","Diffusion SG 3/4","Diffusion SG 4/4","Décodage VAE","Champ SDF","Maillage","Visage et détails","Texture photo","Enregistrement GLB"};
    private final String[] labels;
    // Permille, from the 6.38.7 95³ reference run (59.356 s). Native calls
    // without unit callbacks advance only when completed, never on a timer.
    private static final int[] MAX_DEFAULT={44,76,3,181,183,182,185,112,8,1,1,14,10};
    private static int[] maxWeights(long[] durations){
        long sum=0;
        for(long d:durations){
            if(d<=0||d>86400000L)return MAX_DEFAULT.clone();
            sum+=d;
        }
        // Reserve one permille per stage, including the final disk commit.
        int[] result=new int[durations.length];
        long cumulative=0;int allocated=0;
        for(int i=0;i<result.length;i++){
            cumulative+=durations[i];
            int end=(int)Math.round((1000-result.length)*(double)cumulative/sum);
            result[i]=1+end-allocated;
            allocated=end;
        }
        return result;
    }
    private final int[] weights;
    // SG spends most of its time in the DiT. Count the actual block
    // evaluations per quarter, including the shorter, image-only tail.
    private static int[] sgWeights(int steps){
        int[] w={5,2,1,0,0,0,0,1,7,1,1,1,1};
        int total=SgFlow.units(0,steps,steps),allocated=0;
        for(int q=0;q<4;q++){
            int end=((q+1)*steps+3)/4;
            int cumulative=(80*SgFlow.units(0,end,steps)+total/2)/total;
            w[q+3]=cumulative-allocated;allocated=cumulative;
        }
        return w;
    }
    private final long start;
    private final long[] measured=new long[STAGES.length],history;
    private int stage=0,done=0,total=1;
    private long stepStart,lastEvent;
    private boolean resumed;
    private long thermalPauseStart=-1;
    private String phase="";

    public Sf3dProgress(long now){this(now,new long[STAGES.length]);}
    public Sf3dProgress(long now,long[] history){this(now,history,STAGES);}
    public Sf3dProgress(long now,long[] history,String[] labels){
        this(now,history,labels,64);
    }
    public Sf3dProgress(long now,long[] history,String[] labels,int grid){
        if(labels==null||labels.length!=STAGES.length)throw new IllegalArgumentException("Étapes invalides");
        this.labels=labels.clone();
        if(history==null||history.length!=STAGES.length)throw new IllegalArgumentException("Historique invalide");
        this.history=history.clone();
        if(java.util.Arrays.equals(labels,SG_STAGES)){
            weights=sgWeights(SgFlow.steps(grid));
            for(int i=0;i<weights.length;i++)weights[i]*=10;
        }else weights=maxWeights(this.history);
        start=stepStart=lastEvent=now;
    }
    public synchronized void begin(int s,long now){
        if(s<stage||s>=STAGES.length)throw new IllegalArgumentException("Étape invalide");
        if(s>stage){
            measured[stage]=Math.max(1,now-stepStart);
            if(s>stage+1)resumed=true;
        }
        stage=s;done=0;total=1;stepStart=lastEvent=now;phase="";
    }
    /** Start an explicitly announced second SG attempt at the latent stage. */
    public synchronized void retrySg(String reason,long now){
        if(stage!=9)throw new IllegalStateException("Nouvelle tentative SG hors contrôle maillage");
        stage=2;done=0;total=1;stepStart=lastEvent=now;phase=reason;resumed=true;
    }
    /** Freeze stage timing/ETA during a thermal wait without resetting data or progress. */
    public synchronized void thermalPause(boolean paused,long now){
        if(paused){if(thermalPauseStart<0)thermalPauseStart=now;}
        else if(thermalPauseStart>=0){
            stepStart+=Math.max(0,now-thermalPauseStart);
            thermalPauseStart=-1;lastEvent=now;
        }
    }
    public synchronized void resumed(long now){
        resumed=true;
        lastEvent=now;
    }
    public synchronized void phase(String message,long now){
        String value=message==null?"":message.trim();
        if(!phase.equals(value)){phase=value;lastEvent=now;}
    }
    public synchronized void units(int completed,int count){units(completed,count,lastEvent);}
    public synchronized void units(int completed,int count,long now){
        if(count<1||completed<0||completed>count||(long)completed*total<(long)done*count)
            throw new IllegalArgumentException("Avancement invalide");
        if((long)completed*total>(long)done*count)lastEvent=now;
        done=completed;total=count;
    }
    /** Called only after the final GLB has been synced and renamed. */
    public synchronized void committed(long now){
        if(stage!=STAGES.length-1)throw new IllegalStateException("Enregistrement non commencé");
        measured[stage]=Math.max(1,now-stepStart);
        units(1,1,now);
    }
    public synchronized long[] successfulDurations(){
        if(resumed||stage!=STAGES.length-1||done!=total)return null;
        for(long duration:measured)if(duration<=0)return null;
        return measured.clone();
    }
    private int permille(){
        int p=0;for(int i=0;i<stage;i++)p+=weights[i];
        return p+(int)((long)weights[stage]*done/total);
    }
    public synchronized int percent(){return permille()/10;}
    public synchronized int stagePercent(){return (int)(100L*done/total);}
    public synchronized String label(){return (stage+1)+"/"+STAGES.length+" · "+labels[stage];}
    public long elapsed(long now){return Math.max(0,now-start);}
    public synchronized long stageEta(long now){
        return done>0&&done<total?Math.max(0,(long)((now-stepStart)*(double)(total-done)/done)):-1;
    }
    public synchronized Snapshot snapshot(long now){return new Snapshot(this,now);}
    public static final class Snapshot {
        public final int stage,permille,stagePercent,done,total;
        public final long elapsed,stepElapsed,silent,stageEta,remaining;
        public final String label,phase;
        public final boolean resumed,thermalPaused;
        private Snapshot(Sf3dProgress p,long now){
            stage=p.stage;permille=p.permille();stagePercent=p.stagePercent();done=p.done;total=p.total;
            thermalPaused=p.thermalPauseStart>=0;
            long activeNow=thermalPaused?p.thermalPauseStart:now;
            elapsed=p.elapsed(now);stepElapsed=Math.max(0,activeNow-p.stepStart);silent=Math.max(0,activeNow-p.lastEvent);
            label=p.label();phase=p.phase;resumed=p.resumed;
            // Do not extrapolate a countdown through an unreported native operation.
            stageEta=!thermalPaused&&silent<60000&&done>=2?p.stageEta(now):-1;
            long estimate=0;
            if(!thermalPaused&&silent<60000&&(!resumed||stage>=7)){
                for(int i=stage;i<p.history.length;i++){
                    long d=p.history[i];
                    if(d<=0||(i==stage&&stepElapsed>=d)){estimate=0;break;}
                    estimate+=i==stage?d-stepElapsed:d;
                }
            }
            remaining=estimate>0?estimate:-1;
        }
        public String taskLabel(){
            if(done==0||total<=1)return label;
            String detail=stage==7?" · "+done+"/"+total:"";
            return label+detail+" · "+(stagePercent==0?"< 1":Integer.toString(stagePercent))+" % de l’étape";
        }
    }
}
