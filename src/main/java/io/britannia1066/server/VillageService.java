package io.britannia1066.server;

import io.britannia1066.core.*;
import io.britannia1066.core.Geography.County;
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
    private final NamespacedKey boardKey,residentKey;
    private int next;private Scan scan;private int cooldown;
    static final int R=VillageEconomy.RADIUS;
    VillageService(BritanniaPlugin plugin,Geography g,Realm realm,MedievalUI ui){
        this.plugin=plugin;this.g=g;this.realm=realm;this.ui=ui;
        boardKey=new NamespacedKey(plugin,"village_board");residentKey=new NamespacedKey(plugin,"village_resident");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::tick,20,1);
        Bukkit.getScheduler().runTaskTimer(plugin,this::refreshLoaded,40,200);
    }
    private World world(){return Bukkit.getWorld(plugin.getConfig().getString("world","britannia"));}
    private County at(Location l){return l.getWorld()==world()?realm.villages().at(l.getBlockX(),l.getBlockZ()):null;}
    private boolean loaded(World w,County c){for(int cx=Math.floorDiv(c.x()-R,16);cx<=Math.floorDiv(c.x()+R,16);cx++)for(int cz=Math.floorDiv(c.z()-R,16);cz<=Math.floorDiv(c.z()+R,16);cz++)if(!w.isChunkLoaded(cx,cz))return false;return true;}
    private void tick(){
        World w=world();if(w==null)return;
        if(scan!=null){
            if(!loaded(w,scan.county)){scan=null;return;}
            if(scan.step(160)){
                realm.villages().infrastructure(scan.county.id(),scan.rooms.size(),scan.beds,scan.plots);
                updateBoard(w,scan.county);scan=null;cooldown=40;
            }return;
        }
        if(cooldown-->0)return;
        for(int i=0;i<g.counties().size();i++){
            County c=g.counties().get(Math.floorMod(next++,g.counties().size()));
            if(loaded(w,c)){scan=new Scan(w,c);return;}
        }cooldown=100;
    }
    private static boolean crop(Material m){return m==Material.WHEAT||m==Material.CARROTS||m==Material.POTATOES||m==Material.BEETROOTS;}
    private static boolean door(Material m){return m.name().endsWith("_DOOR");}
    private static boolean walkable(Block b){return b.isPassable()||Tag.BEDS.isTagged(b.getType());}
    private record Pos(int x,int y,int z){}
    private final class Scan{
        final World w;final County county;int index,beds,plots;final Set<Pos> rooms=new HashSet<>();
        Scan(World w,County c){this.w=w;county=c;}
        boolean step(int budget){
            int span=R*2+1;
            for(int i=0;i<budget&&index<span*span;i++,index++){
                int x=county.x()-R+index%span,z=county.z()-R+index/span;
                int top=Math.min(w.getMaxHeight()-1,w.getHighestBlockYAt(x,z)+2);
                int bottom=Math.max(w.getMinHeight()+1,top-23);
                for(int y=top;y>=bottom;y--){
                    Block b=w.getBlockAt(x,y,z);
                    if(crop(b.getType())&&b.getRelative(BlockFace.DOWN).getType()==Material.FARMLAND)plots++;
                    if(b.getBlockData() instanceof Bed bed&&bed.getPart()==Bed.Part.HEAD){
                        Pos room=room(b);if(room!=null){rooms.add(room);beds++;}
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
    private boolean centerLoaded(World w,County c){return w.isChunkLoaded(Math.floorDiv(c.x(),16),Math.floorDiv(c.z(),16));}
    void refreshLoaded(){World w=world();if(w==null)return;for(County c:g.counties())if(centerLoaded(w,c)){updateBoard(w,c);residents(w,c);}}
    @EventHandler public void load(ChunkLoadEvent e){
        if(e.getWorld()!=world())return;
        for(County c:g.counties())if(Math.floorDiv(c.x(),16)==e.getChunk().getX()&&Math.floorDiv(c.z(),16)==e.getChunk().getZ()){
            Bukkit.getScheduler().runTask(plugin,()->{if(centerLoaded(e.getWorld(),c)){updateBoard(e.getWorld(),c);residents(e.getWorld(),c);}});break;
        }
    }
    private void updateBoard(World w,County c){
        // Keep the board close to the court without loading surrounding chunks or overwriting player blocks.
        int cx=Math.floorDiv(c.x(),16),cz=Math.floorDiv(c.z(),16);
        int x=Math.max(cx*16+1,Math.min(cx*16+14,c.x()+4)),z=Math.max(cz*16+1,Math.min(cz*16+14,c.z()+3));
        if(!w.isChunkLoaded(cx,cz))return;
        int y=g.elevation(x,z)+1;
        Block b=w.getBlockAt(x,y,z);
        if(b.getState() instanceof Sign s&&c.id().equals(s.getPersistentDataContainer().get(boardKey,PersistentDataType.STRING))){writeBoard(s,c);return;}
        if(!b.getType().isAir()||!b.getRelative(BlockFace.DOWN).getType().isSolid())return;
        b.setType(Material.OAK_SIGN,false);
        if(b.getState() instanceof Sign s){s.getPersistentDataContainer().set(boardKey,PersistentDataType.STRING,c.id());writeBoard(s,c);}
    }
    private void writeBoard(Sign sign,County c){
        var v=realm.villages().village(c.id());
        sign.setLine(0,"§6"+VillageEconomy.name(g,c.id()));sign.setLine(1,"人口 "+v.population()+"/"+v.capacity());
        sign.setLine(2,"粮食 "+v.food()+" · "+v.evaluation());sign.setLine(3,"§2右键查看详情");
        sign.setWaxed(true);sign.update(true,false);
    }
    private void residents(World w,County c){
        int cx=Math.floorDiv(c.x(),16),cz=Math.floorDiv(c.z(),16);
        if(!w.isChunkLoaded(cx,cz))return;
        Chunk chunk=w.getChunkAt(cx,cz);
        List<Villager> villagers=new ArrayList<>();
        for(Entity e:chunk.getEntities())if(e instanceof Villager v&&c.id().equals(v.getPersistentDataContainer().get(residentKey,PersistentDataType.STRING)))villagers.add(v);
        int population=realm.villages().village(c.id()).population(),target=Math.min(6,(population+2)/3);
        while(villagers.size()>target)villagers.remove(villagers.size()-1).remove();
        for(int i=villagers.size();i<target;i++){
            int x=Math.max(cx*16+1,Math.min(cx*16+14,c.x()+(i%3)-1)),z=Math.max(cz*16+1,Math.min(cz*16+14,c.z()+4+i/3));
            int y=w.getHighestBlockYAt(x,z)+1;
            // Do not spawn a resident inside a building; choose market-road columns.
            if(!w.getBlockAt(x,y,z).isPassable()||!w.getBlockAt(x,y+1,z).isPassable())continue;
            w.spawn(new Location(w,x+.5,y,z+.5),Villager.class,v->{
                v.setProfession(Villager.Profession.FARMER);v.setVillagerLevel(2);v.setAI(false);v.setInvulnerable(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);
                v.setCustomName("§e"+VillageEconomy.name(g,c.id())+" · 村民");v.setCustomNameVisible(true);
                v.getPersistentDataContainer().set(residentKey,PersistentDataType.STRING,c.id());
                MerchantRecipe sell=new MerchantRecipe(new ItemStack(Material.EMERALD),64);sell.addIngredient(new ItemStack(Material.WHEAT,12));
                MerchantRecipe buy=new MerchantRecipe(new ItemStack(Material.BREAD,3),64);buy.addIngredient(new ItemStack(Material.EMERALD));
                v.setRecipes(List.of(sell,buy));
            });
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void board(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||e.getAction()!=Action.RIGHT_CLICK_BLOCK||e.getClickedBlock()==null)return;
        if(e.getClickedBlock().getState() instanceof Sign sign){String id=sign.getPersistentDataContainer().get(boardKey,PersistentDataType.STRING);
            if(id!=null&&g.county(id)!=null){e.setCancelled(true);ui.village(e.getPlayer(),id);}}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void protectBoard(BlockBreakEvent e){
        if(e.getBlock().getState() instanceof Sign s&&s.getPersistentDataContainer().has(boardKey,PersistentDataType.STRING)){e.setCancelled(true);e.getPlayer().sendMessage("§6村庄公告栏不可破坏。");}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void harvest(BlockDropItemEvent e){
        if(e.getPlayer().getGameMode()!=GameMode.SURVIVAL||!crop(e.getBlockState().getType())||!(e.getBlockState().getBlockData() instanceof Ageable a)||a.getAge()!=a.getMaximumAge())return;
        County c=at(e.getBlock().getLocation());if(c==null)return;
        int units=e.getItems().stream().mapToInt(i->{Material m=i.getItemStack().getType();return m==Material.WHEAT||m==Material.CARROT||m==Material.POTATO||m==Material.BEETROOT?i.getItemStack().getAmount():0;}).sum();
        if(units>0)realm.villages().activity(c.id(),true,units,units*2);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void trade(PlayerTradeEvent e){
        if(e.getPlayer().getGameMode()!=GameMode.SURVIVAL)return;County c=at(e.getVillager().getLocation());if(c==null)return;
        int value=e.getTrade().getIngredients().stream().mapToInt(i->i.getAmount()*(i.getType()==Material.EMERALD?10:1)).sum();
        realm.villages().activity(c.id(),false,1,Math.max(1,value));
    }
}
