package io.britannia1066.server;

import io.britannia1066.core.SatelliteTiles;
import io.britannia1066.core.SatelliteTiles.Cell;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.world.ChunkLoadEvent;

/** Main thread takes a bounded number of synchronous snapshots; all pixel rendering and disk IO is off-thread.
 *  Never loads or generates an absent chunk. Cached tiles survive restarts, isolated by world UUID. */
final class SatelliteService implements Listener,AutoCloseable {
    private record Frame(Cell chunk,ChunkSnapshot snapshot,int min,int max){}
    private final BritanniaPlugin plugin;
    private final String worldName;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Britannia-satellite-render");t.setDaemon(true);return t;});
    private final AtomicBoolean busy=new AtomicBoolean();
    private final LinkedHashSet<Cell> urgent=new LinkedHashSet<>();
    private final ArrayDeque<Cell> rotation=new ArrayDeque<>();
    private volatile SatelliteTiles store;
    private volatile boolean closed;
    private long nextRetry;
    private final int budget;
    SatelliteService(BritanniaPlugin p){
        plugin=p;worldName=p.getConfig().getString("world","britannia_castles");
        budget=Math.max(1,Math.min(12,p.getConfig().getInt("atlas-chunks-per-pass",6)));
        p.getServer().getPluginManager().registerEvents(this,p);
        Bukkit.getScheduler().runTaskTimer(p,this::tick,20,10);
    }
    private boolean matches(World w){return w!=null&&w.getName().equals(worldName);}
    private void queue(Chunk c){
        if(!matches(c.getWorld()))return;
        Cell cell=new Cell(c.getX(),c.getZ()),tile=SatelliteTiles.tile(cell.x(),cell.z());
        if(!SatelliteTiles.inBounds(tile.x(),tile.z()))return;
        if(urgent.size()<4096)urgent.add(cell);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void load(ChunkLoadEvent event){queue(event.getChunk());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent event){queue(event.getBlockPlaced().getChunk());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void breakBlock(BlockBreakEvent event){queue(event.getBlock().getChunk());}
    private void tick(){
        if(closed||busy.get())return;
        World w=Bukkit.getWorld(worldName);if(w==null)return;
        if(store==null){
            if(System.currentTimeMillis()<nextRetry)return;
            Path directory=plugin.getDataFolder().toPath().resolve("satellite").resolve(w.getUID().toString());
            busy.set(true);worker.execute(()->{try{store=new SatelliteTiles(directory);}catch(IOException e){plugin.getLogger().warning("Satellite cache: "+e.getMessage());nextRetry=System.currentTimeMillis()+30000;}finally{busy.set(false);}});
            return;
        }
        if(rotation.isEmpty())for(Chunk c:w.getLoadedChunks()){
            Cell key=new Cell(c.getX(),c.getZ()),tile=SatelliteTiles.tile(key.x(),key.z());
            if(SatelliteTiles.inBounds(tile.x(),tile.z()))rotation.offer(key);
        }
        List<Frame> frames=new ArrayList<>();Set<Cell> chosen=new HashSet<>();
        // Reserve part of every pass for recurring scans (including AI changes without Bukkit block events).
        int urgentLimit=Math.max(1,budget/2),attempts=0;
        while(frames.size()<budget&&attempts++<budget*4){
            Cell key=null;
            if(frames.size()<urgentLimit&&!urgent.isEmpty()){
                Iterator<Cell> it=urgent.iterator();key=it.next();it.remove();
            }else if(!rotation.isEmpty())key=rotation.poll();
            else if(!urgent.isEmpty()){Iterator<Cell> it=urgent.iterator();key=it.next();it.remove();}
            if(key==null)break;
            if(!chosen.add(key)||!w.isChunkLoaded(key.x(),key.z()))continue;
            Chunk c=w.getChunkAt(key.x(),key.z());
            frames.add(new Frame(key,c.getChunkSnapshot(true,false,false),w.getMinHeight(),w.getMaxHeight()));
        }
        busy.set(true);
        worker.execute(()->{
            try{
                Map<Cell,int[]> pixels=new LinkedHashMap<>();
                for(Frame f:frames)pixels.put(f.chunk(),render(f));
                store.update(pixels);
            }catch(Exception e){plugin.getLogger().warning("Satellite render: "+e.getMessage());}
            finally{busy.set(false);}
        });
    }
    private static int[] render(Frame f){
        String[] materials=new String[256];int[] heights=new int[256];
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int y=Math.min(f.max()-1,Math.max(f.min(),f.snapshot().getHighestBlockYAt(x,z)+1));
            Material m=f.snapshot().getBlockType(x,y,z);
            while(y>f.min()&&m.isAir()){m=f.snapshot().getBlockType(x,--y,z);}
            int i=z*16+x;materials[i]=m.name();heights[i]=y;
        }
        return SatelliteTiles.raster(materials,heights);
    }
    byte[] manifest(){
        SatelliteTiles s=store;
        return s==null?"{\"tileSize\":128,\"overview\":0,\"tiles\":[]}".getBytes(StandardCharsets.UTF_8):s.manifest();
    }
    byte[] image(String path)throws IOException{
        SatelliteTiles s=store;if(s==null)return null;
        Path file;
        if(path.equals("/satellite-overview.png"))file=s.overviewPath();
        else{
            if(!path.matches("/tiles/-?\\d{1,3}_-?\\d{1,3}\\.png"))return null;
            String[] parts=path.substring(7,path.length()-4).split("_");
            int x=Integer.parseInt(parts[0]),z=Integer.parseInt(parts[1]);
            if(!SatelliteTiles.inBounds(x,z))return null;
            file=s.path(new Cell(x,z));
        }
        return Files.isRegularFile(file)?Files.readAllBytes(file):null;
    }
    @Override public void close(){closed=true;worker.shutdown();try{if(!worker.awaitTermination(3,TimeUnit.SECONDS))worker.shutdownNow();}catch(InterruptedException e){Thread.currentThread().interrupt();worker.shutdownNow();}}
}
