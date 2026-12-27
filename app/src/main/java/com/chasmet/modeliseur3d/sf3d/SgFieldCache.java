package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** One app-private, disposable SDF. No image, path, colour or face edits.
 * A hit must pass the same extraction and geometry checks as a fresh field. */
final class SgFieldCache {
    private static final String FILE="sg-field-1.cache";
    private final File cache;
    private final byte[] key;
    private final int grid;
    private static MessageDigest hash(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    SgFieldCache(File cache,float[] x,int grid,String model){
        this.cache=cache;this.grid=grid;
        MessageDigest md=hash();
        md.update(("sg-field-1:"+grid+":"+model+":").getBytes(StandardCharsets.UTF_8));
        byte[] chunk=new byte[8192];int used=0;
        for(float v:x){
            int bits=Float.floatToIntBits(v);
            chunk[used++]=(byte)(bits>>>24);chunk[used++]=(byte)(bits>>>16);
            chunk[used++]=(byte)(bits>>>8);chunk[used++]=(byte)bits;
            if(used==chunk.length){md.update(chunk);used=0;}
        }
        md.update(chunk,0,used);
        key=md.digest();
    }
    Sf3dDetailField read(){
        File path=new File(cache,FILE);
        if(path.length()!=64L+4L*grid*grid*grid)return null;
        MessageDigest hash=hash();
        try(DigestInputStream input=new DigestInputStream(new BufferedInputStream(new FileInputStream(path)),hash);
            DataInputStream in=new DataInputStream(input)){
            byte[] check=new byte[32];in.readFully(check);
            if(!MessageDigest.isEqual(key,check))return null;
            Sf3dDetailField f=new Sf3dDetailField(grid,false);
            for(int i=0;i<f.density.length;i++){
                float value=in.readFloat();
                if(!Float.isFinite(value))return null;
                f.density[i]=value;
            }
            input.on(false);in.readFully(check);
            return in.read()==-1&&MessageDigest.isEqual(check,hash.digest())?f:null;
        }catch(IOException ex){return null;}
    }
    boolean save(Sf3dDetailField f){
        if(f.side!=grid||f.offset!=null)return false;
        File part=new File(cache,FILE+".part");
        MessageDigest hash=hash();
        try{
            try(DigestOutputStream output=new DigestOutputStream(new BufferedOutputStream(new FileOutputStream(part)),hash);
                DataOutputStream out=new DataOutputStream(output)){
                out.write(key);
                for(float value:f.density){
                    if(!Float.isFinite(value))return false;
                    out.writeFloat(value);
                }
                output.on(false);out.write(hash.digest());
            }
            return part.renameTo(new File(cache,FILE));
        }catch(IOException ex){return false;}
        finally{part.delete();}
    }
    static void clear(File dir){
        new File(dir,FILE).delete();
        new File(dir,FILE+".part").delete();
    }
}
