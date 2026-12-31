package io.britannia1066.core;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Persistent, transparent 1 pixel/block tiles. Only the render worker mutates this store. */
public final class SatelliteTiles {
    public static final int TILE=128, OVERVIEW=1536, CHUNK=16;
    public record Cell(int x,int z){}
    public static boolean inBounds(int tx,int tz){
        return (long)tx*TILE<AtlasExport.X0+AtlasExport.SPAN&&(long)(tx+1)*TILE>AtlasExport.X0
            &&(long)tz*TILE<AtlasExport.Z0+AtlasExport.SPAN&&(long)(tz+1)*TILE>AtlasExport.Z0;
    }
    public static Cell tile(int cx,int cz){return new Cell(Math.floorDiv(cx,TILE/CHUNK),Math.floorDiv(cz,TILE/CHUNK));}
    public static int offset(int c){return Math.floorMod(c,TILE/CHUNK)*CHUNK;}
    private final Path dir;
    private final Map<Cell,Long> revisions=new LinkedHashMap<>();
    private final Map<Cell,BufferedImage> cache=new LinkedHashMap<>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Cell,BufferedImage> e){return size()>64;}
    };
    private final BufferedImage overview=new BufferedImage(OVERVIEW,OVERVIEW,BufferedImage.TYPE_INT_ARGB);
    private long clock=System.currentTimeMillis(),overviewRevision,lastOverview;
    private boolean overviewDirty;
    private volatile byte[] manifest="{\"tileSize\":128,\"overview\":0,\"tiles\":[]}".getBytes(StandardCharsets.UTF_8);
    public SatelliteTiles(Path dir)throws IOException{
        this.dir=dir;Files.createDirectories(dir);
        try(DirectoryStream<Path> files=Files.newDirectoryStream(dir,"*.png")){
            for(Path file:files){
                String name=file.getFileName().toString();
                if(!name.matches("-?\\d+_-?\\d+\\.png"))continue;
                String[] parts=name.substring(0,name.length()-4).split("_");
                try{
                    Cell key=new Cell(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]));
                    if(!inBounds(key.x,key.z))continue;
                    BufferedImage img=read(key);
                    if(img==null)continue;
                    revisions.put(key,Math.max(1,Files.getLastModifiedTime(file).toMillis()));
                    paintOverview(key,img);
                }catch(NumberFormatException ignored){}
            }
        }
        flushOverview(true);publish();
    }
    public Path path(Cell c){return dir.resolve(c.x+"_"+c.z+".png");}
    public Path overviewPath(){return dir.resolve("overview.png");}
    public byte[] manifest(){return manifest;}
    private BufferedImage read(Cell key){
        try{BufferedImage image=ImageIO.read(path(key).toFile());return image!=null&&image.getWidth()==TILE&&image.getHeight()==TILE?image:null;}
        catch(IOException e){return null;}
    }
    private BufferedImage load(Cell key){
        return cache.computeIfAbsent(key,k->{BufferedImage img=read(k);return img==null?new BufferedImage(TILE,TILE,BufferedImage.TYPE_INT_ARGB):img;});
    }
    /** Inputs are immutable 256-pixel chunk rasters, x changes fastest. */
    public void update(Map<Cell,int[]> chunks)throws IOException{
        Map<Cell,BufferedImage> changed=new LinkedHashMap<>();
        for(var entry:chunks.entrySet()){
            Cell c=entry.getKey();int[] rgb=entry.getValue();
            if(rgb.length!=CHUNK*CHUNK)throw new IllegalArgumentException("Chunk raster size");
            Cell key=tile(c.x,c.z);if(!inBounds(key.x,key.z))continue;
            BufferedImage image=load(key);int x=offset(c.x),z=offset(c.z);
            if(Arrays.equals(rgb,image.getRGB(x,z,CHUNK,CHUNK,null,0,CHUNK)))continue;
            image.setRGB(x,z,CHUNK,CHUNK,rgb,0,CHUNK);changed.put(key,image);
        }
        for(var entry:changed.entrySet()){
            Cell key=entry.getKey();BufferedImage img=entry.getValue();
            try{write(path(key),img);}catch(IOException e){for(Cell pending:changed.keySet())cache.remove(pending);publish();throw e;}
            revisions.put(key,nextRevision());paintOverview(key,img);
        }
        flushOverview(false);publish();
    }
    private long nextRevision(){return clock=Math.max(clock+1,System.currentTimeMillis());}
    private static void write(Path path,BufferedImage image)throws IOException{
        Path temp=Files.createTempFile(path.getParent(),"render-",".tmp");
        try{
            if(!ImageIO.write(image,"png",temp.toFile()))throw new IOException("PNG writer unavailable");
            try{Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
    private static int mapX(int x){return (int)Math.round((x-AtlasExport.X0)*(double)OVERVIEW/AtlasExport.SPAN);}
    private static int mapZ(int z){return (int)Math.round((z-AtlasExport.Z0)*(double)OVERVIEW/AtlasExport.SPAN);}
    private void paintOverview(Cell c,BufferedImage image){
        Graphics2D graphics=overview.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        graphics.drawImage(image,mapX(c.x*TILE),mapZ(c.z*TILE),mapX((c.x+1)*TILE),mapZ((c.z+1)*TILE),0,0,TILE,TILE,null);
        graphics.dispose();overviewDirty=true;
    }
    private void flushOverview(boolean force)throws IOException{
        long now=System.currentTimeMillis();
        if(overviewDirty&&(force||now-lastOverview>=5000)){
            write(overviewPath(),overview);overviewRevision=nextRevision();lastOverview=now;overviewDirty=false;
        }
    }
    private void publish(){
        StringBuilder b=new StringBuilder("{\"tileSize\":"+TILE+",\"overview\":"+overviewRevision+",\"tiles\":[");
        boolean comma=false;
        for(var e:revisions.entrySet()){
            if(comma)b.append(',');comma=true;b.append('[').append(e.getKey().x).append(',').append(e.getKey().z).append(',').append(e.getValue()).append(']');
        }
        manifest=b.append("]}").toString().getBytes(StandardCharsets.UTF_8);
    }
    /** Material colors, independent of client resource packs; surface height adds subtle relief. */
    public static int[] raster(String[] materials,int[] heights){
        if(materials.length!=256||heights.length!=256)throw new IllegalArgumentException("Chunk columns");
        int[] result=new int[256];
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int i=z*16+x;String m=materials[i];int color=color(m);
            int left=heights[z*16+Math.max(0,x-1)],up=heights[Math.max(0,z-1)*16+x];
            int delta=left+up-heights[i]*2;
            double shade=m.equals("WATER")?1:Math.max(.68,Math.min(1.22,1+delta*.045));
            int r=(int)((color>>16&255)*shade),g=(int)((color>>8&255)*shade),b=(int)((color&255)*shade);
            result[i]=0xff000000|Math.min(255,r)<<16|Math.min(255,g)<<8|Math.min(255,b);
        }
        return result;
    }
    public static int color(String m){
        if(m.equals("WATER")||m.equals("BUBBLE_COLUMN")||m.contains("SEAGRASS")||m.contains("KELP"))return 0x386e8b;
        if(m.equals("LAVA"))return 0xe57b30;
        if(m.contains("ICE"))return 0x91b9c8;
        if(m.contains("SNOW"))return 0xe2e6db;
        if(m.contains("LEAVES"))return m.contains("SPRUCE")?0x3b5b3d:m.contains("BIRCH")?0x65904d:0x4e7944;
        if(m.equals("GRASS_BLOCK")||m.contains("GRASS")||m.contains("FERN")||m.equals("MOSS_BLOCK"))return 0x7e9a58;
        if(m.contains("WHEAT")||m.contains("CARROTS")||m.contains("POTATOES")||m.contains("BEETROOTS")||m.contains("HAY")||m.contains("PUMPKIN")||m.contains("MELON"))return 0xb5aa53;
        if(m.equals("FARMLAND")||m.contains("DIRT")||m.contains("MUD")||m.contains("ROOTED"))return 0x85694b;
        if(m.contains("SAND")&&!m.contains("STONE"))return 0xcabc86;
        if(m.contains("SANDSTONE"))return 0xc6ac79;
        if(m.contains("BRICK")&&!m.contains("STONE")&&!m.contains("DEEPSLATE")||m.contains("TERRACOTTA"))return 0xad7256;
        if(m.contains("DEEPSLATE")||m.contains("BLACKSTONE")||m.contains("BASALT"))return 0x555b5b;
        if(m.contains("STONE")||m.contains("ANDESITE")||m.contains("GRAVEL")||m.contains("COBBLE"))return 0x93948b;
        if(m.contains("CALCITE")||m.contains("DIORITE")||m.contains("QUARTZ")||m.contains("WHITE_"))return 0xc8c6b6;
        if(m.contains("LOG")||m.contains("WOOD")||m.contains("PLANKS")||m.contains("STAIRS")||m.contains("SLAB")||m.contains("FENCE")||m.contains("CHEST")||m.contains("TRAPDOOR")){
            if(m.contains("DARK_OAK")||m.contains("SPRUCE"))return 0x79583b;
            if(m.contains("BIRCH"))return 0xc3ad75;
            return 0xa58a56;
        }
        if(m.contains("GLASS"))return 0x9bb8ad;
        if(m.contains("WOOL")||m.contains("CONCRETE"))return 0xaf9d83;
        if(m.equals("AIR")||m.equals("CAVE_AIR")||m.equals("VOID_AIR"))return 0x263b43;
        return 0x9d9986;
    }
}
