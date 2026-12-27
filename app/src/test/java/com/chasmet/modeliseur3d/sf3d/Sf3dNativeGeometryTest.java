package com.chasmet.modeliseur3d.sf3d;

import org.junit.Test;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import static org.junit.Assert.*;

/** Pure CPU geometry and export test, no ONNX runtime, no network. */
public class Sf3dNativeGeometryTest {
    @Test public void measuredProgressNeverInventsCompletion(){
        Sf3dProgress p=new Sf3dProgress(0);assertEquals(0,p.percent());assertEquals(-1,p.stageEta(100));
        int old=0;for(int s=0;s<13;s++){p.begin(s,s*1000);assertTrue(p.percent()>=old);p.units(1,2);assertEquals(500,p.stageEta(s*1000+500));assertTrue(p.percent()<100);p.units(2,2);old=p.percent();}assertEquals(100,p.percent());
    }
    @Test public void sphereExportsRealGlbWithColors()throws Exception{
        int n=24;float[] d=new float[n*n*n],q=new float[3];
        for(int i=0;i<d.length;i++){Sf3dMesh.point(i,n,q,0);d[i]=10+.45f-(float)Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]);}
        Sf3dMesh m=Sf3dMesh.extract(d,null,n,()->{});assertTrue(m.positions.length>100);assertTrue(m.indices.length>100);
        float[] normals=m.normals();for(int i=0;i<normals.length;i+=3)assertTrue(normals[i]*m.positions[i]+normals[i+1]*m.positions[i+1]+normals[i+2]*m.positions[i+2]>0);
        float[] c=new float[m.positions.length];java.util.Arrays.fill(c,.6f);File f=File.createTempFile("sf3d-native",".glb");try{m.write(f,c,false,()->{});ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(f.length(),b.getInt());int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());byte[] j=new byte[len];b.get(j);JSONObject json=new JSONObject(new String(j,StandardCharsets.UTF_8));assertEquals("stable-fast-3d",json.getJSONObject("asset").getJSONObject("extras").getString("engine"));assertEquals(m.positions.length/3,json.getJSONArray("accessors").getJSONObject(0).getInt("count"));int bin=b.getInt();assertEquals(0x004e4942,b.getInt());assertEquals(bin,b.remaining());}finally{f.delete();}
    }

    @Test public void tinyTrianglesDoNotOpenSeamsInMaxQualityModes(){
        for(int n:new int[]{48,64,80}){
            float[] field=new float[n*n*n], offset=new float[3*field.length],q=new float[3];
            for(int i=0;i<field.length;i++){
                Sf3dMesh.point(i,n,q,0);
                float x=q[0],y=q[1],z=q[2];
                field[i]=10+.51f-(float)Math.sqrt(x*x+y*y*1.1+.75*z*z);
                for(int l=0;l<3;l++)offset[3*i+l]=(float)Math.sin(q[l]*1.3);
            }
            Sf3dMesh m=Sf3dMesh.extract(field,offset,n,()->{});
            long[] edges=new long[m.indices.length];
            for(int i=0;i<edges.length;i++){
                int a=m.indices[i],b=m.indices[i%3==2?i-2:i+1];
                long key=((long)Math.min(a,b)<<32)|Math.max(a,b);
                edges[i]=(key<<1)|(a>b?1:0);
            }
            java.util.Arrays.sort(edges);
            assertEquals(0,edges.length%2);
            for(int i=0;i<edges.length;i+=2){
                assertEquals(0,edges[i]&1L);
                assertEquals(edges[i]+1,edges[i+1]);
            }
        }
    }
}
