package com.chasmet.modeliseur3d.sf3d;

import android.graphics.Bitmap;
import com.chasmet.modeliseur3d.model.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Sf3dUvTest {
    @Test public void actualAtlasPreservesPhotoAndHiddenColorAndExportsUv()throws Exception{
        int n=24;float[] density=new float[n*n*n],q=new float[3];
        for(int i=0;i<density.length;i++){Sf3dMesh.point(i,n,q,0);density[i]=10+.55f-(float)Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]);}
        Sf3dMesh shape=Sf3dMesh.extract(density,null,n,()->{});
        MeshData mesh=new MeshData(shape.positions,shape.normals(),new float[shape.positions.length/3*2],shape.indices);
        Bitmap photo=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
        for(int y=0;y<128;y++)for(int x=0;x<128;x++)if((x-64)*(x-64)+(y-64)*(y-64)<60*60)
            photo.setPixel(x,y,((x/5)%2==0?0xffff0000:0xff00ff00));
        OfflineImageVolume.Result result=TripoSRPhotoTexture.bakeMax(mesh,(x,y,z)->0xff0000ff,photo,new TripoQualityOptions(512,1,true),null);
        try{
            assertEquals(1536,result.texture.getWidth());assertEquals(1024,result.texture.getHeight());
            assertEquals(mesh.getTriangleCount(),result.mesh.getTriangleCount());
            int red=0,green=0,blue=0;
            for(int y=0;y<512;y+=3)for(int x=0;x<512;x+=3){
                int c=result.texture.getPixel(x,y);if(((c>>>16)&255)>180)red++;if(((c>>>8)&255)>180)green++;
                if((result.texture.getPixel(x+512,y)&255)>180)blue++;
            }
            assertTrue(red>1000&&green>1000&&blue>1000);
            File file=File.createTempFile("max-uv",".glb");
            try{
                ExternalViewerGlbExporter.write(file,result.mesh,result.texture,new JSONObject().put("engine","stable-fast-3d"));
                ByteBuffer b=ByteBuffer.wrap(java.nio.file.Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(file.length(),b.getInt());
                int len=b.getInt();b.getInt();byte[] j=new byte[len];b.get(j);
                JSONObject root=new JSONObject(new String(j,java.nio.charset.StandardCharsets.UTF_8));
                JSONObject attr=root.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0).getJSONObject("attributes");
                assertTrue(attr.has("TEXCOORD_0"));assertTrue(root.has("images"));assertTrue(root.has("textures"));
                assertFalse(root.has("extensionsUsed"));
                JSONObject mat=root.getJSONArray("materials").getJSONObject(0);
                assertFalse(mat.has("extensions"));
                assertEquals("OPAQUE",mat.getString("alphaMode"));
                assertTrue(attr.has("NORMAL"));
                assertEquals("stable-fast-3d",root.getJSONObject("extras").getString("engine"));
                ExternalViewerGlbExporter.write(file,result.mesh,result.texture,new JSONObject().put("engine","TripoSR"));
                String classic=new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.ISO_8859_1);
                assertTrue(classic.contains("KHR_materials_unlit"));
            }finally{file.delete();}
        }finally{result.texture.recycle();photo.recycle();}
    }
}
