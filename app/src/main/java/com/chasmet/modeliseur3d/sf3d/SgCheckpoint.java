package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.security.*;
import java.util.Arrays;

/** One private, bounded cache entry. A failed cache write never aborts a generation.
 * Do not store an image, a filename, or a latent outside the app's cache. */
public final class SgCheckpoint {
    private static final String FILE="sg-flow-v3.cache";
    private static final int MAGIC=0x53474303;
    private static final int DIGEST=32;
    private final File file;
    private final byte[] key,alternate;
    private final int length,steps;
    public static final class State {
        final int attempt,completed;
        final float[] latent;
        State(int attempt,int completed,float[] latent){
            this.attempt=attempt;this.completed=completed;this.latent=latent;
        }
    }
    private static MessageDigest hash(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static void integer(MessageDigest h,int value){
        h.update((byte)(value>>>24));h.update((byte)(value>>>16));h.update((byte)(value>>>8));h.update((byte)value);
    }
    SgCheckpoint(File cache,int[] pixels,int w,int h,int grid,String packDigest){
        file=new File(cache,FILE);
        length=SgFlow.tokens(grid)*64;steps=SgFlow.steps(grid);
        key=identity(pixels,w,h,grid,packDigest);
        int sibling=grid==48?64:grid==64?48:-1;
        alternate=sibling>0&&SgFlow.tokens(sibling)==SgFlow.tokens(grid)&&SgFlow.steps(sibling)==steps
                ?identity(pixels,w,h,sibling,packDigest):null;
    }
    private byte[] identity(int[] pixels,int w,int h,int grid,String packDigest){
        MessageDigest sha=hash();
        sha.update(packDigest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        integer(sha,MAGIC);integer(sha,grid);integer(sha,w);integer(sha,h);
        integer(sha,length);integer(sha,steps);
        if(steps==10)integer(sha,0x5347060A); // guidance schedule v2
        byte[] chunk=new byte[8192];int used=0;
        for(int p:pixels){
            chunk[used++]=(byte)(p>>>24);chunk[used++]=(byte)(p>>>16);
            chunk[used++]=(byte)(p>>>8);chunk[used++]=(byte)p;
            if(used==chunk.length){sha.update(chunk);used=0;}
        }
        sha.update(chunk,0,used);
        return sha.digest();
    }
    State read(){return read(key);}
    // 48 and 64 differ only after diffusion. Only share a complete first-seed
    // latent: a retry can be specific to mesh rejection on the original grid.
    State completedSibling(){
        if(alternate==null)return null;
        State last=read(alternate);
        return last!=null&&last.attempt==0&&last.completed==steps?last:null;
    }
    private State read(byte[] expected){
        if(file.length()!=12L+DIGEST*2L+4L*length)return null;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            byte[] data=new byte[12+DIGEST+4*length],stored=new byte[DIGEST];
            in.readFully(data);in.readFully(stored);
            if(in.read()!=-1||!MessageDigest.isEqual(stored,hash().digest(data)))return null;
            DataInputStream body=new DataInputStream(new ByteArrayInputStream(data));
            byte[] input=new byte[DIGEST];body.readFully(input);
            if(!Arrays.equals(expected,input)||body.readInt()!=MAGIC)return null;
            int attempt=body.readInt(),done=body.readInt();
            if(attempt<0||attempt>1||done<1||done>steps)return null;
            float[] x=new float[length];
            for(int i=0;i<length;i++){x[i]=body.readFloat();if(!Float.isFinite(x[i]))return null;}
            return new State(attempt,done,x);
        }catch(IOException ex){return null;}
    }
    boolean save(int attempt,int completed,float[] latent){
        if(latent.length!=length||attempt<0||attempt>1||completed<1||completed>steps)return false;
        File tmp=new File(file.getParentFile(),FILE+".part");
        try{
            ByteArrayOutputStream data=new ByteArrayOutputStream(12+DIGEST+4*length);
            DataOutputStream out=new DataOutputStream(data);
            out.write(key);out.writeInt(MAGIC);out.writeInt(attempt);out.writeInt(completed);
            for(float v:latent){if(!Float.isFinite(v))return false;out.writeFloat(v);}
            byte[] body=data.toByteArray();
            try(FileOutputStream s=new FileOutputStream(tmp)){
                s.write(body);s.write(hash().digest(body));s.getFD().sync();
            }
            return tmp.renameTo(file);
        }catch(IOException ex){return false;}
        finally{tmp.delete();}
    }
    public static void clear(File cache){
        SgFieldCache.clear(cache);
        new File(cache,FILE).delete();
        new File(cache,FILE+".part").delete();
    }
}
