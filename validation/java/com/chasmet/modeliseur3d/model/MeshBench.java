package com.chasmet.modeliseur3d.model;
import java.util.*;
public class MeshBench {
  static int n=128;
  static float[] field=new float[n*n*n];
  static MeshData run(){return OfflineHullMesher.buildDetailedField(field,n,n,n,480000);}
  public static void main(String[] args) {
    for(int y=0;y<n;y++) for(int x=0;x<n;x++)for(int z=0;z<n;z++){
      double a=(x-63.45)*.024,b=(y-64.15)*.019,c=(z-64.81)*.035;
      field[(y*n+x)*n+z]=(float)Math.max(0,1.0-(a*a+b*b+c*c));
    }
    for(int i=0;i<5;i++)run();
    long[] times=new long[11];
    MeshData m=null;
    for(int i=0;i<times.length;i++){long start=System.nanoTime();m=run();times[i]=(System.nanoTime()-start)/1000;}
    Arrays.sort(times);
    System.out.println("128^3  median_us="+times[5]+" triangles="+m.getTriangleCount()+" checksums="+Arrays.hashCode(m.getPositions())+" "+Arrays.hashCode(m.getNormals())+" "+Arrays.hashCode(m.getIndices())+" all_us="+Arrays.toString(times));
  }
}
