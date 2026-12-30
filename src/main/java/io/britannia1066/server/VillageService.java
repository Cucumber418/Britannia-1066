package io.britannia1066.server;

import io.britannia1066.core.*;
import io.britannia1066.core.VillageEconomy.Site;
import io.papermc.paper.event.player.PlayerTradeEvent;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** Loaded village blocks are inspected incrementally. Unloaded villages continue using their last known infrastructure. */
final class VillageService implements Listener {
    private final BritanniaPlugin plugin;private final Geography g;private final Realm realm;private final MedievalUI ui;
    private final NamespacedKey boardKey,lightsKey,boardLightKey;
    private final Map<String,List<Location>> homeBeds=new HashMap<>();
    List<Location> beds(String id){return homeBeds.getOrDefault(id,List.of());}
    private int next;private Scan scan;private int cooldown;
    static final int R=VillageEconomy.RADIUS;
    VillageService(BritanniaPlugin plugin,Geography g,Realm realm,MedievalUI ui){
        this.plugin=plugin;this.g=g;this.realm=realm;this.ui=ui;
        boardKey=new NamespacedKey(plugin,"village_board");lightsKey=new NamespacedKey(plugin,"settlement_lights_v1");boardLightKey=new NamespacedKey(plugin,"board_lights_v1");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::tick,20,1);
        Bukkit.getScheduler().runTaskTimer(plugin,this::refreshLoaded,40,200);
        Bukkit.getScheduler().runTask(plugin,()->{World w=world();if(w!=null)for(Chunk chunk:w.getLoadedChunks())lightRoads(chunk);});
    }
    private World world(){return Bukkit.getWorld(plugin.getConfig().getString("world","britannia_castles"));}
    private Site at(Location l){return l.getWorld()==world()?realm.villages().at(l.getBlockX(),l.getBlockZ()):null;}
    private boolean loaded(World w,Site c){for(int cx=Math.floorDiv(c.x()-R,16);cx<=Math.floorDiv(c.x()+R,16);cx++)for(int cz=Math.floorDiv(c.z()-R,16);cz<=Math.floorDiv(c.z()+R,16);cz++)if(!w.isChunkLoaded(cx,cz))return false;return true;}
    private void tick(){
        World w=world();if(w==null)return;
        if(scan!=null){
            if(!loaded(w,scan.county)){scan=null;return;}
            if(scan.step(160)){
                realm.villages().infrastructure(scan.county.id(),scan.rooms.size(),scan.beds,scan.plots);
                homeBeds.put(scan.county.id(),List.copyOf(scan.validBeds));
                updateBoard(w,scan.county);scan=null;cooldown=40;
            }return;
        }
        if(cooldown-->0)return;
        for(int i=0;i<realm.villages().sites().size();i++){
            Site c=realm.villages().sites().get(Math.floorMod(next++,realm.villages().sites().size()));
            if(loaded(w,c)){scan=new Scan(w,c);return;}
        }cooldown=100;
    }
    boolean validBed(Site s,Block foot){if(!(foot.getBlockData() instanceof Bed bed))return false;return new Scan(foot.getWorld(),s).room(foot.getRelative(bed.getFacing()))!=null;}
    private static boolean crop(Material m){return m==Material.WHEAT||m==Material.CARROTS||m==Material.POTATOES||m==Material.BEETROOTS||m==Material.PUMPKIN_STEM||m==Material.ATTACHED_PUMPKIN_STEM||m==Material.MELON_STEM||m==Material.ATTACHED_MELON_STEM||m==Material.SUGAR_CANE||m==Material.SWEET_BERRY_BUSH;}
    private static boolean door(Material m){return m.name().endsWith("_DOOR");}
    private static boolean walkable(Block b){return b.isPassable()||Tag.BEDS.isTagged(b.getType());}
    private record Pos(int x,int y,int z){}
    private final class Scan{
        final World w;final Site county;int index,beds,plots;final Set<Pos> rooms=new HashSet<>();final List<Location> validBeds=new ArrayList<>();
        Scan(World w,Site c){this.w=w;county=c;}
        boolean step(int budget){
            int span=R*2+1;
            for(int i=0;i<budget&&index<span*span;i++,index++){
                int x=county.x()-R+index%span,z=county.z()-R+index/span;
                int top=Math.min(w.getMaxHeight()-1,w.getHighestBlockYAt(x,z)+2);
                int bottom=Math.max(w.getMinHeight()+1,top-23);
                for(int y=top;y>=bottom;y--){
                    Block b=w.getBlockAt(x,y,z);
                    if(crop(b.getType())&&(b.getRelative(BlockFace.DOWN).getType()==Material.FARMLAND||b.getType()==Material.SUGAR_CANE&&b.getRelative(BlockFace.DOWN).getType()!=Material.SUGAR_CANE||b.getType()==Material.SWEET_BERRY_BUSH))plots++;
                    if(b.getBlockData() instanceof Bed bed&&bed.getPart()==Bed.Part.HEAD){
                        Pos room=room(b);if(room!=null){rooms.add(room);beds++;validBeds.add(b.getLocation());}
                    }
                }
            }return index>=span*span;
        }
        Pos room(Block start){
            int y=start.getY();Set<Pos> visited=new HashSet<>();ArrayDeque<Pos> q=new ArrayDeque<>();
            Pos origin=new Pos(start.getX(),y,start.getZ());q.add(origin);visited.add(origin);boolean entrance=false;
            Pos min=origin;
            while(!q.isEmpty()){
                Pos p=q.remove();if(visited.size()>90||Math.abs(p.x-county.x())>R||Math.abs(p.z-county.z())>R)return null;
                Block b=w.getBlockAt(p.x,p.y,p.z);
                if(!b.getRelative(BlockFace.DOWN).getType().isSolid()||!walkable(b)||!walkable(b.getRelative(BlockFace.UP)))return null;
                boolean roof=false;for(int yy=2;yy<=6;yy++)if(b.getRelative(0,yy,0).getType().isSolid()){roof=true;break;}
                if(!roof)return null;
                if(p.x<min.x||p.x==min.x&&p.z<min.z)min=p;
                for(BlockFace f:new BlockFace[]{BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST}){
                    int nx=p.x+f.getModX(),nz=p.z+f.getModZ();
                    if(!w.isChunkLoaded(Math.floorDiv(nx,16),Math.floorDiv(nz,16)))return null;
                    Block n=w.getBlockAt(nx,y,nz);
                    if(door(n.getType())||door(n.getRelative(BlockFace.UP).getType())){entrance=true;continue;}
                    if(walkable(n)&&walkable(n.getRelative(BlockFace.UP))){
                        Pos np=new Pos(nx,y,nz);if(visited.add(np))q.add(np);
                    }else if(!n.getType().isSolid()&&!n.getRelative(BlockFace.UP).getType().isSolid())return null;
                }
            }return entrance&&visited.size()>=4?min:null;
        }
    }
    private boolean centerLoaded(World w,Site c){return w.isChunkLoaded(Math.floorDiv(c.x(),16),Math.floorDiv(c.z(),16));}
    void refreshLoaded(){World w=world();if(w==null)return;for(Site c:realm.villages().sites())if(centerLoaded(w,c)){updateBoard(w,c);}}
    // One-time migration for existing generated village roads. Never replace a non-air block.
    private void lightRoads(Chunk chunk){
        if(chunk.getPersistentDataContainer().has(lightsKey,PersistentDataType.BYTE))return;
        int minX=chunk.getX()*16,minZ=chunk.getZ()*16;
        for(var site:g.settlements()){
            if(Math.abs(site.x()-(minX+8))>49||Math.abs(site.z()-(minZ+8))>49)continue;
            for(int x=minX;x<minX+16;x++)for(int z=minZ;z<minZ+16;z++)if(g.layout(site.id()).light(x,z)){
                int y=g.elevation(x,z);Block ground=chunk.getWorld().getBlockAt(x,y,z);
                Block foot=ground.getRelative(BlockFace.UP);
                if(ground.getType()==Material.DIRT_PATH&&foot.getType().isAir()&&foot.getRelative(BlockFace.UP).getType().isAir())foot.setType(Material.TORCH,false);
            }
        }
        chunk.getPersistentDataContainer().set(lightsKey,PersistentDataType.BYTE,(byte)1);
    }
    @EventHandler public void load(ChunkLoadEvent e){
        if(e.getWorld()!=world())return;
        Chunk chunk=e.getChunk();Bukkit.getScheduler().runTask(plugin,()->{if(chunk.isLoaded())lightRoads(chunk);});
        for(Site c:realm.villages().sites())if(Math.floorDiv(c.x(),16)==e.getChunk().getX()&&Math.floorDiv(c.z(),16)==e.getChunk().getZ()){
            Bukkit.getScheduler().runTask(plugin,()->{if(centerLoaded(e.getWorld(),c)){updateBoard(e.getWorld(),c);}});break;
        }
    }
    private void updateBoard(World w,Site c){
        // Keep the board close to the court without loading surrounding chunks or overwriting player blocks.
        int cx=Math.floorDiv(c.x(),16),cz=Math.floorDiv(c.z(),16);
        int x=Math.max(cx*16+1,Math.min(cx*16+14,c.x()+4)),z=Math.max(cz*16+1,Math.min(cz*16+14,c.z()+3));
        if(!w.isChunkLoaded(cx,cz))return;
        int y=c.generated()?g.elevation(x,z)+1:w.getHighestBlockYAt(x,z)+1;
        Block b=w.getBlockAt(x,y,z);
        for(int yy=Math.max(w.getMinHeight(),y-3);yy<=Math.min(w.getMaxHeight()-1,y+1);yy++)if(w.getBlockAt(x,yy,z).getState() instanceof Sign s&&c.id().equals(s.getPersistentDataContainer().get(boardKey,PersistentDataType.STRING))){writeBoard(s,c);return;}
        if(!b.getType().isAir()||!b.getRelative(BlockFace.DOWN).getType().isSolid())return;
        b.setType(Material.OAK_SIGN,false);
        if(b.getState() instanceof Sign s){s.getPersistentDataContainer().set(boardKey,PersistentDataType.STRING,c.id());writeBoard(s,c);}
    }
    private void writeBoard(Sign sign,Site c){
        var v=realm.villages().village(c.id());
        sign.setLine(0,"§6"+realm.villages().name(c.id()));sign.setLine(1,"Lv."+realm.villages().centerLevel(c.id())+" 人口 "+v.population()+"/"+v.capacity());
        sign.setLine(2,"粮食 "+v.food()+" · "+v.evaluation());sign.setLine(3,"§2右键查看详情");
        if(!sign.getPersistentDataContainer().has(boardLightKey,PersistentDataType.BYTE)){
            Block signBlock=sign.getBlock();
            for(BlockFace f:List.of(BlockFace.EAST,BlockFace.WEST)){
                Block b=signBlock.getRelative(f);
                if(b.getChunk().isLoaded()&&b.getType().isAir()&&b.getRelative(BlockFace.DOWN).getType().isSolid())b.setType(Material.TORCH,false);
            }
            sign.getPersistentDataContainer().set(boardLightKey,PersistentDataType.BYTE,(byte)1);
        }
        sign.setWaxed(true);sign.update(true,false);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void board(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||e.getAction()!=Action.RIGHT_CLICK_BLOCK||e.getClickedBlock()==null)return;
        if(e.getClickedBlock().getState() instanceof Sign sign){String id=sign.getPersistentDataContainer().get(boardKey,PersistentDataType.STRING);
            if(id!=null&&realm.villages().site(id)!=null){e.setCancelled(true);ui.plan(e.getPlayer(),id);}}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void protectBoard(BlockBreakEvent e){
        if(e.getBlock().getState() instanceof Sign s&&s.getPersistentDataContainer().has(boardKey,PersistentDataType.STRING)){e.setCancelled(true);e.getPlayer().sendMessage("§6村庄公告栏不可破坏。");}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void harvest(BlockDropItemEvent e){
        if(e.getPlayer().getGameMode()!=GameMode.SURVIVAL||!crop(e.getBlockState().getType())||!(e.getBlockState().getBlockData() instanceof Ageable a)||a.getAge()!=a.getMaximumAge())return;
        Site c=at(e.getBlock().getLocation());if(c==null)return;
        int units=e.getItems().stream().mapToInt(i->{Material m=i.getItemStack().getType();return m==Material.WHEAT||m==Material.CARROT||m==Material.POTATO||m==Material.BEETROOT?i.getItemStack().getAmount():0;}).sum();
        if(units>0)realm.villages().activity(c.id(),true,units,units*2);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void trade(PlayerTradeEvent e){
        if(e.getPlayer().getGameMode()!=GameMode.SURVIVAL)return;Site c=at(e.getVillager().getLocation());if(c==null)return;
        int value=e.getTrade().getIngredients().stream().mapToInt(i->i.getAmount()*(i.getType()==Material.EMERALD?10:1)).sum();
        realm.villages().activity(c.id(),false,1,Math.max(1,value));
    }
}
