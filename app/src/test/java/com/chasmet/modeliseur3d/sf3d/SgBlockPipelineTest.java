package com.chasmet.modeliseur3d.sf3d;

import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;
import org.junit.Test;

public class SgBlockPipelineTest {
    private static class Session implements AutoCloseable{
        final int index;
        final AtomicInteger active;
        Session(int index,AtomicInteger active){
            this.index=index;this.active=active;
            assertTrue(active.incrementAndGet()<=2);
        }
        public void close(){assertTrue(active.decrementAndGet()>=0);}
    }
    @Test public void visitsEachBlockOnceAndClosesAllSessions()throws Exception{
        for(boolean parallel:new boolean[]{false,true}){
            AtomicInteger active=new AtomicInteger(),loads=new AtomicInteger();
            try(SgBlockPipeline<Session> p=new SgBlockPipeline<>(i->{
                loads.incrementAndGet();return new Session(i,active);
            },parallel)){
                for(int i=0;i<21;i++){
                    try(Session s=p.take(i)){
                        p.prepare(i+1);assertEquals(i,s.index);
                    }
                }
            }
            assertEquals(0,active.get());assertEquals(21,loads.get());
        }
    }
    @Test public void cancelledLoadCannotLeakEvenIfCallerIsInterrupted()throws Exception{
        AtomicInteger active=new AtomicInteger();
        CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
        try{
            try(SgBlockPipeline<Session> p=new SgBlockPipeline<>(i->{
                started.countDown();release.await();return new Session(i,active);
            },true)){
                p.prepare(1);
                try{
                    assertTrue(started.await(5,TimeUnit.SECONDS));
                    Thread.currentThread().interrupt();
                    try{p.take(1);fail();}catch(CancellationException expected){}
                }finally{release.countDown();}
            }
            assertTrue(Thread.currentThread().isInterrupted());
        }finally{Thread.interrupted();}
        assertEquals(0,active.get());
    }
    @Test public void failurePropagatesOnce()throws Exception{
        try(SgBlockPipeline<Session> p=new SgBlockPipeline<>(i->{throw new IOException("model");},true)){
            p.prepare(1);
            try{p.take(1);fail();}catch(IOException e){assertEquals("model",e.getMessage());}
        }
    }
    @Test public void lowRamNeverPreloads(){
        long gib=1L<<30;
        assertFalse(SgMemory.canPreload(1024,3*gib,0,false));
        assertFalse(SgMemory.canPreload(1024,4*gib,gib,false));
        assertFalse(SgMemory.canPreload(1024,5*gib,gib,true));
        assertFalse(SgMemory.canPreload(2048,5*gib,gib,false));
        assertTrue(SgMemory.canPreload(1024,5*gib,gib,false));
    }
    @Test public void allImagePassesPreserved(){
        assertEquals(10*21+6*21+10,SgFlow.units(0,10,10));
        assertEquals(50*43,SgFlow.units(0,50,50));
        for(int count:new int[]{10,50})for(int step=0;step<count;step++){
            int q=step*4/count,start=(q*count+3)/4,end=((q+1)*count+3)/4;
            int units=SgFlow.units(start,step,count)+(SgFlow.guided(step,count)?43:22);
            assertEquals(SgFlow.units(start,step+1,count),units);
            assertTrue(units<=SgFlow.units(start,end,count));
        }
    }
}
