package com.chasmet.modeliseur3d.sf3d;

/** Reserve RAM for Android, the current graph and native attention scratch space. */
final class SgMemory {
    private static final long MIB=1024L*1024;
    private SgMemory(){}
    static boolean canPreload(int tokens,long available,long threshold,boolean low){
        return tokens==1024&&canPair(tokens,available,threshold,low)&&available-threshold>=3584L*MIB;
    }
    static boolean canPair(int tokens,long available,long threshold,boolean low){
        if(low||available<=0||threshold<0||threshold>=available)return false;
        if(tokens!=1024&&tokens!=2048)return false;
        long twoStacks=2L*12*(tokens+1)*2048*4;
        long headroom=(tokens==2048?1536L:1024L)*MIB;
        return available-threshold>=twoStacks+headroom;
    }
}
