package com.chasmet.modeliseur3d.sf3d;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
public final class FullBodyGate {
    public static void main(String[] args)throws Exception{
        BufferedImage image=ImageIO.read(new File(args[0]));
        int w=image.getWidth(),h=image.getHeight();
        int[] pixels=image.getRGB(0,0,w,h,null,0,w);
        SgInput.Bounds b=SgInput.bounds(pixels,w,h);
        SgSilhouette.Mask mask=SgSilhouette.prepare(pixels,w,h,b);
        if(mask==null)throw new IllegalStateException("Missing foreground mask");
        ByteBuffer data=ByteBuffer.wrap(Files.readAllBytes(Paths.get(args[1]))).order(ByteOrder.LITTLE_ENDIAN);
        float[] p=new float[data.getInt()*3];int[] f=new int[data.getInt()*3];
        for(int i=0;i<p.length;i++)p[i]=data.getFloat();
        for(int i=0;i<f.length;i++)f[i]=data.getInt();
        SgSilhouette.Report q=SgSilhouette.evaluate(p,f,mask,()->{});
        System.out.println(q.summary());
        System.out.println(SgMeshQuality.check(p,f,b.aspect(),mask,()->{}).summary());
        if(q.rejected())throw new IllegalStateException("Incomplete silhouette");
    }
}
