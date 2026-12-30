package io.britannia1066.core;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;

/** High-resolution original atlas raster and exact county-id mask, both aligned to Minecraft coordinates. */
public final class AtlasExport {
    public static final int SIZE=3072,SPAN=10000,X0=Atlas.CENTER_X-SPAN/2,Z0=Atlas.CENTER_Z-SPAN/2;
    private static int color(Ecology.Zone zone,int h){
        return switch(zone){
            case OCEAN,DEEP_OCEAN -> rgb(40+Math.max(0,h-38)/2,63+Math.max(0,h-38)/2,88+Math.max(0,h-38)/2);
            case COAST -> 0xcbb68a;case RIVER,LAKE->0x497a90;case PLAINS->0x87a267;case MEADOW->0x9bac77;
            case FOREST->0x537a52;case BIRCH_FOREST->0x68875e;case DARK_FOREST->0x3f6246;case TAIGA->0x526c5d;
            case SWAMP->0x75865a;case ROCKY->0xa39a86;case SNOW->0xd9ded5;
        };
    }
    private static int rgb(int r,int g,int b){return (Math.max(0,Math.min(255,r))<<16)|(Math.max(0,Math.min(255,g))<<8)|Math.max(0,Math.min(255,b));}
    public static void main(String[] args)throws Exception{
        int n=args.length>1?Integer.parseInt(args[1]):SIZE;Path dir=Path.of(args[0]);Files.createDirectories(dir);
        Geography g=new Geography();Map<String,Integer> idx=new HashMap<>();for(int i=0;i<g.counties().size();i++)idx.put(g.counties().get(i).id(),i+1);
        short[] heights=new short[n*n];byte[] zones=new byte[n*n],ids=new byte[n*n];
        IntStream.range(0,n).parallel().forEach(y->{int z=Z0+(int)((y+.5)*SPAN/n);
            for(int x=0;x<n;x++){int wx=X0+(int)((x+.5)*SPAN/n),at=y*n+x,h=g.elevation(wx,z);
                heights[at]=(short)h;zones[at]=(byte)Ecology.zone(g,wx,z,h).ordinal();var c=g.countyAt(wx,z);ids[at]=(byte)(c==null?0:idx.get(c.id()));}
        });
        BufferedImage base=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB),mask=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB);
        Ecology.Zone[] all=Ecology.Zone.values();
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            int p=y*n+x,h=heights[p],id=Byte.toUnsignedInt(ids[p]),left=heights[y*n+Math.max(0,x-1)],right=heights[y*n+Math.min(n-1,x+1)],up=heights[Math.max(0,y-1)*n+x],down=heights[Math.min(n-1,y+1)*n+x];
            Ecology.Zone zone=all[zones[p]];int c=color(zone,h);
            boolean water=zone==Ecology.Zone.OCEAN||zone==Ecology.Zone.DEEP_OCEAN||zone==Ecology.Zone.RIVER||zone==Ecology.Zone.LAKE;
            double shade=water?.96+Math.sin(h*.17)*.025:Math.max(.68,Math.min(1.24,1+(left-right+up-down)*.019));
            if(!water&&h>105&&h%20<=1)shade*=.92;
            if(id!=0&&((x>0&&ids[p-1]==0)||(y>0&&ids[p-n]==0)))shade*=1.28;
            base.setRGB(x,y,rgb((int)(((c>>16)&255)*shade),(int)(((c>>8)&255)*shade),(int)((c&255)*shade)));
            mask.setRGB(x,y,id<<16);
        }
        ImageIO.write(base,"png",dir.resolve("terrain.png").toFile());ImageIO.write(mask,"png",dir.resolve("counties.png").toFile());
        System.out.println("Atlas raster "+n+"×"+n+"; "+g.settlements().size()+" original settlements");
    }
}
