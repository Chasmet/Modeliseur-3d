package com.chasmet.modeliseur3d.sf3d;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SgVerticalGapTest {
    private static float measure(float... intervals) {
        float[] positions = new float[intervals.length / 2 * 9];
        int[] indices = new int[positions.length / 3];
        for (int i = 0; i < intervals.length; i += 2) {
            int k = i / 2 * 9;
            positions[k + 1] = positions[k + 4] = intervals[i];
            positions[k + 3] = 1;
            positions[k + 7] = intervals[i + 1];
            positions[k + 8] = 1;
        }
        for (int j = 0; j < indices.length; j++) indices[j] = j;
        return SgVerticalGap.largest(positions, indices);
    }

    @Test public void actualTriangleSpansCoverSpaceBetweenVertices() {
        assertEquals(0f, measure(-2, 4), 0f);
        assertEquals(0f, measure(1, 4, -2, 0, 0, 2), 0f);
        assertEquals(0f, measure(2, 3, 0, 10, 7, 8), 0f);
    }

    @Test public void largestGapOnlyRegardlessOfTriangleOrderScaleAndOrigin() {
        assertEquals(.3f, measure(4, 6, 0, 1, 8, 10), 1e-6f);
        assertEquals(.3f, measure(-10, -8, 10, 6, -2, 2), 1e-6f);
    }

    @Test public void detectsDetachedFootAtObservedRelativeScale() {
        assertEquals(.0224f, measure(-.48508f, -.42106f, -.3954f, .66026f), .00001f);
    }

    @Test public void ignoresUnusedVerticesAndSupportsRepeatedSeamVertices() {
        float[] v = {0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 2, 0, 0, 200, 0};
        assertEquals(0f, SgVerticalGap.largest(v, new int[]{0, 1, 2, 3, 4, 5}), 0f);
    }

    @Test public void emptyAndHorizontalMeshesHaveNoMeasurableGap() {
        assertEquals(0f, measure(), 0f);
        assertEquals(0f, measure(5, 5), 0f);
        assertEquals(1f, measure(5, 5, 7, 7), 0f);
    }
}
