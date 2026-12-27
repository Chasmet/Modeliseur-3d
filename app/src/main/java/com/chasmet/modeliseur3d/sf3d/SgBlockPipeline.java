package com.chasmet.modeliseur3d.sf3d;

import java.util.concurrent.*;

/** Exactly one speculative load. A Future is never discarded with a live session.
 * Closing the pipeline waits for native creation before releasing its result. */
final class SgBlockPipeline<T extends AutoCloseable> implements AutoCloseable {
    interface Factory<T> { T open(int block) throws Exception; }
    private final Factory<T> loader;
    private final ExecutorService worker;
    private Future<T> pending;
    private int index=-1;
    SgBlockPipeline(Factory<T> loader,boolean parallel){
        this.loader=loader;
        worker=parallel?Executors.newSingleThreadExecutor(r->new Thread(r,"TripoSG-load")):null;
    }
    void prepare(int next){
        if(worker==null||next>=21)return;
        if(pending!=null)throw new IllegalStateException("Chargement SG en double");
        index=next;pending=worker.submit(()->loader.open(next));
    }
    T take(int block)throws Exception{
        if(pending==null)return loader.open(block);
        if(index!=block)throw new IllegalStateException("Bloc SG inattendu");
        try{
            T session=pending.get();pending=null;return session;
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();throw new CancellationException();
        }catch(ExecutionException e){
            pending=null;
            Throwable cause=e.getCause();
            if(cause instanceof Exception)throw (Exception)cause;
            if(cause instanceof Error)throw (Error)cause;
            throw new IllegalStateException(cause);
        }
    }
    @Override public void close()throws Exception{
        if(worker==null)return;
        worker.shutdown();
        boolean interrupted=false;
        try{
            while(pending!=null){
                try{T session=pending.get();pending=null;session.close();}
                catch(InterruptedException e){interrupted=true;}
                catch(ExecutionException e){pending=null;}
            }
        }finally{if(interrupted)Thread.currentThread().interrupt();}
    }
}
