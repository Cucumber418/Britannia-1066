package io.britannia1066.server;

import io.britannia1066.core.*;
import io.britannia1066.core.Residents.*;
import io.britannia1066.core.VillageEconomy.Site;
import io.papermc.paper.event.entity.EntityMoveEvent;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.*;
import org.bukkit.block.data.type.*;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.Ageable;
import java.util.Comparator;
import org.bukkit.block.Barrel;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import java.util.*;

/** Residents keep their vanilla brains and navigation; their role-specific target, work and rest schedules are managed here. */
final class ResidentService implements Listener {
    private final BritanniaPlugin plugin;private final Geography geography;private final Realm realm;private final VillageService villages;private final MedievalUI ui;
    private final NamespacedKey residentKey,slotKey,jobKey,tradeDayKey,warehouseKey;
    private final Map<UUID,Agent> agents=new HashMap<>();
    private static final int R=VillageEconomy.RADIUS;
    private static class Agent {Location target;String phase="";boolean resting;long step;Job job;}
    ResidentService(BritanniaPlugin plugin,Geography geography,Realm realm,VillageService villages,MedievalUI ui){
        this.plugin=plugin;this.geography=geography;this.realm=realm;this.villages=villages;this.ui=ui;
        residentKey=new NamespacedKey(plugin,"village_resident");slotKey=new NamespacedKey(plugin,"resident_slot");
        jobKey=new NamespacedKey(plugin,"resident_job");tradeDayKey=new NamespacedKey(plugin,"trade_day");warehouseKey=new NamespacedKey(plugin,"village_warehouse");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::sync,60,200);
        Bukkit.getScheduler().runTaskTimer(plugin,this::act,80,30);
    }
    private World world(){return Bukkit.getWorld(plugin.getConfig().getString("world","britannia_organic"));}
    private String village(Entity e){return e.getPersistentDataContainer().get(residentKey,PersistentDataType.STRING);}
    private boolean loaded(World w,Site s){for(int x=Math.floorDiv(s.x()-R,16);x<=Math.floorDiv(s.x()+R,16);x++)for(int z=Math.floorDiv(s.z()-R,16);z<=Math.floorDiv(s.z()+R,16);z++)if(!w.isChunkLoaded(x,z))return false;return true;}
    private Person person(Villager v){
        String id=village(v);Integer slot=v.getPersistentDataContainer().get(slotKey,PersistentDataType.INTEGER);
        var data=id==null?null:realm.villages().village(id);
        return data==null||slot==null?null:realm.villages().residents().person(id,slot,data.population());
    }
    private List<Villager> entities(World w,Site s){
        if(!loaded(w,s))return List.of();
        BoundingBox b=new BoundingBox(s.x()-R,w.getMinHeight(),s.z()-R,s.x()+R+1,w.getMaxHeight(),s.z()+R+1);
        return w.getNearbyEntities(b,e->e instanceof Villager&&s.id().equals(village(e))).stream().map(e->(Villager)e).toList();
    }
    void sync(){
        World w=world();if(w==null)return;
        for(Site s:realm.villages().sites()){
            if(!loaded(w,s))continue;
            warehouse(w,s,true);
            List<Person> roster=realm.villages().residents().people(s.id(),realm.villages().village(s.id()).population());
            Map<Integer,Villager> found=new HashMap<>();List<Villager> old=new ArrayList<>();
            for(Villager v:entities(w,s)){
                Integer slot=v.getPersistentDataContainer().get(slotKey,PersistentDataType.INTEGER);
                if(slot==null){old.add(v);continue;}
                if(slot>=roster.size()||slot<0||found.putIfAbsent(slot,v)!=null){v.remove();agents.remove(v.getUniqueId());}
            }
            for(Person p:roster){
                Villager v=found.get(p.slot());
                if(v==null&&!old.isEmpty()){v=old.remove(old.size()-1);v.getPersistentDataContainer().set(slotKey,PersistentDataType.INTEGER,p.slot());}
                if(v==null){Location loc=safe(w,s,s.x()+((p.slot()%5)-2)*2,s.z()+3+p.slot()/5*2);
                    if(loc==null)continue;
                    v=w.spawn(loc,Villager.class,ent->{ent.getPersistentDataContainer().set(residentKey,PersistentDataType.STRING,s.id());ent.getPersistentDataContainer().set(slotKey,PersistentDataType.INTEGER,p.slot());});
                }
                setup(v,p);agents.computeIfAbsent(v.getUniqueId(),k->new Agent());
            }
            for(Villager v:old)v.remove();
        }
        agents.entrySet().removeIf(e->!(Bukkit.getEntity(e.getKey()) instanceof Villager));
    }
    private static Villager.Profession nativeProfession(Job j){return switch(j){
        case FARMER->Villager.Profession.FARMER;case WOODCUTTER->Villager.Profession.FLETCHER;
        case MINER,BUILDER->Villager.Profession.MASON;case SMITH->Villager.Profession.TOOLSMITH;
        case TRADER->Villager.Profession.SHEPHERD;case GUARD->Villager.Profession.ARMORER;case LABORER->Villager.Profession.NITWIT;
    };}
    private void setup(Villager v,Person p){
        v.setAI(true);v.setAware(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setInvulnerable(true);
        v.getPathfinder().setCanOpenDoors(true);v.getPathfinder().setCanPassDoors(true);
        String old=v.getPersistentDataContainer().get(jobKey,PersistentDataType.STRING);
        int day=realm.villages().village(p.county()).days();
        Integer last=v.getPersistentDataContainer().get(tradeDayKey,PersistentDataType.INTEGER);
        if(!p.job().name().equals(old)||last==null||last!=day){
            v.setProfession(nativeProfession(p.job()));v.setVillagerLevel(2);v.setVillagerExperience(10);
            v.setRecipes(recipes(p.job()));v.getPersistentDataContainer().set(jobKey,PersistentDataType.STRING,p.job().name());v.getPersistentDataContainer().set(tradeDayKey,PersistentDataType.INTEGER,day);
        }
        v.setCustomName("§e"+p.name()+" §7· §f"+p.job().label);v.setCustomNameVisible(true);
    }
    private List<MerchantRecipe> recipes(Job j){
        Material input=switch(j){case FARMER->Material.WHEAT;case WOODCUTTER->Material.OAK_LOG;case MINER->Material.COBBLESTONE;case SMITH->Material.IRON_INGOT;case TRADER->Material.LEATHER;case BUILDER->Material.OAK_PLANKS;case GUARD->Material.ARROW;case LABORER->Material.STICK;};
        Material output=switch(j){case FARMER->Material.BREAD;case WOODCUTTER->Material.OAK_PLANKS;case MINER->Material.COAL;case SMITH->Material.IRON_PICKAXE;case TRADER->Material.LANTERN;case BUILDER->Material.BRICKS;case GUARD->Material.SHIELD;case LABORER->Material.TORCH;};
        MerchantRecipe buy=new MerchantRecipe(new ItemStack(Material.EMERALD),64);buy.addIngredient(new ItemStack(input,j==Job.SMITH?4:12));
        MerchantRecipe sell=new MerchantRecipe(new ItemStack(output,output.getMaxStackSize()>1?3:1),64);sell.addIngredient(new ItemStack(Material.EMERALD,j==Job.SMITH||j==Job.GUARD?4:1));
        return List.of(buy,sell);
    }
    private Location safe(World w,Site s,int x,int z){
        for(int i=0;i<20;i++){int xx=x+(i==0?0:(i*17%9)-4),zz=z+(i==0?0:(i*11%9)-4);
            if(Math.abs(xx-s.x())>R-2||Math.abs(zz-s.z())>R-2||!w.isChunkLoaded(Math.floorDiv(xx,16),Math.floorDiv(zz,16)))continue;
            int y=Math.min(w.getMaxHeight()-2,s.generated()?geography.elevation(xx,zz)+1:w.getHighestBlockYAt(xx,zz)+1);
            Block ground=w.getBlockAt(xx,y-1,zz);
            if(!ground.getType().isSolid()||ground.getType().name().contains("LEAVES")||ground.getType()==Material.HAY_BLOCK||ground.getType()==Material.WATER)continue;
            if(w.getBlockAt(xx,y,zz).isPassable()&&w.getBlockAt(xx,y+1,zz).isPassable())return new Location(w,xx+.5,y,zz+.5);
        }return null;
    }
    private Location destination(World w,Site s,Person p,Agent a,String phase){
        if(phase.equals("rest")){
            List<Location> beds=villages.beds(s.id());
            if(!beds.isEmpty()){Location bed=beds.get(p.slot()%beds.size());return bed.clone().add(.5,0,.5);}
            return safe(w,s,s.x()-2+p.slot()%5,s.z()-4);
        }
        if(phase.equals("social"))return safe(w,s,s.x()+((p.slot()*7+(int)a.step)%13)-6,s.z()+((p.slot()*5+(int)a.step)%13)-6);
        if(p.job()==Job.FARMER){
            var farms=realm.villages().construction().orders(s.id()).stream().filter(o->o.complete()&&o.type()==Construction.Type.FARM).toList();
            if(!farms.isEmpty()){var farm=farms.get(p.slot()%farms.size());return safe(w,s,farm.x(),farm.z()+5);}
            if(s.generated()){var fields=geography.layout(s.id()).fields();if(!fields.isEmpty()){var approach=fields.get(p.slot()%fields.size()).approach();return safe(w,s,approach.x(),approach.z());}}
        }
        if(p.job()==Job.BUILDER){
            Construction.Order order=realm.villages().construction().current(s.id());
            if(order!=null)return safe(w,s,order.x(),order.z()+6);
        }
        int[][] sites={{13,16},{-29,2},{-8,15},{-7,7},{6,6},{6,-5},{0,21},{2,8}};
        int[] off=sites[p.job().ordinal()];
        if(s.generated()&&geography.layout(s.id()).kind()==SettlementLayout.Kind.FARMSTEAD)off=new int[]{(p.slot()%3)*3-3,8};
        if(p.job()==Job.GUARD){int[][] patrol={{0,-23},{22,0},{0,23},{-22,0}};off=patrol[(int)((a.step/8+p.slot())%4)];}
        return safe(w,s,s.x()+off[0]+(p.slot()%3)-1,s.z()+off[1]);
    }
    private void act(){
        World w=world();if(w==null)return;
        for(UUID uuid:new ArrayList<>(agents.keySet())){
            if(!(Bukkit.getEntity(uuid) instanceof Villager v)||!v.isValid())continue;
            Person p=person(v);if(p==null)continue;Site s=realm.villages().site(p.county());if(s==null||!loaded(w,s))continue;
            Agent a=agents.get(uuid);a.step++;
            if(a.job!=p.job()){a.job=p.job();a.target=null;setup(v,p);}
            if(v.isTrading()){realm.villages().residents().duty(p,"与玩家交易");continue;}
            long time=w.getTime();
            if(p.stamina()<=22)a.resting=true;
            if(a.resting&&p.stamina()>=80)a.resting=false;
            boolean night=time>=12500&&time<23000;
            String phase=night||a.resting?"rest":time>=5700&&time<=6800?"social":"work";
            if(!phase.equals(a.phase)||a.target==null||a.step%7==0&&phase.equals("work")&&p.job()==Job.GUARD||a.step%12==0&&phase.equals("social")){
                a.phase=phase;a.target=destination(w,s,p,a,phase);
            }
            if(!phase.equals("rest")&&v.isSleeping())v.wakeup();
            boolean arrived=a.target!=null&&v.getLocation().distanceSquared(a.target)<=12;
            if(!arrived&&a.target!=null&&a.step%2==0)v.getPathfinder().moveTo(a.target,.95);
            if(phase.equals("rest")){
                realm.villages().residents().duty(p,arrived?"休息 · 恢复体力":"返回住所");
                if(arrived||a.target==null){realm.villages().residents().energy(p,4);if(night&&arrived&&!v.isSleeping()&&Tag.BEDS.isTagged(a.target.getBlock().getType()))try{v.sleep(a.target);}catch(IllegalArgumentException ignored){}}
                else if(a.step%6==0){realm.villages().residents().energy(p,1);a.target=destination(w,s,p,a,phase);}
                continue;
            }
            if(phase.equals("social")){realm.villages().residents().duty(p,"闲逛 / 社交");realm.villages().residents().energy(p,1);continue;}
            realm.villages().residents().duty(p,arrived?"工作 · "+p.job().label:"前往工作地点");
            if(p.job()==Job.GUARD){guard(v,p,s);continue;}
            if(!arrived){if(a.step%12==0)a.target=destination(w,s,p,a,"work");continue;}
            if(p.job()==Job.FARMER){
                // Only harvest communal generated farm plots, not privately built fields or protected castles.
                if(a.step%3==0)farm(w,s,v,p);
            }else if(p.job()==Job.BUILDER){
                if(a.step%2==0)build(w,s,v,p);
            }else if(a.step%3==0){v.swingMainHand();realm.villages().residents().energy(p,-(p.job()==Job.MINER||p.job()==Job.WOODCUTTER?3:2));}
        }
    }
    private void farm(World w,Site s,Villager v,Person p){
        int done=0,budget=1+p.aptitude(Job.FARMER)/45;
        List<int[]> fields=new ArrayList<>();if(s.generated())for(var f:geography.layout(s.id()).fields())fields.add(new int[]{f.x1(),f.z1(),f.x2(),f.z2()});
        for(var o:realm.villages().construction().orders(s.id()))if(o.complete()&&o.type()==Construction.Type.FARM)fields.add(new int[]{o.x()-3,o.z()-4,o.x()+3,o.z()+4});
        for(int[] f:fields)for(int x=f[0];x<=f[2]&&done<budget;x++)for(int z=f[1];z<=f[3]&&done<budget;z++){
            if(Math.pow(x-v.getLocation().getX(),2)+Math.pow(z-v.getLocation().getZ(),2)>50||realm.protectedBlock(x,z))continue;
            int y=w.getHighestBlockYAt(x,z);for(int yy=y-1;yy<=y+1;yy++){
                Block b=w.getBlockAt(x,yy,z);
                if(b.getBlockData() instanceof Ageable a&&(b.getType()==Material.WHEAT||b.getType()==Material.CARROTS||b.getType()==Material.POTATOES||b.getType()==Material.BEETROOTS)&&a.getAge()==a.getMaximumAge()){
                    a.setAge(0);b.setBlockData(a,false);done++;break;
                }
            }
        }
        if(done>0){v.swingMainHand();realm.villages().activity(s.id(),true,done,done*2);realm.villages().residents().energy(p,-2);}
    }
    private void guard(Villager v,Person p,Site s){
        Monster target=v.getNearbyEntities(6,4,6).stream().filter(e->e instanceof Monster&&Math.abs(e.getLocation().getX()-s.x())<=R&&Math.abs(e.getLocation().getZ()-s.z())<=R).map(e->(Monster)e).min(Comparator.comparingDouble(e->e.getLocation().distanceSquared(v.getLocation()))).orElse(null);
        if(target!=null){realm.villages().residents().duty(p,"防御村庄");if(target.getLocation().distanceSquared(v.getLocation())<=6){
            v.swingMainHand();target.damage(2+p.aptitude(Job.GUARD)/35.0,v);realm.villages().residents().energy(p,-4);
        }else v.getPathfinder().moveTo(target.getLocation(),1.15);}
        else if(agents.get(v.getUniqueId()).step%3==0)realm.villages().residents().energy(p,-1);
    }
    private Block warehouse(World w,Site s,boolean create){
        int x=s.x()+4,z=s.z()-4;if(!w.isChunkLoaded(Math.floorDiv(x,16),Math.floorDiv(z,16)))return null;
        int y=s.generated()?geography.elevation(x,z)+1:w.getHighestBlockYAt(x,z)+1;
        for(int yy=Math.max(w.getMinHeight(),y-3);yy<=Math.min(w.getMaxHeight()-1,y+1);yy++){
            Block b=w.getBlockAt(x,yy,z);if(b.getState() instanceof Barrel barrel&&s.id().equals(barrel.getPersistentDataContainer().get(warehouseKey,PersistentDataType.STRING)))return b;
        }
        Block b=w.getBlockAt(x,y,z);
        if(!create||!b.getType().isAir()||!b.getRelative(BlockFace.DOWN).getType().isSolid())return null;
        b.setType(Material.BARREL,false);if(b.getState() instanceof Barrel barrel){barrel.getPersistentDataContainer().set(warehouseKey,PersistentDataType.STRING,s.id());barrel.setCustomName("§6"+s.name()+" · 建造仓库");barrel.update(true,false);}
        return b;
    }
    void warehouse(Player p,String id){
        Site s=realm.villages().site(id);World w=world();if(s==null||w==null||p.getWorld()!=w)return;
        Block b=warehouse(w,s,false);
        if(b!=null&&p.getLocation().distanceSquared(b.getLocation())<=100&&b.getState() instanceof Barrel barrel)p.openInventory(barrel.getInventory());
        else p.sendMessage("§e村庄仓库在 "+(s.x()+4)+", "+(s.z()-4)+"，请走到十格内右键打开。");
    }
    boolean manager(Player p,String id){return p.hasPermission("britannia.admin")||realm.villageManager(p.getUniqueId(),id);}
    void assign(Player p,String id,int slot,Job job){
        if(!manager(p,id)){p.sendMessage("§c只有村庄所有者、当地伯爵或财政官可以任命职业。");return;}
        if(realm.villages().residents().assign(id,slot,realm.villages().village(id).population(),job)){
            plugin.saveNow();p.sendMessage("§a已指派职业："+job.label);sync();
        }
    }
    void trade(Player p,String id,int slot){
        Site site=realm.villages().site(id);World w=world();if(site==null||w==null||p.getWorld()!=w)return;
        for(Villager v:entities(w,site)){
            Person q=person(v);if(q!=null&&q.slot()==slot&&p.getLocation().distanceSquared(v.getLocation())<100){p.openMerchant(v,true);return;}
        }p.sendMessage("§e请到该村民身旁交易。");
    }
    void queue(Player p,String id,Construction.Type type,Construction.Style style){
        Site s=realm.villages().site(id);World w=world();
        if(s==null||w==null||p.getWorld()!=w||!manager(p,id)){p.sendMessage("§c无村庄管理权限。");return;}
        int x=p.getLocation().getBlockX(),z=p.getLocation().getBlockZ(),y=p.getLocation().getBlockY()-1;
        if(Math.abs(x-s.x())>R-7||Math.abs(z-s.z())>R-7||!loaded(w,s)){p.sendMessage("§c请在本村范围内选择平坦空地。");return;}
        for(int dx=-4;dx<=4;dx++)for(int dz=-5;dz<=5;dz++){
            Block ground=w.getBlockAt(x+dx,y,z+dz);
            if(!natural(ground.getType())){p.sendMessage("§c选址必须为平坦的原始地面，不覆盖现有建筑。");return;}
            for(int yy=1;yy<=8;yy++)if(!w.getBlockAt(x+dx,y+yy,z+dz).isPassable()||w.getBlockAt(x+dx,y+yy,z+dz).getType()==Material.WATER){p.sendMessage("§c场地被占用，请清理后重试。");return;}
            if(!realm.canBuild(p.getUniqueId(),x+dx,z+dz)&&!p.hasPermission("britannia.admin")){p.sendMessage("§c选址处于无权限城堡区。");return;}
        }
        if(realm.villages().construction().enqueue(id,type,style,x,y,z)){plugin.saveNow();p.sendMessage("§a建造订单已提交："+type.label+"。请将材料放进村庄仓库。");}
        else p.sendMessage("§c队列已满或与其他订单重叠。");
    }
    private boolean natural(Material m){return m==Material.GRASS_BLOCK||m==Material.DIRT||m==Material.COARSE_DIRT||m==Material.STONE||m==Material.PODZOL||m==Material.SAND||m==Material.GRAVEL||m==Material.DIRT_PATH;}
    private BlockData data(String name){
        if(name.startsWith("DOOR_")){Door d=(Door)Material.OAK_DOOR.createBlockData();d.setFacing(BlockFace.SOUTH);d.setHalf(name.equals("DOOR_BOTTOM")?Bisected.Half.BOTTOM:Bisected.Half.TOP);return d;}
        if(name.startsWith("BED_")){Bed bed=(Bed)Material.WHITE_BED.createBlockData();bed.setFacing(BlockFace.SOUTH);bed.setPart(name.equals("BED_FOOT")?Bed.Part.FOOT:Bed.Part.HEAD);return bed;}
        return Material.valueOf(name).createBlockData();
    }
    private void build(World w,Site s,Villager v,Person p){
        Construction construction=realm.villages().construction();Construction.Order order=construction.current(s.id());if(order==null)return;
        if(v.getLocation().distanceSquared(new Location(w,order.x()+.5,order.y()+1,order.z()+.5))>100){agents.get(v.getUniqueId()).target=null;return;}
        Block wb=warehouse(w,s,false);if(wb==null||!(wb.getState() instanceof Barrel barrel)){construction.replace(s.id(),order.status("缺少仓库"));return;}
        Inventory storage=barrel.getInventory();int speed=1+p.aptitude(Job.BUILDER)/35;
        for(int i=0;i<speed&&!order.complete();i++){
            Construction.Placement place=Construction.blueprint(order.type(),order.style()).get(order.progress());
            Block b=w.getBlockAt(order.x()+place.dx(),order.y()+place.dy(),order.z()+place.dz());BlockData target=data(place.block());
            if(!b.getType().isAir()&&!b.isPassable()&&!(place.dy()==0&&natural(b.getType()))&&!b.getBlockData().matches(target)){
                construction.replace(s.id(),order.status("工地被占用"));return;
            }
            if(!b.getBlockData().matches(target)){
                Material cost=place.cost().isEmpty()?null:Material.valueOf(place.cost());
                if(cost!=null&&!storage.containsAtLeast(new ItemStack(cost),1)){construction.replace(s.id(),order.status("缺材料 "+cost.name()));return;}
                if(cost!=null){storage.removeItem(new ItemStack(cost));if(cost==Material.WATER_BUCKET)storage.addItem(new ItemStack(Material.BUCKET));}
                b.setBlockData(target,false);
                v.swingMainHand();
            }
            order=order.step();construction.replace(s.id(),order);
        }
        realm.villages().residents().energy(p,-3);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void residentClick(PlayerInteractEntityEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||!(e.getRightClicked() instanceof Villager v))return;
        Person p=person(v);if(p==null)return;e.setCancelled(true);ui.person(e.getPlayer(),p.county(),p.slot());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(EntityMoveEvent e){
        if(!(e.getEntity() instanceof Villager v))return;String id=village(v);if(id==null)return;Site s=realm.villages().site(id);
        if(s!=null&&(Math.abs(e.getTo().getX()-s.x())>R-1||Math.abs(e.getTo().getZ()-s.z())>R-1))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void change(EntityChangeBlockEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void career(VillagerCareerChangeEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void warehouseBreak(org.bukkit.event.block.BlockBreakEvent e){
        if(e.getBlock().getState() instanceof Barrel b&&b.getPersistentDataContainer().has(warehouseKey,PersistentDataType.STRING)){e.setCancelled(true);e.getPlayer().sendMessage("§e村庄建造仓库不可拆除。");}
    }
}
