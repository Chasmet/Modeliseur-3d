package com.chasmet.modeliseur3d.model;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class MaxMaterialTest {
    @Test public void exposureRequiresEnoughOpaqueEvidenceAndRespectsFidelity(){
        for(float weight:new float[]{0,1}){
            MaxMaterial m=new MaxMaterial(new int[64],8,8,weight);
            for(int i=0;i<100;i++)m.observe(0xff808080,0x00404040);
            for(int i=0;i<31;i++)m.observe(0xff808080,0xff404040);
            m.finish();assertEquals(1,m.gain(),0);
            m.observe(0xff808080,0xff404040);m.finish();
            assertEquals(weight==0?0xff804020:0xff402010,m.shade(0xff804020,.5f,.5f,-1));
        }
    }
    @Test public void genericObjectsDoNotReceiveClothingAndOutliersDoNotSetTheGain(){
        int[] photo=new int[128*256];
        for(int i=8;i<248;i++)Arrays.fill(photo,128*i+8,128*i+120,0xff224466);
        MaxMaterial m=new MaxMaterial(photo,128,256,1);
        assertFalse(m.body());
        for(int i=0;i<160;i++)m.observe(0xff505050,i%10==0?0xffcecece:0xff505050);
        m.finish();assertEquals(1,m.gain(),0);
    }
    @Test public void fullBodyUsesMaskedSwatches(){
        int[] photo=new int[128*256];
        for(int i=3;i<250;i++){
            int width=i<36?11:53;
            Arrays.fill(photo,128*i+64-width,128*i+64+width,0xff154055);
            if(i>155)Arrays.fill(photo,128*i+52,128*i+76,0);
        }
        MaxMaterial m=new MaxMaterial(photo,128,256,1);
        assertTrue(m.body());
        int back=m.shade(0xffbcddee,.5f,.40f,-1);
        assertTrue((back>>16&255)<50);assertTrue((back&255)>55);
    }
}
