package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Rotated learned volumes fused under the four measured silhouettes, then photo-textured. */
public final class TripoSRFourViewVolume {
    private TripoSRFourViewVolume(){}

    /**
     * V6.2 robust multi-view consensus.
     * A single hallucinating view can no longer dominate 75% of the result:
     * the two strongest agreeing views carry most of the surface decision.
     */
    public static float combine(TripoSRField[] fields,float x,float y,float z){
        if(fields==null||fields.length!=4)throw new IllegalArgumentException("Quatre champs IA requis.");
        float weighted=0,weight=0,best=0,second=0;
        for(int view=0;view<4;view++){
            float visible=view==0?z:view==1?-z:view==2?x:-x;
            float w=.45f+1.55f*Math.max(0,visible);
            float p=fields[view].probability(view,x,y,z);
            weighted+=w*p;weight+=w;
            if(p>=best){second=best;best=p;}else if(p>second)second=p;
        }
        float value=.40f*best+.40f*second+.20f*(weighted/weight);
        return Math.max(0,Math.min(1,value));
    }
    public static float combineCalibrated(TripoSRField[] fields,FourViewCalibration calibration,float x,float y,float z){
        float best=0,second=0,sum=0,weight=0;
        for(int view=0;view<4;view++){
            float probability=calibration.probability(fields[view],view,x,y,z);
            float agreement=view<2?calibration.frontAgreement:calibration.profileAgreement;
            float ww=.35f+.65f*agreement;sum+=ww*probability;weight+=ww;
            if(probability>=best){second=best;best=probability;}else if(probability>second)second=probability;
        }
        return .40f*best+.40f*second+.20f*sum/weight;
    }

    private static int find(int[] parent,int value){
        int root=value;while(parent[root]!=root)root=parent[root];
        while(parent[value]!=value){int next=parent[value];parent[value]=root;value=next;}
        return root;
    }
    private static void union(int[] parent,int a,int b){
        int ra=find(parent,a),rb=find(parent,b);if(ra!=rb)parent[rb]=ra;
    }

    /** Remove only tiny disconnected reconstruction specks; keep meaningful separate parts. */
    static MeshData removeTinyComponents(MeshData mesh){
        int[] in=mesh.getIndices();int vertices=mesh.getVertexCount(),triangles=in.length/3;
        if(triangles<48)return mesh;
        int[] parent=new int[vertices];for(int i=0;i<vertices;i++)parent[i]=i;
        for(int i=0;i<in.length;i+=3){union(parent,in[i],in[i+1]);union(parent,in[i],in[i+2]);}
        int[] counts=new int[vertices];int largest=0;
        for(int i=0;i<in.length;i+=3){int root=find(parent,in[i]);counts[root]++;largest=Math.max(largest,counts[root]);}
        int threshold=Math.max(24,largest/200);int keptTriangles=0;
        for(int i=0;i<in.length;i+=3)if(counts[find(parent,in[i])]>=threshold)keptTriangles++;
        if(keptTriangles==triangles)return mesh;

        boolean[] used=new boolean[vertices];
        for(int i=0;i<in.length;i+=3)if(counts[find(parent,in[i])]>=threshold){
            used[in[i]]=used[in[i+1]]=used[in[i+2]]=true;
        }
        int[] remap=new int[vertices];Arrays.fill(remap,-1);int keptVertices=0;
        for(int i=0;i<vertices;i++)if(used[i])remap[i]=keptVertices++;
        float[] oldP=mesh.getPositions(),oldN=mesh.getNormals();
        float[] p=new float[keptVertices*3],n=new float[keptVertices*3],uv=new float[keptVertices*2];
        for(int i=0;i<vertices;i++)if(remap[i]>=0){
            System.arraycopy(oldP,i*3,p,remap[i]*3,3);
            System.arraycopy(oldN,i*3,n,remap[i]*3,3);
        }
        int[] out=new int[keptTriangles*3];int o=0;
        for(int i=0;i<in.length;i+=3)if(counts[find(parent,in[i])]>=threshold){
            out[o++]=remap[in[i]];out[o++]=remap[in[i+1]];out[o++]=remap[in[i+2]];
        }
        return new MeshData(p,n,uv,out);
    }

    public static FourViewCalibration calibrate(Bitmap[] images){
        if(images==null||images.length!=4)throw new IllegalArgumentException("Quatre vues requises.");
        for(Bitmap image:images)if(image==null||image.isRecycled())throw new IllegalArgumentException("Vue illisible.");
        float fa=Math.max(images[0].getWidth()/(float)images[0].getHeight(),images[1].getWidth()/(float)images[1].getHeight())*1.08f;
        float sa=Math.max(images[2].getWidth()/(float)images[2].getHeight(),images[3].getWidth()/(float)images[3].getHeight())*1.08f;
        boolean[][] measured=new boolean[4][];
        for(int view=0;view<4;view++)measured[view]=OfflineFourViewVolume.silhouette(images[view],96,96,view<2?fa:sa);
        return new FourViewCalibration(measured,96);
    }
    public static OfflineImageVolume.Result build(Bitmap[] images,TripoSRField[] fields,int requested,float profileScale)throws Exception{
        return build(images,fields,requested,profileScale,true);
    }
    public static OfflineImageVolume.Result build(Bitmap[] images,TripoSRField[] fields,int requested,float profileScale,boolean smoothing)throws Exception{
        return build(images,fields,requested,profileScale,smoothing,TripoQualityOptions.defaults());
    }
    public static OfflineImageVolume.Result build(Bitmap[] images,TripoSRField[] fields,int requested,float profileScale,boolean smoothing,TripoQualityOptions options)throws Exception{
        return buildInternal(images,fields,requested,profileScale,smoothing,options,null,false);
    }
    /** Four-view scan with adaptive mesh density and optional cached depth refinement. */
    public static OfflineImageVolume.Result buildFusion(Bitmap[] images,TripoSRField[] fields,int requested,
            float profileScale,boolean smoothing,TripoQualityOptions options,OfflineDepthField[] depthMaps)throws Exception{
        return buildInternal(images,fields,requested,profileScale,smoothing,options,depthMaps,true);
    }
    private static OfflineImageVolume.Result buildInternal(Bitmap[] images,TripoSRField[] fields,int requested,
            float profileScale,boolean smoothing,TripoQualityOptions options,OfflineDepthField[] depthMaps,boolean fusion)throws Exception{
        if(images==null||images.length!=4||fields==null||fields.length!=4)throw new IllegalArgumentException("Ajoute les quatre vues du même objet.");
        for(int i=0;i<4;i++)if(images[i]==null||images[i].isRecycled()||fields[i]==null)throw new IllegalArgumentException("Une forme IA est absente.");
        float fa=Math.max(images[0].getWidth()/(float)images[0].getHeight(),images[1].getWidth()/(float)images[1].getHeight())*1.08f;
        float sa=Math.max(images[2].getWidth()/(float)images[2].getHeight(),images[3].getWidth()/(float)images[3].getHeight())*1.08f;
        float scale=Math.max(.65f,Math.min(1.35f,profileScale));int h=Math.max(48,Math.min(fusion?160:112,requested));
        FourViewCalibration calibration=calibrate(images);
        if(Runtime.getRuntime().maxMemory()<192L*1024*1024)h=Math.min(h,64);
        MeshData mesh=null;int w=0,d=0;
        for(int attempt=0;attempt<(fusion?7:3);attempt++){
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            w=Math.max(16,Math.min(fusion?320:128,Math.round(h*fa)));d=Math.max(16,Math.min(fusion?320:128,Math.round(h*sa)));
            if(fusion){
                int[] grid={w,h,d};
                LocalGridBudget.fit(grid,LocalGridBudget.limit(Runtime.getRuntime().maxMemory()));
                w=grid[0]; h=grid[1]; d=grid[2];
            }
            boolean[][] masks=new boolean[4][];float[][] distances=new float[4][];
            for(int view=0;view<4;view++){
                int span=view<2?w:d;masks[view]=calibration.alignedMask(view,span,h);
                distances[view]=FourViewCalibration.distances(masks[view],span,h);
            }
            float[] values=new float[w*h*d];
            for(int y=1;y<h-1;y++){
                if(Thread.currentThread().isInterrupted())throw new CancellationException();
                for(int x=1;x<w-1;x++)for(int z=1;z<d-1;z++){
                    int i=(y*w+x)*d+z;
                    // One-pixel signed contour tolerance avoids amputating a thin limb
                    // solely because opposite masks disagree by a subpixel amount.
                    float front=distances[0][y*w+x],back=distances[1][y*w+w-1-x],
                            right=distances[2][y*d+d-1-z],left=distances[3][y*d+z];
                    float contour=fusion?TripoFusionSilhouetteField.consensusContour(front,back,right,left):
                            Math.min(Math.min(front,back),Math.min(right,left));
                    if(fusion?!TripoFusionSilhouetteField.hasSupport(contour):contour<=-1)continue;
                    float xx=2f*x/(w-1)-1,yy=1-2f*y/(h-1),zz=2f*z/(d-1)-1;
                    float neural=combineCalibrated(fields,calibration,xx,yy,zz);
                    if(fusion){
                        // Critical: four independent TripoSR predictions disagree at the
                        // arms, face and legs; do NOT let them amputate a photographed
                        // silhouette. Learned shape only nudges its signed boundary.
                        values[i]=TripoFusionSilhouetteField.probability(contour,neural);
                    }else{
                        float support=Math.max(0,Math.min(1,.76f+.5f*contour));
                        values[i]=Math.min(neural,support);
                    }
                }
            }
            try{mesh=fusion?OfflineHullMesher.buildDetailedField(values,w,h,d,options.triangleBudget()):OfflineHullMesher.buildField(values,w,h,d);break;}
            catch(OfflineHullMesher.TooComplexException e){h=Math.max(32,Math.round(h*(fusion?.85f:.72f)));}
        }
        if(mesh==null)throw new IllegalArgumentException("Forme IA trop complexe. Réduis le détail.");
        if(mesh.getTriangleCount()<24)throw new IllegalArgumentException("Les formes IA ne correspondent pas suffisamment. Vérifie la même pose et les quatre détourages, ou choisis Silhouettes.");

        mesh=removeTinyComponents(mesh);
        float sx=fa/(w/(float)h),sz=sa*scale/(d/(float)h);float[] p=mesh.getPositions(),n=mesh.getNormals();
        for(int i=0;i<p.length;i+=3){
            p[i]*=sx;p[i+2]*=sz;
            float nx=n[i]/sx,ny=n[i+1],nz=n[i+2]/sz,len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len>1e-8f){n[i]=nx/len;n[i+1]=ny/len;n[i+2]=nz/len;}
        }
        OfflineMeshFinisher.Result finished=OfflineMeshFinisher.finish(mesh,smoothing,.8f/(h-1));
        mesh=finished.mesh;
        String depthMethod="";
        if(fusion&&depthMaps!=null){
            TripoFusionDepthRefiner.Result refined=TripoFusionDepthRefiner.refine(mesh,depthMaps,images,calibration,fa,sa,scale);
            mesh=refined.mesh;depthMethod=" · "+refined.summary();
        }
        return VisibilityPhotoTexture.bake(mesh,images,fa,sa,scale,calibration,
            (fusion?"Tripo Fusion 360° · silhouettes protégées (3 vues concordantes sur 4) + TripoSR + textures réelles":"TripoSR IA 3D · 4 vues recalées")+" · accord face/dos "+Math.round(calibration.frontAgreement*100)+" %, profils "+Math.round(calibration.profileAgreement*100)+" % · "+fields[0].side+"³ neuronal · grille finale "+w+" × "+h+" × "+d+" · budget "+(fusion?options.triangleBudget():120000)+" triangles"+depthMethod+" · CPU local"+(smoothing?" · lissage léger borné":" · sans lissage")+" · "+finished.components+" partie(s) séparée(s) · "+finished.boundaryEdges+" bord(s) ouverts",options);
    }
}
