package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.concurrent.CancellationException;

/** Native one-image learned shape and RGB. No invented input views or silhouette extrusion. */
public final class TripoSRSingleViewVolume {
    public static final String HEAD_METHOD="Crâne et profils · oreilles estimées";
    public static final String SEAM_METHOD="raccords des textures harmonisés";
    public static final String COLOR_METHOD="raccord chromatique des tempes et du crâne";
    public static final String MATERIAL_METHOD="matières des côtés et du dos affinées";
    private static final int TILE=6;
    private TripoSRSingleViewVolume(){}
    private static void check(){if(Thread.currentThread().isInterrupted())throw new CancellationException();}

    /** Detailed path retains native proportions; no silhouette extrusion or invented views. */
    public static OfflineImageVolume.Result buildDetailed(TripoSRRefinedField field,Bitmap photo,boolean smoothing){
        return buildDetailed(field,photo,smoothing,TripoQualityOptions.defaults());
    }
    public static OfflineImageVolume.Result buildDetailed(TripoSRRefinedField field,Bitmap photo,boolean smoothing,TripoQualityOptions options){
        return buildDetailed(field,photo,smoothing,options,null,null,0);
    }
    public static OfflineImageVolume.Result buildDetailed(TripoSRRefinedField field,Bitmap photo,boolean smoothing,TripoQualityOptions options,TripoDetailRegion region,OfflineDepthField detailDepth,float detailStrength){
        return buildDetailed(field,photo,smoothing,options,region,detailDepth,detailStrength,null);
    }
    public static OfflineImageVolume.Result buildDetailed(TripoSRRefinedField field, Bitmap photo,
            boolean smoothing, TripoQualityOptions options, TripoDetailRegion region,
            OfflineDepthField detailDepth, float detailStrength, TripoFaceRelief face) {
        return buildDetailed(field,photo,smoothing,options,region,detailDepth,detailStrength,face,false);
    }
    public static OfflineImageVolume.Result buildDetailed(TripoSRRefinedField field, Bitmap photo,
            boolean smoothing, TripoQualityOptions options, TripoDetailRegion region,
            OfflineDepthField detailDepth, float detailStrength, TripoFaceRelief face, boolean headCompletion) {
        if(field==null||photo==null||photo.isRecycled())throw new IllegalArgumentException("Image et champ détaillé requis.");
        float[] b=field.bounds;
        boolean closeup=region!=null&&detailDepth!=null&&detailStrength>0;int baseBudget=options.baseTriangleBudget(closeup);
        TripoAdaptiveMesher.Result selected=TripoAdaptiveMesher.build(field,baseBudget,options.adaptiveMeshing,smoothing&&options.adaptiveMeshing);
        MeshData mesh=selected.mesh;int w=selected.w,h=selected.h,d=selected.d;
        if(mesh==null||mesh.getTriangleCount()<24)throw new IllegalArgumentException("Image non exploitable par TripoSR. Vérifie le sujet entier.");
        float[] p=mesh.getPositions();for(int i=0;i<p.length;i+=3){p[i]=b[1]+(p[i]*h/w+1)*.5f*(b[4]-b[1]);p[i+1]=b[2]+(p[i+1]+1)*.5f*(b[5]-b[2]);p[i+2]=b[0]+(p[i+2]*h/d+1)*.5f*(b[3]-b[0]);}
        mesh=TripoSRFourViewVolume.removeTinyComponents(mesh);
        OfflineMeshFinisher.Result finished=OfflineMeshFinisher.finish(mesh,smoothing,.4f*(b[5]-b[2])/(h-1));
        MeshData detailed=finished.mesh;String detailMethod="";
        if(smoothing&&options.adaptiveMeshing){
            float[] positions=detailed.getPositions();int[] indices=detailed.getIndices();
            float[] baseline=positions.clone();
            int moved=TripoSurfacePolish.apply(positions,indices,.9f);
            TripoSurfaceCrossings.Report checked=TripoSurfaceCrossings.repair(baseline,positions,indices);
            if(!checked.verified)moved=0;
            if(checked.verified&&(moved>0||checked.original!=checked.remaining)) {
                detailed=new MeshData(positions,OfflineMeshFinisher.normals(positions,indices),detailed.getTexCoords(),indices);
                detailMethod=" · lissage des marches · croisements avant gros plan "+checked.original+" → "+checked.remaining;
            }
        }
        TripoHeadFrame head=null;
        if(region!=null&&detailDepth!=null){TripoDetailRefiner.Result refinement=TripoDetailRefiner.refine(detailed,photo,region,detailDepth,detailStrength,options.triangleBudget(),face,headCompletion,smoothing);
            detailed=refinement.mesh;
            head=refinement.head;
            detailMethod+=" · "+refinement.summary()+(head!=null&&!head.textureOnly?" · "+HEAD_METHOD:"");
        }
        if(smoothing&&options.adaptiveMeshing)
            TripoSurfacePolish.shade(detailed.getPositions(),detailed.getIndices(),detailed.getNormals(),.82f);
        return TripoSRPhotoTexture.bake(detailed,field,photo,"TripoSR IA 3D · 1 image · grille centrée "+field.nx+" × "+field.ny+" × "+field.nz+" · maillage "+w+" × "+h+" × "+d+" · budget "+options.triangleBudget()+" triangles"+(closeup?" · réserve gros plan "+(options.triangleBudget()-baseBudget):"")+((w<field.ny||h<field.nz||d<field.nx)?" · grille optimisée selon le budget de triangles":" · détail intégral")+(options.adaptiveMeshing?" · précision adaptative "+selected.attempts+" essais":"")+(options.maximumPower?" · puissance maximale":"")+" · CPU local"+(smoothing?(options.adaptiveMeshing?" · contours sous-voxel et lissage borné":" · lissage léger borné"):" · sans lissage")+" · "+finished.components+" partie(s) séparée(s) · "+finished.boundaryEdges+" bord(s) ouverts"+detailMethod,options,region,head,headCompletion);
    }

    public static OfflineImageVolume.Result build(TripoSRField field,boolean smoothing){
        if(field==null||!field.hasColors())throw new IllegalArgumentException("Forme et couleurs TripoSR requises.");
        int side=field.side;
        if(Runtime.getRuntime().maxMemory()<192L*1024*1024)side=Math.min(side,64);
        MeshData mesh=null;
        for(int attempt=0;attempt<3;attempt++){
            float[] values=new float[side*side*side];
            for(int y=1;y<side-1;y++){
                check();float yy=1-2f*y/(side-1);
                for(int x=1;x<side-1;x++)for(int z=1;z<side-1;z++)
                    values[(y*side+x)*side+z]=field.singleProbability(2f*x/(side-1)-1,yy,2f*z/(side-1)-1);
            }
            try{mesh=OfflineHullMesher.buildField(values,side,side,side);break;}
            catch(OfflineHullMesher.TooComplexException e){side=Math.max(32,Math.round(side*.72f));}
        }
        if(mesh==null||mesh.getTriangleCount()<24)throw new IllegalArgumentException("Image non exploitable par TripoSR. Vérifie le détourage et le sujet entier.");
        mesh=TripoSRFourViewVolume.removeTinyComponents(mesh);
        OfflineMeshFinisher.Result finished=OfflineMeshFinisher.finish(mesh,smoothing,.8f/(side-1));
        return texture(finished.mesh,field,"TripoSR IA 3D · 1 image · forme et couleurs neuronales estimées · "+field.side+"³ · CPU local"+(smoothing?" · lissage léger borné":" · sans lissage")+" · "+finished.components+" partie(s) séparée(s)");
    }

    /** Small padded triangle tiles preserve learned vertex colors in the existing textured GLB path. */
    private static OfflineImageVolume.Result texture(MeshData mesh,TripoSRField field,String method){
        int[] original=mesh.getIndices();int triangles=original.length/3;
        int columns=(int)Math.ceil(Math.sqrt(triangles)),rows=(triangles+columns-1)/columns;
        int width=columns*TILE,height=rows*TILE;
        float[] sourceP=mesh.getPositions(),sourceN=mesh.getNormals();
        float[] p=new float[original.length*3],n=new float[p.length],uv=new float[original.length*2];int[] ids=new int[original.length];
        Bitmap atlas=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try{
            int[] tile=new int[TILE*TILE],colors=new int[3];
            int[] tx={1,4,1},ty={1,1,4};
            for(int t=0;t<triangles;t++){
                if((t&255)==0)check();int x=t%columns*TILE,y=t/columns*TILE;
                for(int k=0;k<3;k++){
                    int dst=t*3+k,src=original[dst]*3;ids[dst]=dst;
                    System.arraycopy(sourceP,src,p,dst*3,3);System.arraycopy(sourceN,src,n,dst*3,3);
                    uv[dst*2]=(x+tx[k]+.5f)/width;uv[dst*2+1]=(y+ty[k]+.5f)/height;
                    colors[k]=field.singleColor(sourceP[src],sourceP[src+1],sourceP[src+2]);
                }
                for(int yy=0;yy<TILE;yy++)for(int xx=0;xx<TILE;xx++){
                    float wb=Math.max(0,(xx-1)/3f),wc=Math.max(0,(yy-1)/3f),wa=Math.max(0,1-wb-wc),sum=wa+wb+wc;
                    int r=Math.round((((colors[0]>>>16)&255)*wa+((colors[1]>>>16)&255)*wb+((colors[2]>>>16)&255)*wc)/sum);
                    int g=Math.round((((colors[0]>>>8)&255)*wa+((colors[1]>>>8)&255)*wb+((colors[2]>>>8)&255)*wc)/sum);
                    int b=Math.round(((colors[0]&255)*wa+(colors[1]&255)*wb+(colors[2]&255)*wc)/sum);
                    tile[yy*TILE+xx]=0xff000000|(r<<16)|(g<<8)|b;
                }
                atlas.setPixels(tile,0,TILE,x,y,TILE,TILE);
            }
            return new OfflineImageVolume.Result(new MeshData(p,n,uv,ids),atlas,method+" · texture RGB neuronale "+width+" × "+height);
        }catch(RuntimeException|Error e){atlas.recycle();throw e;}
    }
}
