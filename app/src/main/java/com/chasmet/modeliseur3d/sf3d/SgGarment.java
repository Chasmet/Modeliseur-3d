package com.chasmet.modeliseur3d.sf3d;

/** Recover weak sheet predictions in the V3 decoder before extracting triangles.
 * All coordinates remain on the SG depth lattice. */
final class SgGarment {
    private SgGarment(){}
    static boolean recover(float[] src,float[] dst,int n,SgSilhouette.Mask mask,Runnable check){
        if(mask==null||n!=64)return false;
        int plane=n*n,l=n,r=-1,b=n,t=-1,matched=0,weak=0,strong=0;
        for(int p=0;p<plane;p++){
            if(p%n==0)check.run();
            for(int z=1;z<n-1;z++)if(src[p*n+z]>=10f){
                l=Math.min(l,p%n);r=Math.max(r,p%n);
                b=Math.min(b,p/n);t=Math.max(t,p/n);break;
            }
        }
        int span=t-b+1;
        if(span<n/2||r-l<8||span<1.45f*(r-l))return false;
        float cx=(l+r)*.5f,cy=(b+t)*.5f;
        boolean[] support=new boolean[plane];
        for(int y=1;y<n-1;y++)for(int x=1;x<n-1;x++){
            int p=y*n+x;
            support[p]=mask.contains((x-cx)/span,(y-cy)/span);
            float peak=-Float.MAX_VALUE;
            for(int z=1;z<n-1;z++)peak=Math.max(peak,src[p*n+z]);
            if(peak>=10f){strong++;if(support[p])matched++;}
            else if(support[p]&&peak>=4f&&y>b+.13f*span&&y<b+.55f*span)weak++;
        }
        if(strong<96||matched<.74f*strong||weak<10||src[0]>2f)return false;
        int[] near={-1,1,-n,n,-plane,plane};
        int changes=0;
        for(int y=1;y<n-1;y++){
            check.run();
            float h=(float)(y-b)/span;
            float fade=Math.min(1f,Math.min((h-.095f)*14,(.59f-h)*9));
            if(fade<=0)continue;
            for(int x=1;x<n-1;x++){
                int p=y*n+x;
                if(!support[p])continue;
                // Hands can approach the sides of the garment. Never add a
                // link across a narrow gap between two distinct silhouettes.
                if(h>.38f&&Math.abs(x-cx)>.095f*span){
                    int gaps=0;
                    for(int t1=-1;t1<=1;t1++)if(!support[p+t1*n])gaps++;
                    if(gaps>=2)continue;
                    // Do not fill the last column separating a hand from a
                    // sleeve or coat, even if a single mask row merged them.
                    if(src[p*n+n/2]<10f){
                        boolean lower=false,upper=false;
                        for(int dx=-1;dx<=1;dx++){
                            lower|=!support[p+dx-n];
                            upper|=!support[p+dx+n];
                        }
                        boolean contact=false;
                        for(int z=1;z<n-1;z++)if(src[p*n+z]>=10){contact=true;break;}
                        if(lower&&upper&&!contact)continue;
                    }
                }
                for(int z=1;z<n-1;z++){
                    int i=p*n+z;
                    if(src[i]<.5f)continue;
                    float max=src[i];
                    for(int offset:near)max=Math.max(max,src[i+offset]);
                    float thin=Math.max(0,Math.min(1f,(15f-max)/4f));
                    float value=src[i]+fade*(1.2f+6.6f*thin);
                    dst[i]=Math.max(dst[i],value);
                    if(value>=10&&src[i]<10)changes++;
                }
            }
        }
        if(changes==0)return false;
        // A cloth crossing between two neighbouring samples can produce
        // diagonal contacts only. Close sub-cell perforations using support
        // along two independent axes and the decoder's own weak prediction.
        float[] field=dst.clone();
        for(int y=1;y<n-1;y++){
            check.run();
            float h=(float)(y-b)/span;
            if(h<.135f||h>.56f)continue;
            for(int x=1;x<n-1;x++){
                int p=y*n+x;
                if(!support[p])continue;
                if(h>.38f&&Math.abs(x-cx)>.095f*span)continue;
                for(int z=2;z<n-2;z++){
                    int i=p*n+z;
                    if(src[i]<-.8f||src[i]>11.5f)continue;
                    float avg=0,local=0;
                    int count=0,pairs=0;
                    for(int offset:near){
                        avg+=field[i+offset];
                        if(field[i+offset]>=10f){
                            count++;
                            if(offset>0&&field[i-offset]>=10f)pairs++;
                            local+=field[i+offset]-10;
                        }
                    }
                    float value=.67f*field[i]+.055f*avg;
                    if(count>=4||(pairs>=1&&count>=3))
                        value=Math.max(value,10+.35f*local/count);
                    dst[i]=Math.max(src[i],value);
                }
            }
        }
        return true;
    }
}
