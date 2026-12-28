package com.chasmet.modeliseur3d.sf3d;
import java.util.*;
public class Sf3dRobustnessTest {
 static void run(int n,float rad,float noise){
 float[] d=new float[n*n*n],q=new float[3],o=noise==0?null:new float[3*d.length];Random r=new Random(40);
 for(int i=0;i<d.length;i++){Sf3dMesh.point(i,n,q,0);double x=q[0],y=q[1],z=q[2];
 double shape=rad>0?rad-Math.sqrt(x*x+y*y+z*z):Math.max(.32-Math.sqrt(x*x+1.4*y*y+.65*z*z),.07-Math.sqrt((x-.3)*(x-.3)+y*y+z*z));
 d[i]=(float)(10+shape*10);
 if(o!=null)for(int j=0;j<3;j++)o[3*i+j]=(r.nextFloat()*2-1)*noise;}
 int[] actual={0};var f=new Sf3dDetailField(n,o!=null);System.arraycopy(d,0,f.density,0,d.length);if(o!=null)System.arraycopy(o,0,f.offset,0,o.length);var m=f.meshWithinBudget(()->{},s->actual[0]=s);Map<Long,Integer> edges=new HashMap<>();
 for(int i=0;i<m.indices.length;i+=3)for(int k=0;k<3;k++){int a=m.indices[i+k],b=m.indices[i+(k+1)%3];edges.merge(((long)Math.min(a,b)<<32)|Math.max(a,b),a<b?1:-1,Integer::sum);}
 org.junit.Assert.assertTrue(m.indices.length>0);
 org.junit.Assert.assertEquals(n==160 && rad>.7f ? 128:n,actual[0]);
 org.junit.Assert.assertEquals(0,edges.values().stream().filter(x->x!=0).count());
 }
 @org.junit.Test public void headOffsetsStayConsistent(){run(64,0,2);}
 @org.junit.Test public void complexSurfaceRetriesAt128(){run(160,.72f,0);}
}