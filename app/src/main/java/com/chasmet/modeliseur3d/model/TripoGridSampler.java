package com.chasmet.modeliseur3d.model;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CancellationException;

/**
 * TripoSR uses the same XY features along an entire Z row, XZ along Y and YZ
 * along X. Cache the rows without changing the order of the decoder's inputs.
 * A sampler belongs to one scene, is read sequentially and is never shared.
 */
final class TripoGridSampler {
    private static final int C = 40, WIDTH = 3 * C;
    private final float[] scene, x, y, z, yz, xz, xy = new float[C];
    private final float[] batch;
    private final FloatBuffer tensor;
    private int lastX = -1, lastY = -1;

    TripoGridSampler(float[] scene, int nx, int ny, int nz, float[] bounds, int capacity) {
        this.scene = scene;
        x = axis(nx, bounds[0], bounds[3]);
        y = axis(ny, bounds[1], bounds[4]);
        z = axis(nz, bounds[2], bounds[5]);
        xz = new float[nz * C];
        // Under a small heap recompute the last plane instead of retaining a large table.
        int floats = ny * nz * C;
        yz = floats * 4L <= Runtime.getRuntime().maxMemory() / 32 ? new float[floats] : null;
        if (yz != null) {
            for (int j = 0; j < ny; j++) {
                if (Thread.currentThread().isInterrupted()) throw new CancellationException();
                for (int k = 0; k < nz; k++)
                    TripoSREngine.samplePlane(scene, 2, y[j], z[k], yz, (j * nz + k) * C);
            }
        }
        batch = new float[capacity * WIDTH];
        tensor = ByteBuffer.allocateDirect(batch.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private static float[] axis(int length, float low, float high) {
        float[] values = new float[length];
        for (int i = 0; i < length; i++) values[i] = low + (high - low) * i / (length - 1);
        return values;
    }

    /** Consume the returned view before calling this method for the next batch. */
    FloatBuffer sample(int start, int count) {
        int ny = y.length, nz = z.length;
        for (int j = 0; j < count; j++) {
            int index = start + j, row = index / nz, ix = row / ny, iy = row % ny, iz = index % nz;
            if (ix != lastX) {
                for (int k = 0; k < nz; k++)
                    TripoSREngine.samplePlane(scene, 1, x[ix], z[k], xz, k * C);
                lastX = ix;
                lastY = -1;
            }
            if (iy != lastY) {
                TripoSREngine.samplePlane(scene, 0, x[ix], y[iy], xy, 0);
                lastY = iy;
            }
            int dest = j * WIDTH;
            System.arraycopy(xy, 0, batch, dest, C);
            System.arraycopy(xz, iz * C, batch, dest + C, C);
            if (yz != null) System.arraycopy(yz, (iy * nz + iz) * C, batch, dest + 2 * C, C);
            else TripoSREngine.samplePlane(scene, 2, y[iy], z[iz], batch, dest + 2 * C);
        }
        tensor.clear();
        tensor.put(batch, 0, count * WIDTH);
        tensor.flip();
        return tensor;
    }
}
