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
import org.bukkit.block.Chest;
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
    private final Map<String,Location> warehouses=new HashMap<>();
    private final Map<String,Map<UUID,Long>> aggressors=new HashMap<>();
    private static final int R=VillageEconomy.RADIUS;
    private static class Agent {Location target,resource;String phase="";boolean resting,delivery;long step;Job job;}
    ResidentService(BritanniaPlugin plugin,Geography geography,Realm realm,VillageService villages,MedievalUI ui){
        this.plugin=plugin;this.geography=geography;this.realm=realm;this.villages=villages;this.ui=ui;
        residentKey=new NamespacedKey(plugin,"village_resident");slotKey=new NamespacedKey(plugin,"resident_slot");
        jobKey=new NamespacedKey(plugin,"resident_job");tradeDayKey=new NamespacedKey(plugin,"trade_day");warehouseKey=new NamespacedKey(plugin,"village_warehouse");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::sync,60,200);
        Bukkit.getScheduler().runTaskTimer(plugin,this::act,80,30);
    }
    private World world(){return Bukkit.getWorld(plugin.getConfig().getString("world","britannia_logistics"));}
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
                if(roster.stream().noneMatch(p->p.slot()==slot)){
                    Backpack pack=realm.villages().residents().pack(s.id(),slot);for(var item:pack.contents()){w.dropItemNaturally(v.getLocation(),new ItemStack(Material.valueOf(item.material()),item.amount()));pack.take(item.material(),item.amount());}
                    v.remove();agents.remove(v.getUniqueId());continue;
                }
                if(found.putIfAbsent(slot,v)!=null){v.remove();agents.remove(v.getUniqueId());}
            }
            for(Person p:roster){
                Villager v=found.get(p.slot());
                if(v==null&&!old.isEmpty()){v=old.remove(old.size()-1);v.getPersistentDataContainer().set(slotKey,PersistentDataType.INTEGER,p.slot());}
                if(v==null){Location loc=safe(w,s,s.x()+((p.slot()%5)-2)*2,s.z()+5+p.slot()/5*2);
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
        v.setAI(true);v.setAware(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setInvulnerable(false);v.setCanPickupItems(false);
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
            if(!beds.isEmpty()){var roster=realm.villages().residents().people(s.id(),realm.villages().village(s.id()).population());int index=roster.indexOf(p);
                if(index>=0&&index<beds.size())return beds.get(index).clone().add(.5,0,.5);}
            return safe(w,s,s.x()-2+p.slot()%5,s.z()-4);
        }
        if(phase.equals("social"))return safe(w,s,s.x()+((p.slot()*7+(int)a.step)%13)-6,s.z()+((p.slot()*5+(int)a.step)%13)-6);
        if(p.job()==Job.FARMER){
            var farms=realm.villages().construction().orders(s.id()).stream().filter(o->o.complete()&&!o.upgrade()&&o.type()==Construction.Type.FARM).toList();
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
            if(a.job!=p.job()){a.job=p.job();a.target=null;a.resource=null;a.delivery=!realm.villages().residents().pack(p).empty();setup(v,p);}
            if(v.isTrading()){realm.villages().residents().duty(p,"与玩家交易");continue;}
            long time=w.getTime();
            if(p.stamina()<=22)a.resting=true;
            if(a.resting&&p.stamina()>=80)a.resting=false;
            boolean night=time>=12500&&time<23000;
            if(p.job()==Job.GUARD&&p.stamina()>8&&aggressors.getOrDefault(s.id(),Map.of()).values().stream().anyMatch(t->t>System.currentTimeMillis())){guard(v,p,s);continue;}
            String phase=night||a.resting?"rest":time>=5700&&time<=6800?"social":"work";
            if(!phase.equals(a.phase)||a.target==null||a.step%7==0&&phase.equals("work")&&p.job()==Job.GUARD||a.step%12==0&&phase.equals("social")){
                a.phase=phase;a.target=destination(w,s,p,a,phase);
            }
            if(v.isSleeping()){
                if(!phase.equals("rest")||!night||a.target==null||v.getLocation().distanceSquared(a.target)>4)v.wakeup();
                else{v.getPathfinder().stopPathfinding();realm.villages().residents().energy(p,4);realm.villages().residents().duty(p,"睡眠");continue;}
            }
            if(phase.equals("work")&&p.job()!=Job.GUARD){
                Backpack bag=realm.villages().residents().pack(p);
                if(a.delivery){if(bag.empty()){a.delivery=false;a.target=null;}else{deposit(w,s,v,p);continue;}}
                if(p.job()==Job.BUILDER){if(a.step%Math.max(1,3-p.aptitude(Job.BUILDER)/40)==0)build(w,s,v,p);continue;}
                if(p.job()==Job.SMITH||p.job()==Job.LABORER){craft(w,s,v,p,a);continue;}
                if(p.job()==Job.WOODCUTTER||p.job()==Job.MINER){if(a.step%2==0)harvest(w,s,v,p,a);continue;}
            }
            boolean arrived=a.target!=null&&v.getLocation().distanceSquared(a.target)<=12;
            if(!arrived&&a.target!=null&&a.step%2==0)v.getPathfinder().moveTo(a.target,.95);
            if(phase.equals("rest")){
                realm.villages().residents().duty(p,arrived?"休息 · 恢复体力":"返回住所");
                if(arrived||a.target==null){realm.villages().residents().energy(p,4);if(night&&a.target!=null&&v.getLocation().distanceSquared(a.target)<2&&!v.isSleeping()&&Tag.BEDS.isTagged(a.target.getBlock().getType()))try{v.getPathfinder().stopPathfinding();v.sleep(a.target);}catch(IllegalArgumentException ignored){}}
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
            }else if(a.step%3==0){v.swingMainHand();realm.villages().residents().energy(p,-(p.job()==Job.MINER||p.job()==Job.WOODCUTTER?3:2));}
        }
    }
    private void farm(World w,Site s,Villager v,Person p){
        int done=0,budget=1+p.aptitude(Job.FARMER)/45;
        List<int[]> fields=new ArrayList<>();if(s.generated())for(var f:geography.layout(s.id()).fields())fields.add(new int[]{f.x1(),f.z1(),f.x2(),f.z2()});
        for(var o:realm.villages().construction().orders(s.id()))if(o.complete()&&!o.upgrade()&&o.type()==Construction.Type.FARM)fields.add(new int[]{o.x()-3,o.z()-4,o.x()+3,o.z()+4});
        for(int[] f:fields)for(int x=f[0];x<=f[2]&&done<budget;x++)for(int z=f[1];z<=f[3]&&done<budget;z++){
            if(Math.pow(x-v.getLocation().getX(),2)+Math.pow(z-v.getLocation().getZ(),2)>50||realm.protectedBlock(x,z))continue;
            int y=w.getHighestBlockYAt(x,z);for(int yy=y-1;yy<=y+1;yy++){
                Block b=w.getBlockAt(x,yy,z);
                if(b.getBlockData() instanceof Ageable a&&(b.getType()==Material.WHEAT||b.getType()==Material.CARROTS||b.getType()==Material.POTATOES||b.getType()==Material.BEETROOTS)&&a.getAge()==a.getMaximumAge()){
                    Map<Material,Integer> drops=new EnumMap<>(Material.class);for(ItemStack drop:b.getDrops())drops.merge(drop.getType(),drop.getAmount(),Integer::sum);
                    Material seed=switch(b.getType()){case WHEAT->Material.WHEAT_SEEDS;case BEETROOTS->Material.BEETROOT_SEEDS;default->b.getType();};
                    Backpack bag=realm.villages().residents().pack(p);
                    if(drops.getOrDefault(seed,0)>0)drops.put(seed,drops.get(seed)-1);
                    else if(bag.count(seed.name())>0)bag.take(seed.name(),1);
                    else return;
                    Backpack trial=Backpack.decode(bag.encode());boolean room=true;for(var entry:drops.entrySet())if(trial.add(entry.getKey().name(),entry.getValue(),entry.getKey().getMaxStackSize())!=entry.getValue())room=false;
                    if(!room){agents.get(v.getUniqueId()).delivery=true;return;}
                    for(var entry:drops.entrySet())bag.add(entry.getKey().name(),entry.getValue(),entry.getKey().getMaxStackSize());
                    a.setAge(0);b.setBlockData(a,false);done++;break;
                }
            }
        }
        if(done>0){agents.get(v.getUniqueId()).delivery=true;v.swingMainHand();realm.villages().activity(s.id(),true,done,done*2);realm.villages().residents().energy(p,-2);}
    }
    private void guard(Villager v,Person p,Site s){
        Map<UUID,Long> wanted=aggressors.get(s.id());Player attacker=null;
        if(wanted!=null){wanted.entrySet().removeIf(e->e.getValue()<System.currentTimeMillis());double best=Double.POSITIVE_INFINITY;
            for(UUID id:wanted.keySet()){Player q=Bukkit.getPlayer(id);if(q==null||q.getWorld()!=v.getWorld()||q.isDead()||q.getGameMode()!=GameMode.SURVIVAL||Math.abs(q.getLocation().getX()-s.x())>R||Math.abs(q.getLocation().getZ()-s.z())>R)continue;
                double d=q.getLocation().distanceSquared(v.getLocation());if(d<best){best=d;attacker=q;}}
        }
        if(attacker!=null){realm.villages().residents().duty(p,"追捕袭击者");if(v.isSleeping())v.wakeup();
            if(v.getLocation().distanceSquared(attacker.getLocation())<=6&&v.hasLineOfSight(attacker)){v.swingMainHand();attacker.damage(2+p.aptitude(Job.GUARD)/35.0+realm.villages().improvements(s.id(),Construction.Type.GUARDHOUSE),v);realm.villages().residents().energy(p,-4);}
            else v.getPathfinder().moveTo(attacker.getLocation(),1.2);return;}
        Monster target=v.getNearbyEntities(6,4,6).stream().filter(e->e instanceof Monster&&Math.abs(e.getLocation().getX()-s.x())<=R&&Math.abs(e.getLocation().getZ()-s.z())<=R).map(e->(Monster)e).min(Comparator.comparingDouble(e->e.getLocation().distanceSquared(v.getLocation()))).orElse(null);
        if(target!=null){realm.villages().residents().duty(p,"防御村庄");if(target.getLocation().distanceSquared(v.getLocation())<=6){
            v.swingMainHand();target.damage(2+p.aptitude(Job.GUARD)/35.0+realm.villages().improvements(s.id(),Construction.Type.GUARDHOUSE),v);realm.villages().residents().energy(p,-4);
        }else v.getPathfinder().moveTo(target.getLocation(),1.15);}
        else if(agents.get(v.getUniqueId()).step%3==0)realm.villages().residents().energy(p,-1);
    }
    private boolean marked(Block b,Site s){return b.getState() instanceof Container c&&s.id().equals(c.getPersistentDataContainer().get(warehouseKey,PersistentDataType.STRING));}
    private Inventory storage(Block b){if(b.getState() instanceof Chest c)return c.getBlockInventory();if(b.getState() instanceof Container c)return c.getInventory();return null;}
    private Block warehouse(World w,Site s,boolean create){
        Location prev=warehouses.get(s.id());if(prev!=null&&marked(prev.getBlock(),s))return prev.getBlock();
        // Locate the registered level-zero chest; never appropriate an existing player chest.
        for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
            int x=s.x()+dx,z=s.z()+dz;int y=s.generated()?geography.elevation(x,z)+1:w.getHighestBlockYAt(x,z);
            for(int yy=y-2;yy<=y+2;yy++)if(yy>=w.getMinHeight()&&yy<w.getMaxHeight()){
                Block b=w.getBlockAt(x,yy,z);if(marked(b,s)){warehouses.put(s.id(),b.getLocation());return b;}
            }
        }
        if(!create)return null;
        for(int i=0;i<80;i++){int dx=i==0?4:Math.floorMod(i*17,17)-8,dz=i==0?-4:Math.floorMod(i*11,17)-8;
            // Deterministic varied offsets outside the starter cabin.
            if(i>0)dx=Math.floorMod(i*7/3,17)-8;
            if(Math.abs(dx)<=3&&Math.abs(dz)<=4)continue;
            int x=s.x()+dx,z=s.z()+dz,y=s.generated()?geography.elevation(x,z)+1:w.getHighestBlockYAt(x,z)+1;
            while(y>w.getMinHeight()+1&&w.getBlockAt(x,y-1,z).isPassable())y--;
            Block b=w.getBlockAt(x,y,z);
            if(!(b.getType().isAir()||b.getType()==Material.SHORT_GRASS||b.getType()==Material.FERN)||!natural(b.getRelative(BlockFace.DOWN).getType())||!b.getRelative(BlockFace.UP).isPassable())continue;
            if(realm.villages().buildings(s.id()).stream().anyMatch(q->Math.abs(x-q.x())<=q.halfX()&&Math.abs(z-q.z())<=q.halfZ()))continue;
            b.setType(Material.CHEST,false);if(b.getState() instanceof Chest c){c.getPersistentDataContainer().set(warehouseKey,PersistentDataType.STRING,s.id());c.setCustomName("§6"+s.name()+" · 仓库（0级）");c.update(true,false);}
            warehouses.put(s.id(),b.getLocation());return b;
        }return null;
    }
    private List<Block> stores(World w,Site s){
        List<Block> list=new ArrayList<>();for(var o:realm.villages().construction().orders(s.id()))if(o.complete()&&!o.upgrade()&&o.type()==Construction.Type.STOREHOUSE){
            for(var pos:o.plan())if(pos.block().equals("CHEST")||pos.block().equals("BARREL")){Block b=w.getBlockAt(o.x()+pos.dx(),o.y()+pos.dy(),o.z()+pos.dz());if(b.getType().name().equals(pos.block()))list.add(b);}
        }
        Block first=warehouse(w,s,true);if(first!=null)list.add(first);return list;
    }
    private int room(Inventory inv,Material mat){int n=0;for(ItemStack t:inv.getStorageContents())if(t==null||t.getType().isAir())n+=mat.getMaxStackSize();else if(t.isSimilar(new ItemStack(mat)))n+=Math.max(0,mat.getMaxStackSize()-t.getAmount());return n;}
    private boolean approach(Villager v,Block b,double reach){
        Location loc=b.getLocation().add(.5,.5,.5);if(v.getEyeLocation().distanceSquared(loc)<=reach*reach&&(reach>3.0||clearAccess(v.getEyeLocation(),b)))return true;
        World w=b.getWorld();List<Location> options=new ArrayList<>();
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)for(int dy=-7;dy<=2;dy++){
            if(Math.abs(dx)+Math.abs(dz)==0)continue;int yy=b.getY()+dy;if(yy<=w.getMinHeight()||yy>=w.getMaxHeight()-2)continue;
            Block feet=w.getBlockAt(b.getX()+dx,yy,b.getZ()+dz);
            if(!feet.isPassable()||!feet.getRelative(BlockFace.UP).isPassable()||!feet.getRelative(BlockFace.DOWN).getType().isSolid()||feet.getType()==Material.WATER)continue;
            Location candidate=feet.getLocation().add(.5,0,.5);if(candidate.clone().add(0,1.4,0).distanceSquared(loc)<=reach*reach&&(reach>3.0||clearAccess(candidate.clone().add(0,1.4,0),b)))options.add(candidate);
        }
        options.sort(Comparator.comparingDouble(q->q.distanceSquared(v.getLocation())));
        for(Location target:options.stream().limit(12).toList())if(v.getPathfinder().moveTo(target,1.0))break;
        return false;
    }
    private boolean clearAccess(Location eye,Block block){
        var delta=block.getLocation().add(.5,.5,.5).toVector().subtract(eye.toVector());double n=delta.length();if(n<.05)return true;
        var result=block.getWorld().rayTraceBlocks(eye,delta.normalize(),n,FluidCollisionMode.NEVER,true);
        return result==null||block.equals(result.getHitBlock());
    }
    private void duty(Person p,String message){realm.villages().residents().duty(p,message);}
    // Only mutate physical inventories after the resident has actually walked into reach.
    private boolean fetch(World w,Site s,Villager v,Person p,Material mat,int amount){
        Backpack bag=realm.villages().residents().pack(p);
        for(Block b:stores(w,s)){Inventory inv=storage(b);if(inv==null||CharterService.count(inv,mat)==0)continue;
            duty(p,"前往仓库领取 "+mat.name());if(!approach(v,b,3.0))return false;
            int n=Math.min(amount,Math.min(CharterService.count(inv,mat),bag.space(mat.name(),mat.getMaxStackSize())));
            if(n<=0)return false;int received=CharterService.take(inv,mat,n);bag.add(mat.name(),received,mat.getMaxStackSize());duty(p,"已领取 "+received+" "+mat.name());return received>0;
        }duty(p,"仓库缺少 "+mat.name());return false;
    }
    private void deposit(World w,Site s,Villager v,Person p){
        Backpack bag=realm.villages().residents().pack(p);
        for(Block b:stores(w,s)){Inventory inv=storage(b);if(inv==null)continue;
            if(bag.contents().stream().noneMatch(t->room(inv,Material.valueOf(t.material()))>0))continue;
            duty(p,"搬运物资至仓库");if(!approach(v,b,3.0))return;
            for(var t:bag.contents()){Material mat=Material.valueOf(t.material());int n=Math.min(t.amount(),room(inv,mat));if(n<=0)continue;
                var leftover=inv.addItem(new ItemStack(mat,n));int accepted=n-leftover.values().stream().mapToInt(ItemStack::getAmount).sum();bag.take(mat.name(),accepted);}
            duty(p,"已交付仓库物资");return;
        }duty(p,"仓库已满或缺失");
    }
    private void craft(World w,Site s,Villager v,Person p,Agent a){
        Backpack bag=realm.villages().residents().pack(p);Material input=p.job()==Job.SMITH?Material.RAW_IRON:Material.OAK_LOG;
        Material output=p.job()==Job.SMITH?Material.IRON_INGOT:Material.OAK_PLANKS;
        if(bag.count(input.name())<1){fetch(w,s,v,p,input,1);return;}
        if(p.job()==Job.SMITH&&bag.count("COAL")<1){fetch(w,s,v,p,Material.COAL,1);return;}
        Construction.Type type=p.job()==Job.SMITH?Construction.Type.SMITHY:Construction.Type.WORKSHOP;
        var workplace=realm.villages().buildings(s.id()).stream().filter(b->b.type()==type).findFirst().orElse(null);
        Location target=workplace==null?safe(w,s,s.x()+6,s.z()+4):safe(w,s,workplace.x(),workplace.z()+workplace.halfZ()+1);
        if(target==null){duty(p,"工作地点不可达");return;}
        if(v.getLocation().distanceSquared(target)>9){duty(p,"携材料前往工作地点");v.getPathfinder().moveTo(target,.95);return;}
        if(a.step%Math.max(2,5-p.aptitude(p.job())/25)!=0)return;
        int n=p.job()==Job.SMITH?1:4;if(bag.space(output.name(),output.getMaxStackSize())<n){a.delivery=true;return;}
        bag.take(input.name(),1);if(p.job()==Job.SMITH)bag.take("COAL",1);bag.add(output.name(),n,output.getMaxStackSize());
        v.swingMainHand();realm.villages().residents().energy(p,-3);a.delivery=true;duty(p,"加工完成，准备入库");
    }
    private void harvest(World w,Site s,Villager v,Person p,Agent a){
        Backpack bag=realm.villages().residents().pack(p);boolean timber=p.job()==Job.WOODCUTTER;
        Block best=a.resource==null?null:a.resource.getBlock();double dist=Double.MAX_VALUE;
        if(best!=null&&(timber?!Tag.LOGS.isTagged(best.getType()):!(best.getType().name().endsWith("_ORE")||best.getType()==Material.STONE))){a.resource=null;best=null;}
        if(best==null&&a.step%10!=0)return;
        if(best==null){
        var buildings=realm.villages().buildings(s.id());
        // Only exposed natural resources beyond registered structures. No automatic tunnelling.
        for(int x=s.x()-30;x<=s.x()+30;x++)for(int z=s.z()-30;z<=s.z()+30;z++){
            if((x-s.x())*(x-s.x())+(z-s.z())*(z-s.z())>30*30||realm.protectedBlock(x,z))continue;
            boolean building=false;for(var q:buildings)if(Math.abs(q.x()-x)<=q.halfX()+1&&Math.abs(q.z()-z)<=q.halfZ()+1){building=true;break;}if(building)continue;
            if(markedNear(x,z,s))continue;
            int ground=w.getHighestBlockYAt(x,z);for(int y=ground-5;y<=ground;y++){
                if(y<=w.getMinHeight())continue;Block b=w.getBlockAt(x,y,z);Material m=b.getType();
                boolean qualifies=timber?Tag.LOGS.isTagged(m):m.name().endsWith("_ORE")||m==Material.STONE&&y<=geography.elevation(x,z);
                if(!qualifies)continue;
                if(timber&&Arrays.stream(new BlockFace[]{BlockFace.UP,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST}).noneMatch(f->Tag.LEAVES.isTagged(b.getRelative(f).getType())))continue;
                if(Arrays.stream(new BlockFace[]{BlockFace.UP,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST}).noneMatch(f->b.getRelative(f).getType().isAir()))continue;
                double d=v.getLocation().distanceSquared(b.getLocation());if(d<dist){dist=d;best=b;}
            }
        }
        }
        if(best==null){duty(p,timber?"附近无可砍伐树木":"附近无裸露矿石");return;}
        a.resource=best.getLocation();duty(p,timber?"前往伐木":"前往采矿");if(!approach(v,best,4.5))return;
        var drops=best.getDrops(new ItemStack(timber?Material.IRON_AXE:Material.IRON_PICKAXE));Backpack trial=Backpack.decode(bag.encode());
        for(ItemStack drop:drops)if(trial.add(drop.getType().name(),drop.getAmount(),drop.getMaxStackSize())!=drop.getAmount()){a.delivery=true;return;}
        if(drops.isEmpty())return;for(ItemStack drop:drops)bag.add(drop.getType().name(),drop.getAmount(),drop.getMaxStackSize());
        best.setType(Material.AIR,false);a.resource=null;v.swingMainHand();realm.villages().residents().energy(p,-3);a.delivery=true;
    }
    private boolean markedNear(int x,int z,Site s){Location l=warehouses.get(s.id());return l!=null&&Math.abs(x-l.getBlockX())<=1&&Math.abs(z-l.getBlockZ())<=1;}
    Location warehouseLocation(String id){
        World w=world();Site s=realm.villages().site(id);if(w==null||s==null||!loaded(w,s))return warehouses.get(id);
        Block b=warehouse(w,s,true);return b==null?null:b.getLocation();
    }
    void warehouse(Player p,String id){
        Site s=realm.villages().site(id);World w=world();if(s==null||w==null||p.getWorld()!=w)return;
        for(Block b:stores(w,s)){Inventory inv=storage(b);if(inv!=null&&p.getLocation().distanceSquared(b.getLocation())<=100){p.openInventory(inv);return;}}
        Block b=warehouse(w,s,false);p.sendMessage(b==null?"§e仓库尚未就绪。":"§e靠近仓库 "+b.getX()+", "+b.getZ()+" 后打开。");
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
    void queue(Player p,String id,Construction.Type type,Construction.Style style){queueAt(p,id,type,style,p.getLocation().getBlockX(),p.getLocation().getBlockZ());}
    void queueAt(Player p,String id,Construction.Type type,Construction.Style style,int x,int z){
        Site s=realm.villages().site(id);World w=world();
        if(s==null||w==null||!local(p,id)||!manager(p,id)){p.sendMessage("§c无村庄管理权限。");return;}
        int rx=Construction.halfX(type,style),rz=Construction.halfZ(type,style);
        if(Math.abs((long)x-s.x())>R-rx-1||Math.abs((long)z-s.z())>R-rz-1||!loaded(w,s)){p.sendMessage("§c请在本村范围内选择平坦空地。");return;}
        int y=w.getHighestBlockYAt(x,z);while(y>w.getMinHeight()+1&&w.getBlockAt(x,y,z).isPassable())y--;
        for(var b:realm.villages().buildings(id))if(Math.abs(x-b.x())<=rx+b.halfX()&&Math.abs(z-b.z())<=rz+b.halfZ()){p.sendMessage("§c选址与已有建筑重叠。");return;}
        for(int dx=-rx;dx<=rx;dx++)for(int dz=-rz;dz<=rz;dz++){
            if(markedNear(x+dx,z+dz,s)){p.sendMessage("§c选址与0级仓库重叠。");return;}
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
        if(name.startsWith("BED_")){Bed bed=(Bed)Material.WHITE_BED.createBlockData();String[] a=name.split("_");bed.setFacing(a.length>2?BlockFace.valueOf(a[2]):BlockFace.SOUTH);bed.setPart(a[1].equals("FOOT")?Bed.Part.FOOT:Bed.Part.HEAD);return bed;}
        return Material.valueOf(name).createBlockData();
    }
    private boolean matches(Block b,Construction.Placement q){
        BlockData target=data(q.block());if(b.getType()!=target.getMaterial())return false;
        if(target instanceof Door d)return b.getBlockData() instanceof Door a&&a.getHalf()==d.getHalf()&&a.getFacing()==d.getFacing();
        if(target instanceof Bed d)return b.getBlockData() instanceof Bed a&&a.getPart()==d.getPart()&&a.getFacing()==d.getFacing();
        return true; // vegetation age, farmland moisture, and other dynamic properties may change.
    }
    private void build(World w,Site s,Villager v,Person p){
        Construction construction=realm.villages().construction();Construction.Order order=construction.current(s.id());
        Backpack bag=realm.villages().residents().pack(p);Agent agent=agents.get(v.getUniqueId());
        if(order==null){if(!bag.empty())agent.delivery=true;else duty(p,"等待建造订单");return;}
        Construction.Placement place=order.plan().get(order.progress());boolean supply=place.block().equals("SUPPLY");
        Block b=w.getBlockAt(order.x()+place.dx(),order.y()+place.dy(),order.z()+place.dz());
        if(supply&&order.progress()>0&&!order.plan().get(order.progress()-1).block().equals("SUPPLY")){
            for(int n=0;n<order.progress();n++){var q=order.plan().get(n);if(!q.block().equals("SUPPLY")&&!matches(w.getBlockAt(order.x()+q.dx(),order.y()+q.dy(),order.z()+q.dz()),q)){construction.replace(s.id(),order.rewind(n));return;}}
        }
        boolean existing=!supply&&matches(b,place);
        if(!existing){
            if(!supply&&!b.getType().isAir()&&!b.isPassable()&&!(place.dy()==0&&natural(b.getType()))){
                construction.replace(s.id(),order.status("工地被占用"));duty(p,"工地被占用");return;
            }
            Material cost=place.cost().isEmpty()?null:Material.valueOf(place.cost());
            if(cost!=null&&bag.count(cost.name())==0){
                int remaining=0;for(int n=order.progress();n<order.total();n++)if(order.plan().get(n).cost().equals(cost.name()))remaining++;
                boolean picked=fetch(w,s,v,p,cost,Math.min(32,remaining));
                construction.replace(s.id(),order.status(picked?"已领材料 · 前往工地":realm.villages().residents().duty(p)));return;
            }
            if(!approach(v,b,supply?4.0:7.5)){construction.replace(s.id(),order.status("步行前往施工点"));duty(p,"携材料前往施工点");return;}
            if(cost!=null){bag.take(cost.name(),1);if(cost==Material.WATER_BUCKET)bag.add("BUCKET",1,16);}
            if(!supply)b.setBlockData(data(place.block()),false);
            v.swingMainHand();realm.villages().residents().energy(p,-2);
        }
        order=order.step();
        if(order.complete()){
            List<Construction.Placement> plan=order.plan();for(int n=0;n<plan.size();n++){var q=plan.get(n);if(q.block().equals("SUPPLY"))continue;
                if(!matches(w.getBlockAt(order.x()+q.dx(),order.y()+q.dy(),order.z()+q.dz()),q)){order=order.rewind(n);break;}
            }
            if(order.complete())agent.delivery=true;
        }
        construction.replace(s.id(),order);duty(p,order.status()+" "+order.progress()+"/"+order.total());
        if(order.complete())plugin.saveNow();
    }
    boolean local(Player p,String id){Site s=realm.villages().site(id);return s!=null&&p.getWorld()==world()&&realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ())==s;}
    void upgrade(Player p,String id,String target){
        var b=realm.villages().building(id,target);World w=world();
        if(b==null||!local(p,id)||!manager(p,id)||w==null||!loaded(w,realm.villages().site(id))){p.sendMessage("§c须进入聚落且拥有管理权限、加载工地。");return;}
        if(b.level()>=3){p.sendMessage("§e已达到三级。");return;}
        for(int x=b.x()-b.halfX();x<=b.x()+b.halfX();x++)for(int z=b.z()-b.halfZ();z<=b.z()+b.halfZ();z++)
            if(!realm.canBuild(p.getUniqueId(),x,z)&&!p.hasPermission("britannia.admin")){p.sendMessage("§c建筑位于无权限城堡区。");return;}
        for(var place:b.upgradePlan())if(!place.block().equals("SUPPLY")){
            Block at=w.getBlockAt(b.x()+place.dx(),b.y()+place.dy(),b.z()+place.dz());
            if(!at.getType().isAir()&&!at.getBlockData().matches(data(place.block()))||!at.getRelative(BlockFace.DOWN).getType().isSolid()&&place.block().startsWith("BED_")){p.sendMessage("§c升级床位空间被占用或缺少地板。");return;}
        }
        if(realm.villages().construction().upgrade(id,b)){plugin.saveNow();p.sendMessage("§a升级已加入村庄建造队列。");}else p.sendMessage("§c该建筑正在升级或队列已满。");
    }
    List<String> starterIssues(Player p,int x,int y,int z){
        World w=p.getWorld();List<String> issues=new ArrayList<>();boolean flat=true,clear=true,permission=true;
        if(y<=w.getMinHeight()||y+5>=w.getMaxHeight())return List.of("高度超出可建造范围");
        for(int a=-2;a<=2;a++)for(int b=-3;b<=3;b++){
            if(!natural(w.getBlockAt(x+a,y,z+b).getType()))flat=false;
            if(!realm.canBuild(p.getUniqueId(),x+a,z+b))permission=false;
            for(int h=1;h<=5;h++){Block block=w.getBlockAt(x+a,y+h,z+b);if(!block.isPassable()||block.isLiquid())clear=false;}
        }
        if(!flat)issues.add("地面不平整：需要5×7格自然地面");
        if(!clear)issues.add("上方5格需无建筑、树干或积水");
        if(!permission)issues.add("部分场地位于无权限城堡区");
        return List.copyOf(issues);
    }
    void starter(World w,Site s,int y){int x=s.x(),z=s.z();
        for(var q:Construction.starterPlan())w.getBlockAt(x+q.dx(),y+q.dy(),z+q.dz()).setBlockData(data(q.block()),false);
        realm.villages().construction().starter(s.id(),x,y,z);warehouse(w,s,true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void assault(EntityDamageByEntityEvent e){
        if(!(e.getEntity() instanceof Villager v)||person(v)==null)return;
        Player attacker=e.getDamager() instanceof Player p?p:e.getDamager() instanceof Projectile projectile&&projectile.getShooter() instanceof Player p?p:null;
        if(attacker==null||attacker.getGameMode()!=GameMode.SURVIVAL||e.getFinalDamage()<=0)return;
        String id=village(v);Map<UUID,Long> wanted=aggressors.computeIfAbsent(id,k->new HashMap<>());long now=System.currentTimeMillis();
        if(wanted.getOrDefault(attacker.getUniqueId(),0L)<now)attacker.sendMessage("§c你袭击了 "+realm.villages().name(id)+" 的居民！当地卫兵会追捕你。");
        wanted.put(attacker.getUniqueId(),now+60000);
    }
    private void dead(Villager v){String id=village(v);Integer slot=v.getPersistentDataContainer().get(slotKey,PersistentDataType.INTEGER);
        if(id!=null&&slot!=null&&realm.villages().residentDeath(id,slot)){agents.remove(v.getUniqueId());plugin.saveNow();}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void death(EntityDeathEvent e){if(e.getEntity() instanceof Villager v){Person p=person(v);if(p!=null)for(var t:realm.villages().residents().pack(p).contents())e.getDrops().add(new ItemStack(Material.valueOf(t.material()),t.amount()));dead(v);}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void transform(EntityTransformEvent e){if(e.getEntity() instanceof Villager v&&village(v)!=null){Person p=person(v);if(p!=null)for(var t:realm.villages().residents().pack(p).contents())v.getWorld().dropItemNaturally(v.getLocation(),new ItemStack(Material.valueOf(t.material()),t.amount()));dead(v);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void spawn(CreatureSpawnEvent e){
        if(e.getLocation().getWorld()!=world())return;
        if(e.getEntityType()==EntityType.IRON_GOLEM&&e.getSpawnReason()!=CreatureSpawnEvent.SpawnReason.CUSTOM&&e.getSpawnReason()!=CreatureSpawnEvent.SpawnReason.BUILD_IRONGOLEM)e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void breed(EntityBreedEvent e){if(village(e.getMother())!=null||village(e.getFather())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void residentClick(PlayerInteractEntityEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||!(e.getRightClicked() instanceof Villager v))return;
        Person p=person(v);if(p==null)return;e.setCancelled(true);ui.person(e.getPlayer(),p.county(),p.slot());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(EntityMoveEvent e){
        if(!(e.getEntity() instanceof Villager v))return;String id=village(v);if(id==null)return;Site s=realm.villages().site(id);
        if(v.isSleeping()&&e.getFrom().distanceSquared(e.getTo())>.04)v.wakeup();
        if(s!=null&&(Math.abs(e.getTo().getX()-s.x())>R-1||Math.abs(e.getTo().getZ()-s.z())>R-1))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void change(EntityChangeBlockEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void career(VillagerCareerChangeEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void warehouseBreak(org.bukkit.event.block.BlockBreakEvent e){
        if(e.getBlock().getState() instanceof Container b&&b.getPersistentDataContainer().has(warehouseKey,PersistentDataType.STRING)){e.setCancelled(true);e.getPlayer().sendMessage("§e村庄建造仓库不可拆除。");}
    }
}
