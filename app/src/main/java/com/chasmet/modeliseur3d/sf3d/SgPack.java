package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Optional first-party TripoSG package, separate from SF3D; no photo is ever uploaded.
 * A release must have a qualified CPU validation manifest before it can be installed. */
public final class SgPack {
    public static final String REVISION="2c1c516d22d58db486a058d98d31bb6177344e06";
    public static final String CODE_REVISION="a2fce33522cebc080247ad35ab811aeeedc19581";
    private static final String URL_BASE="https://github.com/Chasmet/Modeliseur-3d/releases/download/sg-mobile-v3/";
    private static final long FILE_LIMIT=1950L*1024*1024, TOTAL_LIMIT=9L*1024*1024*1024, RESERVE=512L*1024*1024;
    static final String QUALIFIED_DIGEST="bdf3ef712dd7ffff3a868c158ff5ab913cc5fc4f9661139cd6a10db8e24344ce";
    private static final String MANIFEST="manifest.json";
    private final File folder,legacy;
    public SgPack(File root){folder=new File(root,"triposg-mobile-v3");legacy=new File(root,"triposg-mobile-v2");}
    static Set<String> graphNames(){
        Set<String> s=new LinkedHashSet<>(Arrays.asList("encoder.onnx","dit_in.onnx","dit_out.onnx","vae_prepare.onnx","vae_query.onnx"));
        for(int i=0;i<21;i++)s.add(String.format(Locale.ROOT,"dit_%02d.onnx",i));
        return s;
    }
    static final class Entry {
        final String name,sha;final long size;
        Entry(String n,String s,long z){name=n;sha=s;size=z;}
    }
    static List<Entry> manifest(String json)throws Exception{
        JSONObject root=new JSONObject(json);
        if(!"sync-triposg-mobile-v3".equals(root.getString("format"))
                ||!REVISION.equals(root.getString("model_revision"))||!CODE_REVISION.equals(root.getString("code_revision"))
                ||!"end_to_end_cpu".equals(root.getString("validation")))throw new IOException("Pack SG non qualifié.");
        Set<String> required=graphNames(),seen=new HashSet<>();List<Entry> entries=new ArrayList<>();
        JSONArray list=root.getJSONArray("files");long total=0;
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);String n=row.getString("name"),s=row.getString("sha256");long size=row.getLong("bytes");
            String graph=n.endsWith(".data")?n.substring(0,n.length()-5):n;
            if(!required.contains(graph)&&!n.equals("LICENSE.txt"))throw new IOException("Fichier SG non autorisé.");
            if(!seen.add(n)||!s.matches("[a-f0-9]{64}")||size<1||size>FILE_LIMIT||(total+=size)>TOTAL_LIMIT)throw new IOException("Manifeste SG invalide.");
            entries.add(new Entry(n,s,size));
        }
        if(!seen.containsAll(required)||!seen.contains("LICENSE.txt"))throw new IOException("Pack SG incomplet.");
        return entries;
    }
    private static String read(InputStream in)throws IOException{
        ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
        while((n=in.read(b))!=-1){if(o.size()+n>256*1024)throw new IOException("Manifeste trop grand");o.write(b,0,n);}
        return o.toString("UTF-8");
    }
    static String qualified(String json)throws IOException{
        try{
            byte[] data=json.getBytes("UTF-8");
            if(!QUALIFIED_DIGEST.equals(hex(MessageDigest.getInstance("SHA-256").digest(data))))
                throw new IOException("Le pack SG ne correspond pas à la version testée.");
            return json;
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private String localManifest()throws IOException{try(InputStream in=new FileInputStream(new File(folder,MANIFEST))){return qualified(read(in));}}
    public boolean present(){try{for(Entry e:manifest(localManifest())){File f=new File(folder,e.name);if(!f.isFile()||f.length()!=e.size)return false;}return true;}catch(Exception invalid){return false;}}
    public boolean upgrading(){return new File(legacy,MANIFEST).isFile()&&!new File(folder,MANIFEST).isFile();}
    public long bytes(){try{long n=0;for(Entry e:manifest(localManifest()))n+=e.size;return n;}catch(Exception invalid){return 0;}}
    public File graph(String name)throws IOException{if(!graphNames().contains(name))throw new IOException("Réseau SG interdit");File f=new File(folder,name);if(!f.isFile())throw new IOException("Réseau SG absent : "+name);return f;}
    private static HttpsURLConnection connection(String n)throws IOException{HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+n).openConnection();c.setInstanceFollowRedirects(true);c.setConnectTimeout(20000);c.setReadTimeout(30000);c.setRequestProperty("Accept-Encoding","identity");return c;}
    private static void response(HttpsURLConnection c)throws IOException{int code=c.getResponseCode();if(code==404)throw new IOException("Pack Android TripoSG pas encore publié. Les outils photo restent disponibles.");if(code!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException("Téléchargement SG HTTP "+code);}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    private static boolean verified(File f,Entry e,Sf3dPack.Progress p)throws Exception{
        if(!f.isFile()||f.length()!=e.size)return false;
        MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){p.check();d.update(b,0,n);}}return e.sha.equals(hex(d.digest()));
    }
    public void verify(Sf3dPack.Progress p)throws Exception{
        List<Entry> list=manifest(localManifest());long all=bytes(),done=0;
        for(Entry e:list){p.update("Vérification SG · "+e.name);if(!verified(new File(folder,e.name),e,p))throw new IOException("Fichier SG corrompu : "+e.name);done+=e.size;p.bytes(done,all);}
    }
    // The encoder and other unchanged graphs can be reused without duplicating 1.4 GB.
    // Keep v2 functional throughout an interrupted or cancelled upgrade.
    private boolean reuse(Entry e,Sf3dPack.Progress p)throws Exception{
        File dst=new File(folder,e.name),old=new File(legacy,e.name);
        if(verified(dst,e,p))return true;
        if(!verified(old,e,p))return false;
        p.check();
        if(dst.exists()&&!dst.delete())return false;
        try{
            android.system.Os.link(old.getAbsolutePath(),dst.getAbsolutePath());
            return dst.isFile()&&dst.length()==e.size;
        }catch(android.system.ErrnoException unavailable){return false;}
    }
    public void install(Sf3dPack.Progress p)throws Exception{
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Stockage SG indisponible");
        p.update("Recherche d’un pack TripoSG Android qualifié…");HttpsURLConnection c=connection(MANIFEST);String json;
        try{response(c);try(InputStream in=c.getInputStream()){json=qualified(read(in));}}finally{c.disconnect();}
        List<Entry> entries=manifest(json);long total=0,needed=0;Set<String> valid=new HashSet<>();
        for(Entry e:entries){p.check();total+=e.size;if(reuse(e,p))valid.add(e.name);else needed+=e.size;}
        if(folder.getUsableSpace()<needed+RESERVE)throw new IOException("Stockage insuffisant. Il faut "+((needed+RESERVE+999999)/1000000)+" Mo libres pour terminer l’installation SG.");
        long done=0;
        for(Entry e:entries){
            p.check();if(!valid.contains(e.name))download(e,done,total,p);done+=e.size;p.bytes(done,total);
        }
        p.check();File tmp=new File(folder,MANIFEST+".part");try{try(FileOutputStream out=new FileOutputStream(tmp)){out.write(json.getBytes("UTF-8"));out.getFD().sync();}if(!tmp.renameTo(new File(folder,MANIFEST)))throw new IOException("Manifeste SG non enregistré");}finally{tmp.delete();}
        if(!present())throw new IOException("Pack SG incomplet.");
        clear(legacy,false);
    }
    private void download(Entry e,long done,long total,Sf3dPack.Progress p)throws Exception{
        File part=new File(folder,e.name+".part"),target=new File(folder,e.name);HttpsURLConnection c=connection(e.name);
        try{
            response(c);MessageDigest d=MessageDigest.getInstance("SHA-256");long count=0,last=0;
            try(InputStream in=new BufferedInputStream(c.getInputStream());FileOutputStream out=new FileOutputStream(part)){
                byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){p.check();count+=n;if(count>e.size)throw new IOException("Taille SG inattendue");out.write(b,0,n);d.update(b,0,n);if(count-last>4L*1024*1024){last=count;p.update("Pack SG · "+e.name);p.bytes(done+count,total);}}out.getFD().sync();}
            if(count!=e.size||!e.sha.equals(hex(d.digest())))throw new IOException("SHA-256 SG incorrect : "+e.name);
            p.check();if(!part.renameTo(target))throw new IOException("Écriture SG impossible");
        }finally{c.disconnect();part.delete();}
    }
    private static void clear(File directory,boolean strict)throws IOException{
        File[] files=directory.listFiles();
        if(files==null)return;
        Set<String> names=graphNames();names.add(MANIFEST);names.add("LICENSE.txt");
        for(File f:files){
            String base=f.getName().replaceFirst("\\.part$","").replaceFirst("\\.data$","");
            if(names.contains(base)&&f.isFile()&&!f.delete()&&strict)throw new IOException("Suppression pack SG impossible");
        }
    }
    public void remove()throws IOException{clear(folder,true);clear(legacy,true);}
}
