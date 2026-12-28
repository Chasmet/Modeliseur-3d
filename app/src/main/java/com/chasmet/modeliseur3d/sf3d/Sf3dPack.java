package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

/** An optional, immutable package. Only public model files are downloaded; images never leave Android. */
public final class Sf3dPack {
    private static final String MODELS="https://huggingface.co/FraserB-dev/stable-fast-3d-onnx/resolve/c897e7189613b928f99e9cd6ab849d4d636d40af/";
    // Preserve the installation directory used in 6.32/6.33. No WebGPU runtime needed.
    public static final String VERSION="sf3d-c897e718-ortweb1311";
    private static final long RESERVE=512L*1024*1024;
    public static final class Entry {
        final String path,url,sha; final long bytes;
        Entry(String dir,String name,long bytes,String sha){path=dir+"/"+name;url=MODELS+name;this.bytes=bytes;this.sha=sha;}
    }
    private static Entry model(String name,long bytes,String sha){return new Entry("models",name,bytes,sha);}
    private static final Entry[] ENTRIES={
        model("look_fp16.onnx",609125559,"bd3023f2cfd14da07059de64ddc809b1c5bd731fc90350f9161603e60757d983"),
        model("shape_prep_fp16.onnx",62398010,"e31bacd823ceeb170995aca81437c1d5cf7565ad01b6c23fa374ef868a023f63"),
        model("shape_block0_fp16.onnx",193444416,"cdccba3ce15036a7d2602c208e84dad032e569b8ede7a7aa91b6327e26f462f4"),
        model("shape_block1_fp16.onnx",193444416,"c7b44643a55b2ad36fb5cce308750cb726794e3378e5c29be7fdf37b9ba3c009"),
        model("shape_block2_fp16.onnx",193444416,"a7de46e5949ffb471d9791dd13420b768ba937c9a220a9a961f16a7f830e5f53"),
        model("shape_block3_fp16.onnx",193444416,"fc83becb75c7a971e7b335c89e2b4ef868b8215c5e0ebdb5209a6de202c9b0b6"),
        model("shape_out_fp16.onnx",127213480,"1af5752bc9bf2d08bd81ee2c11134af1ce5b35a664b9fa268d015006c1862970"),
        model("decoder_fp16.onnx",127912,"7360f0f526517da6ca1c3cd4dc0aab4f39ba7c07155232194586a8f7b28413e8")
    };
    public interface Progress {void update(String msg);void check();default void bytes(long done,long total){}}
    private final File folder;
    public Sf3dPack(File privateFiles){folder=new File(privateFiles,VERSION);}
    public static long bytes(){long n=0;for(Entry e:ENTRIES)n+=e.bytes;return n;}
    public File allowed(String path){for(Entry e:ENTRIES)if(e.path.equals(path)){File f=new File(folder,e.path);return f.isFile()&&f.length()==e.bytes?f:null;}return null;}
    public boolean present(){for(Entry e:ENTRIES)if(allowed(e.path)==null)return false;return true;}
    private static MessageDigest hash() throws Exception{return MessageDigest.getInstance("SHA-256");}
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static boolean verified(File f,Entry e,Progress p)throws Exception{if(!f.isFile()||f.length()!=e.bytes)return false;MessageDigest d=hash();try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){p.check();d.update(b,0,n);}}return e.sha.equals(hex(d.digest()));}
    // Private no-backup directory only. Never persist an assertion that the pack
    // is safe across process restarts. A manual check always hashes every byte.
    private static final Verification SESSION = new Verification();
    interface FileIdentity { String read(File file) throws IOException; }

    private static String identity(File file) throws IOException {
        // Older Android only exposes second-resolution ctime. Fall back to SHA.
        if (android.os.Build.VERSION.SDK_INT < 27) return null;
        try {
            android.system.StructStat st = android.system.Os.lstat(file.getAbsolutePath());
            if (st == null) return null;
            if (!android.system.OsConstants.S_ISREG(st.st_mode))
                throw new IOException("Fichier du pack Max non régulier.");
            if (st.st_ctim == null || st.st_mtim == null || st.st_ctim.tv_nsec == 0) return null;
            return st.st_dev + ":" + st.st_ino + ":" + st.st_size + ":"
                    + st.st_ctim.tv_sec + ":" + st.st_ctim.tv_nsec + ":"
                    + st.st_mtim.tv_sec + ":" + st.st_mtim.tv_nsec;
        } catch (android.system.ErrnoException unavailable) {
            return null;
        }
    }

    static final class Verification {
        static final long EXPIRY_NS = TimeUnit.HOURS.toNanos(6);
        private String stamp;
        private long checkedAt;

        synchronized void invalidate() { stamp = null; }

        private String snapshot(File folder, Entry[] entries, FileIdentity identity) throws IOException {
            StringBuilder key = new StringBuilder(folder.getAbsolutePath()).append('|').append(VERSION);
            for (Entry e : entries) {
                File file = new File(folder, e.path);
                if (!file.isFile() || file.length() != e.bytes)
                    throw new IOException("Fichier absent ou corrompu : " + e.path + ". Réinstalle le moteur.");
                String id = identity.read(file);
                if (id == null) return null;
                key.append('|').append(e.path).append(':').append(e.sha).append(':').append(id);
            }
            return key.toString();
        }

        synchronized void check(File folder, Entry[] entries, Progress p, FileIdentity identity,
                                boolean allowReuse, long now) throws Exception {
            String previous = stamp;
            invalidate(); // a failed or cancelled check must not become a cache hit
            p.check();
            long total = 0, done = 0;
            for (Entry e : entries) total += e.bytes;
            String before = snapshot(folder, entries, identity);
            if (allowReuse && before != null && before.equals(previous)
                    && now - checkedAt >= 0 && now - checkedAt < EXPIRY_NS) {
                p.update("Pack Max inchangé · contrôle précédent réutilisé");
                p.bytes(total, total);
                stamp = before;
                return;
            }
            for (Entry e : entries) {
                p.update("Contrôle SHA-256 · " + e.path);
                if (!verified(new File(folder, e.path), e, p))
                    throw new IOException("Fichier absent ou corrompu : " + e.path + ". Réinstalle le moteur.");
                done += e.bytes;
                p.bytes(done, total);
            }
            p.check();
            if (before != null && !before.equals(snapshot(folder, entries, identity)))
                throw new IOException("Le pack Max a changé pendant le contrôle. Relance le calcul.");
            checkedAt = now;
            stamp = before;
        }
    }

    public void verify(Progress p) throws Exception {
        SESSION.check(folder, ENTRIES, p, Sf3dPack::identity, false, System.nanoTime());
    }

    public void verifyForGeneration(Progress p) throws Exception {
        SESSION.check(folder, ENTRIES, p, Sf3dPack::identity, true, System.nanoTime());
    }

    public void install(Progress p)throws Exception{
        SESSION.invalidate();
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Stockage privé indisponible");
        long needed=0;Set<String> valid=new HashSet<>();for(Entry e:ENTRIES){p.check();File f=new File(folder,e.path);if(verified(f,e,p))valid.add(e.path);else{if(f.exists()&&!f.delete())throw new IOException("Fichier corrompu non effaçable");needed+=e.bytes;}}
        if(folder.getUsableSpace()<needed+RESERVE)throw new IOException("Espace insuffisant. Libère au moins "+((needed+RESERVE+1048575)/1048576)+" Mio.");
        long done=0;
        for(Entry e:ENTRIES){
            p.check();
            if(!valid.contains(e.path))download(e,done,p);
            done+=e.bytes;
            p.bytes(done,bytes());
        }
        // Every cached entry was checked above, every download is checked before rename.
        if(!present())throw new IOException("Installation du pack incomplète.");
    }
    private void download(Entry e,long done,Progress p)throws Exception{
        File target=new File(folder,e.path);File parent=target.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Dossier indisponible");File part=new File(target.getPath()+".part");
        HttpsURLConnection c=(HttpsURLConnection)new URL(e.url).openConnection();c.setInstanceFollowRedirects(true);c.setConnectTimeout(20000);c.setReadTimeout(30000);c.setRequestProperty("Accept-Encoding","identity");
        try{int status=c.getResponseCode();if(status!=200||!"https".equalsIgnoreCase(c.getURL().getProtocol()))throw new IOException("Téléchargement HTTP "+status);
            MessageDigest d=hash();long count=0,last=0;try(InputStream in=new BufferedInputStream(c.getInputStream());FileOutputStream out=new FileOutputStream(part)){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){p.check();count+=n;if(count>e.bytes)throw new IOException("Taille inattendue");out.write(b,0,n);d.update(b,0,n);if(count-last>4L*1024*1024){last=count;p.update("Téléchargement · "+((done+count)*100/bytes())+" % · "+e.path);p.bytes(done+count,bytes());}}out.getFD().sync();}
            if(count!=e.bytes||!e.sha.equals(hex(d.digest())))throw new IOException("Intégrité SHA-256 incorrecte : "+e.path);p.check();if(!part.renameTo(target))throw new IOException("Écriture du pack impossible");
        }finally{c.disconnect();if(part.exists())part.delete();}
    }
    public void remove()throws IOException{
        SESSION.invalidate();
        for(String name:new String[]{"ort.all.min.js","ort-wasm-simd-threaded.jsep.mjs","ort-wasm-simd-threaded.jsep.wasm"}){
            for(String suffix:new String[]{"",".part"}){
                File f=new File(folder,"runtime/"+name+suffix);
                if(f.exists()&&!f.delete())throw new IOException("Suppression impossible : "+name);
            }
        }
        File heads=new File(folder,"models/sync36_heads.onnx");
        if(heads.exists()&&!heads.delete())throw new IOException("Décodeur non effaçable");
        for(int i=0;i<5;i++){
            File f=new File(folder,"models/sync34_tile"+i+".onnx");
            if(f.exists()&&!f.delete())throw new IOException("Descripteur non effaçable");
        }
        for(Entry e:ENTRIES){File f=new File(folder,e.path);for(File x:new File[]{f,new File(f.getPath()+".part")})if(x.exists()&&!x.delete())throw new IOException("Fichier non effaçable : "+e.path);}}
}
