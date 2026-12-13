package com.chasmet.modeliseur3d.assets;

import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Objects;

/** Add documented catalogue attribution without changing any geometry, textures,
 * animation, other GLB chunks or existing third-party metadata. */
final class GlbAttribution {
    private static final int MAGIC=0x46546c67, JSON=0x4e4f534a;
    private static final long LIMIT=8_000_000L;
    private GlbAttribution() {}
    static String licenseUrl(String license) {
        return license.contains("CC BY") ? "https://creativecommons.org/licenses/by/4.0/" :
                "https://creativecommons.org/publicdomain/zero/1.0/";
    }
    static void attach(File file,Asset3DItem item) throws IOException {
        if(item.isGenerated())return;
        if(!file.isFile()||file.length()<20||file.length()>LIMIT)throw new IOException("GLB size invalid");
        File temp=new File(file.getParentFile(),file.getName()+".attribution.part");
        try {
            byte[] data=Files.readAllBytes(file.toPath());
            byte[] out=withAttribution(data,item);
            if(java.util.Arrays.equals(data,out))return;
            try(FileOutputStream stream=new FileOutputStream(temp)){stream.write(out);stream.getFD().sync();}
            Files.move(temp.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{temp.delete();}
    }
    static byte[] withAttribution(byte[] input,Asset3DItem item)throws IOException {
        try {
            if(input.length<20||input.length>LIMIT)throw new IOException("GLB size invalid");
            ByteBuffer in=ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
            if(in.getInt()!=MAGIC||in.getInt()!=2||in.getInt()!=input.length)throw new IOException("GLB header invalid");
            int len=in.getInt(),type=in.getInt();
            if(type!=JSON||len<2||len%4!=0||len>in.remaining())throw new IOException("GLB JSON invalid");
            int tail=20+len;
            JSONObject doc=new JSONObject(new String(input,20,len,StandardCharsets.UTF_8));
            JSONObject asset=doc.getJSONObject("asset");
            JSONObject extras=asset.optJSONObject("extras");
            if(extras==null){
                // Preserve arbitrary pre-existing non-object extras rather than overwriting them.
                if(asset.has("extras")&&!asset.isNull("extras"))throw new IOException("Unsupported GLB asset extras");
                extras=new JSONObject();asset.put("extras",extras);
            }
            JSONObject note=new JSONObject().put("title",item.getName()).put("credit",item.getCredit())
                    .put("license",item.getLicense()).put("licenseUrl",licenseUrl(item.getLicense()))
                    .put("source",item.getSourceUrl()).put("changes","Attribution metadata added by Sync3D; original model data preserved.");
            if(item.getLicense().contains("CC0")&&item.getLicense().contains("CC BY"))
                note.put("additionalLicenseUrl","https://creativecommons.org/publicdomain/zero/1.0/");
            JSONObject prior=extras.optJSONObject("sync3dAttribution");
            if(prior!=null&&Objects.equals(prior.toString(),note.toString()))return input;
            extras.put("sync3dAttribution",note);
            String original=asset.optString("copyright","");
            String credit=item.getCredit()+" | "+item.getLicense()+" | "+licenseUrl(item.getLicense())+" | "+item.getSourceUrl();
            if(!original.contains(credit))asset.put("copyright",original.isEmpty()?credit:original+" | "+credit);
            byte[] json=doc.toString().getBytes(StandardCharsets.UTF_8);
            int padded=(json.length+3)&~3;
            long total=20L+padded+input.length-tail;
            if(total>LIMIT)throw new IOException("Attributed GLB exceeds catalogue limit");
            ByteBuffer output=ByteBuffer.allocate((int)total).order(ByteOrder.LITTLE_ENDIAN);
            output.putInt(MAGIC).putInt(2).putInt((int)total).putInt(padded).putInt(JSON).put(json);
            while(output.position()<20+padded)output.put((byte)32);
            output.put(input,tail,input.length-tail);
            return output.array();
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("GLB attribution could not be preserved",e);}
    }
}
