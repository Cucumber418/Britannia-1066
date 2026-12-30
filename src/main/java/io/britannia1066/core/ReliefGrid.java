package io.britannia1066.core;

import java.io.*;

/** NOAA ETOPO1 elevations, sampled on the original schematic island coordinates. */
public final class ReliefGrid {
    private static final Grid GRID=load();
    private record Grid(int rows,int cols,double lat,double lon,double step,short[] heights){}
    private static Grid load(){
        try(var raw=ReliefGrid.class.getResourceAsStream("/relief.bin")){
            if(raw==null)return null;
            try(var in=new DataInputStream(new BufferedInputStream(raw))){
                if(in.readInt()!=0x4252454c)throw new IOException("Wrong relief format");
                int rows=in.readInt(),cols=in.readInt();double lat=in.readDouble(),lon=in.readDouble(),step=in.readDouble();
                if(rows<2||cols<2||(long)rows*cols>2_000_000||step<=0)throw new IOException("Invalid grid");
                short[] heights=new short[rows*cols];for(int i=0;i<heights.length;i++)heights[i]=in.readShort();
                return new Grid(rows,cols,lat,lon,step,heights);
            }
        }catch(IOException e){throw new IllegalStateException("Cannot read terrain relief",e);}
    }
    public static boolean available(){return GRID!=null;}
    public static double meters(double lat,double lon){
        if(GRID==null)return Double.NaN;
        Grid g=GRID;double y=(lat-g.lat)/g.step,x=(lon-g.lon)/g.step;
        if(x<0||y<0||x>g.cols-1||y>g.rows-1)return Double.NaN;
        int i=Math.min(g.rows-2,(int)y),j=Math.min(g.cols-2,(int)x);double u=x-j,v=y-i;
        return (1-v)*((1-u)*g.heights[i*g.cols+j]+u*g.heights[i*g.cols+j+1])+v*((1-u)*g.heights[(i+1)*g.cols+j]+u*g.heights[(i+1)*g.cols+j+1]);
    }
}
