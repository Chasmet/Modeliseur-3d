package com.chasmet.modeliseur3d.manga;

import java.io.*;
import java.util.Locale;
import java.net.*;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

final class ModelFiles {
    final File folder;
    final String[] files, paths, hashes;
    final long[] lengths;
    final MobileScene.Progress progress;
    final AtomicBoolean cancel;
    ModelFiles(File folder,AtomicBoolean flag,MobileScene.Progress listener,String[] files,String[] paths,String[] hashes,long[] lengths){
        this.folder=folder; cancel=flag; progress=listener;
        this.files=files;this.paths=paths;this.hashes=hashes;this.lengths=lengths;
    }
    private void check() throws InterruptedIOException{
        if(cancel.get())throw new InterruptedIOException();
    }
    boolean ready(){
        for(int i=0;i<files.length;i++) if(new File(folder,files[i]).length()!=lengths[i])return false;
        return true;
    }
    void remove() throws IOException {
        File[] list=folder.listFiles();
        if(list!=null)for(File f:list) if(!f.delete())throw new IOException("Suppression incomplète.");
    }
    void install() throws Exception {
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Stockage indisponible.");
        long needed=250000000L;
        for(int i=0;i<files.length;i++){
            File part=new File(folder,files[i]+".part");
            if(new File(folder,files[i]).length()!=lengths[i])
                needed+=lengths[i]-(part.length()<lengths[i]?part.length():0);
        }
        if(folder.getUsableSpace()<needed)throw new IOException("Espace libre requis : "+(needed/1000000+1)+" Mo.");
        byte[] buffer=new byte[131072];
        for(int i=0;i<files.length;i++){
            check();
            File target=new File(folder,files[i]), part=new File(folder,files[i]+".part");
            if(target.length()==lengths[i]) continue;
            if(part.length()>=lengths[i]&&!part.delete())throw new IOException("Stockage inaccessible.");
            if(folder.getUsableSpace()<lengths[i]-part.length()+200000000)throw new IOException("Stockage insuffisant pour les fichiers du moteur.");
            long start=part.length();
            HttpURLConnection http=(HttpURLConnection)new URL(paths[i].startsWith("https://")?paths[i]:"https://huggingface.co/"+paths[i]).openConnection();
            http.setConnectTimeout(25000);http.setReadTimeout(60000);
            http.setRequestProperty("Accept-Encoding","identity");
            if(start>0)http.setRequestProperty("Range","bytes="+start+"-");
            try {
                int status=http.getResponseCode();
                if(status==200)start=0;
                else if(status!=206||!("bytes "+start+"-"+(lengths[i]-1)+"/"+lengths[i]).equals(http.getHeaderField("Content-Range")))
                    throw new IOException("Téléchargement interrompu. Relance l’installation en Wi-Fi.");
                try(InputStream in=http.getInputStream();FileOutputStream out=new FileOutputStream(part,start>0)){
                    int n,last=-1; long pos=start;
                    while((n=in.read(buffer))!=-1){
                        check(); pos+=n;
                        if(pos>lengths[i]) throw new IOException("Taille du modèle incorrecte.");
                        out.write(buffer,0,n);
                        int pct=(int)(pos*100/lengths[i]);
                        if(pct!=last){progress.update("Fichier "+(i+1)+"/"+files.length+" · "+pct+" %",i*100+pct);last=pct;}
                    }
                }
            } finally { http.disconnect(); }
            if(part.length()!=lengths[i])throw new IOException("Fichier incomplet. Relance l’installation.");
            progress.update("Vérification du fichier "+(i+1),100*(i+1));
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(part)){
                int n;while((n=in.read(buffer))!=-1){check();md.update(buffer,0,n);}
            }
            StringBuilder hash=new StringBuilder();
            for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!hashes[i].equals(hash.toString())){part.delete();throw new IOException("Le fichier ne correspond pas au modèle attendu.");}
            if(!part.renameTo(target))throw new IOException("Enregistrement du modèle impossible.");
        }
    }
}
