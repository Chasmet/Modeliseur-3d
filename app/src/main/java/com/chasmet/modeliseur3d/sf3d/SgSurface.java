package com.chasmet.modeliseur3d.sf3d;

/** Compare local refinements of the TripoSG field against the visible subject.
 * Keep the original depth and shape where the decoder already resolved a surface. */
final class SgSurface {
    private SgSurface(){}
    static float[] viewer(Sf3dMesh mesh){
        float[] p=mesh.positions.clone();
        for(int i=0;i<p.length;i+=3){
            float a=p[i];p[i]=p[i+1];p[i+1]=p[i+2];p[i+2]=a;
        }
        return p;
    }
    static void expand(float[] src,float[] dst,int n,float weight,Runnable check){
        int plane=n*n;
        System.arraycopy(src,0,dst,0,src.length);
        for(int z=1;z<n-1;z++){
            check.run();
            for(int y=1;y<n-1;y++)for(int x=1;x<n-1;x++){
                int k=z*plane+y*n+x;
                float hi=Math.max(Math.max(src[k-1],src[k+1]),
                        Math.max(Math.max(src[k-n],src[k+n]),Math.max(src[k-plane],src[k+plane])));
                if(hi>src[k]&&hi>=10f)dst[k]=src[k]+weight*(hi-src[k]);
            }
        }
    }
    static final class Result {
        final Sf3dMesh mesh;final SgMeshQuality.Report report;
        final float amount,score;
        final boolean warning;
        Result(Sf3dMesh m,SgMeshQuality.Report r,float w,float s){this(m,r,w,s,false);}
        Result(Sf3dMesh m,SgMeshQuality.Report r,float w,float s,boolean warning){mesh=m;report=r;amount=w;score=s;this.warning=warning;}
    }
    private static Result candidate(Sf3dMesh m,float aspect,SgSilhouette.Mask mask,float weight,Runnable check){
        float[] pos=viewer(m);
        SgMeshQuality.Report r=SgMeshQuality.check(pos,m.indices,aspect,mask,check);
        if(mask!=null&&r.debris!=null){
            m=m.excluding(r.debris,check);
            pos=viewer(m);
            r=SgMeshQuality.check(pos,m.indices,aspect,mask,check);
        }
        float score=0;
        if(mask!=null&&aspect>=1.45f){
            SgSilhouette.Report q=SgSilhouette.evaluate(pos,m.indices,mask,check);
            score=q.iou+.12f*q.recall+.09f*r.mainAreaFraction-.012f*weight;
            // A small detached foot can account for under 1% of the area.
            // Prefer a continuous candidate when its silhouette is comparable.
            if(r.components>1)score-=Math.min(.025f,SgVerticalGap.largest(pos,m.indices));
        }
        return new Result(m,r,weight,score);
    }
    private static Result attempt(float[] d,int n,float aspect,SgSilhouette.Mask mask,float weight,Runnable check){
        try{return candidate(Sf3dMesh.extract(d,null,n,check),aspect,mask,weight,check);}
        catch(SgMeshQuality.Rejected|Sf3dMesh.TooComplex|Sf3dMesh.NoSurface bad){return null;}
    }
    private static Result select(Result best,Result c){
        if(c==null)return best;
        if(best==null||c.score>best.score+.002f&&c.report.mainAreaFraction>=best.report.mainAreaFraction-.005f)return c;
        return best;
    }
    // Allow a real, substantial connected neural mesh when the estimated photo
    // registration alone disagrees. Never turn empty/flat/bad indices into success.
    private static Result review(Sf3dMesh raw,float aspect,SgSilhouette.Mask mask,Runnable check){
        if(raw==null)return null;
        try{
            float[] p=viewer(raw);
            SgMeshQuality.Report r=SgMeshQuality.check(p,raw.indices,1f,null,check);
            if(r.mainAreaFraction<.78f||r.mainSpan<.65f||r.triangles<512)return null;
            if(aspect>=1.45f&&(r.frontAspect<aspect*.52f||r.frontAspect>aspect*1.85f))return null;
            SgSilhouette.Report q=SgSilhouette.evaluate(p,raw.indices,mask,check);
            if(q.measured&&(q.iou<.32f||q.recall<.42f||q.precision<.42f))return null;
            // Topology is unchanged. The UI and GLB metadata explicitly flag the warning.
            return new Result(raw,r,0,q.measured?q.iou:0,true);
        }catch(SgMeshQuality.Rejected rejected){return null;}
    }
    static Result choose(Sf3dMesh raw,Sf3dDetailField field,float aspect,SgSilhouette.Mask mask,Runnable check){
        Result best=null;
        if(raw!=null)try{best=candidate(raw,aspect,mask,0f,check);}catch(SgMeshQuality.Rejected ignored){}
        boolean strictRaw=best!=null;
        // Healthy models use exactly the previous quality path. Only rejected models
        // get the extra bounded recovery attempts, without a new DiT calculation.
        if(strictRaw&&((field.side!=64&&field.side!=96)||mask==null||aspect<1.45f))return best;
        if(!strictRaw&&field.side>96){
            Result warning=review(raw,aspect,mask,check);
            if(warning!=null)return warning;
            throw new SgMeshQuality.Rejected("surface haute résolution à reconstruire.");
        }
        float[] alt=new float[field.density.length];
        if((field.side==64||field.side==96)||!strictRaw){
            for(float weight:field.side==96?new float[]{.18f,.36f}:new float[]{.18f,.36f,.55f,.70f}){
                expand(field.density,alt,field.side,weight,check);
                best=select(best,attempt(alt,field.side,aspect,mask,weight,check));
                // No need to evaluate the higher-cost repair if a non-human mesh passed.
                if(best!=null&&(mask==null||aspect<1.45f))return best;
            }
        }
        if(mask!=null&&aspect>=1.45f){
            System.arraycopy(field.density,0,alt,0,alt.length);
            if(SgGarment.recover(field.density,alt,field.side,mask,check)){
                Result c=attempt(alt,field.side,aspect,mask,0f,check);
                if(c!=null&&c.report.components==1&&(best==null||c.score>best.score+.002f))return c;
            }
            float weight=best==null?0:best.amount;
            expand(field.density,alt,field.side,weight,check);
            if(repair(alt,field.side,mask,check))best=select(best,attempt(alt,field.side,aspect,mask,weight,check));
        }
        if(best!=null)return best;
        // Small, bounded level-set shifts recover near-zero SDFs. No primitive or
        // photograph-only fake geometry is introduced, and candidates still pass QC.
        for(float shift:new float[]{.035f,.07f,.12f,-.035f,-.07f}){
            for(int i=0;i<alt.length;i++){
                if((i&4095)==0)check.run();
                alt[i]=field.density[i]+shift;
            }
            best=select(best,attempt(alt,field.side,aspect,mask,0,check));
        }
        if(best!=null)return best;
        Result warning=review(raw,aspect,mask,check);
        if(warning!=null)return warning;
        throw new SgMeshQuality.Rejected("aucune surface complète récupérable après réparation locale.");
    }
    // Array order is (height, horizontal, depth). Recover narrow fabrics
    // missed between samples only within a few cells of real SG observations.
    // The mask permits a correction but never specifies position along depth.
    static boolean repair(float[] d,int n,SgSilhouette.Mask mask,Runnable check){
        int size=n*n,loX=n,loY=n,hiX=-1,hiY=-1,observed=0;
        int[] first=new int[size],last=new int[size],queue=new int[size],distance=new int[size];
        int[] steps={-1,1,-n,n};
        for(int p=0;p<size;p++){
            if(p%n==0)check.run();
            for(int z=1;z<n-1;z++)if(d[p*n+z]>=10f){
                if(first[p]==0)first[p]=z;
                last[p]=z;
            }
            if(first[p]>0){
                loX=Math.min(loX,p%n);hiX=Math.max(hiX,p%n);
                loY=Math.min(loY,p/n);hiY=Math.max(hiY,p/n);observed++;
            }
        }
        if(observed<64||hiY-loY<n/2)return false;
        float cx=(loX+hiX)*.5f,cy=(loY+hiY)*.5f,span=Math.max(hiX-loX,hiY-loY)+1;
        boolean[] support=new boolean[size];
        int start=0,end=0,overlap=0,missing=0;
        for(int y=1;y<n-1;y++)for(int x=1;x<n-1;x++){
            int p=y*n+x;
            // Do not reconstruct a floor from the contact shadow under feet.
            if(y<=loY+3||!mask.contains((x-cx)/span,(y-cy)/span))continue;
            support[p]=true;
            if(first[p]!=0){queue[end++]=p;overlap++;}
            else missing++;
        }
        if(missing>.45f*observed||overlap<.75f*observed)return false;
        int changes=0;
        // Front propagation follows four-connected visible regions. Background
        // between a sleeve and the body or between two legs stays untouched.
        while(start<end){
            if((start&63)==0)check.run();
            int a=queue[start++];
            if(distance[a]>=5)continue;
            for(int step:steps){
                int b=a+step;
                if(!support[b]||first[b]!=0)continue;
                // Prefer a local maximum of this ray's own neural field.
                // Bound drift by the nearest observed surface on adjacent rays.
                float center=0,radius=0,weight=0;
                for(int s:steps){
                    int q=b+s;
                    if(first[q]==0)continue;
                    float w=distance[q]==0?2f:1f;
                    center+=w*.5f*(first[q]+last[q]);radius+=w*.5f*(last[q]-first[q]);weight+=w;
                }
                center/=weight;
                int peak=Math.max(2,Math.min(n-3,Math.round(center)));
                for(int z=Math.max(2,(int)Math.ceil(center-2));z<=Math.min(n-3,center+2);z++)
                    if(d[b*n+z]>d[b*n+peak])peak=z;
                center=.45f*center+.55f*peak;
                center=Math.max(first[a]-.5f,Math.min(last[a]+.5f,center));
                radius=Math.max(1.05f,Math.min(1.85f,.88f+.35f*radius/weight));
                int pivot=Math.max(2,Math.min(n-3,Math.round(center)));
                // Estimate local field units rather than assuming a calibrated SDF.
                float scale=Math.max(.001f,Math.max(10f-d[b*n+pivot],
                        Math.abs(d[a*n+first[a]]-d[a*n+first[a]-1])));
                for(int z=pivot-2;z<=pivot+2;z++){
                    if(z==0||z==n-1)continue;
                    int i=b*n+z;
                    float gap=radius-Math.abs(z-center);
                    if(Math.abs(gap)<.01f)gap=.01f;
                    d[i]=Math.max(d[i],10f+gap*scale);
                    if(d[i]>=10f){
                        if(first[b]==0)first[b]=z;
                        last[b]=z;
                    }
                }
                if(first[b]==0)continue;
                distance[b]=distance[a]+1;queue[end++]=b;changes++;
            }
        }
        // A thin detached flap can be visible on a foreground ray while its
        // neighbour already hits the leg underneath. Close small cracks in
        // depth as well as tangentially. Require supported rays on both ends
        // and never span a region outside the observed silhouette.
        for(int p=n;p<size-n;p++){
            if(!support[p]||first[p]==0)continue;
            if((p&63)==0)check.run();
            for(int step:steps){
                int q=p+step;
                if(!support[q]||first[q]==0)continue;
                int gap=first[q]-last[p];
                if(gap>0&&gap<=5&&(last[q]-first[q]<=2||last[p]-first[p]<=2)){
                    int mid=(first[q]+last[p])/2;
                    float a=Math.max(.001f,d[p*n+last[p]]-10f);
                    float b=Math.max(.001f,d[q*n+first[q]]-10f);
                    for(int z=last[p]+1;z<=mid;z++)
                        d[p*n+z]=Math.max(d[p*n+z],10f+a*.4f);
                    for(int z=mid;z<first[q];z++)
                        d[q*n+z]=Math.max(d[q*n+z],10f+b*.4f);
                    changes++;
                }
            }
        }
        return changes>0;
    }

}
