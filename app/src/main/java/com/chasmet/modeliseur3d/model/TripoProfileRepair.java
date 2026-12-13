package com.chasmet.modeliseur3d.model;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Fit the detail chart back onto the welded mesh of a one-photo TripoSR export. */
final class TripoProfileRepair {
    private TripoProfileRepair(){}
    static final class Detail {
        final TripoFaceRelief face;
        final float left,top,width,height;
        final float[] front;
        Detail(TripoFaceRelief face,float[] front,float left,float top,float w,float h){
            this.face=face;this.front=front;this.left=left;this.top=top;width=w;height=h;
        }
        // A baked crop by itself is insufficient. Require a face confirmed by
        // the original inference, another detection and a bilateral 3D shell.
        TripoHeadFrame frame(float[] positions,boolean confirmed){
            if(!confirmed||!TripoFaceLandmarks.framed(face))return null;
            float radius=(face.u(454)-face.u(234))*.5f;
            float mid=(face.u(454)+face.u(234))*.5f;
            float eyes=(face.v(33)+face.v(263))*.5f;
            if(!(radius>.18f&&radius<.51f)||face.u(234)<0||face.u(454)>1
                    || Math.abs(face.u(1)-mid)>.17f*radius
                    || Math.abs((face.u(33)+face.u(263))*.5f-mid)>.17f*radius
                    || Math.abs(face.v(33)-face.v(263))*height>.24f*width*radius)return null;
            return TripoHeadFrame.estimate(positions,left+mid*width,top-eyes*height,radius*width);
        }
        TripoHeadTexture palette(Bitmap atlas,TripoHeadFrame h,float weight){
            int cell=atlas.getHeight()/2;
            int[] pixels=new int[cell*cell];
            atlas.getPixels(pixels,0,cell,cell*2,cell,cell,cell);
            for(int i=0;i<pixels.length;i++)if(pixels[i]==0xff303030)pixels[i]=0;
            float dx=(cell-5)/width,dy=(cell-5)/height;
            return TripoHeadTexture.estimate(pixels,cell,cell,2+(h.cx-left)*dx,
                    2+(top-h.cy)*dy,h.rx*dx,h.ry*dy,weight);
        }
    }

    static Detail read(Context app,TripoLocalGlb model,TripoGlbRetouch.Surface shape)throws Exception{
        int cell=model.texture.getHeight()/2;
        if(model.texture.getWidth()!=4*cell)return null;
        float[] uv=model.mesh.getTexCoords(),front=new float[shape.p.length/3*2];
        Arrays.fill(front,-1);
        double su=0,sv=0,sx=0,sy=0,suu=0,svv=0,sxu=0,syv=0;int n=0;
        for(int i=0;i<shape.index.length;i++){
            if((i&4095)==0&&Thread.currentThread().isInterrupted())throw new CancellationException();
            int at=shape.index[i];
            float u=(uv[2*i]*4*cell-2*cell-2.5f)/(cell-5);
            float v=(uv[2*i+1]*2*cell-cell-2.5f)/(cell-5);
            if(u<0||u>1||v<0||v>1)continue;
            front[2*at]=u;front[2*at+1]=v;
            double x=shape.p[3*at],y=shape.p[3*at+1];
            su+=u;sv+=v;sx+=x;sy+=y;suu+=u*u;svv+=v*v;sxu+=x*u;syv+=y*v;n++;
        }
        if(n<100||n*suu-su*su<1||n*svv-sv*sv<1)return null;
        float width=(float)((n*sxu-sx*su)/(n*suu-su*su));
        float height=(float)((sy*sv-n*syv)/(n*svv-sv*sv));
        if(!(width>0&&height>0))return null;
        Bitmap patch=Bitmap.createBitmap(model.texture,2*cell+2,cell+2,cell-4,cell-4);
        try{
            TripoFaceRelief face=TripoFaceLandmarks.estimateDetail(app,patch,width/height);
            return face==null?null:new Detail(face,front,(float)((sx-su*width)/n),
                    (float)((sy+sv*height)/n),width,height);
        }finally{patch.recycle();}
    }

    static void shade(TripoGlbRetouch.Surface shape,TripoHeadFrame h,float[] normals,float strength){
        int[] offsets=new int[shape.p.length/3+1];
        for(int id:shape.ids)offsets[id+1]++;
        for(int i=1;i<offsets.length;i++)offsets[i]+=offsets[i-1];
        int[] cursor=offsets.clone(),incident=new int[shape.ids.length];
        for(int t=0;t<shape.ids.length;t+=3)
            for(int k=0;k<3;k++)incident[cursor[shape.ids[t+k]]++]=t;
        TripoHeadShape.shade(h,shape.p,normals,shape.ids,offsets,incident,strength);
    }

    static boolean sculpt(TripoGlbRetouch.Surface shape,TripoHeadFrame h,float strength,float[] original){
        float[] shell=shape.p.clone();
        if(!TripoHeadShape.apply(h,shell,shape.ids,strength,true)
                ||verifyCombined(original,shape.p,shell,shape.ids)==null)return false;
        int changed=0;
        for(int i=0;i<shell.length;i+=3)
            if(shell[i]!=shape.p[i]||shell[i+1]!=shape.p[i+1]||shell[i+2]!=shape.p[i+2])changed++;
        if(changed<24)return false;
        System.arraycopy(shell,0,shape.p,0,shell.length);
        return true;
    }

    // A safe rotation relative to the polished face can still accumulate
    // with an earlier one on thin triangles. Check the original winding too.
    static boolean aligned(float[] p,float[] q,int[] ids){
        for(int t=0;t<ids.length;t+=3){
            if((t&8191)==0&&Thread.currentThread().isInterrupted())throw new CancellationException();
            int a=3*ids[t],b=3*ids[t+1],c=3*ids[t+2];
            double ux=(double)p[b]-p[a],uy=(double)p[b+1]-p[a+1],uz=(double)p[b+2]-p[a+2];
            double vx=(double)p[c]-p[a],vy=(double)p[c+1]-p[a+1],vz=(double)p[c+2]-p[a+2];
            double x=uy*vz-uz*vy,y=uz*vx-ux*vz,z=ux*vy-uy*vx;
            ux=(double)q[b]-q[a];uy=(double)q[b+1]-q[a+1];uz=(double)q[b+2]-q[a+2];
            vx=(double)q[c]-q[a];vy=(double)q[c+1]-q[a+1];vz=(double)q[c+2]-q[a+2];
            double i=uy*vz-uz*vy,j=uz*vx-ux*vz,k=ux*vy-uy*vx;
            double dot=x*i+y*j+z*k;
            if(!(dot>0 && dot*dot>.0025*(x*x+y*y+z*z)*(i*i+j*j+k*k)))return false;
        }
        return true;
    }

    static TripoSurfaceCrossings.Report verifyCombined(float[] original,float[] fitted,float[] shell,int[] ids){
        for(int attempt=0;attempt<5;attempt++){
            if(!aligned(original,shell,ids)){
                for(int i=0;i<shell.length;i++)shell[i]=fitted[i]+.65f*(shell[i]-fitted[i]);
                continue;
            }
            TripoSurfaceCrossings.Report scan=TripoDetailRefiner.verifyShell(fitted,shell,ids);
            if(scan==null||!aligned(original,shell,ids))return null;
            return scan;
        }
        return null;
    }

    static float protectTop(float[] p,TripoHeadFrame h){
        if(h==null)return .19f;
        float top=-Float.MAX_VALUE,bottom=Float.MAX_VALUE;
        for(int i=1;i<p.length;i+=3){top=Math.max(top,p[i]);bottom=Math.min(bottom,p[i]);}
        return top<=bottom?1:Math.max(.05f,Math.min(1,(top-h.cy+1.42f*h.ry)/(top-bottom)));
    }
}
