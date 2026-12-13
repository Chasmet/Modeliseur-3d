package com.chasmet.modeliseur3d.model;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import org.json.JSONObject;

/** Refine a private copy without reconstructing the object or cutting any UV seams. */
public final class TripoGlbRetouch {
    private TripoGlbRetouch(){}
    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }

    /** Weld exact duplicates across UV charts. Close but distinct surfaces must stay separate. */
    static final class Surface {
        final int[] index,ids;
        final float[] p;
        Surface(MeshData mesh)throws IOException{
            int n=mesh.getVertexCount(),size=16;
            while(size<2*n)size*=2;
            int[] hash=new int[size];index=new int[n];
            float[] positions=mesh.getPositions(),temp=new float[positions.length];
            int total=0;
            for(int i=0;i<n;i++){
                if((i&4095)==0)check();
                float x=positions[3*i]+0f,y=positions[3*i+1]+0f,z=positions[3*i+2]+0f;
                int h=Float.floatToIntBits(x)*73856093 ^ Float.floatToIntBits(y)*19349663 ^ Float.floatToIntBits(z)*83492791;
                h=(h^(h>>>16))&(size-1);
                int attempt=0;
                while(hash[h]!=0){
                    int j=(hash[h]-1)*3;
                    if(temp[j]==x&&temp[j+1]==y&&temp[j+2]==z)break;
                    if(++attempt>1024)throw new IOException("Trop de sommets en conflit dans le modèle.");
                    h=(h+1)&(size-1);
                }
                if(hash[h]==0){
                    temp[3*total]=x;temp[3*total+1]=y;temp[3*total+2]=z;
                    hash[h]=++total;
                }
                index[i]=hash[h]-1;
            }
            p=Arrays.copyOf(temp,3*total);
            ids=mesh.getIndices().clone();
            for(int t=0;t<ids.length;t++)ids[t]=index[ids[t]];
            for(int t=0;t<ids.length;t+=3)
                if(ids[t]==ids[t+1]||ids[t+1]==ids[t+2]||ids[t+2]==ids[t])
                    throw new IOException("Triangle sans surface dans le GLB.");
        }
        void scatter(MeshData mesh,float strength){
            float[] normals=OfflineMeshFinisher.normals(p,ids);
            TripoSurfacePolish.shade(p,ids,normals,strength);
            for(int i=0;i<index.length;i++){
                System.arraycopy(p,index[i]*3,mesh.getPositions(),i*3,3);
                System.arraycopy(normals,index[i]*3,mesh.getNormals(),i*3,3);
            }
        }
    }

    // The seventh chart is the original selected crop. Recover its natural aspect
    // using the projection of its own vertices, not the square atlas cell.
    private static boolean restoreFace(Context context,TripoLocalGlb model,Surface shape,float strength)throws Exception{
        int cell=model.texture.getHeight()/2;
        if(model.texture.getWidth()!=4*cell||model.extras.optBoolean("faceReliefUsed"))return false;
        float[] uv=model.mesh.getTexCoords(),front=new float[shape.p.length/3*2];
        Arrays.fill(front,-1);
        double su=0,sv=0,sx=0,sy=0,suu=0,svv=0,sxu=0,syv=0;int n=0;
        for(int i=0;i<shape.index.length;i++){
            int at=shape.index[i];
            float u=(uv[2*i]*4*cell-2*cell-2.5f)/(cell-5);
            float v=(uv[2*i+1]*2*cell-cell-2.5f)/(cell-5);
            if(u<0||u>1||v<0||v>1)continue;
            front[2*at]=u;front[2*at+1]=v;
            double x=shape.p[3*at],y=shape.p[3*at+1];
            su+=u;sv+=v;sx+=x;sy+=y;suu+=u*u;svv+=v*v;sxu+=x*u;syv+=y*v;n++;
        }
        if(n<100||n*suu-su*su<1||n*svv-sv*sv<1)return false;
        float width=(float)((n*sxu-sx*su)/(n*suu-su*su));
        float height=(float)((sy*sv-n*syv)/(n*svv-sv*sv));
        if(!(width>0&&height>0))return false;
        Bitmap patch=Bitmap.createBitmap(model.texture,2*cell+2,cell+2,cell-4,cell-4);
        try{
            TripoFaceRelief face=TripoFaceLandmarks.estimateDetail(context,patch,width/height);
            if(face==null)return false;
            return face.fit(shape.p,shape.ids,front,width,.74f*strength);
        }finally{patch.recycle();}
    }

    /** Destination must be a new private staging file. Caller promotes it after cancellation checks. */
    public static JSONObject write(Context app,File input,File staging,Bitmap reference,boolean face,
                                   float strength,TripoSREngine.Progress progress)throws Exception{
        if(!(strength>0&&strength<=1))throw new IllegalArgumentException("Force de retouche invalide.");
        progress.check();progress.update("Lecture du relief et de la texture…");
        TripoLocalGlb model=TripoLocalGlb.read(input);
        try{
            JSONObject info=model.extras;
            if(info.optInt("retouchPasses",0)>0)throw new IOException("Cette copie a déjà été retouchée. Repars de l’original pour modifier la force.");
            progress.check();progress.update("Réduction des marches sur le relief…");
            Surface shape=new Surface(model.mesh);
            float[] before=shape.p.clone();
            int moved=TripoSurfacePolish.apply(shape.p,shape.ids,strength);
            progress.check();
            boolean fitted=false;
            float[] base=null;
            if(face&&!info.optBoolean("faceReliefUsed")){
                progress.update("Vérification du visage dans la texture intégrée…");
                base=shape.p.clone();
                fitted=restoreFace(app,model,shape,strength)&&adjust(before,base,shape.p,shape.ids);
            }

            progress.check();progress.update("Contrôle des croisements entre les triangles…");
            TripoSurfaceCrossings.Report scan=TripoSurfaceCrossings.repair(before,shape.p,shape.ids);
            if(!scan.verified){fitted=false;moved=0;}
            else {
                moved=0;
                for(int at=0;at<before.length;at+=3)
                    if(before[at]!=shape.p[at]||before[at+1]!=shape.p[at+1]||before[at+2]!=shape.p[at+2])moved++;
                if(fitted){
                    int retained=0;
                    for(int i=2;i<shape.p.length;i+=3)
                        if(shape.p[i]!=base[i]&&shape.p[i]!=before[i])retained++;
                    fitted=retained>=24;
                }
                shape.scatter(model.mesh,strength);
            }
            progress.check();
            int painted=0;
            if(reference!=null){
                progress.update("Recalage de la photo sur les surfaces visibles…");
                painted=TripoSRPhotoTexture.reproject(model.mesh,model.texture,reference,
                        TripoDetailRegion.fromJson(info.optJSONArray("detailRegion")));
            }
            MeshQualityReport report=MeshQualityReport.inspect(model.mesh);
            if(report.degenerateTriangles!=0)throw new IOException("Triangles invalides après retouche. Original conservé.");
            String version=app.getPackageManager().getPackageInfo(app.getPackageName(),0).versionName;
            String name=info.optString("projectName","").trim();
            if(name.isEmpty())name="TripoSR";
            String summary="Retouche du GLB · "+(scan.verified?moved+" sommets modifiés · croisements détectés "+scan.original+" → "+scan.remaining:"relief conservé, contrôle non disponible")
                    +(fitted?" · "+TripoFaceRelief.METHOD:face&&!info.optBoolean("faceReliefUsed")?" · visage non confirmé":"")
                    +(painted>0?" · photo de face recalée":" · texture d’origine conservée");
            info.put("crossingsVerified",scan.verified);
            if(scan.verified)info.put("crossingsBefore",scan.original).put("crossingsAfter",scan.remaining);
            info.put("sourceAppVersion",info.optString("appVersion")).put("appVersion",version)
                .put("sourceGeneratedAt",info.optLong("generatedAt",0)).put("generatedAt",System.currentTimeMillis())
                .put("sourceMethod",info.optString("method")).put("method",summary)
                .put("projectName",name.substring(0,Math.min(name.length(),64))+" · retouche")
                .put("retouchPasses",1).put("retouchStrength",strength)
                .put("retouchFaceRequested",face).put("retouchFaceUsed",fitted)
                .put("faceReliefUsed",fitted||info.optBoolean("faceReliefUsed")).put("reprojectedPixels",painted)
                .put("qualityReport",report.summary()).put("localOnly",true).put("engine","TripoSR");
            progress.check();progress.update("Enregistrement d’une copie du GLB…");
            if(!staging.createNewFile())throw new IOException("Choisis un nouveau fichier de destination.");
            boolean ok=false;
            try{
                ExternalViewerGlbExporter.write(staging,model.mesh,model.texture,info);
                progress.check();
                if(staging.length()>TripoLocalGlb.MAX_BYTES)throw new IOException("La copie dépasse 64 Mio.");
                ok=true;return info;
            }finally{if(!ok)staging.delete();}
        }finally{model.texture.recycle();}
    }

    // Keep a coherent facial expression. Reducing the whole Z displacement,
    // instead of clipping vertices individually, avoids ridges through the eyes.
    private static boolean adjust(float[] original,float[] smoothed,float[] p,int[] ids){
        for(int pass=0;pass<14;pass++){
            check();
            boolean safe=true;
            for(int t=0;t<ids.length;t+=3){
                int a=3*ids[t],b=3*ids[t+1],c=3*ids[t+2];
                if(p[a+2]==smoothed[a+2]&&p[b+2]==smoothed[b+2]&&p[c+2]==smoothed[c+2])continue;
                if(!stable(original,p,a,b,c)){safe=false;break;}
            }
            if(safe)return true;
            for(int k=2;k<p.length;k+=3)p[k]=smoothed[k]+.72f*(p[k]-smoothed[k]);
        }
        System.arraycopy(smoothed,0,p,0,p.length);
        return false;
    }
    private static boolean stable(float[] p,float[] q,int a,int b,int c){
        double x=p[b]-p[a],y=p[b+1]-p[a+1],z=p[b+2]-p[a+2],
                r=p[c]-p[a],s=p[c+1]-p[a+1],t=p[c+2]-p[a+2];
        double u=q[b]-q[a],v=q[b+1]-q[a+1],w=q[b+2]-q[a+2],
                i=q[c]-q[a],j=q[c+1]-q[a+1],k=q[c+2]-q[a+2];
        double nx=y*t-z*s,ny=z*r-x*t,nz=x*s-y*r;
        double mx=v*k-w*j,my=w*i-u*k,mz=u*j-v*i;
        double area=nx*nx+ny*ny+nz*nz,out=mx*mx+my*my+mz*mz,dot=nx*mx+ny*my+nz*mz;
        return dot>.05*area&&dot*dot>.01*area*out&&out>.011*area&&out<15.9*area
                &&edge(x,y,z,u,v,w)&&edge(r,s,t,i,j,k)&&edge(x-r,y-s,z-t,u-i,v-j,w-k);
    }
    private static boolean edge(double x,double y,double z,double u,double v,double w){
        double old=x*x+y*y+z*z,n=u*u+v*v+w*w;
        return n>old*.11&&n<old*5.40;
    }
}
