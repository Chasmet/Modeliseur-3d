package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;
import java.util.concurrent.locks.ReentrantLock;

/** Keep foreground and MCP jobs from holding two sets of ONNX sessions at once. */
public final class LocalComputeSlot implements AutoCloseable {
    private static final ReentrantLock LOCK = new ReentrantLock(true);
    private LocalComputeSlot() {}
    public static boolean inUse() { return LOCK.isLocked(); }
    public static LocalComputeSlot acquire() {
        try {
            LOCK.lockInterruptibly();
            return new LocalComputeSlot();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        }
    }

    @Override public void close() { LOCK.unlock(); }
}
