package com.chasmet.modeliseur3d.model;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class TripoPhotoRegistrationTest {
    @Test public void delayedWheelAppearanceCannotShearTheCentreStripe(){
        int n=512;int[] l=new int[n],r=new int[n],a=new int[n],b=new int[n];
        for(int i=0;i<n;i++){
            boolean wide=i>274;
            l[i]=wide?4:140;r[i]=wide?506:372;
            a[i]=i>245?4:140;b[i]=i>276?506:372;
        }
        TripoPhotoRegistration registration=new TripoPhotoRegistration(l,r,a,b,0,n-1,n);
        float previous=.5f;
        for(int i=0;i<n;i++){
            float y=i/(float)(n-1),center=registration.horizontal(.5f,y);
            assertEquals(.5f,center,.045f);
            assertEquals(previous,center,.001f);
            assertTrue(registration.horizontal(.2f,y)<registration.horizontal(.8f,y));
            previous=center;
        }
    }
    @Test public void identicalContoursAndEmptyRowsKeepAlignment(){
        int[] left=new int[256],right=new int[256];Arrays.fill(right,255);
        Arrays.fill(right,42,66,-1);
        TripoPhotoRegistration r=new TripoPhotoRegistration(left,right,left,right,0,255,256);
        for(int j=0;j<256;j++)assertEquals(.72f,r.horizontal(.72f,j/255f),1e-5f);
    }
}
