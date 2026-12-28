package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Six continuous planar UV islands. Source detail is projected only on visible front
 * surfaces. Hidden surfaces keep neural RGB with optional head colour calibration. */
public final class TripoSRPhotoTexture {
    private static final int MAP=Runtime.getRuntime().maxMemory()<192L*1024*1024?256:512;
    private TripoSRPhotoTexture(){}
    private static void check(){if(Thread.currentThread().isInterrupted())throw new CancellationException();}
    private static float clamp(float v){return Math.max(0,Math.min(1,v));}
    // A visible cheek is still observed in the source photo. The former fade up
    // to nz=.55 replaced it with neural colour in patches around fine relief.
    // Fade only at grazing incidence; hidden surfaces remain entirely neural.
    private static float photoFacing(float nz){float weight=clamp((nz-.02f)/.10f);return weight*weight*(3-2*weight);}
    private static int axisU(int view){return view<2||view>=4?0:2;}
    private static int axisV(int view){return view<4?1:2;}
    private static boolean flipU(int view){return view==1||view==2;}
    private static boolean flipV(int view){return view<4||view==5;}
    private static int depthAxis(int view){return view<2?2:view<4?0:1;}
    private static float sign(int view){return view%2==0?1:-1;}
    private static float coordinate(float value,int axis,boolean flip,float[] bounds){float out=(value-bounds[axis])/(bounds[axis+3]-bounds[axis]);return flip?1-out:out;}
    private static int view(float nx,float ny,float nz){return Math.abs(nz)>=Math.max(Math.abs(nx),Math.abs(ny))?(nz>=0?0:1):Math.abs(nx)>=Math.abs(ny)?(nx>=0?2:3):(ny>=0?4:5);}

    private static final class Maps {
        final float[][] depths=new float[6][],normalZ=new float[6][];
        final float[] bounds=new float[]{Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY};
        final int[] left=new int[MAP],right=new int[MAP];
        Maps(MeshData mesh){this(mesh,false);}
        Maps(MeshData mesh,boolean frontOnly){
            float[] p=mesh.getPositions(),n=mesh.getNormals();int[] indices=mesh.getIndices();
            for(int i=0;i<p.length;i++){int a=i%3;bounds[a]=Math.min(bounds[a],p[i]);bounds[a+3]=Math.max(bounds[a+3],p[i]);}
            for(int a=0;a<3;a++){float pad=Math.max(.001f,(bounds[a+3]-bounds[a])*.002f);bounds[a]-=pad;bounds[a+3]+=pad;}
            for(int v=0;v<(frontOnly?1:6);v++){
                depths[v]=new float[MAP*MAP];normalZ[v]=new float[MAP*MAP];Arrays.fill(depths[v],Float.NEGATIVE_INFINITY);
                int au=axisU(v),av=axisV(v),ad=depthAxis(v);
                for(int t=0;t<indices.length;t+=3){
                    if((t&3071)==0)check();int a=indices[t]*3,b=indices[t+1]*3,c=indices[t+2]*3;
                    float ax=coordinate(p[a+au],au,flipU(v),bounds)*(MAP-1),ay=coordinate(p[a+av],av,flipV(v),bounds)*(MAP-1);
                    float bx=coordinate(p[b+au],au,flipU(v),bounds)*(MAP-1),by=coordinate(p[b+av],av,flipV(v),bounds)*(MAP-1);
                    float cx=coordinate(p[c+au],au,flipU(v),bounds)*(MAP-1),cy=coordinate(p[c+av],av,flipV(v),bounds)*(MAP-1);
                    float den=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy);if(Math.abs(den)<1e-8f)continue;
                    int x0=Math.max(0,(int)Math.floor(Math.min(ax,Math.min(bx,cx)))),x1=Math.min(MAP-1,(int)Math.ceil(Math.max(ax,Math.max(bx,cx))));
                    int y0=Math.max(0,(int)Math.floor(Math.min(ay,Math.min(by,cy)))),y1=Math.min(MAP-1,(int)Math.ceil(Math.max(ay,Math.max(by,cy))));
                    for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
                        float wa=((by-cy)*(x-cx)+(cx-bx)*(y-cy))/den,wb=((cy-ay)*(x-cx)+(ax-cx)*(y-cy))/den,wc=1-wa-wb;if(Math.min(wa,Math.min(wb,wc))<-.001f)continue;
                        float dd=sign(v)*(wa*p[a+ad]+wb*p[b+ad]+wc*p[c+ad]);int index=y*MAP+x;
                        if(dd>depths[v][index]){depths[v][index]=dd;normalZ[v][index]=wa*n[a+2]+wb*n[b+2]+wc*n[c+2];}
                    }
                }
            }
            Arrays.fill(left,MAP);Arrays.fill(right,-1);
            for(int y=0;y<MAP;y++)for(int x=0;x<MAP;x++)if(Float.isFinite(depths[0][y*MAP+x])){left[y]=Math.min(left[y],x);right[y]=Math.max(right[y],x);}
        }
        boolean visibleFront(float x,float y,float z){
            return visible(0,x,y,z);
        }
        boolean visible(int view,float x,float y,float z){
            int au=axisU(view),av=axisV(view),ad=depthAxis(view);float pu=au==0?x:au==1?y:z,pv=av==0?x:av==1?y:z,pd=ad==0?x:ad==1?y:z;
            float u=coordinate(pu,au,flipU(view),bounds),v=coordinate(pv,av,flipV(view),bounds);if(u<0||u>1||v<0||v>1)return false;
            float fx=u*(MAP-1),fy=v*(MAP-1);int ix=Math.min(MAP-2,(int)fx),iy=Math.min(MAP-2,(int)fy);fx-=ix;fy-=iy;float nearest=0,weights=0;
            // Interpolate at this point: a neighbourhood maximum wrongly rejects visible
            // pixels on steep noses, lips and folds as if they were behind another surface.
            for(int yy=0;yy<2;yy++)for(int xx=0;xx<2;xx++){
                float dd=depths[view][(iy+yy)*MAP+ix+xx],weight=(xx==0?1-fx:fx)*(yy==0?1-fy:fy);if(Float.isFinite(dd)){nearest+=dd*weight;weights+=weight;}
            }
            return weights>0&&pd*sign(view)>=nearest/weights-2*(bounds[ad+3]-bounds[ad])/(MAP-1);
        }
    }
    private static final class Photo {
        final int w,h;final int[] pixels,left,right;int top,bottom;
        final TripoPhotoRegistration mapping;
        final TripoDetailRegion region;float stableModelLeft,stableModelRight,stablePhotoLeft,stablePhotoRight;boolean stable;
        Photo(Bitmap image,Maps maps,TripoDetailRegion region){
            this.region=region;
            w=image.getWidth();h=image.getHeight();pixels=new int[w*h];image.getPixels(pixels,0,w,0,0,w,h);left=new int[h];right=new int[h];Arrays.fill(left,w);Arrays.fill(right,-1);top=h;bottom=-1;
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((pixels[y*w+x]>>>24)>128){left[y]=Math.min(left[y],x);right[y]=Math.max(right[y],x);top=Math.min(top,y);bottom=Math.max(bottom,y);}
            mapping=new TripoPhotoRegistration(maps.left,maps.right,left,right,top,bottom,w);
        }
        void register(Maps maps){
            if(region==null||bottom<=top)return;
            float y0=(region.top*(h-1)-top)/(bottom-top),y1=(region.bottom*(h-1)-top)/(bottom-top);
            float[] ml=new float[MAP],mr=new float[MAP],pl=new float[h],pr=new float[h];int mc=0,pc=0;
            for(int row=0;row<MAP;row++)if(row/(float)(MAP-1)>y0+(y1-y0)*.2f&&row/(float)(MAP-1)<y1-(y1-y0)*.2f&&maps.right[row]>maps.left[row]){ml[mc]=maps.left[row];mr[mc++]=maps.right[row];}
            for(int row=0;row<h;row++)if(row/(float)(h-1)>region.top+(region.bottom-region.top)*.2f&&row/(float)(h-1)<region.bottom-(region.bottom-region.top)*.2f&&right[row]>left[row]){pl[pc]=left[row];pr[pc++]=right[row];}
            if(mc<2||pc<2)return;
            Arrays.sort(ml,0,mc);Arrays.sort(mr,0,mc);Arrays.sort(pl,0,pc);Arrays.sort(pr,0,pc);
            stableModelLeft=ml[mc/2];stableModelRight=mr[mc/2];stablePhotoLeft=pl[pc/2];stablePhotoRight=pr[pc/2];
            stable=stableModelRight>stableModelLeft&&stablePhotoRight>stablePhotoLeft;
        }
        // Each row uses a continuous transform. In the selected detail its scale is
        // constant, so a jagged hair/cheek silhouette cannot stretch individual eyes.
        boolean transform(float vv,Maps maps,float[] out){
            if(bottom<=top)return false;
            float py=top+vv*(bottom-top);
            float pl=mapping.horizontal(0,vv)*(w-1),pr=mapping.horizontal(1,vv)*(w-1);
            if(stable){
                float v=py/(h-1),pad=Math.max(.045f,(region.bottom-region.top)*.33f);
                float blend=clamp(Math.min((v-region.top+pad)/pad,(region.bottom+pad-v)/pad));
                blend=blend*blend*(3-2*blend);
                float scale=(stablePhotoRight-stablePhotoLeft)/(stableModelRight-stableModelLeft);
                pl+=blend*(stablePhotoLeft-stableModelLeft*scale-pl);
                pr+=blend*(stablePhotoLeft+(MAP-1-stableModelLeft)*scale-pr);
            }
            out[0]=0;out[1]=MAP-1;out[2]=pl;out[3]=pr;out[4]=py;return pr>pl;
        }
        boolean project(float x,float y,Maps maps,float[] out,float[] transform){
            float vv=coordinate(y,1,true,maps.bounds);if(!transform(vv,maps,transform))return false;
            float fraction=(coordinate(x,0,false,maps.bounds)*(MAP-1)-transform[0])/(transform[1]-transform[0]);
            out[0]=(transform[2]+fraction*(transform[3]-transform[2]))/(w-1);out[1]=transform[4]/(h-1);
            return fraction>=0&&fraction<=1;
        }
        boolean unproject(float u,float v,Maps maps,float[] out,float[] transform){
            if(bottom<=top)return false;float vv=(v*(h-1)-top)/(bottom-top);
            if(vv<0||vv>1||!transform(vv,maps,transform))return false;
            float fraction=(u*(w-1)-transform[2])/(transform[3]-transform[2]);
            float modelU=(transform[0]+fraction*(transform[1]-transform[0]))/(MAP-1);
            out[0]=maps.bounds[0]+modelU*(maps.bounds[3]-maps.bounds[0]);out[1]=maps.bounds[4]-vv*(maps.bounds[4]-maps.bounds[1]);return true;
        }
        int sample(float x,float y){
            if(x<0||y<0||x>w-1||y>h-1)return 0;
            int ix=Math.min(w-2,(int)x),iy=Math.min(h-2,(int)y);x-=ix;y-=iy;float alpha=0,r=0,g=0,b=0;
            for(int a=0;a<2;a++)for(int bb=0;bb<2;bb++){
                int c=pixels[(iy+bb)*w+ix+a];float weight=(a==0?1-x:x)*(bb==0?1-y:y),aw=weight*(c>>>24);alpha+=aw;r+=((c>>>16)&255)*aw;g+=((c>>>8)&255)*aw;b+=(c&255)*aw;
            }
            if(alpha<1)return 0;return (Math.round(alpha)<<24)|(Math.round(r/alpha)<<16)|(Math.round(g/alpha)<<8)|Math.round(b/alpha);
        }
        int projected(float x,float y,Maps maps,float[] uv,float[] transform){
            return project(x,y,maps,uv,transform)?sample(uv[0]*(w-1),uv[1]*(h-1)):0;
        }
    }
    /** Shared source registration for geometry, UVs and texture: all use the same crop. */
    public static final class FrontProjection {
        private final Maps maps;private final Photo photo;private final float[] transform=new float[5];
        FrontProjection(MeshData mesh,Bitmap image,TripoDetailRegion region){maps=new Maps(mesh,true);photo=new Photo(image,maps,region);photo.register(maps);}
        public boolean source(float x,float y,float[] out){return photo.project(x,y,maps,out,transform);}
        public boolean unproject(float u,float v,float[] out){return photo.unproject(u,v,maps,out,transform);}
        public boolean visible(float x,float y,float z){return maps.visibleFront(x,y,z);}
        public float width(TripoDetailRegion region) {
            float[] a=new float[2],b=new float[2];
            float mid=(region.top+region.bottom)*.5f;
            if(!photo.unproject(region.left,mid,maps,a,transform) ||
                    !photo.unproject(region.right,mid,maps,b,transform))return 0;
            return b[0]-a[0];
        }
        public float height(){return maps.bounds[4]-maps.bounds[1];}
    }
    public static FrontProjection frontProjection(MeshData mesh,Bitmap image,TripoDetailRegion region){return new FrontProjection(mesh,image,region);}

    private static int blend(int neural,int photo,float weight){
        int out=0xff000000;for(int shift=0;shift<=16;shift+=8)out|=Math.round(((neural>>>shift)&255)*(1-weight)+((photo>>>shift)&255)*weight)<<shift;return out;
    }
    public static OfflineImageVolume.Result bake(MeshData mesh,TripoSRRefinedField field,Bitmap photo,String method){
        return bake(mesh,field,photo,method,TripoQualityOptions.defaults());
    }
    public static OfflineImageVolume.Result bake(MeshData mesh,TripoSRRefinedField field,Bitmap photo,String method,TripoQualityOptions options){
        return bake(mesh,field,photo,method,options,null);
    }
    public static OfflineImageVolume.Result bake(MeshData mesh,TripoSRRefinedField field,Bitmap photo,String method,TripoQualityOptions options,TripoDetailRegion region){
        return bake(mesh,field,photo,method,options,region,null);
    }

    private static TripoHeadTexture palette(TripoHeadFrame head,Photo source,Maps maps,float weight){
        if(head==null||source.region==null||!source.stable||weight<=0)return null;
        float[] uv=new float[2],transform=new float[5];
        if(!source.project(head.cx,head.cy,maps,uv,transform))return null;
        float[] b=maps.bounds;
        float px=head.rx*(MAP-1)/(b[3]-b[0])*(transform[3]-transform[2])/(transform[1]-transform[0]);
        float py=head.ry*(source.bottom-source.top)/(b[4]-b[1]);
        return TripoHeadTexture.estimate(source.pixels,source.w,source.h,uv[0]*(source.w-1),uv[1]*(source.h-1),px,py,weight);
    }

    // Keep the colour measured at the very top of the hair on SG. In a
    // short haircut the usual head samples can already fall on the forehead.
    private static int paintSg(TripoHeadFrame head,TripoHeadTexture palette,float[] point,
                               int neural,int colour,float facing,float weight,boolean garment){
        int tinted=paint(head,palette,point,neural,colour,facing,weight);
        if(!garment||head==null||palette==null)return tinted;
        float y=(point[1]-head.cy)/head.ry;
        if(y<-.78f||y>1.3f)return tinted;
        float z=(point[2]-head.cz)/head.rz;
        if(z>.68f)return tinted;
        float x=(point[0]-head.cx)/head.rx;
        float behind=TripoHeadFrame.smooth((.62f-z)*2);
        float hairline=TripoHeadFrame.smooth((y-.24f+.77f*TripoHeadFrame.smooth(-z*2f))*5);
        float keep=behind*hairline*(1-head.earWeight(x,y,z));
        int hair=blend(tinted,neural,.82f*keep);
        return palette.sgEar(hair,x,y,z,head.earWeight(x,y,z),head.ear(x,y,z),facing);
    }

    private static int paint(TripoHeadFrame head,TripoHeadTexture palette,float[] point,
                             int neural,int colour,float facing,float weight){
        if(palette!=null){
            float y=(point[1]-head.cy)/head.ry;
            if(y> -1.34f&&y<1.35f){
                float x=(point[0]-head.cx)/head.rx,z=(point[2]-head.cz)/head.rz;
                int tinted=palette.shade(x,y,z,neural,colour,facing);
                if(!head.textureOnly&&Math.abs(x)>.65f&&Math.abs(z)<.45f&&y<.24f&&y>-.64f){
                    float ear=head.earWeight(x,y,z);
                    if(ear>0)tinted=palette.ear(tinted,head.ear(x,y,z),ear,y,z);
                }
                return tinted;
            }
        }
        return (colour>>>24)>128?blend(neural,colour,facing*weight):neural;
    }

    public static OfflineImageVolume.Result bake(MeshData mesh,TripoSRRefinedField field,Bitmap photo,String method,
            TripoQualityOptions options,TripoDetailRegion region,TripoHeadFrame head){
        return bake(mesh,field,photo,method,options,region,head,head!=null);
    }

    static OfflineImageVolume.Result bake(MeshData mesh,TripoSRRefinedField field,Bitmap photo,String method,
            TripoQualityOptions options,TripoDetailRegion region,TripoHeadFrame head,boolean profiles){
        return bakeColors(mesh,field::color,photo,method,options,region,head,profiles,false);
    }
    @FunctionalInterface public interface SurfaceColor {
        int color(float x,float y,float z);
    }
    /** At the midpoint of each split 3D edge, compare both bilinear RGB samples.
     * A zero edge count means there are no measured seams, not a perfect score. */
    public static final class MaxTextureReport {
        public int isolatedTriangles,seamEdges,strongSeams;
        public boolean legacyAtlas,bodyPalette;
        public float materialGain=1;
    }

    /** Only SF3D samples a continuous learned field on its own triangle atlas. */
    public static OfflineImageVolume.Result bakeMax(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region){
        return bakeMax(mesh,color,photo,options,region,null);
    }

    public static OfflineImageVolume.Result bakeMax(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region,MaxTextureReport report){
        if(report!=null){
            report.isolatedTriangles=report.seamEdges=report.strongSeams=0;
            report.legacyAtlas=false;report.bodyPalette=false;report.materialGain=1;
        }
        try{return bakeMaxSurface(mesh,color,photo,options,region,report);}
        catch(MaxTextureAtlas.Capacity limit){
            // Preserve the original learned mesh on an exceptionally layered asset.
            if(report!=null)report.legacyAtlas=true;
            return bakeColors(mesh,color,photo,"Stable Fast 3D · UV de secours",options,region,null,false,false);
        }
    }

    private static OfflineImageVolume.Result bakeMaxSurface(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region,MaxTextureReport report){
        int cell=options.effectiveTextureCell();
        Maps maps=new Maps(mesh,true);
        Photo source=new Photo(photo,maps,region);
        source.register(maps);
        float[] transform=new float[5],projected=new float[2];
        MaxTextureAtlas.Detail detail=region==null?null:(x,y,z,uv)->{
            if(!maps.visibleFront(x,y,z)||!source.project(x,y,maps,uv,transform)||!region.contains(uv[0],uv[1]))return false;
            uv[0]=(uv[0]-region.left)/(region.right-region.left);
            uv[1]=(uv[1]-region.top)/(region.bottom-region.top);
            return true;
        };
        MaxTextureAtlas layout=new MaxTextureAtlas(mesh,maps.bounds,cell,detail);
        MaxMaterial material=new MaxMaterial(source.pixels,source.w,source.h,options.photoWeight);
        float[] p=mesh.getPositions(),normals=mesh.getNormals();
        for(int i=0,step=3*Math.max(1,p.length/(3*4096));i<p.length;i+=step){
            if(normals[i+2]<.55f||!maps.visibleFront(p[i],p[i+1],p[i+2]))continue;
            int pixel=source.projected(p[i],p[i+1],maps,projected,transform);
            material.observe(color.color(p[i],p[i+1],p[i+2]),pixel);
        }
        material.finish();
        if(report!=null){report.materialGain=material.gain();report.bodyPalette=material.body();}
        MaxTextureAtlas.Shader shader=(x,y,z,nz)->{
            int neural=material.shade(color.color(x,y,z),coordinate(x,0,false,maps.bounds),
                    coordinate(y,1,true,maps.bounds),nz);
            if(nz<=.06f||options.photoWeight==0||!maps.visibleFront(x,y,z))return neural;
            int pixel=source.projected(x,y,maps,projected,transform);
            // Fade to the field at grazing angles and alpha edges in 3D, so
            // both UV copies of a seam see the same material.
            float f=clamp((nz-.06f)/.34f);
            float alpha=clamp(((pixel>>>24)-64)/160f);
            return blend(neural,pixel,options.photoWeight*alpha*f*f*(3-2*f));
        };
        int width=layout.columns*cell;
        int[] edges=report==null?new int[0]:TripoChartBlend.pairs(layout.mesh.getIndices(),layout.source,layout.mesh.getVertexCount());
        MaxTextureAtlas.Seams seams=new MaxTextureAtlas.Seams(layout,edges);
        Bitmap atlas=Bitmap.createBitmap(width,2*cell,Bitmap.Config.ARGB_8888);
        try{
            int[] pixels=new int[cell*cell];byte[] distances=new byte[cell*cell];
            for(int tile=0;tile<layout.columns*2;tile++){
                layout.paint(tile,pixels,distances,shader);
                seams.sample(tile,pixels);
                atlas.setPixels(pixels,0,cell,tile%layout.columns*cell,tile/layout.columns*cell,cell,cell);
            }
            // MaxTextureAtlas clears every tile to opaque and its surface shader
            // always emits RGB. Skip the exporter's second full-size ARGB bitmap.
            atlas.setHasAlpha(false);
            if(report!=null){
                report.isolatedTriangles=layout.isolated;
                report.seamEdges=edges.length/4;
                report.strongSeams=seams.strong();
            }
            return new OfflineImageVolume.Result(layout.mesh,atlas,
                    "Stable Fast 3D · UV par surface · "+layout.isolated+" triangles isolés");
        }catch(RuntimeException|Error bad){atlas.recycle();throw bad;}
    }
    /** TripoSG supplies learned geometry only: hidden colors are estimated by the caller. */
    public static OfflineImageVolume.Result bakeSg(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region){
        return bakeColors(mesh,color,photo,"TripoSG · UV photo",options,region,null,false,true);
    }
    /** Optional masked SG colour estimate. The existing overload remains neutral. */
    public static OfflineImageVolume.Result bakeSg(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region,boolean harmonize){
        return bakeSg(mesh,color,photo,options,region,harmonize,false);
    }

    /** Face colour guidance requires confirmed landmarks, not just a user crop. */
    public static OfflineImageVolume.Result bakeSg(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region,boolean harmonize,boolean confirmedFace){
        return bakeSg(mesh,color,photo,options,region,harmonize,confirmedFace,null);
    }

    /** Preserve the measured frontal registration through local head refinement. */
    public static OfflineImageVolume.Result bakeSg(MeshData mesh,SurfaceColor color,Bitmap photo,
            TripoQualityOptions options,TripoDetailRegion region,boolean harmonize,boolean confirmedFace,MeshData cameraReference){
        if(photo==null||photo.isRecycled()){
            Bitmap blank=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
            try{return bakeSg(mesh,color,blank,options,null);}
            finally{blank.recycle();}
        }
        if(!harmonize||options.photoWeight<=0)return bakeSg(mesh,color,photo,options,region);
        TripoHeadFrame head=null;
        if(confirmedFace&&region!=null){
            SgHeadRefiner.Frame f=SgHeadRefiner.frame(mesh);
            if(f!=null){
                head=f.toHead();
                if(cameraReference!=null)head.projection=frontProjection(cameraReference,photo,region);
            }
        }
        return bakeColors(mesh,color,photo,"TripoSG · UV photo",options,region,head,false,true,true);
    }
    private static OfflineImageVolume.Result bakeColors(MeshData mesh,SurfaceColor field,Bitmap photo,String method,
            TripoQualityOptions options,TripoDetailRegion region,TripoHeadFrame head,boolean profiles,boolean sg){
        return bakeColors(mesh,field,photo,method,options,region,head,profiles,sg,false);
    }
    private static OfflineImageVolume.Result bakeColors(MeshData mesh,SurfaceColor field,Bitmap photo,String method,
            TripoQualityOptions options,TripoDetailRegion region,TripoHeadFrame head,boolean profiles,boolean sg,boolean harmonize){
        int cell=options.effectiveTextureCell(),columns=region==null?3:4;
        Maps maps=new Maps(mesh);
        // Keep the original camera registration: ears and skull relaxation can
        // change both the row silhouette and global bounds. Only visibility,
        // surface depths and non-detail UV charts follow the updated geometry.
        FrontProjection saved=head==null?null:head.projection;
        Maps camera=saved==null?maps:saved.maps;
        Photo source;
        if(saved==null){source=new Photo(photo,camera,region);source.register(camera);}
        else source=saved.photo;
        float[] bounds=maps.bounds,p=mesh.getPositions(),n=mesh.getNormals();int[] original=mesh.getIndices();
        TripoHeadTexture palette=palette(head,source,camera,options.photoWeight);
        SgHiddenPalette tint=sg&&harmonize?SgHiddenPalette.forTripoSg(source.pixels,source.w,source.h):null;
        if(tint!=null)method+=" · teintes cachées estimées";
        float[] outP=new float[original.length*3],outN=new float[outP.length],uv=new float[original.length*2];int[] ids=new int[original.length];int count=0;MeshEdgeMap remap=new MeshEdgeMap();
        // Blend only adjacent chart borders. Keep the two photo charts intact.
        // On small heaps leave room for the atlas and PNG compressor.
        boolean seamPass=sg&&tint!=null&&Runtime.getRuntime().maxMemory()>=256L*1024*1024;
        int[] welded=profiles||seamPass?new int[original.length]:null;
        float[] projected=new float[2],transform=new float[5];
        for(int t=0;t<original.length;t+=3){
            if((t&3071)==0)check();float nx=0,ny=0,nz=0,x=0,y=0,z=0;for(int k=0;k<3;k++){int at=original[t+k]*3;nx+=n[at];ny+=n[at+1];nz+=n[at+2];x+=p[at]/3;y+=p[at+1]/3;z+=p[at+2]/3;}int v=view(nx,ny,nz);
            // A continuous front chart avoids alternating top/side UV seams around eyes,
            // lips and cloth folds. Occluded triangles still choose a visible neural chart.
            float length=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            // Match the start of photoFacing() for SG. Grazing angles retain their fade.
            boolean onHead=sg&&head!=null&&Math.abs(y-head.cy)<1.3f*head.ry
                    &&Math.abs(x-head.cx)<1.35f*head.rx;
            if(nz>length*(onHead?.26f:.12f)&&maps.visibleFront(x,y,z))v=0;
            else{
                // An occluded SG triangle may be invisible in all six depth maps.
                // Never let its initial normal select the photographic front chart.
                if(sg&&v==0)v=1;
                float best=-Float.MAX_VALUE;float[] normal={nx,ny,nz};
                for(int chart=1;chart<6;chart++)if(maps.visible(chart,x,y,z)){float score=normal[depthAxis(chart)]*sign(chart);if(score>best){best=score;v=chart;}}
            }
            if(sg)v=SgUvProjection.choose(v,p,original,t,onHead);
            if(region!=null&&v==0){
                boolean inside=true;
                for(int k=0;k<3;k++){int at=original[t+k]*3;if(!source.project(p[at],p[at+1],camera,projected,transform)||!region.contains(projected[0],projected[1])||!maps.visibleFront(p[at],p[at+1],p[at+2])){inside=false;break;}}
                if(inside)v=6;
            }
            for(int k=0;k<3;k++){
                int index=original[t+k],at=index*3;long key=1+(((long)index<<3)|v);int cached=remap.get(key);if(cached>=0){ids[t+k]=cached;continue;}
                int dst=count++;if(welded!=null)welded[dst]=index;remap.putIfAbsent(key,dst);ids[t+k]=dst;System.arraycopy(p,at,outP,dst*3,3);System.arraycopy(n,at,outN,dst*3,3);
                float u=clamp(coordinate(p[at+axisU(v)],axisU(v),flipU(v),bounds)),vv=clamp(coordinate(p[at+axisV(v)],axisV(v),flipV(v),bounds));
                if(v==6){source.project(p[at],p[at+1],camera,projected,transform);u=clamp((projected[0]-region.left)/(region.right-region.left));vv=clamp((projected[1]-region.top)/(region.bottom-region.top));}
                uv[dst*2]=((v%columns)*cell+2.5f+u*(cell-5))/(cell*columns);uv[dst*2+1]=((v/columns)*cell+2.5f+vv*(cell-5))/(cell*2);
            }
        }
        Bitmap atlas=Bitmap.createBitmap(cell*columns,cell*2,Bitmap.Config.ARGB_8888);
        try{
            int[] row=new int[cell];float[] point=new float[3],surface=new float[2];
            for(int v=0;v<(region==null?6:7);v++)for(int y=0;y<cell;y++){
                check();float vv=clamp((y-2f)/(cell-5));int my=Math.round(vv*(MAP-1));
                for(int x=0;x<cell;x++){
                    float uu=clamp((x-2f)/(cell-5));int mx=Math.round(uu*(MAP-1)),index=my*MAP+mx;
                    if(v==6){
                        float pu=region.left+uu*(region.right-region.left),pv=region.top+vv*(region.bottom-region.top);
                        if(!source.unproject(pu,pv,camera,point,transform)){row[x]=0xff303030;continue;}
                        float mu=coordinate(point[0],0,false,bounds),mv=coordinate(point[1],1,true,bounds);
                        if(!SurfaceDepthSampler.sample(maps.depths[0],maps.normalZ[0],MAP,mu,mv,6*(bounds[5]-bounds[2])/(MAP-1),surface)){row[x]=0xff303030;continue;}
                        point[2]=surface[0];int neural=field.color(point[0],point[1],point[2]),colour=source.sample(pu*(source.w-1),pv*(source.h-1));
                        float facing=sg?SgUvProjection.frontal(surface[1]):photoFacing(surface[1]);
                        if(tint!=null&&(palette!=null||(colour>>>24)<=128||facing<1f))
                            neural=tint.color(mu,mv,surface[1],neural,options.photoWeight);
                        row[x]=sg?paintSg(head,palette,point,neural,colour,facing,options.photoWeight,tint!=null):paint(head,palette,point,neural,colour,facing,options.photoWeight);continue;
                    }
                    float jump=6*(bounds[depthAxis(v)+3]-bounds[depthAxis(v)])/(MAP-1);
                    boolean sampled=SurfaceDepthSampler.sample(maps.depths[v],maps.normalZ[v],MAP,uu,vv,jump,surface);
                    // Dilation is restricted to unoccupied gutter pixels; no foreground layer is averaged into another.
                    if(!sampled)for(int dy=-2;dy<=2&&!sampled;dy++)for(int dx=-2;dx<=2;dx++){
                        int xx=Math.max(0,Math.min(MAP-1,mx+dx)),yy=Math.max(0,Math.min(MAP-1,my+dy)),nearby=yy*MAP+xx;
                        if(Float.isFinite(maps.depths[v][nearby])){surface[0]=maps.depths[v][nearby];surface[1]=maps.normalZ[v][nearby];sampled=true;break;}
                    }
                    if(!sampled){row[x]=0xff303030;continue;}
                    float dd=surface[0];
                    int au=axisU(v),av=axisV(v);point[au]=bounds[au]+(flipU(v)?1-uu:uu)*(bounds[au+3]-bounds[au]);point[av]=bounds[av]+(flipV(v)?1-vv:vv)*(bounds[av+3]-bounds[av]);point[depthAxis(v)]=dd*sign(v);
                    int neural=field.color(point[0],point[1],point[2]);float facing=surface[1];
                    // Shared side texels can serve both a front fold and a hidden triangle.
                    // In SG the front and detail charts alone carry observed colour.
                    // On cloth, a side chart can still contain a truly
                    // front-visible fold. Reuse its observed colour with a
                    // strict z-buffer test to avoid abrupt chart patches.
                    boolean headPoint=sg&&head!=null&&Math.abs(point[1]-head.cy)<1.4f*head.ry
                            &&Math.abs(point[0]-head.cx)<1.4f*head.rx;
                    boolean observed=v==0||(!sg&&maps.visibleFront(point[0],point[1],point[2]))
                            ||(sg&&!headPoint&&(v==2||v==3||v==4||v==5)&&facing>.28f
                            &&maps.visibleFront(point[0],point[1],point[2]));
                    int colour=observed?source.projected(point[0],point[1],camera,projected,transform):0;
                    float front=sg?SgUvProjection.frontal(facing):photoFacing(facing);
                    if(sg&&v!=0)front*=.93f;
                    if(tint!=null&&(v!=0||palette!=null||(colour>>>24)<=128||front<1f)){
                        // Also fill unobserved holes and grazing edges of the front
                        // chart. A fully visible photographic texel stays identical.
                        neural=tint.color(coordinate(point[0],0,false,bounds),coordinate(point[1],1,true,bounds),
                                facing,neural,options.photoWeight);
                    }
                    row[x]=sg?paintSg(head,palette,point,neural,colour,front,options.photoWeight,tint!=null):paint(head,palette,point,neural,colour,front,options.photoWeight);
                }
                atlas.setPixels(row,0,cell,(v%columns)*cell,(v/columns)*cell+y,cell,1);
            }
            if(options.adaptiveMeshing)TripoHiddenTextureDenoiser.improve(atlas,cell,columns);
            if(profiles&&TripoHiddenMaterial.improve(atlas,.90f,TripoProfileRepair.protectTop(p,head))>0)
                method+=" · "+TripoSRSingleViewVolume.MATERIAL_METHOD;
            if((profiles||seamPass)&&TripoChartBlend.correct(atlas,uv,ids,welded,count,seamPass?.62f:.90f)>0)
                method+=" · "+TripoSRSingleViewVolume.SEAM_METHOD;
            return new OfflineImageVolume.Result(new MeshData(Arrays.copyOf(outP,count*3),Arrays.copyOf(outN,count*3),Arrays.copyOf(uv,count*2),ids),atlas,method+" · profondeur de texture interpolée · photo "+Math.round(options.photoWeight*100)+" % sur surfaces visibles"+(sg?(tint==null?" + dos neutre":""):" + couleurs IA cachées")+" · atlas continu "+(cell*columns)+" × "+(cell*2)+(region==null?"":" · zone détail : texture dédiée "+cell+" × "+cell+" · projection stable")+(palette==null?"":" · "+TripoSRSingleViewVolume.COLOR_METHOD));
        }catch(RuntimeException|Error e){atlas.recycle();throw e;}
    }
    // Keep the original atlas coordinates. Evaluate each chart against its own
    // old depth buffer, before moving the shell. Paint both sides of UV seams
    // using the same continuous object-space mask, including the detail chart.
    static int profileAtlas(MeshData mesh,Bitmap atlas,TripoProfileRepair.Detail detail,
                            TripoHeadFrame head,float strength){
        TripoHeadTexture palette=detail.palette(atlas,head,strength);
        if(palette==null)return 0;
        Maps maps=new Maps(mesh);
        float[] b=maps.bounds,point=new float[3],surf=new float[2];
        int cell=atlas.getHeight()/2,changed=0;
        int[] row=new int[cell];
        for(int chart=0;chart<7;chart++){
            int v=chart==6?0:chart,ad=depthAxis(v),au=axisU(v),av=axisV(v);
            float jump=6*(b[ad+3]-b[ad])/(MAP-1);
            for(int y=0;y<cell;y++){
                check();
                float vv=clamp((y-2f)/(cell-5));
                float line=chart==6?detail.top-vv*detail.height:
                        b[av]+(flipV(v)?1-vv:vv)*(b[av+3]-b[av]);
                if(av==1&&Math.abs(line-head.cy)>1.36f*head.ry)continue;
                int col=chart%4*cell,py=chart/4*cell+y;
                atlas.getPixels(row,0,cell,col,py,cell,1);
                boolean dirty=false;
                for(int x=0;x<cell;x++){
                    if(row[x]==0xff303030)continue;
                    float uu=clamp((x-2f)/(cell-5));
                    point[au]=chart==6?detail.left+uu*detail.width:
                            b[au]+(flipU(v)?1-uu:uu)*(b[au+3]-b[au]);
                    point[av]=line;
                    if(au==0&&Math.abs(point[0]-head.cx)>1.36f*head.rx)continue;
                    float u=chart==6?coordinate(point[0],0,false,b):uu;
                    float w=chart==6?coordinate(point[1],1,true,b):vv;
                    if(!SurfaceDepthSampler.sample(maps.depths[v],maps.normalZ[v],MAP,u,w,jump,surf))continue;
                    point[ad]=surf[0]*sign(v);
                    float z=(point[2]-head.cz)/head.rz;
                    if(z>.9f)continue;
                    int c=paint(head,palette,point,row[x],0,0,strength);
                    if(row[x]!=c){row[x]=c;dirty=true;changed++;}
                }
                if(dirty)atlas.setPixels(row,0,cell,col,py,cell,1);
            }
        }
        return changed;
    }

    /** Repaint only front-visible texels in existing planar charts. Both the
     * rear view and the full-resolution detail patch are kept byte for byte. */
    static int reproject(MeshData mesh,Bitmap atlas,Bitmap image,TripoDetailRegion region){
        int cell=atlas.getHeight()/2,columns=atlas.getWidth()/cell;
        Maps maps=new Maps(mesh);
        Photo photo=new Photo(image,maps,region);
        photo.register(maps);
        float[] bounds=maps.bounds,point=new float[3],surface=new float[2],uv=new float[2],transform=new float[5];
        int[] row=new int[cell];
        int matched=0,samples=0,total=0;
        for(int v=0;v<6;v++){
            if(v==1)continue;
            int au=axisU(v),av=axisV(v),ad=depthAxis(v);
            float jump=6*(bounds[ad+3]-bounds[ad])/(MAP-1);
            for(int y=0;y<cell;y++){
                check();
                int col=(v%columns)*cell,line=(v/columns)*cell+y;
                atlas.getPixels(row,0,cell,col,line,cell,1);
                float vv=clamp((y-2f)/(cell-5));
                for(int x=0;x<cell;x++){
                    float uu=clamp((x-2f)/(cell-5));
                    if(!SurfaceDepthSampler.sample(maps.depths[v],maps.normalZ[v],MAP,uu,vv,jump,surface))continue;
                    float weight=photoFacing(surface[1]);
                    if(weight<.01f)continue;
                    point[au]=bounds[au]+(flipU(v)?1-uu:uu)*(bounds[au+3]-bounds[au]);
                    point[av]=bounds[av]+(flipV(v)?1-vv:vv)*(bounds[av+3]-bounds[av]);
                    point[ad]=surface[0]*sign(v);
                    if(v!=0&&!maps.visibleFront(point[0],point[1],point[2]))continue;
                    int c=photo.projected(point[0],point[1],maps,uv,transform);
                    if((c>>>24)<180)continue;
                    int old=row[x];
                    if(v==0&&weight>.85f&&(x&3)==0&&(y&3)==0&&old!=0xff303030){
                        samples++;
                        int error=Math.abs((c&255)-(old&255))+Math.abs((c>>8&255)-(old>>8&255))
                                +Math.abs((c>>16&255)-(old>>16&255));
                        if(error<112)matched++;
                    }
                    row[x]=blend(old,c,weight);total++;
                }
                atlas.setPixels(row,0,cell,col,line,cell,1);
            }
            if(v==0&&(samples<80||matched<.46f*samples))
                throw new IllegalArgumentException("La photo de face semble différente. Choisis l’image d’origine ou désactive le recalage.");
        }
        return total;
    }
}
