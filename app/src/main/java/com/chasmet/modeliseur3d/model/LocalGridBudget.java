package com.chasmet.modeliseur3d.model;

/** Keep space for the texture, mesh, ONNX and the rest of Android's Java heap. */
final class LocalGridBudget {
    private static final long MIB = 1024L * 1024;
    private LocalGridBudget() {}

    static int limit(long heap) {
        if (heap < 192*MIB) return 1_000_000;
        if (heap < 384*MIB) return 3_000_000;
        if (heap < 512*MIB) return 5_000_000;
        return heap < 768*MIB ? 8_000_000 : 12_000_000;
    }

    /** Fit all three dimensions proportionally. Preserve the subject's aspect ratio. */
    static void fit(int[] dimensions, int maximum) {
        long volume = (long)dimensions[0]*dimensions[1]*dimensions[2];
        if (volume <= maximum) return;
        double scale = Math.cbrt(maximum/(double)volume);
        for (int i=0;i<3;i++) dimensions[i]=Math.max(8,(int)(dimensions[i]*scale));
        while ((long)dimensions[0]*dimensions[1]*dimensions[2] > maximum) {
            int largest=dimensions[0]>=dimensions[1]?0:1;
            if (dimensions[2]>dimensions[largest]) largest=2;
            if (dimensions[largest]<=8) throw new IllegalArgumentException("Grille trop petite");
            dimensions[largest]--;
        }
    }
}
