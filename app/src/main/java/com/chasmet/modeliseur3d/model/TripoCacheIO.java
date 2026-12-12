package com.chasmet.modeliseur3d.model;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.CancellationException;

/** Bounded, cancellable big-endian transfers compatible with the original DataOutputStream files. */
final class TripoCacheIO {
    private final ByteBuffer block = ByteBuffer.allocate(64 * 1024);
    private final FloatBuffer floats = block.asFloatBuffer();
    private final IntBuffer ints = block.asIntBuffer();

    private int count(int remaining) {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        return Math.min(remaining, floats.capacity());
    }

    void write(DataOutputStream out, float[] values) throws IOException {
        for (int i=0; i<values.length; i+=floats.capacity()) {
            int n=count(values.length-i);
            floats.clear();
            floats.put(values,i,n);
            out.write(block.array(),0,4*n);
        }
    }

    void write(DataOutputStream out, int[] values) throws IOException {
        for (int i=0; i<values.length; i+=ints.capacity()) {
            int n=count(values.length-i);
            ints.clear();
            ints.put(values,i,n);
            out.write(block.array(),0,4*n);
        }
    }

    void read(DataInputStream in, float[] values) throws IOException {
        for (int i=0; i<values.length; i+=floats.capacity()) {
            int n=count(values.length-i);
            in.readFully(block.array(),0,4*n);
            floats.clear();
            floats.get(values,i,n);
        }
    }

    void read(DataInputStream in, int[] values) throws IOException {
        for (int i=0; i<values.length; i+=ints.capacity()) {
            int n=count(values.length-i);
            in.readFully(block.array(),0,4*n);
            ints.clear();
            ints.get(values,i,n);
        }
    }
}
