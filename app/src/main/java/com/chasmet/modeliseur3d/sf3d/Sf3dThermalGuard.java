package com.chasmet.modeliseur3d.sf3d;

import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/** Cooperative wait at safe boundaries. Android already throttles CPU under
 * moderate thermal pressure; battery saver is not an abort condition.
 * Worker thread only; no native-session or UI lock may be held while waiting. */
public final class Sf3dThermalGuard {
    // Android PowerManager.THERMAL_STATUS_SEVERE (API 29+).
    static final int SEVERE=3;
    private static final long POLL_MS=2000;
    @FunctionalInterface public interface Sleeper {void sleep(long ms)throws InterruptedException;}
    private final IntSupplier status;
    private final LongSupplier clock;
    private final Runnable cancellation;
    private final Sleeper sleeper;
    private final Consumer<Boolean> pause;
    private long nextPoll;

    public Sf3dThermalGuard(IntSupplier status,LongSupplier clock,Runnable cancellation,
            Sleeper sleeper,Consumer<Boolean> pause){
        this.status=status;this.clock=clock;this.cancellation=cancellation;
        this.sleeper=sleeper;this.pause=pause;
    }

    public void check(){
        cancellation.run();
        if(clock.getAsLong()<nextPoll)return;
        if(status.getAsInt()>=SEVERE){
            pause.accept(true);
            try{
                do{
                    cancellation.run();
                    sleeper.sleep(POLL_MS);
                    cancellation.run();
                }while(status.getAsInt()>=SEVERE);
            }catch(InterruptedException stopped){
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }finally{pause.accept(false);}
        }
        nextPoll=clock.getAsLong()+POLL_MS;
        cancellation.run();
    }
}
