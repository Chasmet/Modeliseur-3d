package com.chasmet.modeliseur3d.sf3d;

import android.content.Context;
import android.util.Base64;
import java.io.*;

/** Only ABI-independent ONNX descriptors are bundled. They reference the immutable,
 * fully SHA-verified FP16 pack by fixed offsets, with no second download or weight copy. */
final class Sf3dTileModels {
    static File decoder(Context context,Sf3dPack pack)throws IOException {
        File source=pack.allowed("models/decoder_fp16.onnx");
        if(source==null)throw new IOException("Décodeur Max incomplet.");
        File model=new File(source.getParentFile(),"sync36_heads.onnx");
        try(InputStream in=context.getAssets().open("sf3d/tiles/decoder.b64");
                ByteArrayOutputStream data=new ByteArrayOutputStream()){
            byte[] chunk=new byte[1024];int n;
            while((n=in.read(chunk))!=-1){if(data.size()+n>24000)throw new IOException("Décodeur Max invalide.");data.write(chunk,0,n);}
            try(FileOutputStream file=new FileOutputStream(model)){file.write(Base64.decode(data.toByteArray(),Base64.DEFAULT));}
        }
        return model;
    }
    private Sf3dTileModels(){}
    static File[] prepare(Context context,Sf3dPack pack)throws IOException {
        File source=pack.allowed("models/shape_out_fp16.onnx");
        if(source==null)throw new IOException("Pack Max incomplet. Utilise Gérer pour le réparer.");
        File[] models=new File[5];
        for(int i=0;i<models.length;i++){
            File model=new File(source.getParentFile(),"sync34_tile"+i+".onnx");
            try(InputStream in=context.getAssets().open("sf3d/tiles/tile"+i+".b64");
                ByteArrayOutputStream data=new ByteArrayOutputStream()){
                byte[] chunk=new byte[1024];int n;
                while((n=in.read(chunk))!=-1){if(data.size()+n>8192)throw new IOException("Descripteur Max invalide");data.write(chunk,0,n);}
                byte[] bytes=Base64.decode(data.toByteArray(),Base64.DEFAULT);
                try(FileOutputStream file=new FileOutputStream(model)){file.write(bytes);}
            }
            models[i]=model;
        }
        return models;
    }
}
