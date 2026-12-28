package com.chasmet.modeliseur3d;

import android.content.*;
import android.os.*;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class GlbAlbum {
    final Context app;
    final File root;
    final SharedPreferences prefs;
    GlbAlbum(Context c){
        app=c.getApplicationContext();
        root=new File(app.getFilesDir(),"cloud_models");
        prefs=app.getSharedPreferences("glb_album",0);
    }
    static String clean(String s){
        String n=s==null?"":s.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]"," ").trim().replaceFirst("(?i)\\.glb$","").trim();
        if(n.length()>72)n=n.substring(0,72).trim();
        return n.equals(".")||n.equals("..")?"":n;
    }
    static final class Entry {
        final File file;final String id,name;final int clips;final boolean favorite;
        final long time,size;
        Entry(File f,String n,int a,boolean star){
            file=f;id=f.getName().substring(0,32);name=n;clips=a;favorite=star;
            time=f.lastModified();size=f.length();
        }
    }
    static JSONObject header(File f)throws IOException,JSONException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
            if(in.readInt()!=0x676c5446||in.readInt()!=0x02000000||Integer.reverseBytes(in.readInt())!=f.length())throw new IOException();
            int len=Integer.reverseBytes(in.readInt());
            if(len<2||len>8*1024*1024||len%4!=0||len>f.length()-20||in.readInt()!=0x4a534f4e)throw new IOException();
            byte[] data=new byte[len];in.readFully(data);
            JSONObject doc=new JSONObject(new String(data,StandardCharsets.UTF_8));
            if(!"2.0".equals(doc.getJSONObject("asset").getString("version"))||doc.getJSONArray("meshes").length()==0)throw new IOException();
            for(String key:new String[]{"buffers","images"}){
                JSONArray items=doc.optJSONArray(key);
                for(int i=0;items!=null&&i<items.length();i++){
                    String path=items.getJSONObject(i).optString("uri","");
                    if(!path.isEmpty()&&!path.startsWith("data:"))throw new IOException();
                }
            }
            if(f.length()>20+len){
                int bin=Integer.reverseBytes(in.readInt());
                if(bin<0||bin%4!=0||bin!=f.length()-len-28||in.readInt()!=0x42494e00)throw new IOException();
                // The BIN chunk can contain up to three padding bytes. A view
                // may not point into this padding, beyond the file, or before it.
                JSONArray buffers=doc.optJSONArray("buffers"),views=doc.optJSONArray("bufferViews");
                if(buffers!=null&&buffers.length()>0&&!buffers.getJSONObject(0).has("uri")){
                    long used=buffers.getJSONObject(0).getLong("byteLength");
                    if(used<1||used>bin||bin-used>3)throw new IOException("Bloc binaire GLB incomplet.");
                    for(int i=0;views!=null&&i<views.length();i++){
                        JSONObject view=views.getJSONObject(i);
                        if(view.getInt("buffer")!=0)continue; // e.g. extension fallback buffer
                        long start=view.optLong("byteOffset",0),size=view.getLong("byteLength");
                        if(start<0||size<1||start>used||size>used-start)
                            throw new IOException("Données de maillage ou de texture hors du GLB.");
                    }
                }
            }else if(doc.has("buffers")&&doc.getJSONArray("buffers").length()>0&&!doc.getJSONArray("buffers").getJSONObject(0).has("uri"))throw new IOException();
            return doc;
        }
    }
    File file(String id){
        if(id==null||!id.matches("[0-9a-f]{32}"))throw new IllegalArgumentException();
        return new File(root,id+".glb");
    }
    ArrayList<Entry> list(){
        ArrayList<Entry> items=new ArrayList<>();
        File[] files=root.listFiles((dir,n)->n.matches("[0-9a-f]{32}\\.glb"));
        if(files!=null)for(File f:files){
            if(!f.isFile()||f.length()==0)continue;
            String id=f.getName().substring(0,32),name=prefs.getString(id,"");
            if(name.isEmpty()){
                File meta=new File(f+".json");
                if(meta.isFile()&&meta.length()<65536)try(BufferedReader r=new BufferedReader(new FileReader(meta))){
                    name=clean(new JSONObject(r.readLine()).optString("projectName"));
                }catch(Exception ignored){}
            }
            int clips=-1;String engine="";
            try{
                JSONObject doc=header(f),extra=doc.optJSONObject("extras");
                JSONArray a=doc.optJSONArray("animations");clips=a==null?0:a.length();
                if(extra!=null)engine=extra.optString("engine","");
            }catch(Exception ignored){}
            if(name.isEmpty())name=("triposg".equals(engine)?"Sync SG Max":"stable-fast-3d".equals(engine)?"Sync 3D Max":"Modèle")+" · "+id.substring(0,8);
            items.add(new Entry(f,name,clips,prefs.getBoolean("star"+id,false)));
        }
        items.sort((a,b)->Long.compare(b.time,a.time));return items;
    }
    static void copy(InputStream in,OutputStream out,long max)throws IOException{
        copy(in,out,max,()->{});
    }
    static long copy(InputStream in,OutputStream out,long max,Runnable check)throws IOException{
        if(in==null||out==null)throw new IOException();
        byte[] buf=new byte[65536];long count=0;int n;
        while((n=in.read(buf))!=-1){
            check.run();
            if((count+=n)>max)throw new IOException("Taille maximale dépassée");
            out.write(buf,0,n);
        }
        if(count==0)throw new IOException();
        out.flush();
        return count;
    }
    String add(InputStream in,String label,boolean importing)throws IOException{
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException();
        String id=UUID.randomUUID().toString().replace("-","");
        File part=File.createTempFile("album-",".part",root);
        try{
            try(FileOutputStream out=new FileOutputStream(part)){
                copy(in,out,importing?StudioDocument.GLB_LIMIT:Integer.MAX_VALUE);out.getFD().sync();
            }
            if(importing)try{header(part);}catch(JSONException e){throw new IOException(e);}
            if(!part.renameTo(file(id)))throw new IOException();
            String name=clean(label);
            if(!name.isEmpty())prefs.edit().putString(id,name).apply();
            return id;
        }finally{part.delete();}
    }
    static void retain(Context c,File f,String label){
        try(InputStream in=new FileInputStream(f)){new GlbAlbum(c).add(in,label,false);}
        catch(Exception e){
            Context app=c.getApplicationContext();
            new Handler(Looper.getMainLooper()).post(()->Toast.makeText(app,"Copie dans l’album impossible. Vérifie l’espace libre.",Toast.LENGTH_LONG).show());
        }
    }
    boolean delete(String id){
        File f=file(id);
        if(!f.delete())return false;
        new File(f+".json").delete();
        prefs.edit().remove(id).remove("star"+id).apply();
        for(String key:new String[]{"offline_workshop","sf3d","triposg"}){
            SharedPreferences p=app.getSharedPreferences(key,0);
            if(id.equals(p.getString("last","")))p.edit().remove("last").apply();
        }
        return true;
    }
}
