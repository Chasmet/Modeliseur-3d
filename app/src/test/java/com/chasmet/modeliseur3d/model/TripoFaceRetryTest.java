package com.chasmet.modeliseur3d.model;

import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TripoFaceRetryTest {
    private static TripoFaceRelief prediction(float dx,boolean original) {
        float[] p=new float[468*3];
        int[] ring={10,454,152,234};
        int[] indices={10,454,152,234,33,263,1,13};
        float[] x={.5f,.88f,.5f,.12f,.25f,.75f,.5f,.5f};
        float[] y={.1f,.5f,.9f,.5f,.36f,.36f,.5f,.68f};
        for(int i=0;i<indices.length;i++) {
            p[indices[i]*3]=x[i]+dx;
            p[indices[i]*3+1]=y[i];
        }
        p[5]=.22f;
        ByteBuffer data=ByteBuffer.allocate(898*6);
        for(int i=0;i<898;i++) data.putShort((short)1)
                .putShort((short)ring[i%4]).putShort((short)ring[(i+1)%4]);
        return TripoFaceRelief.create(p,data.array(),original);
    }

    @Test public void twoObservationsMustAgreeInTheOriginalFrame() {
        TripoFaceRelief first=prediction(0,false);
        assertTrue(TripoFaceLandmarks.agrees(first,prediction(.012f,false)));
        assertFalse(TripoFaceLandmarks.agrees(first,prediction(.09f,false)));
        assertFalse(TripoFaceLandmarks.agrees(first,null));
        assertFalse(TripoFaceLandmarks.agrees(prediction(.14f,false),prediction(.15f,false)));
    }

    @Test public void aTightCropCannotAuthorizeSkullOrEarChanges() {
        TripoFaceRelief recovered=prediction(0,false);
        assertFalse(recovered.allowsHeadCompletion());
        assertNull(TripoHeadFrame.measure(null,recovered,null,null));
        assertTrue(prediction(0,true).allowsHeadCompletion());
    }
}
