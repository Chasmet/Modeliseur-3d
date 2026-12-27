package com.chasmet.modeliseur3d.sf3d;

/** Extract only from the TripoSG decoder. Test a bounded, sub-voxel
 * expansion against the observed front contour of a tall subject.
 * No mask extrusion, external depth model, or synthesized body parts. */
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
        Result(Sf3dMesh m,SgMeshQuality.Report r,float w,float s){mesh=m;report=r;amount=w;score=s;}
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
        }
        return new Result(m,r,weight,score);
    }
    static Result choose(Sf3dMesh raw,Sf3dDetailField field,float aspect,SgSilhouette.Mask mask,Runnable check){
        // A bad raw mesh must never pass by manipulation of the field.
        Result best=candidate(raw,aspect,mask,0f,check);
        if(field.side!=64||mask==null||aspect<1.45f)return best;
        float[] alt=new float[field.density.length];
        for(float weight:new float[]{.18f,.36f,.55f,.70f}){
            expand(field.density,alt,field.side,weight,check);
            try{
                Result c=candidate(Sf3dMesh.extract(alt,null,field.side,check),aspect,mask,weight,check);
                if(c.score>best.score+.002f&&c.report.mainAreaFraction>=best.report.mainAreaFraction-.005f)
                    best=c;
            }catch(SgMeshQuality.Rejected|Sf3dMesh.TooComplex ignored){
                // Keep the better validated TripoSG surface.
            }
        }
        return best;
    }
}
