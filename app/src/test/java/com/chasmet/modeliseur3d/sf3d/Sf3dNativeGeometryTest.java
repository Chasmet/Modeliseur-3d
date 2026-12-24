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
}
