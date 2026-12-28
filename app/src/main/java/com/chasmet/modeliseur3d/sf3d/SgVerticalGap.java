package com.chasmet.modeliseur3d.sf3d;

import java.util.Arrays;

/** Measures an empty horizontal band on a validated, Y-up indexed triangle mesh.
 * An indicator for visual review only. Intentionally separated pieces are legal.
 */
final class SgVerticalGap {
    private static final int BINS = 1024;
    private SgVerticalGap() {}

    /** Fraction of the referenced height with no triangle crossing it, for the
     * largest gap. Bucketing triangle starts only can hide gaps below 1/1024
     * of the height. Larger gaps retain their original endpoints. O(n), 8 KiB.
     */
    static float largest(float[] positions, int[] indices) {
        float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
        for (int vertex : indices) {
            float y = positions[3 * vertex + 1];
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        double height = (double) high - low;
        if (!(height > 0) || !Double.isFinite(height)) return 0f;
        float[] start = new float[BINS], end = new float[BINS];
        Arrays.fill(start, Float.POSITIVE_INFINITY);
        Arrays.fill(end, Float.NEGATIVE_INFINITY);
        for (int i = 0; i < indices.length; i += 3) {
            float a = positions[3 * indices[i] + 1];
            float b = positions[3 * indices[i + 1] + 1];
            float c = positions[3 * indices[i + 2] + 1];
            float y = Math.min(a, Math.min(b, c));
            int bin = Math.min(BINS - 1, (int) (((double) y - low) * BINS / height));
            start[bin] = Math.min(start[bin], y);
            end[bin] = Math.max(end[bin], Math.max(a, Math.max(b, c)));
        }
        float covered = low;
        double gap = 0;
        for (int i = 0; i < BINS; i++) {
            if (start[i] > end[i]) continue;
            gap = Math.max(gap, (double) start[i] - covered);
            covered = Math.max(covered, end[i]);
        }
        return (float) (gap / height);
    }
}
