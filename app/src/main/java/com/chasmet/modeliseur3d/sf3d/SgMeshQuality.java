package com.chasmet.modeliseur3d.sf3d;

import java.util.Arrays;
import java.util.Locale;

/** Conservative rejection of failed neural shapes before texture/GLB export.
 * Does not invent geometry or claim a faithful reconstruction. */
public final class SgMeshQuality {
    private SgMeshQuality(){}
    public static final class Rejected extends IllegalStateException {
        public Rejected(String why){super("TripoSG : "+why);}
    }
    public static final class Report {
        public final int vertices,triangles,components;
        public final float mainAreaFraction,mainSpan,frontAspect;
        final boolean[] debris;
        Report(int v,int t,int c,float a,float s,float aspect,boolean[] debris){this.debris=debris;vertices=v;triangles=t;components=c;mainAreaFraction=a;mainSpan=s;frontAspect=aspect;}
        public String summary(){return String.format(Locale.FRANCE,"%d triangles · %d volume(s) · principal %.0f %%",triangles,components,mainAreaFraction*100);}
    }
    private static int root(int[] p,int i){while(i!=p[i]){p[i]=p[p[i]];i=p[i];}return i;}
    private static void join(int[] p,int[] size,int a,int b){int x=root(p,a),y=root(p,b);if(x==y)return;if(size[x]<size[y]){int t=x;x=y;y=t;}p[y]=x;size[x]+=size[y];}
    public static Report check(float[] v,int[] faces,float sourceAspect,Runnable cancel){
        return check(v,faces,sourceAspect,null,cancel);
    }
    public static Report check(float[] v,int[] faces,float sourceAspect,SgSilhouette.Mask mask,Runnable cancel){
        if(v.length%3!=0||faces.length%3!=0||v.length<3||faces.length<3)throw new Rejected("aucun maillage exploitable.");
        int n=v.length/3,triangles=faces.length/3;
        if(triangles<256)throw new Rejected("maillage incomplet ("+triangles+" triangles).");
        int[] parent=new int[n],size=new int[n],counts=new int[n];for(int i=0;i<n;i++){parent[i]=i;size[i]=1;}
        for(int i=0;i<faces.length;i+=3){if((i&4095)==0)cancel.run();int a=faces[i],b=faces[i+1],c=faces[i+2];if(a<0||b<0||c<0||a>=n||b>=n||c>=n)throw new Rejected("indices invalides.");join(parent,size,a,b);join(parent,size,a,c);}
        double[] area=new double[n];float[] low=new float[3*n],high=new float[3*n];Arrays.fill(low,Float.POSITIVE_INFINITY);Arrays.fill(high,Float.NEGATIVE_INFINITY);
        for(int i=0;i<faces.length;i+=3){
            if((i&4095)==0)cancel.run();int a=faces[i],b=faces[i+1],c=faces[i+2],r=root(parent,a);counts[r]++;
            int x=a*3,y=b*3,z=c*3;
            double ux=v[y]-v[x],uy=v[y+1]-v[x+1],uz=v[y+2]-v[x+2],vx=v[z]-v[x],vy=v[z+1]-v[x+1],vz=v[z+2]-v[x+2];
            double cx=uy*vz-uz*vy,cy=uz*vx-ux*vz,cz=ux*vy-uy*vx;
            area[r]+=.5*Math.sqrt(cx*cx+cy*cy+cz*cz);
            for(int j=0;j<3;j++){int at=faces[i+j]*3;for(int k=0;k<3;k++){
                float value=v[at+k];if(!Float.isFinite(value))throw new Rejected("sommet non fini.");
                low[r*3+k]=Math.min(low[r*3+k],value);high[r*3+k]=Math.max(high[r*3+k],value);
            }}
        }
        int main=-1,components=0;double total=0;
        for(int i=0;i<n;i++)if(counts[i]>0){components++;total+=area[i];if(main<0||area[i]>area[main])main=i;}
        if(main<0||!(total>0))throw new Rejected("surface sans volume exploitable.");
        float x=high[main*3]-low[main*3],y=high[main*3+1]-low[main*3+1],z=high[main*3+2]-low[main*3+2];
        float span=Math.max(x,Math.max(y,z)),share=(float)(area[main]/total),aspect=y/Math.max(.0001f,x);
        // Official normalized space: a few tiny isolated islands must not pass as a complete shape.
        if(counts[main]<160||span<.42f||share<.40f)throw new Rejected("surface fragmentée ou trop petite ("+triangles+" triangles, "+components+" fragments).");
        if(size[main]<64||Math.min(x,Math.min(y,z))<span*.002f)
            throw new Rejected("surface plate ou insuffisamment définie.");
        if(sourceAspect>=1.45f&&(span<.8f||share<.90f||aspect<sourceAspect*.70f||aspect>sourceAspect*1.42f))
            throw new Rejected("silhouette verticale incohérente avec la photo.");
        if(sourceAspect>=1.45f&&mask!=null){
            SgSilhouette.Report q=SgSilhouette.evaluate(v,faces,parent,main,area,mask,cancel);
            if(q.rejected())throw new Rejected("contour du sujet incomplet (couverture "+Math.round(100*q.recall)+" %).");
        }
        // Only after the raw geometry passes. Never hide a disconnected body
        // or delete joined details, even if a finger is a single triangle wide.
        boolean[] debris=null;
        if(sourceAspect>=1.45f&&components>1&&share>=.95f){
            for(int i=0;i<n;i++)if(i!=main&&counts[i]>0&&area[i]<.005*area[main]){
                int j=3*i;
                float length=Math.max(high[j]-low[j],Math.max(high[j+1]-low[j+1],high[j+2]-low[j+2]));
                if(length<.075f*span){
                    if(debris==null)debris=new boolean[n];
                    debris[i]=true;
                }
            }
            if(debris!=null)for(int i=0;i<n;i++)debris[i]=debris[root(parent,i)];
        }
        return new Report(n,triangles,components,share,span,aspect,debris);
    }
}
