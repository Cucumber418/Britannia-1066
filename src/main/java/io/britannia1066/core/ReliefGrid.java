package io.britannia1066.core;

import java.io.*;
import java.util.*;

/** ETOPO1 relief projected once to a common British Isles plane. The same signed
 * field drives shoreline, sea depth, world height and atlas. No synthetic mountains. */
public final class ReliefGrid {
    public static final double LAT0=55.0,LON0=-4.0,BLOCKS_LAT=780.0,BLOCKS_LON=450.0;
    private static final String[] NAMES={null,"britain","ireland","hebrides","orkney","man"};
    private static final Grid GRID=load();
    private record Grid(int rows,int cols,double lat,double lon,double step,short[] meters,byte[] islands,float[] heights){}
    public static int x(double lon){return (int)Math.round((lon-LON0)*BLOCKS_LON);}
    public static int z(double lat){return (int)Math.round((LAT0-lat)*BLOCKS_LAT);}
    public static double latitude(double z){return LAT0-z/BLOCKS_LAT;}
    public static double longitude(double x){return LON0+x/BLOCKS_LON;}
    private static Grid load(){
        try(var raw=ReliefGrid.class.getResourceAsStream("/relief.bin")){
            if(raw==null)throw new IOException("Missing mandatory NOAA relief.bin; run scripts/fetch-relief.py");
            try(var in=new DataInputStream(new BufferedInputStream(raw))){
                if(in.readInt()!=0x4252454c)throw new IOException("Wrong relief format");
                int rows=in.readInt(),cols=in.readInt();double lat=in.readDouble(),lon=in.readDouble(),step=in.readDouble();
                if(rows<2||cols<2||(long)rows*cols>2_000_000||step<=0)throw new IOException("Invalid grid");
                int n=rows*cols;short[] meters=new short[n];for(int i=0;i<n;i++)meters[i]=in.readShort();
                // Flood land components; continental land touching the east/south boundary is excluded.
                int[] labels=new int[n],queue=new int[n];int serial=0;byte[] islands=new byte[n];
                for(int start=0;start<n;start++){
                    if(meters[start]<=0||labels[start]!=0)continue;
                    int first=0,last=0;queue[last++]=start;labels[start]=++serial;double ySum=0,xSum=0;boolean continental=false;
                    while(first<last){
                        int p=queue[first++],y=p/cols,x=p%cols;ySum+=y;xSum+=x;
                        if((y==0||x==cols-1)&&lat+y*step<52.5)continental=true;
                        if(x>0&&meters[p-1]>0&&labels[p-1]==0){labels[p-1]=serial;queue[last++]=p-1;}
                        if(x<cols-1&&meters[p+1]>0&&labels[p+1]==0){labels[p+1]=serial;queue[last++]=p+1;}
                        if(y>0&&meters[p-cols]>0&&labels[p-cols]==0){labels[p-cols]=serial;queue[last++]=p-cols;}
                        if(y<rows-1&&meters[p+cols]>0&&labels[p+cols]==0){labels[p+cols]=serial;queue[last++]=p+cols;}
                    }
                    if(continental)continue;
                    double la=lat+ySum/last*step,lo=lon+xSum/last*step;
                    byte group=(byte)(lo<-5.4&&la<55.65?2:la>=58.55?4:la>55.4&&lo<-5.35?3:la>53.95&&la<54.45&&lo>-4.86&&lo<-4.15?5:1);
                    // Main components are identified by a known inland point, irrespective of centroid.
                    for(int i=0;i<last;i++){int p=queue[i],y=p/cols,x=p%cols;double a=lat+y*step,b=lon+x*step;
                        if(Math.abs(a-52.5)<.018&&Math.abs(b+1.8)<.018){group=1;break;}
                        if(Math.abs(a-53.4)<.018&&Math.abs(b+7.6)<.018){group=2;break;}
                    }
                    for(int i=0;i<last;i++)islands[queue[i]]=group;
                }
                // Connect ocean to the raster boundary, then restore enclosed low-lying inland cells.
                boolean[] sea=new boolean[n];int first=0,last=0;
                for(int i=0;i<n;i++){int r=i/cols,c=i%cols;if((r==0||r==rows-1||c==0||c==cols-1)&&islands[i]==0){sea[i]=true;queue[last++]=i;}}
                while(first<last){int p=queue[first++],r=p/cols,c=p%cols;
                    if(c>0&&!sea[p-1]&&islands[p-1]==0){sea[p-1]=true;queue[last++]=p-1;}
                    if(c<cols-1&&!sea[p+1]&&islands[p+1]==0){sea[p+1]=true;queue[last++]=p+1;}
                    if(r>0&&!sea[p-cols]&&islands[p-cols]==0){sea[p-cols]=true;queue[last++]=p-cols;}
                    if(r<rows-1&&!sea[p+cols]&&islands[p+cols]==0){sea[p+cols]=true;queue[last++]=p+cols;}
                }
                for(int i=0;i<n;i++)if(islands[i]==0&&!sea[i]&&meters[i]<=0){
                    int r=i/cols,c=i%cols;double la=lat+r*step,lo=lon+c*step;
                    islands[i]=(byte)(lo<-5.4&&la<55.65?2:1);
                }
                // Convert signed real altitude to a continuous, compressed Minecraft field.
                // Three smoothing passes damp single-node anomalies; sea/land sign is retained.
                float[] h=new float[n],tmp=new float[n];
                for(int i=0;i<n;i++){
                    double m=meters[i];h[i]=(float)(islands[i]==0?63-Math.min(49,Math.max(.45,-m*.125)):63+Math.min(168,Math.max(.45,m*.144)));
                }
                for(int pass=0;pass<1;pass++){
                    for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
                        int p=r*cols+c;double sum=h[p]*4,w=4;
                        if(c>0){sum+=h[p-1];w++;}if(c<cols-1){sum+=h[p+1];w++;}if(r>0){sum+=h[p-cols];w++;}if(r<rows-1){sum+=h[p+cols];w++;}
                        float v=(float)(sum/w);tmp[p]=islands[p]==0?Math.min(62.65f,v):Math.max(63.35f,v);
                    }float[] swap=h;h=tmp;tmp=swap;
                }
                // A deterministic bidirectional slope limiter. Unlike clipping individual columns,
                // this limits neighbouring grid nodes continuously and cannot form isolated towers.
                float dx=(float)(BLOCKS_LON*step*.93),dz=(float)(BLOCKS_LAT*step*.93);
                for(int pass=0;pass<3;pass++){
                    for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){int p=r*cols+c;if(c>0)h[p]=Math.min(h[p],h[p-1]+dx);if(r>0)h[p]=Math.min(h[p],h[p-cols]+dz);}
                    for(int r=rows-1;r>=0;r--)for(int c=cols-1;c>=0;c--){int p=r*cols+c;if(c<cols-1)h[p]=Math.min(h[p],h[p+1]+dx);if(r<rows-1)h[p]=Math.min(h[p],h[p+cols]+dz);}
                }
                // Land nodes beside a deep coast cannot be pulled below sea level.
                // Raise offshore nodes in a second pass as needed to keep the coastal slope smooth.
                for(int p=0;p<n;p++)if(islands[p]!=0)h[p]=Math.max(63.35f,h[p]);
                for(int pass=0;pass<3;pass++){
                    for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){int p=r*cols+c;if(c>0)h[p]=Math.max(h[p],h[p-1]-dx);if(r>0)h[p]=Math.max(h[p],h[p-cols]-dz);}
                    for(int r=rows-1;r>=0;r--)for(int c=cols-1;c>=0;c--){int p=r*cols+c;if(c<cols-1)h[p]=Math.max(h[p],h[p+1]-dx);if(r<rows-1)h[p]=Math.max(h[p],h[p+cols]-dz);}
                }
                return new Grid(rows,cols,lat,lon,step,meters,islands,h);
            }
        }catch(IOException e){throw new IllegalStateException("Cannot read terrain relief",e);}
    }
    public static boolean available(){return GRID!=null;}
    private static double row(double z){return (latitude(z)-GRID.lat)/GRID.step;}
    private static double col(double x){return (longitude(x)-GRID.lon)/GRID.step;}
    private static double interpolate(float[] a,double y,double x){
        var g=GRID;if(x<0||y<0||x>g.cols-1||y>g.rows-1)return 26;
        int i=Math.min(g.rows-2,(int)y),j=Math.min(g.cols-2,(int)x);double u=x-j,v=y-i;int p=i*g.cols+j;
        return (1-v)*((1-u)*a[p]+u*a[p+1])+v*((1-u)*a[p+g.cols]+u*a[p+g.cols+1]);
    }
    public static double height(double x,double z){
        // Smooth transition at the edges of our DEM extent back into deep ocean.
        double y=row(z),xx=col(x);var g=GRID;
        double cy=Math.max(0,Math.min(g.rows-1,y)),cx=Math.max(0,Math.min(g.cols-1,xx));
        double h=interpolate(g.heights,cy,cx);double outside=Math.hypot((y-cy)*BLOCKS_LAT*g.step,(xx-cx)*BLOCKS_LON*g.step);
        if(outside>0){double t=Math.min(1,outside/700);return Math.min(62.8,24+(h-24)*(1-t*t*(3-2*t)));}
        return h;
    }
    public static String land(double x,double z){
        double y=row(z),xx=col(x);var g=GRID;if(y<0||xx<0||y>g.rows-1||xx>g.cols-1||interpolate(g.heights,y,xx)<=63)return null;
        int i=Math.min(g.rows-2,(int)y),j=Math.min(g.cols-2,(int)xx),p=i*g.cols+j;int id=0;double largest=-1,u=xx-j,v=y-i;
        int k=g.islands[p];double w=(1-u)*(1-v);if(k!=0&&w>largest){id=k;largest=w;}
        k=g.islands[p+1];w=u*(1-v);if(k!=0&&w>largest){id=k;largest=w;}
        k=g.islands[p+g.cols];w=(1-u)*v;if(k!=0&&w>largest){id=k;largest=w;}
        k=g.islands[p+g.cols+1];w=u*v;if(k!=0&&w>largest){id=k;}
        return NAMES[id];
    }
    public static double meters(double lat,double lon){
        var g=GRID;double y=(lat-g.lat)/g.step,x=(lon-g.lon)/g.step;if(x<0||y<0||x>g.cols-1||y>g.rows-1)return Double.NaN;
        int i=Math.min(g.rows-2,(int)y),j=Math.min(g.cols-2,(int)x);double u=x-j,v=y-i;int p=i*g.cols+j;
        return (1-v)*((1-u)*g.meters[p]+u*g.meters[p+1])+v*((1-u)*g.meters[p+g.cols]+u*g.meters[p+g.cols+1]);
    }
}
