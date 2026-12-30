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
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import java.util.*;

/** Residents keep their vanilla brains and navigation; their role-specific target, work and rest schedules are managed here. */
final class ResidentService implements Listener {
    private final BritanniaPlugin plugin;private final Geography geography;private final Realm realm;private final VillageService villages;private final MedievalUI ui;
    private final NamespacedKey residentKey,slotKey,jobKey,tradeDayKey,warehouseKey,workChestKey,starterSuppliesKey,wandKey;
    private final Map<UUID,Agent> agents=new HashMap<>();
    private final Map<String,Location> warehouses=new HashMap<>(),workboxes=new HashMap<>();
    private final Map<UUID,Location> woodFirst=new HashMap<>(),woodSecond=new HashMap<>();
    private final Map<String,Map<UUID,Long>> aggressors=new HashMap<>();
    private static final int R=VillageEconomy.RADIUS;
    private static class Agent {Location target,resource,replant;Material seed;double climbGoal=Double.NaN;String phase="",post="",haulDestination="";boolean resting,delivery;long step;Job job;Location pathBlock,pathEnd,lastPosition,face;int stalled,workTicks,handoffTries;Set<Location> rejected=new HashSet<>();}
    ResidentService(BritanniaPlugin plugin,Geography geography,Realm realm,VillageService villages,MedievalUI ui){
        this.plugin=plugin;this.geography=geography;this.realm=realm;this.villages=villages;this.ui=ui;
        residentKey=new NamespacedKey(plugin,"village_resident");slotKey=new NamespacedKey(plugin,"resident_slot");
        jobKey=new NamespacedKey(plugin,"resident_job");tradeDayKey=new NamespacedKey(plugin,"trade_day");warehouseKey=new NamespacedKey(plugin,"village_warehouse");workChestKey=new NamespacedKey(plugin,"workplace_chest");starterSuppliesKey=new NamespacedKey(plugin,"starter_supplies");wandKey=new NamespacedKey(plugin,"woodzone_wand");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::sync,60,200);
        Bukkit.getScheduler().runTaskTimer(plugin,this::act,80,30);
        Bukkit.getScheduler().runTaskTimer(plugin,this::climbTick,81,1);
        Bukkit.getScheduler().runTaskTimer(plugin,this::holdWork,82,1);
    }
    private World world(){return Bukkit.getWorld(plugin.getConfig().getString("world","britannia_castles"));}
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
        return w.getEntitiesByClass(Villager.class).stream().filter(e->s.id().equals(village(e))).toList();
    }
    void sync(){
        World w=world();if(w==null)return;
        for(Site s:realm.villages().sites()){
            if(!loaded(w,s)){realm.villages().unload(s.id());continue;}
            ensureBase(w,s);realm.villages().reconcile(s.id());realm.villages().physicalFood(s.id(),physicalFood(w,s));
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
        case MINER,BUILDER->Villager.Profession.MASON;case HAULER->Villager.Profession.SHEPHERD;case GUARD->Villager.Profession.ARMORER;case UNEMPLOYED->Villager.Profession.NITWIT;
    };}
    private void setup(Villager v,Person p){
        v.setAI(true);v.setAware(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setInvulnerable(false);v.setCanPickupItems(false);
        v.getPathfinder().setCanOpenDoors(true);v.getPathfinder().setCanPassDoors(true);
        String old=v.getPersistentDataContainer().get(jobKey,PersistentDataType.STRING);
        int day=realm.villages().village(p.county()).days();
        Integer last=v.getPersistentDataContainer().get(tradeDayKey,PersistentDataType.INTEGER);
        if(!p.job().name().equals(old)||last==null||last!=day){
            v.setProfession(nativeProfession(p.job()));v.setVillagerLevel(2);v.setVillagerExperience(10);
            v.setRecipes(List.of());v.getPersistentDataContainer().set(jobKey,PersistentDataType.STRING,p.job().name());v.getPersistentDataContainer().set(tradeDayKey,PersistentDataType.INTEGER,day);
        }
        if(v.getEquipment()!=null)v.getEquipment().setItemInMainHandDropChance(0);
        v.setCustomName("§e"+p.name()+" §7· §f"+p.job().label);v.setCustomNameVisible(true);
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
            if(!beds.isEmpty()){var roster=realm.villages().residents().people(s.id(),realm.villages().village(s.id()).population());int index=-1;for(int i=0;i<roster.size();i++)if(roster.get(i).slot()==p.slot()){index=i;break;}
                if(index>=0&&index<beds.size())return beds.get(index).clone().add(.5,0,.5);}
            return safe(w,s,s.x()-2+p.slot()%5,s.z()-4);
        }
        if(phase.equals("social"))return safe(w,s,s.x()+((p.slot()*7+(int)a.step)%13)-6,s.z()+((p.slot()*5+(int)a.step)%13)-6);
        var work=realm.villages().workplace(p);
        if(work!=null){if(work.type().farm())return safe(w,s,work.x(),work.z()-work.halfZ()-1);
            if(p.job()==Job.GUARD){int[][] patrol={{0,-15},{15,0},{0,15},{-15,0}};int[] off=patrol[(int)((a.step/8+p.slot())%4)];return safe(w,s,s.x()+off[0],s.z()+off[1]);}
            return safe(w,s,work.x(),work.z()+work.halfZ()+1);}
        return safe(w,s,s.x()+p.slot()%5-2,s.z()+5);
    }
    private Residents people(){return realm.villages().residents();}
    private void act(){
        World w=world();if(w==null)return;
        for(UUID uuid:new ArrayList<>(agents.keySet())){
            if(!(Bukkit.getEntity(uuid) instanceof Villager v)||!v.isValid())continue;
            Person p=person(v);if(p==null)continue;Site s=realm.villages().site(p.county());if(s==null||!loaded(w,s))continue;
            Agent a=agents.get(uuid);a.step++;a.climbGoal=Double.NaN;
            if(a.job!=p.job()||!a.post.equals(p.post())){
                a.job=p.job();a.post=p.post();a.target=null;a.resource=null;a.replant=null;a.climbGoal=Double.NaN;a.haulDestination="";a.delivery=!people().pack(p).empty();setup(v,p);equip(v,null,p);
            }
            if(a.step%12==0){people().hunger(p,-2);if(p.hunger()==0)v.damage(1);}
            if(v.isTrading()){v.getPathfinder().stopPathfinding();continue;}
            long time=w.getTime();boolean night=time>=12500&&time<23000;
            if(p.stamina()<=22)a.resting=true;if(a.resting&&p.stamina()>=90)a.resting=false;
            var work=realm.villages().workplace(p);
            boolean needsFood=p.hunger()<=45,rest=(night&&p.job()!=Job.GUARD)||a.resting;
            // Miners must physically ascend the ladder before going to meals, beds or a chest.
            if(work!=null&&work.type()==Construction.Type.MINE&&insideMine(v,work)&&(needsFood||rest||a.delivery||toolInPack(p,Job.MINER)==null)){
                climbMine(v,work,work.y()+1.15);duty(p,"沿矿井梯子返回地面");continue;
            }
            if(needsFood){if(v.isSleeping())v.wakeup();if(eat(w,s,v,p))continue;if(p.hunger()<=15){duty(p,"饥饿 · 缺少口粮");continue;}}
            if(rest){
                if(!a.phase.equals("rest")||a.target==null||a.step%20==0){a.phase="rest";a.target=destination(w,s,p,a,"rest");}
                if(v.isSleeping()){v.getPathfinder().stopPathfinding();people().energy(p,5);duty(p,"睡眠 · 恢复体力");continue;}
                if(a.target==null||!Tag.BEDS.isTagged(a.target.getBlock().getType())){duty(p,"缺少可用床位");continue;}
                if(v.getLocation().distanceSquared(a.target)<1.8&&approach(v,a.target.getBlock(),2.5)){try{v.getPathfinder().stopPathfinding();v.sleep(a.target);}catch(IllegalArgumentException ignored){}duty(p,v.isSleeping()?"睡眠 · 恢复体力":"等待可用床位");}
                else{approach(v,a.target.getBlock(),1.6);duty(p,"返回床位");}continue;
            }
            if(v.isSleeping())v.wakeup();
            if((p.job()==Job.FARMER||p.job()==Job.HAULER)&&a.step%10==0&&bakeAtStorage(w,s,v,p,work))continue;
            if(!a.phase.equals("work")){a.phase="work";a.target=null;}
            if(p.job()==Job.UNEMPLOYED){duty(p,"待业 · 需要空缺岗位");if(a.delivery){if(depositCentral(w,s,v,p,1))a.delivery=false;}else if(a.target==null||a.step%12==0){a.target=destination(w,s,p,a,"social");if(a.target!=null)v.getPathfinder().moveTo(a.target,.8);}continue;}
            if(work==null){v.getPathfinder().stopPathfinding();duty(p,"岗位建筑尚未就绪");continue;}
            if(p.job()==Job.HAULER){haul(w,s,v,p,a);continue;}
            if(a.delivery){if(deliverWork(w,s,v,p,work))a.delivery=false;continue;}
            if(requiresTool(p.job())&&!ensureTool(w,s,v,p,work))continue;
            switch(p.job()){
                case BUILDER -> {if(a.step%Math.max(1,3-p.aptitude(Job.BUILDER)/40-(work.level()-1))==0)build(w,s,v,p);}
                case FARMER -> {if(a.step%2==0)farm(w,s,v,p,work);}
                case GUARD -> guard(v,p,s,work);
                case WOODCUTTER -> {if(a.step%Math.max(1,4-p.aptitude(Job.WOODCUTTER)/30-(work.level()-1))==0)harvest(w,s,v,p,work,a);}
                case MINER -> {if(a.step%Math.max(1,4-p.aptitude(Job.MINER)/30-(work.level()-1))==0)mine(w,s,v,p,work,a);}
                default -> {}
            }
        }
    }
    private void farm(World w,Site s,Villager v,Person p,Construction.Building work){
        Backpack bag=people().pack(p);Agent agent=agents.get(v.getUniqueId());
        Construction.Crop crop=work.type().crop();Material seed=Material.valueOf(crop.seed),plant=Material.valueOf(crop.plant),output=Material.valueOf(crop.output);
        Block best=null;boolean harvest=false;double distance=Double.MAX_VALUE;boolean manual=manualBuilt(s,work);
        for(int x=work.x()-work.halfX();x<=work.x()+work.halfX();x++)for(int z=work.z()-work.halfZ();z<=work.z()+work.halfZ();z++)for(int dy=manual?-3:0;dy<=(manual?6:0);dy++){
            if(realm.protectedBlock(x,z))continue;
            Block ground=w.getBlockAt(x,work.y()+dy,z),b=ground.getRelative(BlockFace.UP);
            if(b.getState() instanceof Container)continue;
            int lx=x-work.x(),lz=z-work.z();int u0=switch(work.rotation()){case 1->lz;case 2->-lx;case 3->-lz;default->lx;},v0=switch(work.rotation()){case 1->-lx;case 2->-lz;case 3->lx;default->lz;};boolean ripe=false,empty=false;
            if(crop.farmland()){
                if(ground.getType()==Material.FARMLAND){
                    empty=b.getType().isAir();
                    ripe=!crop.fruit()&&b.getType()==plant&&b.getBlockData() instanceof Ageable age&&age.getAge()==age.getMaximumAge();
                }
                if(crop.fruit()&&b.getType()==(crop==Construction.Crop.MELON?Material.MELON:Material.PUMPKIN))ripe=true;
            }else if((manual||crop.plantingCell(u0,v0))&&(ground.getType()==Material.DIRT||ground.getType()==Material.GRASS_BLOCK||ground.getType()==Material.SAND)){
                empty=b.getType().isAir()&&(crop!=Construction.Crop.CANE||List.of(BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST).stream().anyMatch(f->ground.getRelative(f).getType()==Material.WATER));
                if(crop==Construction.Crop.CANE&&b.getType()==plant&&b.getRelative(BlockFace.UP).getType()==plant){
                    b=b.getRelative(BlockFace.UP);while(b.getRelative(BlockFace.UP).getType()==plant)b=b.getRelative(BlockFace.UP);ripe=true;
                }
                if(crop==Construction.Crop.BERRY&&b.getType()==plant&&b.getBlockData() instanceof Ageable age&&age.getAge()==age.getMaximumAge())ripe=true;
            }
            int dx=x-work.x(),dz=z-work.z(),u=work.rotation()%2==0?dx:dz,zz=switch(work.rotation()){case 1->-dx;case 2->-dz;case 3->dx;default->dz;};if(Math.abs(u)==work.rx()&&zz==-work.rz())continue;
            if(!ripe&&!empty)continue;
            double d=v.getLocation().distanceSquared(b.getLocation());
            if(best==null||ripe&&!harvest||ripe==harvest&&d<distance){best=b;harvest=ripe;distance=d;}
        }
        if(best==null){duty(p,"农场 · 等待成熟");return;}
        if(!harvest){
            if(bag.count(seed.name())==0){fetchWork(w,s,v,p,work,seed,8);return;}
            if(!approach(v,best,3.5)){duty(p,"前往所属农场");return;}
            bag.take(seed.name(),1);best.setType(plant,true);people().energy(p,-1);v.swingMainHand();duty(p,"播种 · "+work.type().label);return;
        }
        if(!approach(v,best,3.5)){duty(p,"前往收获");return;}
        Map<Material,Integer> drops=new EnumMap<>(Material.class);
        if(crop==Construction.Crop.BERRY)drops.put(output,2+java.util.concurrent.ThreadLocalRandom.current().nextInt(2));
        else for(ItemStack drop:best.getDrops())drops.merge(drop.getType(),drop.getAmount(),Integer::sum);
        if(drops.isEmpty())drops.put(output,1);
        // Only increase consumable plant output; preserve vanilla seed drops.
        if(Math.random()<Math.min(1,p.aptitude(Job.FARMER)/100.0+(work.level()-1)*.15))drops.merge(output,1,Integer::sum);
        if(Math.random()<Math.max(0,p.aptitude(Job.FARMER)-60)/100.0)drops.merge(output,1,Integer::sum);
        Backpack trial=Backpack.decode(bag.encode());for(var e:drops.entrySet())if(trial.add(e.getKey().name(),e.getValue(),e.getKey().getMaxStackSize())!=e.getValue()){agent.delivery=true;return;}
        for(var e:drops.entrySet())bag.add(e.getKey().name(),e.getValue(),e.getKey().getMaxStackSize());
        if(crop==Construction.Crop.BERRY){Ageable age=(Ageable)best.getBlockData();age.setAge(1);best.setBlockData(age,true);}
        else best.setType(Material.AIR,true);
        v.swingMainHand();people().energy(p,-2);realm.villages().activity(s.id(),true,Math.max(1,drops.getOrDefault(output,0)),2);
        agent.delivery=true;duty(p,"收获 · 运往岗位箱");
    }
    private boolean friendly(Site s,Player p){return realm.villageManager(p.getUniqueId(),s.id())||realm.villages().workplaces().friendly(s.id(),p.getUniqueId());}
    private boolean validPlayer(Site s,Player q){
        if(q.isDead()||q.getGameMode()!=GameMode.SURVIVAL||Math.abs(q.getLocation().getX()-s.x())>R-1||Math.abs(q.getLocation().getZ()-s.z())>R-1)return false;
        var mode=realm.villages().workplaces().mode(s.id());if(mode==Workplaces.GuardMode.MONSTERS)return false;
        boolean hostile=aggressors.getOrDefault(s.id(),Map.of()).getOrDefault(q.getUniqueId(),0L)>System.currentTimeMillis();
        return hostile||mode==Workplaces.GuardMode.NON_FRIENDLY&&!friendly(s,q);
    }
    private void guard(Villager v,Person p,Site s,Construction.Building work){
        Material tool=toolInPack(p,Job.GUARD);if(tool==null)return;
        LivingEntity target=v.getNearbyEntities(18,8,18).stream().filter(e->e instanceof Monster||e instanceof Player q&&validPlayer(s,q)).filter(e->Math.abs(e.getLocation().getX()-s.x())<R&&Math.abs(e.getLocation().getZ()-s.z())<R).map(e->(LivingEntity)e).min(Comparator.comparingDouble(e->e.getLocation().distanceSquared(v.getLocation()))).orElse(null);
        Agent agent=agents.get(v.getUniqueId());
        if(target==null){if(agent.target==null||agent.step%8==0){agent.target=destination(v.getWorld(),s,p,agent,"work");if(agent.target!=null)v.getPathfinder().moveTo(agent.target,1.0);}if(agent.step%8==0)people().energy(p,-1);duty(p,"巡逻 · "+realm.villages().workplaces().mode(s.id()).label);return;}
        double d=v.getLocation().distanceSquared(target.getLocation());boolean bow=tool==Material.BOW;
        if(bow&&people().pack(p).count("ARROW")==0){fetchWork(v.getWorld(),s,v,p,work,Material.ARROW,16);return;}
        if(v.hasLineOfSight(target)&&d<=(bow?144:6)){
            double buff=1+p.aptitude(Job.GUARD)/100.0;v.swingMainHand();
            if(bow){people().pack(p).take("ARROW",1);var dir=target.getEyeLocation().toVector().subtract(v.getEyeLocation().toVector()).normalize();Arrow arrow=v.getWorld().spawnArrow(v.getEyeLocation(),dir,1.8f,1f);arrow.setShooter(v);arrow.setDamage(2*buff);arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}
            else{double base=tool.name().startsWith("NETHERITE")?8:tool.name().startsWith("DIAMOND")?7:tool.name().startsWith("IRON")?6:4;target.damage(base*buff+work.level()-1+Math.min(6,realm.villages().buildings(s.id()).stream().filter(b->b.type().castle()).mapToInt(Construction.Building::level).sum()),v);}
            wearTool(v,p,tool);people().energy(p,-3);duty(p,"战斗 · "+(target instanceof Player?"敌对玩家":"怪物"));
        }else{duty(p,"追击目标");v.getPathfinder().moveTo(target.getLocation(),1.2);}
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
            boolean safe=true;for(int iX=-1;iX<=1;iX++)for(int iZ=-1;iZ<=1;iZ++)if(realm.protectedBlock(x+iX,z+iZ))safe=false;if(!safe)continue;
            Plot plot=survey(w,x,z,1,1);if(plot.grade()==null)continue;
            if(realm.villages().buildings(s.id()).stream().anyMatch(q->Math.abs(x-q.x())<=q.halfX()+1&&Math.abs(z-q.z())<=q.halfZ()+1))continue;
            gradeNow(w,x,z,plot.grade());int floor=plot.grade().y();
            for(var q:Construction.blueprint(Construction.Type.STOREHOUSE,geography.regionalStyle(s.county())))w.getBlockAt(x+q.dx(),floor+q.dy(),z+q.dz()).setBlockData(data(q.block()),false);
            b=w.getBlockAt(x,floor+1,z);if(b.getState() instanceof Chest c){c.getPersistentDataContainer().set(warehouseKey,PersistentDataType.STRING,s.id());c.setCustomName("§6"+s.name()+" · 仓库（初始）");c.update(true,false);}
            warehouses.put(s.id(),b.getLocation());return b;
        }return null;
    }
    private List<Block> stores(World w,Site s){
        List<Block> list=new ArrayList<>();for(var o:realm.villages().construction().orders(s.id()))if(o.complete()&&!o.upgrade()&&(o.type()==Construction.Type.STOREHOUSE||o.type()==Construction.Type.GRANARY)){
            for(var pos:o.plan())if(pos.block().equals("CHEST")||pos.block().equals("BARREL")){Block b=w.getBlockAt(o.x()+pos.dx(),o.y()+pos.dy(),o.z()+pos.dz());if(b.getType().name().equals(pos.block()))list.add(b);}
        }
        for(var b:realm.villages().buildings(s.id()))if(b.type()==Construction.Type.STOREHOUSE||b.type()==Construction.Type.GRANARY){
            if(b.level()>1)for(int dx=-b.halfX();dx<=b.halfX();dx++)for(int dz=-b.halfZ();dz<=b.halfZ();dz++){Block block=w.getBlockAt(b.x()+dx,b.y()+1,b.z()+dz);if(block.getType()==Material.BARREL&&!list.contains(block))list.add(block);}
        }
        Block first=warehouse(w,s,true);if(first!=null&&!list.contains(first))list.add(first);return list;
    }
    private int room(Inventory inv,Material mat){int n=0;for(ItemStack t:inv.getStorageContents())if(t==null||t.getType().isAir())n+=mat.getMaxStackSize();else if(t.isSimilar(new ItemStack(mat)))n+=Math.max(0,mat.getMaxStackSize()-t.getAmount());return n;}
    private boolean approach(Villager v,Block b,double reach){return approach(v,b,reach,1.0);}
    private void face(Villager v,Location target){
        var delta=target.toVector().subtract(v.getEyeLocation().toVector());if(delta.lengthSquared()<.01)return;
        float yaw=(float)Math.toDegrees(Math.atan2(-delta.getX(),delta.getZ())),pitch=(float)-Math.toDegrees(Math.atan2(delta.getY(),Math.hypot(delta.getX(),delta.getZ())));
        v.setRotation(yaw,pitch);
    }
    private void holdWork(){
        for(var e:agents.entrySet()){Agent a=e.getValue();if(a.workTicks<=0)continue;a.workTicks--;
            if(Bukkit.getEntity(e.getKey()) instanceof Villager v&&v.isValid()&&!v.isSleeping()&&a.face!=null){v.getPathfinder().stopPathfinding();face(v,a.face);}
        }
    }
    private boolean approach(Villager v,Block b,double reach,double speed){
        Location loc=b.getLocation().add(.5,.5,.5);Agent agent=agents.get(v.getUniqueId());
        // Lower working surfaces require real line of sight; tall walls may be worked from above/below within reach.
        boolean tall=reach>5.5;
        if(v.getEyeLocation().distanceSquared(loc)<=reach*reach&&(tall||clearAccess(v.getEyeLocation(),b))){
            v.getPathfinder().stopPathfinding();face(v,loc);
            if(agent!=null){agent.workTicks=31;agent.face=loc;agent.pathBlock=null;agent.rejected.clear();}
            return true;
        }
        if(agent!=null){
            agent.workTicks=0;
            if(!b.getLocation().equals(agent.pathBlock)){agent.pathBlock=b.getLocation();agent.pathEnd=null;agent.stalled=0;agent.lastPosition=null;agent.rejected.clear();}
            else if(agent.lastPosition!=null&&agent.lastPosition.distanceSquared(v.getLocation())<.12)agent.stalled++;else agent.stalled=0;
            agent.lastPosition=v.getLocation();
            // Keep the existing route while it is succeeding. Repeatedly resetting it caused jitter.
            if(agent.pathEnd!=null&&agent.stalled<3&&v.getPathfinder().hasPath())return false;
            if(agent.pathEnd!=null&&agent.stalled>=3){agent.rejected.add(agent.pathEnd);agent.pathEnd=null;agent.stalled=0;v.getPathfinder().stopPathfinding();}
            if(agent.rejected.size()>32)agent.rejected.clear();
        }
        World w=b.getWorld();List<Location> options=new ArrayList<>();
        int radius=reach<2?2:5;
        for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)for(int dy=-7;dy<=2;dy++){
            int yy=b.getY()+dy;if(yy<=w.getMinHeight()||yy>=w.getMaxHeight()-2)continue;
            Block feet=w.getBlockAt(b.getX()+dx,yy,b.getZ()+dz);
            boolean stand=feet.isPassable()&&feet.getRelative(BlockFace.UP).isPassable()&&feet.getRelative(BlockFace.DOWN).getType().isSolid()&&feet.getType()!=Material.WATER;
            if(!stand)continue;
            Location candidate=feet.getLocation().add(.5,0,.5);
            if(agent!=null&&agent.rejected.contains(candidate))continue;
            if(candidate.clone().add(0,1.4,0).distanceSquared(loc)<=reach*reach&&(tall||clearAccess(candidate.clone().add(0,1.4,0),b)))options.add(candidate);
        }
        options.sort(Comparator.comparingDouble(q->q.distanceSquared(v.getLocation())));
        int tried=0;for(Location target:options){if(tried++>=36)break;
            if(v.getPathfinder().moveTo(target,speed)){if(agent!=null)agent.pathEnd=target;return false;}
            if(agent!=null)agent.rejected.add(target);
        }
        if(agent!=null)agent.rejected.clear();return false;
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
    /** Bootstrap real starter workplace pads only on clear dry ground; other positions come from blueprints. */
    private void ensureBase(World w,Site s){
        Block store=warehouse(w,s,true);var works=realm.villages().workplaces();
        if(store!=null){
            String k=VillageEconomy.baseId(Construction.Type.STOREHOUSE);
            if(works.anchor(s.id(),k)==null)works.anchor(s.id(),new Workplaces.Anchor(k,Construction.Type.STOREHOUSE,store.getX(),store.getY()-1,store.getZ(),1,1));
            if(store.getState() instanceof Chest chest&&!chest.getPersistentDataContainer().has(starterSuppliesKey,PersistentDataType.BYTE)){
                int pop=Math.max(3,realm.villages().village(s.id()).population());
                chest.getPersistentDataContainer().set(starterSuppliesKey,PersistentDataType.BYTE,(byte)1);chest.update();
                storage(store).addItem(new ItemStack(Material.BREAD,Math.min(64,pop*8)),new ItemStack(Material.WHEAT_SEEDS,16),new ItemStack(Material.WOODEN_SWORD),new ItemStack(Material.WOODEN_AXE),new ItemStack(Material.WOODEN_PICKAXE),new ItemStack(Material.LADDER,16),new ItemStack(Material.WATER_BUCKET),new ItemStack(Material.OAK_PLANKS,48),new ItemStack(Material.COBBLESTONE,24),new ItemStack(Material.DIRT,24),new ItemStack(Material.CHEST));
            }
        }
        for(var type:List.of(Construction.Type.WORKSHOP,Construction.Type.GUARDHOUSE,Construction.Type.FARM)){
            String id=VillageEconomy.baseId(type);if(works.anchor(s.id(),id)!=null)continue;
            if(type==Construction.Type.FARM&&realm.villages().buildings(s.id()).stream().anyMatch(b->b.type().farm()))continue;
            Workplaces.Anchor candidate=findPad(w,s,id,type);if(candidate==null)continue;
            int x=candidate.x(),y=candidate.y(),z=candidate.z();
            for(var q:Construction.blueprint(type,geography.regionalStyle(s.county()))){
                Block at=w.getBlockAt(x+q.dx(),y+q.dy(),z+q.dz());at.setBlockData(data(q.block()),false);
                if(q.block().equals("FARMLAND"))at.getRelative(BlockFace.UP).setType(Material.WHEAT,false);
            }
            if(type==Construction.Type.GUARDHOUSE){Block b=w.getBlockAt(x,y+1,z);if(storage(b)!=null)storage(b).addItem(new ItemStack(Material.WOODEN_SWORD));}
            works.anchor(s.id(),candidate);plugin.saveNow();
        }
        for(var b:realm.villages().buildings(s.id()))if(Workplaces.job(b.type())!=Job.UNEMPLOYED){
            Block box=workChest(w,s,b);boolean hasStructure=box!=null&&storage(box)!=null;
            if(b.type().farm()){
                boolean ground=false;for(int x=b.x()-b.halfX();x<=b.x()+b.halfX()&&!ground;x++)for(int z=b.z()-b.halfZ();z<=b.z()+b.halfZ();z++){
                    for(int dy=manualBuilt(s,b)?-3:0;dy<=(manualBuilt(s,b)?6:0);dy++){Material mat=w.getBlockAt(x,b.y()+dy,z).getType();if(b.type().crop().farmland()?mat==Material.FARMLAND:mat==Material.DIRT||mat==Material.GRASS_BLOCK||mat==Material.SAND){ground=true;break;}}
                }hasStructure&=ground;
            }else if(!b.id().startsWith("base_")&&b.type()!=Construction.Type.MINE&&!manualBuilt(s,b)){
                hasStructure&=w.getBlockAt(b.x(),b.y(),b.z()).getType().isSolid();
            }
            works.active(s.id(),b.id(),hasStructure);
        }
    }
    private Workplaces.Anchor findPad(World w,Site s,String id,Construction.Type type){
        List<Construction.Building> buildings=realm.villages().buildings(s.id());int rx=Construction.halfX(type,Construction.Style.THATCH),rz=Construction.halfZ(type,Construction.Style.THATCH);
        for(int r=5;r<=38;r++)for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            int xx=s.x()+x,zz=s.z()+z;
            if(buildings.stream().anyMatch(b->Math.abs(xx-b.x())<=b.halfX()+rx+1&&Math.abs(zz-b.z())<=b.halfZ()+rz+1)||markedNear(xx,zz,s))continue;
            if(realm.villages().construction().orders(s.id()).stream().anyMatch(o->!o.complete()&&Math.abs(xx-o.x())<=o.halfX()+rx+1&&Math.abs(zz-o.z())<=o.halfZ()+rz+1))continue;
            int y=surface(w,xx,zz);
            boolean clear=true;
            for(int dx=-rx;dx<=rx;dx++)for(int dz=-rz;dz<=rz;dz++)if(realm.protectedBlock(xx+dx,zz+dz))clear=false;
            if(!clear)continue;Plot survey=survey(w,xx,zz,rx,rz);
            if(survey.grade()!=null){gradeNow(w,xx,zz,survey.grade());return new Workplaces.Anchor(id,type,xx,survey.grade().y(),zz,rx,rz);}
        }return null;
    }
    private boolean manualBuilt(Site s,Construction.Building b){return b.id().startsWith("built_")&&realm.villages().construction().orders(s.id()).stream().anyMatch(o->("built_"+o.id()).equals(b.id())&&o.complete()&&!o.upgrade()&&o.manual());}
    private Block workChest(World w,Site s,Construction.Building b){
        if(b.type()==Construction.Type.STOREHOUSE&&b.id().startsWith("base_"))return warehouse(w,s,true);
        String key=s.id()+"|"+b.id();Location cached=workboxes.get(key);
        if(cached!=null&&cached.getBlock().getState() instanceof Container c&&key.equals(c.getPersistentDataContainer().get(workChestKey,PersistentDataType.STRING)))return cached.getBlock();
        // Completed blueprints contain dedicated chests; initial building pads use their centre.
        Block box=null;
        if(b.id().startsWith("built_")){for(var o:realm.villages().construction().orders(s.id()))if(("built_"+o.id()).equals(b.id())&&o.complete()&&!o.upgrade()){
            for(var q:o.plan())if(q.block().equals("CHEST")||q.block().equals("BARREL")||q.block().equals("TRAPPED_CHEST")){Block candidate=w.getBlockAt(o.x()+q.dx(),o.y()+q.dy(),o.z()+q.dz());if(storage(candidate)!=null){box=candidate;break;}}
        }}
        else if(b.id().startsWith("base_")&&!b.type().farm()){Block candidate=w.getBlockAt(b.x(),b.y()+1,b.z());if(storage(candidate)!=null)box=candidate;}
        if(box==null&&b.type().farm()&&!b.id().startsWith("built_")){
            // Initial/generated field crate stays in its own declared plot.
            Block corner=w.getBlockAt(b.x(),b.y()+1,b.z()+b.halfZ());
            if(corner.getState() instanceof Container)box=corner;
            else if(!realm.protectedBlock(corner.getX(),corner.getZ())&&(corner.getType().isAir()||corner.getType().name().equals(b.type().crop().plant))){
                corner.getRelative(BlockFace.DOWN).setType(Material.DIRT,false);corner.setType(Material.CHEST,false);box=corner;
            }
            for(int dx=-b.halfX()-2;dx<=b.halfX()+2&&box==null;dx++)for(int dz=-b.halfZ()-2;dz<=b.halfZ()+2;dz++){
                if(Math.abs(dx)<=b.halfX()&&Math.abs(dz)<=b.halfZ())continue;
                int x=b.x()+dx,z=b.z()+dz,y=s.generated()?geography.elevation(x,z)+1:w.getHighestBlockYAt(x,z)+1;
                for(int yy=y-1;yy<=y+1;yy++){Block at=w.getBlockAt(x,yy,z);if(at.getState() instanceof Container c&&key.equals(c.getPersistentDataContainer().get(workChestKey,PersistentDataType.STRING))){box=at;break;}}
                if(box!=null)break;
            }
            if(box==null)for(int dx=-b.halfX()-2;dx<=b.halfX()+2&&box==null;dx++)for(int dz=-b.halfZ()-2;dz<=b.halfZ()+2;dz++){
                if(Math.abs(dx)<=b.halfX()&&Math.abs(dz)<=b.halfZ())continue;
                int x=b.x()+dx,z=b.z()+dz,y=s.generated()?geography.elevation(x,z)+1:w.getHighestBlockYAt(x,z)+1;
                Block at=w.getBlockAt(x,y,z);
                if(realm.protectedBlock(x,z)||markedNear(x,z,s)||realm.villages().buildings(s.id()).stream().anyMatch(q->Math.abs(x-q.x())<=q.halfX()&&Math.abs(z-q.z())<=q.halfZ()))continue;
                if(natural(at.getRelative(BlockFace.DOWN).getType())&&(at.getType().isAir()||at.getType()==Material.SHORT_GRASS||at.getType()==Material.FERN)){at.setType(Material.CHEST,false);box=at;break;}
            }
        }
        if(box!=null&&box.getState() instanceof Container c){c.getPersistentDataContainer().set(workChestKey,PersistentDataType.STRING,key);c.setCustomName("§6"+b.name()+" · 岗位物资");c.update(true,false);workboxes.put(key,box.getLocation());}
        return box;
    }
    private boolean hasHauler(Site s){return people().people(s.id(),realm.villages().village(s.id()).population()).stream().anyMatch(p->p.job()==Job.HAULER);}
    private boolean takeFrom(Villager v,Person p,Block b,Material mat,int amount,double speed){
        Inventory inv=b==null?null:storage(b);if(inv==null||CharterService.count(inv,mat)==0)return false;
        duty(p,"领取 "+mat.name()+" · 步行取货");if(!approach(v,b,3,speed))return false;
        Backpack bag=people().pack(p);int n=Math.min(amount,Math.min(CharterService.count(inv,mat),bag.space(mat.name(),mat.getMaxStackSize())));
        if(n<=0)return false;int got=CharterService.take(inv,mat,n);bag.add(mat.name(),got,mat.getMaxStackSize());return got>0;
    }
    private boolean fetchWork(World w,Site s,Villager v,Person p,Construction.Building b,Material mat,int count){
        Block local=workChest(w,s,b);
        if(local!=null&&CharterService.count(storage(local),mat)>0)return takeFrom(v,p,local,mat,count,1);
        return fetch(w,s,v,p,mat,count);
    }
    private boolean reserve(Person p,Material mat){return requiresTool(p.job())&&toolFor(p.job(),mat)||p.job()==Job.GUARD&&mat==Material.ARROW||p.job()==Job.MINER&&mat==Material.LADDER;}
    private boolean unload(Villager v,Person p,Block b,double speed,boolean keepTools){
        if(b==null)return false;Inventory inv=storage(b);if(inv==null)return false;Backpack bag=people().pack(p);
        var goods=bag.contents().stream().filter(t->!keepTools||!reserve(p,Material.valueOf(t.material()))).toList();if(goods.isEmpty())return true;
        if(goods.stream().noneMatch(t->room(inv,Material.valueOf(t.material()))>0)){duty(p,"箱子已满");return false;}
        duty(p,"运送物品到箱子");if(!approach(v,b,3,speed))return false;
        for(var item:goods){Material mat=Material.valueOf(item.material());int n=Math.min(item.amount(),room(inv,mat));if(n<=0)continue;var excess=inv.addItem(new ItemStack(mat,n));int accepted=n-excess.values().stream().mapToInt(ItemStack::getAmount).sum();bag.take(mat.name(),accepted);}
        return bag.contents().stream().noneMatch(t->!keepTools||!reserve(p,Material.valueOf(t.material())));
    }
    private boolean depositCentral(World w,Site s,Villager v,Person p,double speed){return depositCentral(w,s,v,p,speed,false);}
    private boolean depositCentral(World w,Site s,Villager v,Person p,double speed,boolean keepTools){
        Backpack bag=people().pack(p);if(bag.contents().stream().noneMatch(t->!keepTools||!reserve(p,Material.valueOf(t.material()))))return true;
        for(Block b:stores(w,s)){Inventory inv=storage(b);if(inv!=null&&bag.contents().stream().anyMatch(t->(!keepTools||!reserve(p,Material.valueOf(t.material())))&&room(inv,Material.valueOf(t.material()))>0))return unload(v,p,b,speed,keepTools);}
        duty(p,"仓库已满或缺失");return false;
    }
    private boolean deliverWork(World w,Site s,Villager v,Person p,Construction.Building b){
        Block local=workChest(w,s,b);if(local==null){if(!hasHauler(s))return depositCentral(w,s,v,p,1,true);duty(p,"岗位缺少物资箱");return false;}
        return unload(v,p,local,1,true);
    }
    private static boolean requiresTool(Job job){return job==Job.GUARD||job==Job.WOODCUTTER||job==Job.MINER;}
    private static boolean toolFor(Job job,Material m){String name=m.name();return switch(job){case GUARD->name.endsWith("_SWORD")||name.endsWith("_AXE")||m==Material.BOW;case WOODCUTTER->name.endsWith("_AXE");case MINER->name.endsWith("_PICKAXE");default->false;};}
    private static List<Material> tools(Job job){List<Material> out=new ArrayList<>();for(String tier:List.of("NETHERITE","DIAMOND","IRON","STONE","GOLDEN","WOODEN")){if(job==Job.MINER)out.add(Material.valueOf(tier+"_PICKAXE"));else if(job==Job.WOODCUTTER)out.add(Material.valueOf(tier+"_AXE"));else if(job==Job.GUARD){out.add(Material.valueOf(tier+"_SWORD"));out.add(Material.valueOf(tier+"_AXE"));}}if(job==Job.GUARD)out.add(Material.BOW);return out;}
    private Material toolInPack(Person p,Job job){return tools(job).stream().filter(m->people().pack(p).count(m.name())>0).findFirst().orElse(null);}
    private void equip(Villager v,Material tool,Person p){
        if(v.getEquipment()==null)return;if(tool==null){v.getEquipment().setItemInMainHand(new ItemStack(Material.AIR));return;}
        ItemStack display=new ItemStack(tool);if(display.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable damage){damage.setDamage(people().wear(p,tool.name()));display.setItemMeta(damage);}v.getEquipment().setItemInMainHand(display);v.getEquipment().setItemInMainHandDropChance(0);
    }
    private void wearTool(Villager v,Person p,Material tool){if(tool==null||tool.getMaxDurability()<=0)return;int damage=people().wear(p,tool.name())+1;
        if(damage>=tool.getMaxDurability()){people().pack(p).take(tool.name(),1);people().wear(p,tool.name(),0);equip(v,null,p);duty(p,"工具耐久耗尽");}
        else{people().wear(p,tool.name(),damage);equip(v,tool,p);}
    }
    private boolean ensureTool(World w,Site s,Villager v,Person p,Construction.Building b){
        Material tool=toolInPack(p,p.job());if(tool!=null){equip(v,tool,p);return true;}
        Block local=workChest(w,s,b);if(local!=null)for(Material mat:tools(p.job()))if(CharterService.count(storage(local),mat)>0){takeFrom(v,p,local,mat,1,1);return false;}
        for(Block store:stores(w,s))for(Material mat:tools(p.job()))if(CharterService.count(storage(store),mat)>0){takeFrom(v,p,store,mat,1,1);return false;}
        duty(p,"等待配送所需工具");return false;
    }
    private Map<Material,Integer> needs(World w,Site s,Construction.Building b){
        Map<Material,Integer> need=new LinkedHashMap<>();Job job=Workplaces.job(b.type());
        List<Person> workers=people().people(s.id(),realm.villages().village(s.id()).population()).stream().filter(p->p.post().startsWith(b.id()+"@")).toList();if(workers.isEmpty())return need;
        if(job==Job.BUILDER){var order=realm.villages().construction().current(s.id());if(order!=null)for(int i=order.progress();i<Math.min(order.total(),order.progress()+96);i++){
            String material=order.plan().get(i).cost();if(!material.isEmpty())need.merge(Material.valueOf(material),1,(a,c)->Math.min(32,a+c));}}
        if(job==Job.FARMER)need.put(Material.valueOf(b.type().crop().seed),8);
        if(requiresTool(job)){
            Block box=workChest(w,s,b);Inventory local=box==null?null:storage(box);
            for(Person p:workers)if(toolInPack(p,job)==null){
                Material selected=tools(job).stream().filter(m->local!=null&&CharterService.count(local,m)>0||stores(w,s).stream().anyMatch(sh->CharterService.count(storage(sh),m)>0)).findFirst().orElse(tools(job).get(tools(job).size()-1));
                need.merge(selected,1,Integer::sum);
            }
            if(job==Job.GUARD&&(workers.stream().anyMatch(p->toolInPack(p,job)==Material.BOW)||local!=null&&CharterService.count(local,Material.BOW)>0))need.put(Material.ARROW,16);
        }
        if(job==Job.MINER&&realm.villages().workplaces().mine(s.id(),b.id()).progress()<Workplaces.MINE_BLOCKS)need.put(Material.LADDER,Workplaces.MINE_DEPTH);
        need.replaceAll((mat,count)->Math.max(0,count-workers.stream().mapToInt(person->people().pack(person).count(mat.name())).sum()));
        return need;
    }
    private boolean handOff(World w,Site s,Villager carrier,Person p,Construction.Building dest,double speed){
        Backpack from=people().pack(p);
        for(Villager employee:entities(w,s)){
            Person worker=person(employee);if(worker==null||worker.slot()==p.slot()||!worker.post().startsWith(dest.id()+"@")||employee.isSleeping()||employee.getLocation().distanceSquared(carrier.getLocation())>3*3)continue;
            if(!clearAccess(carrier.getEyeLocation(),employee.getLocation().getBlock()))continue;
            Backpack to=people().pack(worker);boolean any=false;
            for(var item:from.contents()){
                Material mat=Material.valueOf(item.material());int n=to.add(item.material(),item.amount(),mat.getMaxStackSize());
                if(n>0){from.take(item.material(),n);any=true;}
            }
            if(any){face(carrier,employee.getEyeLocation());carrier.swingMainHand();duty(p,"当面交付物资给 "+worker.name());return from.empty();}
        }
        return false;
    }
    private void haul(World w,Site s,Villager v,Person p,Agent a){
        double speed=(.82+p.aptitude(Job.HAULER)/100.0*.65)*(1+Math.min(.5,realm.villages().levelSum(s.id(),Construction.Type.STABLE)*.05));Backpack bag=people().pack(p);
        if(!bag.empty()){
            Construction.Building dest=a.haulDestination.isEmpty()?null:realm.villages().building(s.id(),a.haulDestination);
            if(dest!=null){if(handOff(w,s,v,p,dest,speed)){a.haulDestination="";a.handoffTries=0;people().energy(p,-1);return;}
                if(a.handoffTries++<4){Villager nearby=entities(w,s).stream().filter(e->{Person worker=person(e);return worker!=null&&worker.slot()!=p.slot()&&worker.post().startsWith(dest.id()+"@")&&!e.isSleeping()&&e.getLocation().distanceSquared(v.getLocation())<=100;}).min(Comparator.comparingDouble(e->e.getLocation().distanceSquared(v.getLocation()))).orElse(null);
                    if(nearby!=null){a.workTicks=0;v.getPathfinder().moveTo(nearby.getLocation(),speed);duty(p,"步行向同岗位村民交付材料");return;}}
                Block box=workChest(w,s,dest);if(box==null||bag.contents().stream().noneMatch(t->room(storage(box),Material.valueOf(t.material()))>0)){a.haulDestination="";return;}
                if(unload(v,p,box,speed,false)){a.haulDestination="";people().energy(p,-1);}return;}
            if(depositCentral(w,s,v,p,speed))people().energy(p,-1);return;
        }
        List<Construction.Building> works=realm.villages().buildings(s.id()).stream().filter(b->Workplaces.job(b.type())!=Job.UNEMPLOYED&&b.type()!=Construction.Type.STOREHOUSE).toList();
        for(var b:works){Block box=workChest(w,s,b);if(box==null)continue;Inventory inv=storage(box);Map<Material,Integer> need=needs(w,s,b);
            for(var e:need.entrySet()){Material mat=e.getKey();int missing=e.getValue()-CharterService.count(inv,mat);if(missing<=0||room(inv,mat)<=0)continue;
                for(Block source:stores(w,s)){Inventory si=storage(source);if(CharterService.count(si,mat)<=0)continue;
                    if(takeFrom(v,p,source,mat,Math.min(32,Math.min(missing,room(inv,mat))),speed)){a.haulDestination=b.id();a.handoffTries=0;people().energy(p,-1);}return;}
            }
        }
        // Deliver outputs/surplus back to warehouse; no private containers are searched.
        for(var b:works){Block box=workChest(w,s,b);if(box==null)continue;Inventory inv=storage(box);Map<Material,Integer> need=needs(w,s,b);
            Set<Material> seen=EnumSet.noneOf(Material.class);for(ItemStack item:inv.getStorageContents()){if(item==null||!seen.add(item.getType())||!item.isSimilar(new ItemStack(item.getType())))continue;Material mat=item.getType();
                int excess=CharterService.count(inv,mat)-need.getOrDefault(mat,0);
                // A farm keeps replanting seeds; a tool chest always keeps one spare of each proper tool.
                if(toolFor(Workplaces.job(b.type()),mat))excess--;

                if(excess<=0||stores(w,s).stream().noneMatch(sh->room(storage(sh),mat)>0))continue;
                if(takeFrom(v,p,box,mat,Math.min(32,excess),speed)){a.haulDestination="";people().energy(p,-1);}return;
            }
        }
        duty(p,"仓储 · 等待配送任务");
    }
    private List<Block> foodBoxes(World w,Site s){
        Set<Block> boxes=new LinkedHashSet<>(stores(w,s));for(var b:realm.villages().buildings(s.id()))if(b.type().farm()||b.type()==Construction.Type.GRANARY){Block box=workChest(w,s,b);if(box!=null&&storage(box)!=null)boxes.add(box);}
        return List.copyOf(boxes);
    }
    private boolean bakeAtStorage(World w,Site s,Villager v,Person p,Construction.Building work){
        // Minecraft's normal recipe is 3 wheat -> 1 bread. Only convert real stock, never abstract food.
        List<Block> boxes=new ArrayList<>();if(work!=null){Block local=workChest(w,s,work);if(local!=null)boxes.add(local);}for(Block b:stores(w,s))if(!boxes.contains(b))boxes.add(b);
        for(Block b:boxes){Inventory inv=storage(b);if(inv==null||CharterService.count(inv,Material.WHEAT)<3||room(inv,Material.BREAD)==0)continue;
            if(!approach(v,b,3)){duty(p,"前往粮箱制作面包");return true;}
            int n=Math.min(8,Math.min(CharterService.count(inv,Material.WHEAT)/3,room(inv,Material.BREAD)));
            if(n>0){CharterService.take(inv,Material.WHEAT,n*3);inv.addItem(new ItemStack(Material.BREAD,n));v.swingMainHand();duty(p,"制作面包 × "+n);return true;}
        }return false;
    }
    private Map<Material,Integer> foods(){Map<Material,Integer> food=new LinkedHashMap<>();
        food.put(Material.BREAD,35);food.put(Material.BAKED_POTATO,30);food.put(Material.COOKED_BEEF,45);food.put(Material.COOKED_PORKCHOP,45);food.put(Material.COOKED_CHICKEN,35);food.put(Material.APPLE,24);food.put(Material.CARROT,20);food.put(Material.POTATO,14);food.put(Material.BEETROOT,14);food.put(Material.MELON_SLICE,14);food.put(Material.SWEET_BERRIES,12);return food;
    }
    private int physicalFood(World w,Site s){int total=0;for(Block box:foodBoxes(w,s)){Inventory inv=storage(box);if(inv==null)continue;
            for(Material m:foods().keySet())total+=CharterService.count(inv,m);total+=CharterService.count(inv,Material.WHEAT)/3;
        }return total;
    }
    private boolean eat(World w,Site s,Villager v,Person p){
        Backpack bag=people().pack(p);Map<Material,Integer> food=foods();
        for(var entry:food.entrySet())if(bag.count(entry.getKey().name())>0){bag.take(entry.getKey().name(),1);people().hunger(p,entry.getValue());v.swingMainHand();duty(p,"进食 · "+entry.getKey().name());return true;}
        if(bag.count("WHEAT")>=3&&bag.space("BREAD",64)>0){bag.take("WHEAT",3);bag.add("BREAD",1,64);v.swingMainHand();duty(p,"用三份小麦制作面包");return true;}
        List<Block> boxes=foodBoxes(w,s);
        for(var entry:food.entrySet())for(Block box:boxes)if(CharterService.count(storage(box),entry.getKey())>0){
            // Preserve seeds for replanting when this farm uses its edible crop as seed.
            if(realm.villages().buildings(s.id()).stream().anyMatch(b->b.type().farm()&&b.type().crop().seed.equals(entry.getKey().name())&&box.equals(workChest(w,s,b)))&&CharterService.count(storage(box),entry.getKey())<=4)continue;
            takeFrom(v,p,box,entry.getKey(),1,1);duty(p,"前往领取口粮");return true;
        }
        for(Block box:boxes)if(CharterService.count(storage(box),Material.WHEAT)>=3){takeFrom(v,p,box,Material.WHEAT,3,1);duty(p,"领取小麦制作面包");return true;}
        duty(p,"饥饿 · 箱子缺少食物");return false;
    }
    private void harvest(World w,Site s,Villager v,Person p,Construction.Building work,Agent a){
        var zone=realm.villages().workplaces().zone(s.id(),work.id());if(zone==null){duty(p,"等待魔棒指定伐木区");return;}
        Material tool=toolInPack(p,Job.WOODCUTTER);if(tool==null)return;Block best=null;double dist=Double.MAX_VALUE;
        var buildings=realm.villages().buildings(s.id());
        if(a.resource!=null&&Tag.LOGS.isTagged(a.resource.getBlock().getType())&&zone.contains(a.resource.getBlockX(),a.resource.getBlockZ()))best=a.resource.getBlock();
        if(best==null){if(a.step%3!=0)return;
            for(int x=zone.x1();x<=zone.x2();x++)for(int z=zone.z1();z<=zone.z2();z++){
                if(realm.protectedBlock(x,z))continue;boolean occupied=false;for(var b:buildings)if(Math.abs(x-b.x())<=b.halfX()&&Math.abs(z-b.z())<=b.halfZ()){occupied=true;break;}if(occupied)continue;
                int ground=geography.elevation(x,z);for(int y=Math.max(w.getMinHeight()+1,ground);y<=Math.min(w.getMaxHeight()-1,ground+12);y++){Block block=w.getBlockAt(x,y,z);if(!Tag.LOGS.isTagged(block.getType()))continue;
                    double d=v.getLocation().distanceSquared(block.getLocation());if(d<dist){dist=d;best=block;}}
            }
        }
        if(best==null){duty(p,"指定伐木区 · 无可达原木");return;}
        a.resource=best.getLocation();if(!approach(v,best,5.5)){duty(p,"前往指定伐木点");return;}
        if(collectBlock(v,p,best,tool)){a.resource=null;people().energy(p,-2);if(people().pack(p).contents().size()>=5||a.step%9==0)a.delivery=true;duty(p,"伐木 · 原木入背包");}
    }
    private boolean collectBlock(Villager v,Person p,Block b,Material tool){
        if(b.getType().isAir())return true;var drops=b.getDrops(new ItemStack(tool));Backpack bag=people().pack(p),trial=Backpack.decode(bag.encode());
        for(ItemStack drop:drops)if(trial.add(drop.getType().name(),drop.getAmount(),drop.getMaxStackSize())!=drop.getAmount()){agents.get(v.getUniqueId()).delivery=true;return false;}
        for(ItemStack drop:drops)bag.add(drop.getType().name(),drop.getAmount(),drop.getMaxStackSize());
        b.setType(Material.AIR,false);v.swingMainHand();wearTool(v,p,tool);return true;
    }
    private boolean insideMine(Villager v,Construction.Building b){Location l=v.getLocation();return Math.abs(l.getX()-b.x())<2.5&&Math.abs(l.getZ()-b.z())<2.5&&l.getY()<b.y()+.8;}
    private void climbMine(Villager v,Construction.Building b,double goalY){
        Agent a=agents.get(v.getUniqueId());if(a!=null)a.climbGoal=goalY;
        moveLadder(v,b,goalY);
    }
    private void climbTick(){for(var entry:agents.entrySet()){Agent a=entry.getValue();if(!Double.isFinite(a.climbGoal)||!(Bukkit.getEntity(entry.getKey()) instanceof Villager v)||!v.isValid())continue;
        Person p=person(v);if(p==null)continue;var work=realm.villages().workplace(p);if(work==null||work.type()!=Construction.Type.MINE){a.climbGoal=Double.NaN;continue;}moveLadder(v,work,a.climbGoal);}}
    private void moveLadder(Villager v,Construction.Building b,double goalY){
        Location l=v.getLocation();double x=b.x()-.5,z=b.z()+.5;double dx=x-l.getX(),dz=z-l.getZ();
        if(l.getY()>=b.y()+.8&&goalY>=b.y()+.8){Agent a=agents.get(v.getUniqueId());if(a!=null)a.climbGoal=Double.NaN;v.getPathfinder().moveTo(new Location(v.getWorld(),b.x()+.5,b.y()+1,b.z()+2.5),1);return;}
        if(l.getY()>=b.y()+.8&&Math.hypot(dx,dz)>1.65){if(v.getTicksLived()%10==0)v.getPathfinder().moveTo(new Location(v.getWorld(),x-1,b.y()+1,z),1);return;}
        if(Math.abs(l.getY()-goalY)<.18){Agent a=agents.get(v.getUniqueId());if(a!=null)a.climbGoal=Double.NaN;return;}
        v.getPathfinder().stopPathfinding();double dy=goalY-l.getY();
        if(Math.hypot(dx,dz)>1.9)return; // no teleport or movement outside shaft
        if(l.getY()<b.y()-.2){int yy=l.getBlockY();boolean ladder=false;for(int i=-1;i<=2;i++)if(v.getWorld().getBlockAt(b.x()-1,yy+i,b.z()).getType()==Material.LADDER){ladder=true;break;}if(!ladder)return;}
        v.setVelocity(new org.bukkit.util.Vector(Math.max(-.15,Math.min(.15,dx*.3)),Math.max(-.13,Math.min(.17,dy*.16)),Math.max(-.15,Math.min(.15,dz*.3))));
    }
    private void mine(World w,Site s,Villager v,Person p,Construction.Building b,Agent a){
        var works=realm.villages().workplaces();var state=works.mine(s.id(),b.id());int progress=state.progress(),depth=Workplaces.MINE_DEPTH,layer=progress/9;
        Material tool=toolInPack(p,Job.MINER);if(tool==null)return;
        if(progress>=Workplaces.MINE_BLOCKS&&w.getBlockAt(b.x()-1,b.y()-depth+1,b.z()).getType()==Material.LADDER){
            if(insideMine(v,b)){climbMine(v,b,b.y()+1.2);return;}
            Block box=workChest(w,s,b);if(box==null||!approach(v,box,3)){duty(p,"前往矿井");return;}
            long now=w.getFullTime();if(now-state.lastOutput()<Math.max(600,1800-p.aptitude(Job.MINER)*9)){duty(p,"矿井已挖通 · 等待下批矿物");return;}
            Material[] mineral={Material.COAL,Material.RAW_COPPER,Material.RAW_IRON,Material.REDSTONE,Material.RAW_GOLD,Material.LAPIS_LAZULI,Material.DIAMOND};
            int roll=java.util.concurrent.ThreadLocalRandom.current().nextInt(100);Material mat=mineral[roll<30?0:roll<52?1:roll<74?2:roll<84?3:roll<92?4:roll<98?5:6];
            int n=1+p.aptitude(Job.MINER)/35+b.level()-1;if(people().pack(p).space(mat.name(),mat.getMaxStackSize())<n){a.delivery=true;return;}
            people().pack(p).add(mat.name(),n,mat.getMaxStackSize());works.mine(s.id(),b.id(),progress,now);people().energy(p,-3);a.delivery=true;duty(p,"矿井周期产出 "+n+" "+mat.name());return;
        }
        // Complete each 3×3 layer before descending. Real ladders are supplied as materials.
        if(progress>0&&progress%9==0){
            Block ladder=w.getBlockAt(b.x()-1,b.y()-(layer-1),b.z());
            if(ladder.getType()!=Material.LADDER){
                if(people().pack(p).count("LADDER")==0){if(insideMine(v,b)){climbMine(v,b,b.y()+1.2);return;}fetchWork(w,s,v,p,b,Material.LADDER,depth);return;}
                if(v.getEyeLocation().distanceSquared(ladder.getLocation().add(.5,.5,.5))>16){climbMine(v,b,ladder.getY()+1.1);duty(p,"下井安装梯子");return;}
                if(!ladder.getRelative(BlockFace.WEST).getType().isSolid()){duty(p,"梯子缺少支撑墙");return;}
                if(!ladder.getType().isAir()){duty(p,"梯子位置被占用");return;}
                var data=(org.bukkit.block.data.Directional)Material.LADDER.createBlockData();data.setFacing(BlockFace.EAST);ladder.setBlockData(data,false);people().pack(p).take("LADDER",1);
            }
        }
        if(progress>=Workplaces.MINE_BLOCKS)return;
        int pos=progress%9,x=b.x()+pos%3-1,z=b.z()+pos/3-1,y=b.y()-layer;
        if(y<=w.getMinHeight()+2){duty(p,"矿井深度超过地底安全范围");return;}
        Block block=w.getBlockAt(x,y,z);
        if(block.isLiquid()||block.getType()==Material.BEDROCK||block.getState() instanceof Container||realm.protectedBlock(x,z)){duty(p,"矿井遇到水、基岩或受保护方块");return;}
        if(layer>0&&v.getEyeLocation().distanceSquared(block.getLocation().add(.5,.5,.5))>25){climbMine(v,b,y+2.2);duty(p,"沿梯子下井");return;}
        if(layer==0&&!approach(v,block,4.5)){duty(p,"前往矿井施工面");return;}
        if(collectBlock(v,p,block,tool)){works.mine(s.id(),b.id(),progress+1,state.lastOutput());people().energy(p,-2);duty(p,"开掘 "+(progress+1)+"/"+Workplaces.MINE_BLOCKS+" · "+(progress+1)*100/Workplaces.MINE_BLOCKS+"%");if((progress+1)%36==0)a.delivery=true;plugin.saveNow();}
    }
    private boolean workboxNear(int x,int z){for(Location l:workboxes.values())if(l.getBlockX()==x&&l.getBlockZ()==z)return true;return false;}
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
    void assign(Player p,String id,int slot,String post){
        if(!manager(p,id)){p.sendMessage("§c只有村庄管理者可以任命岗位。");return;}
        if(realm.villages().assignPost(id,slot,post)){plugin.saveNow();p.sendMessage("§a岗位已更新。");sync();}
        else p.sendMessage("§c岗位不存在或已有村民担任。");
    }
    void workInventory(Player p,String id,int slot){
        var village=realm.villages().village(id);var q=village==null?null:people().person(id,slot,village.population());var s=realm.villages().site(id);
        if(q==null||s==null||!local(p,id)||!manager(p,id))return;var b=realm.villages().workplace(q);if(b==null){p.sendMessage("§e没有岗位箱子。");return;}
        Block box=workChest(p.getWorld(),s,b);if(box!=null&&p.getLocation().distanceSquared(box.getLocation())<=100)p.openInventory(storage(box));else p.sendMessage("§e请先走近岗位物资箱。");
    }
    void guardMode(Player p,String id){if(!local(p,id)||!manager(p,id))return;var works=realm.villages().workplaces();var modes=Workplaces.GuardMode.values();works.mode(id,modes[(works.mode(id).ordinal()+1)%modes.length]);plugin.saveNow();p.sendMessage("§a卫兵政策："+works.mode(id).label);}
    void friend(Player p,String name){
        var s=realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());Player q=Bukkit.getPlayerExact(name);
        if(s==null||q==null||!local(p,s.id())||!manager(p,s.id())){p.sendMessage("§c进入你管理的村庄，并输入在线玩家名称。");return;}
        boolean yes=realm.villages().workplaces().toggleFriend(s.id(),q.getUniqueId());plugin.saveNow();p.sendMessage("§a"+q.getName()+(yes?" 已列入友好名单":" 已移出友好名单"));
    }
    void wand(Player p,String id,String building){
        if(!local(p,id)||!manager(p,id))return;
        var camp=realm.villages().building(id,building);if(camp==null||camp.type()!=Construction.Type.WOODCAMP){p.sendMessage("§c必须选择已经完工的伐木营地。");return;}
        ItemStack wand=new ItemStack(Material.STICK);var meta=wand.getItemMeta();meta.setDisplayName("§6伐木选区魔棒");meta.setLore(List.of("§7左键第一角 · 右键第二角","§7只允许本村 32×32 范围内的伐木区","§7所属 "+camp.name()+" "+camp.id()));meta.getPersistentDataContainer().set(wandKey,PersistentDataType.STRING,id+"|"+building);wand.setItemMeta(meta);
        if(!p.getInventory().addItem(wand).isEmpty()){p.sendMessage("§c背包已满，请腾出一格。");return;}
        woodFirst.remove(p.getUniqueId());woodSecond.remove(p.getUniqueId());p.sendMessage("§a使用魔棒左键/右键选择伐木地两个相对角。");
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void selectZone(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||e.getItem()==null||!e.getItem().hasItemMeta())return;
        String tag=e.getItem().getItemMeta().getPersistentDataContainer().get(wandKey,PersistentDataType.STRING);if(tag==null)return;
        e.setCancelled(true);if(e.getClickedBlock()==null)return;String[] bits=tag.split("\\|",2);if(bits.length!=2)return;
        Player p=e.getPlayer();String id=bits[0],building=bits[1];Site s=realm.villages().site(id);var camp=realm.villages().building(id,building);
        if(s==null||camp==null||camp.type()!=Construction.Type.WOODCAMP||!local(p,id)||!manager(p,id)){p.sendMessage("§c你没有该伐木营地的选区权限。");return;}
        Location at=e.getClickedBlock().getLocation();if(e.getAction()==org.bukkit.event.block.Action.LEFT_CLICK_BLOCK){woodFirst.put(p.getUniqueId(),at);p.sendMessage("§e已确定第一角 "+at.getBlockX()+","+at.getBlockZ());}else if(e.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK){woodSecond.put(p.getUniqueId(),at);p.sendMessage("§e已确定第二角 "+at.getBlockX()+","+at.getBlockZ());}else return;
        Location a=woodFirst.get(p.getUniqueId()),b=woodSecond.get(p.getUniqueId());if(a==null||b==null||a.getWorld()!=b.getWorld())return;
        var zone=new Workplaces.Zone(Math.min(a.getBlockX(),b.getBlockX()),Math.min(a.getBlockZ(),b.getBlockZ()),Math.max(a.getBlockX(),b.getBlockX()),Math.max(a.getBlockZ(),b.getBlockZ()));
        if(zone.width()>32||zone.depth()>32||Math.abs(zone.x1()-s.x())>=R-2||Math.abs(zone.x2()-s.x())>=R-2||Math.abs(zone.z1()-s.z())>=R-2||Math.abs(zone.z2()-s.z())>=R-2){p.sendMessage("§c选区最大32×32，且必须完全在本村境内。");return;}
        for(int x=zone.x1();x<=zone.x2();x++)for(int z=zone.z1();z<=zone.z2();z++)if(realm.protectedBlock(x,z)){p.sendMessage("§c选区不得包含城堡保护区。");return;}
        realm.villages().workplaces().zone(id,building,zone);for(Agent agent:agents.values())agent.resource=null;plugin.saveNow();p.sendMessage("§a已保存伐木区域 "+zone.width()+"×"+zone.depth()+" 格。");
    }
    void queue(Player p,String id,Construction.Type type,Construction.Style style){queueAt(p,id,type,style,p.getLocation().getBlockX(),p.getLocation().getBlockZ(),false);}
    private record Plot(Construction.Grade grade,String error){}
    private boolean vegetation(Material m){String n=m.name();return m.isAir()||m==Material.SHORT_GRASS||m==Material.TALL_GRASS||m==Material.FERN||m==Material.LARGE_FERN||m==Material.SNOW||n.endsWith("_FLOWER")||Tag.FLOWERS.isTagged(m);}
    private boolean natural(Material m){return m==Material.GRASS_BLOCK||m==Material.DIRT||m==Material.COARSE_DIRT||m==Material.ROOTED_DIRT||m==Material.STONE||m==Material.PODZOL||m==Material.SAND||m==Material.GRAVEL||m==Material.DIRT_PATH||m==Material.ANDESITE||m==Material.DIORITE||m==Material.GRANITE||m==Material.CLAY||m==Material.MUD;}
    private int surface(World w,int x,int z){
        int y=w.getHighestBlockYAt(x,z);while(y>w.getMinHeight()+1&&vegetation(w.getBlockAt(x,y,z).getType()))y--;
        return y;
    }
    private Plot survey(World w,int x,int z,int rx,int rz){
        List<Construction.Column> columns=new ArrayList<>();
        for(int dx=-rx;dx<=rx;dx++)for(int dz=-rz;dz<=rz;dz++){
            int y=surface(w,x+dx,z+dz);
            if(!natural(w.getBlockAt(x+dx,y,z+dz).getType()))return new Plot(null,"场地包含水、树木或非自然方块");
            columns.add(new Construction.Column(dx,dz,y));
        }
        Construction.Grade grade=Construction.grade(columns,surface(w,x,z+rz+1),6);
        if(grade==null||grade.y()<w.getMinHeight()+4||grade.y()+12>=w.getMaxHeight())return new Plot(null,"高差超过6格或高度不安全，请选择附近缓坡");
        for(var c:columns){
            for(int yy=grade.y()+1;yy<=Math.max(c.height(),grade.y()+8);yy++){
                Material mat=w.getBlockAt(x+c.dx(),yy,z+c.dz()).getType();
                if(yy<=c.height()?!(natural(mat)||vegetation(mat)):!vegetation(mat))return new Plot(null,"施工空间内有树木、积水或建筑方块");
            }
            if(c.height()<grade.y()&&!w.getBlockAt(x+c.dx(),c.height(),z+c.dz()).getType().isSolid())return new Plot(null,"地基缺乏支撑");
        }
        return new Plot(grade,"");
    }
    private void gradeNow(World w,int x,int z,Construction.Grade grade){
        for(var q:grade.work())w.getBlockAt(x+q.dx(),grade.y()+q.dy(),z+q.dz()).setType(q.block().equals("GRADE_CUT")?Material.AIR:Material.DIRT,false);
    }
    String queueAt(Player p,String id,Construction.Type type,Construction.Style style,int x,int z,boolean manual){return queueAt(p,id,type,style,x,z,0,-1,-1,manual);}
    String queueAt(Player p,String id,Construction.Type type,Construction.Style style,int x,int z,int rotation,int claimX,int claimZ,boolean manual){
        Site s=realm.villages().site(id);World w=world();
        if(s==null||w==null||!local(p,id)||!manager(p,id))return notice(p,"无村庄管理权限",false);
        if(type.castle()&&!s.primary())return notice(p,"城堡仅限领主府建设",false);
        if(rotation<0||rotation>3||!style.allowed(geography.kingdom(s.county()).id()))return notice(p,"该建筑风格不适用于当地",false);
        List<Construction.Placement> blueprint=Construction.rotate(Construction.blueprint(type,style),rotation);
        int minX=blueprint.stream().mapToInt(q->Math.abs(q.dx())).max().orElse(0),minZ=blueprint.stream().mapToInt(q->Math.abs(q.dz())).max().orElse(0);
        int rx=claimX<0?minX:claimX,rz=claimZ<0?minZ:claimZ;
        if(rx<minX||rz<minZ||rx>24||rz>24)return notice(p,"宣称区域必须容纳图纸且最大49×49格",false);
        if(Math.abs((long)x-s.x())>R-rx-1||Math.abs((long)z-s.z())>R-rz-1||!loaded(w,s))return notice(p,"请在本聚落已加载的范围内选址",false);
        for(var b:realm.villages().buildings(id))if(Math.abs(x-b.x())<=rx+b.halfX()&&Math.abs(z-b.z())<=rz+b.halfZ())return notice(p,"选址与已有建筑重叠",false);
        for(int dx=-rx;dx<=rx;dx++)for(int dz=-rz;dz<=rz;dz++){
            if(markedNear(x+dx,z+dz,s)||workboxNear(x+dx,z+dz))return notice(p,"选址与初始仓库或岗位箱重叠",false);
            if(geography.countyAt(x+dx,z+dz)==null||!geography.countyAt(x+dx,z+dz).id().equals(s.county()))return notice(p,"宣称区域必须完全位于本伯爵领",false);
            if(!realm.canBuild(p.getUniqueId(),x+dx,z+dz)&&!p.hasPermission("britannia.admin"))return notice(p,"选址处于无权限城堡区",false);
        }
        Plot plot=survey(w,x,z,manual?rx:minX,manual?rz:minZ);
        if(!manual&&plot.grade()==null)return notice(p,plot.error(),false);
        var grade=plot.grade()==null?new Construction.Grade(Math.min(geography.elevation(x,z),w.getMaxHeight()-12),List.of()):plot.grade();
        boolean success;
        if(manual)success=realm.villages().construction().enqueue(id,type,style,x,grade.y(),z,List.of(),rx,rz,rotation,true);
        else{
            List<Construction.Placement> plan=new ArrayList<>(grade.work());
            for(var q:blueprint){
                String cost=q.cost();
                if(q.block().equals("FARMLAND")||q.block().equals("DIRT")){
                    int oldY=surface(w,x+q.dx(),z+q.dz());Material old=w.getBlockAt(x+q.dx(),Math.min(oldY,grade.y()),z+q.dz()).getType();
                    if(oldY<grade.y()||old==Material.DIRT||old==Material.GRASS_BLOCK||old==Material.DIRT_PATH||old==Material.COARSE_DIRT||old==Material.ROOTED_DIRT||old==Material.PODZOL)cost="";
                }
                plan.add(new Construction.Placement(q.dx(),q.dy(),q.dz(),q.block(),cost));
            }
            success=realm.villages().construction().enqueue(id,type,style,x,grade.y(),z,plan,rx,rz,rotation,false);
        }
        if(!success)return notice(p,"队列已满或与另一宣称区域重叠",false);
        plugin.saveNow();
        boolean builder=people().people(id,realm.villages().village(id).population()).stream().anyMatch(person->person.job()==Job.BUILDER);
        return notice(p,manual?"已宣称 · 请自行建造后点击验收":"已提交 · 地基 Y="+grade.y()+" · 整地 "+grade.work().size()+" 格"+(builder?"":" · 请先指派建造工"),true);
    }
    private String notice(Player p,String message,boolean okay){p.sendMessage((okay?"§a":"§c")+message);return message;}
    private BlockData data(String name){return blueprintData(name);}
    static BlockData blueprintData(String name){
        if(name.equals("GRADE_CUT"))return Material.AIR.createBlockData();
        if(name.equals("GRADE_FILL"))return Material.DIRT.createBlockData();
        if(name.equals("FARMLAND")){Farmland f=(Farmland)Material.FARMLAND.createBlockData();f.setMoisture(f.getMaximumMoisture());return f;}
        if(name.startsWith("DOOR_")){Door d=(Door)Material.OAK_DOOR.createBlockData();String[] a=name.split("_");d.setFacing(a.length>2?BlockFace.valueOf(a[2]):BlockFace.SOUTH);d.setHalf(a[1].equals("BOTTOM")?Bisected.Half.BOTTOM:Bisected.Half.TOP);return d;}
        if(name.startsWith("BED_")){Bed bed=(Bed)Material.WHITE_BED.createBlockData();String[] a=name.split("_");bed.setFacing(a.length>2?BlockFace.valueOf(a[2]):BlockFace.SOUTH);bed.setPart(a[1].equals("FOOT")?Bed.Part.FOOT:Bed.Part.HEAD);return bed;}
        return Material.valueOf(name).createBlockData();
    }
    private boolean matches(Block b,Construction.Placement q){
        BlockData target=data(q.block());if(q.block().equals("DIRT")&&b.getType()==Material.GRASS_BLOCK)return true;
        if(b.getType()!=target.getMaterial())return false;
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
            for(int n=0;n<order.progress();n++){var q=order.plan().get(n);if(!q.block().equals("SUPPLY")&&!q.block().startsWith("GRADE_")&&!matches(w.getBlockAt(order.x()+q.dx(),order.y()+q.dy(),order.z()+q.dz()),q)){construction.replace(s.id(),order.rewind(n));return;}}
        }
        boolean cut=place.block().equals("GRADE_CUT"),fill=place.block().equals("GRADE_FILL");
        boolean existing=!supply&&matches(b,place);
        if(!existing){
            if(!supply&&!vegetation(b.getType())&&!(natural(b.getType())&&(cut||place.dy()==0))){
                construction.replace(s.id(),order.status("工地被占用"));duty(p,"工地被占用");return;
            }
            Material cost=place.cost().isEmpty()?null:Material.valueOf(place.cost());
            if(cost!=null&&bag.count(cost.name())==0){
                int remaining=0;for(int n=order.progress();n<order.total();n++)if(order.plan().get(n).cost().equals(cost.name()))remaining++;
                Construction.Building workplace=realm.villages().workplace(p);boolean picked=workplace!=null&&fetchWork(w,s,v,p,workplace,cost,Math.min(32,remaining));
                construction.replace(s.id(),order.status(picked?"已领材料 · 前往工地":realm.villages().residents().duty(p)));return;
            }
            if(!approach(v,b,supply?4.0:order.type().castle()?10.5:7.5)){construction.replace(s.id(),order.status("步行前往施工点"));duty(p,"携材料前往施工点");return;}
            if(cost!=null){bag.take(cost.name(),1);if(cost==Material.WATER_BUCKET)bag.add("BUCKET",1,16);}
            if(cut){
                Material old=b.getType();Material drop=old==Material.GRASS_BLOCK||old==Material.DIRT_PATH||old==Material.PODZOL?Material.DIRT:old==Material.STONE?Material.COBBLESTONE:old;
                if(natural(old)&&drop.isItem()&&bag.space(drop.name(),drop.getMaxStackSize())>0)bag.add(drop.name(),1,drop.getMaxStackSize());
                b.setType(Material.AIR,false);
            }else if(!supply)b.setBlockData(data(place.block()),false);
            v.swingMainHand();realm.villages().residents().energy(p,-1);
        }
        order=order.step();
        if(order.complete()){
            List<Construction.Placement> plan=order.plan();for(int n=0;n<plan.size();n++){var q=plan.get(n);if(q.block().equals("SUPPLY")||q.block().startsWith("GRADE_"))continue;
                if(!matches(w.getBlockAt(order.x()+q.dx(),order.y()+q.dy(),order.z()+q.dz()),q)){order=order.rewind(n);break;}
            }
            if(order.complete())agent.delivery=true;
        }
        construction.replace(s.id(),order);duty(p,order.status()+" "+order.progress()+"/"+order.total());
        if(order.complete()){realm.villages().reconcile(s.id());plugin.saveNow();}
    }
    private boolean requirementMatches(Block b,String key){
        Material m=b.getType();String n=m.name();
        return switch(key){
            case "STORAGE"->m==Material.CHEST||m==Material.BARREL||m==Material.TRAPPED_CHEST;
            case "STONE"->m==Material.COBBLESTONE||m==Material.STONE_BRICKS||m==Material.MOSSY_COBBLESTONE||m==Material.COBBLED_DEEPSLATE;
            case "STRUCTURE"->n.endsWith("_PLANKS")||n.endsWith("_LOG")||m==Material.COBBLESTONE||m==Material.STONE_BRICKS||m==Material.COBBLED_DEEPSLATE||m==Material.BRICKS;
            case "SOIL"->m==Material.DIRT||m==Material.GRASS_BLOCK||m==Material.SAND;
            case "BED"->b.getBlockData() instanceof Bed bed&&bed.getPart()==Bed.Part.FOOT&&b.getRelative(bed.getFacing()).getBlockData() instanceof Bed head&&head.getPart()==Bed.Part.HEAD&&b.getRelative(BlockFace.DOWN).getType().isSolid()&&b.getRelative(BlockFace.UP).isPassable()&&roofAbove(b);
            case "DOOR"->b.getBlockData() instanceof Door d&&d.getHalf()==Bisected.Half.BOTTOM&&b.getRelative(BlockFace.UP).getBlockData() instanceof Door top&&top.getHalf()==Bisected.Half.TOP;
            case "WATER"->m==Material.WATER&&b.getBlockData() instanceof Levelled level&&level.getLevel()==0;
            default->n.equals(key);
        };
    }
    private boolean roofAbove(Block b){for(int i=2;i<=6;i++)if(b.getRelative(0,i,0).getType().isSolid())return true;return false;}
    List<String> manualCheck(String id,Construction.Order q){
        World w=world();if(w==null||!loaded(w,realm.villages().site(id)))return List.of("工地尚未加载");
        var target=q.upgrade()?realm.villages().building(id,q.target()):null;
        int rx=target==null?q.halfX():target.halfX(),rz=target==null?q.halfZ():target.halfZ();List<String> lines=new ArrayList<>();
        for(var r:Construction.requirements(q.type(),q.tier())){
            int count=0;for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)for(int dy=-3;dy<=12;dy++){
                Block at=w.getBlockAt(q.x()+x,q.y()+dy,q.z()+z);if(requirementMatches(at,r.key())&&(!r.key().equals("BED")||villages.validBed(realm.villages().site(id),at)))count++;
            }
            int needed=target!=null&&r.key().equals("BED")?target.capacity()+1:r.count();lines.add((count>=needed?"✓ ":"缺 ")+r.label()+" "+Math.min(count,needed)+"/"+needed);
        }
        if(q.tier()>1&&!q.type().wall()&&!q.type().castle()){
            String visual=q.type().farm()?"OAK_FENCE":q.type()==Construction.Type.COTTAGE?"COBBLESTONE":"OAK_LOG";int n=0;
            for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)for(int dy=q.type().farm()?1:3;dy<=12;dy++)if(w.getBlockAt(q.x()+x,q.y()+dy,q.z()+z).getType().name().equals(visual))n++;
            int need=q.tier()-1;lines.add((n>=need?"✓ ":"缺 ")+"可见升级构件 "+visual+" "+Math.min(n,need)+"/"+need);
        }
        return lines;
    }
    String confirmManual(Player p,String id,int orderId){
        if(!local(p,id)||!manager(p,id))return notice(p,"没有管理权限",false);
        var construction=realm.villages().construction();var q=construction.orders(id).stream().filter(o->o.id()==orderId&&o.manual()&&!o.complete()).findFirst().orElse(null);
        if(q==null)return notice(p,"没有待验收自建任务",false);
        List<String> check=manualCheck(id,q);if(check.stream().anyMatch(l->!l.startsWith("✓")))return notice(p,"验收未通过："+String.join("；",check),false);
        World w=world();var target=q.upgrade()?realm.villages().building(id,q.target()):null;
        int rx=target==null?q.halfX():target.halfX(),rz=target==null?q.halfZ():target.halfZ();
        List<Construction.Placement> actual=new ArrayList<>();
        actual.add(new Construction.Placement(-rx,0,-rz,"MANUAL_AREA",""));actual.add(new Construction.Placement(rx,0,rz,"MANUAL_AREA",""));
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)for(int dy=-3;dy<=10;dy++){
            Block b=w.getBlockAt(q.x()+x,q.y()+dy,q.z()+z);if(requirementMatches(b,"STORAGE"))actual.add(new Construction.Placement(x,dy,z,b.getType().name(),""));
            if(requirementMatches(b,"BED")&&villages.validBed(realm.villages().site(id),b))actual.add(new Construction.Placement(x,dy,z,"BED_FOOT",""));
        }
        construction.confirmManual(id,q,actual);realm.villages().reconcile(id);plugin.saveNow();return notice(p,"验收通过 · "+q.type().label+" Lv."+q.tier(),true);
    }
    String manualUpgrade(Player p,String id,String target){
        var b=realm.villages().building(id,target);if(b==null||!local(p,id)||!manager(p,id))return notice(p,"该建筑不可自建升级",false);
        for(int x=b.x()-b.halfX();x<=b.x()+b.halfX();x++)for(int z=b.z()-b.halfZ();z<=b.z()+b.halfZ();z++)if(!realm.canBuild(p.getUniqueId(),x,z)&&!p.hasPermission("britannia.admin"))return notice(p,"建筑位于无权限城堡区",false);
        if(b.level()>=realm.villages().centerLevel(id))return notice(p,"聚落中心等级不足",false);
        if(realm.villages().requestUpgrade(id,b,true)){plugin.saveNow();return notice(p,"自建升级已规划，请补齐所需方块并验收",true);}
        return notice(p,"等级已满或已有升级任务",false);
    }
    boolean local(Player p,String id){Site s=realm.villages().site(id);return s!=null&&p.getWorld()==world()&&realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ())==s;}
    void upgrade(Player p,String id,String target){
        var b=realm.villages().building(id,target);World w=world();
        if(b==null||!local(p,id)||!manager(p,id)||w==null||!loaded(w,realm.villages().site(id))){p.sendMessage("§c须进入聚落且拥有管理权限、加载工地。");return;}
        if(b.level()>=3){p.sendMessage("§e已达到三级。");return;}
        for(int x=b.x()-b.halfX();x<=b.x()+b.halfX();x++)for(int z=b.z()-b.halfZ();z<=b.z()+b.halfZ();z++)
            if(!realm.canBuild(p.getUniqueId(),x,z)&&!p.hasPermission("britannia.admin")){p.sendMessage("§c建筑位于无权限城堡区。");return;}
        if(b.level()>=realm.villages().centerLevel(id)){p.sendMessage("§c请先提升聚落中心等级。");return;}
        List<Construction.Placement> resolved=new ArrayList<>();
        for(var original:b.upgradePlan()){
            var place=original;
            if(place.block().startsWith("ROOF_")){
                int x=b.x()+place.dx(),z=b.z()+place.dz(),y=b.y()+12;
                while(y>b.y()&&!w.getBlockAt(x,y,z).getType().isSolid())y--;
                place=new Construction.Placement(place.dx(),y+1-b.y(),place.dz(),place.block().substring(5),place.cost());
            }
            if(!place.block().equals("SUPPLY")){
                Block at=w.getBlockAt(b.x()+place.dx(),b.y()+place.dy(),b.z()+place.dz());
                if(!vegetation(at.getType())&&!matches(at,place)||!at.getRelative(BlockFace.DOWN).getType().isSolid()&&place.block().startsWith("BED_")){
                    p.sendMessage("§c升级空间被占用或缺少床位地板："+at.getX()+", "+at.getY()+", "+at.getZ());return;
                }
            }
            resolved.add(place);
        }
        if(realm.villages().requestUpgrade(id,b,false,resolved)){plugin.saveNow();p.sendMessage("§a升级已加入村庄建造队列。");}else p.sendMessage("§c该建筑正在升级或队列已满。");
    }
    List<String> starterIssues(Player p,int x,int y,int z){
        World w=p.getWorld();List<String> issues=new ArrayList<>();
        for(int a=-2;a<=2;a++)for(int b=-3;b<=3;b++)if(!realm.canBuild(p.getUniqueId(),x+a,z+b)){issues.add("部分场地位于无权限城堡区");a=3;break;}
        Plot plot=survey(w,x,z,2,3);if(plot.grade()==null)issues.add(plot.error());return List.copyOf(issues);
    }
    Map<String,Integer> starterCost(World w,int x,int z){
        Map<String,Integer> cost=new TreeMap<>(Construction.cost(Construction.starterPlan()));Plot plot=survey(w,x,z,2,3);
        if(plot.grade()!=null)Construction.cost(plot.grade().work()).forEach((k,n)->cost.merge(k,n,Integer::sum));return cost;
    }
    void starter(World w,Site s,int ignored){int x=s.x(),z=s.z();Plot plot=survey(w,x,z,2,3);if(plot.grade()==null)return;int y=plot.grade().y();
        gradeNow(w,x,z,plot.grade());
        for(var q:Construction.starterPlan())w.getBlockAt(x+q.dx(),y+q.dy(),z+q.dz()).setBlockData(data(q.block()),false);
        realm.villages().construction().starter(s.id(),x,y,z);ensureBase(w,s);realm.villages().reconcile(s.id());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void guardDamage(EntityDamageByEntityEvent e){
        Villager guard=e.getDamager() instanceof Villager v?v:e.getDamager() instanceof Projectile projectile&&projectile.getShooter() instanceof Villager v?v:null;
        if(guard==null)return;Person p=person(guard);if(p==null||p.job()!=Job.GUARD)return;Site s=realm.villages().site(p.county());if(s==null)return;
        if(!(e.getEntity() instanceof Monster)&&!(e.getEntity() instanceof Player q&&validPlayer(s,q)))e.setCancelled(true);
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
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void preventResidentTeleport(EntityTeleportEvent e){
        if(e.getEntity() instanceof Villager v&&village(v)!=null)e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(EntityMoveEvent e){
        if(!(e.getEntity() instanceof Villager v))return;String id=village(v);if(id==null)return;Site s=realm.villages().site(id);
        if(v.isSleeping()&&e.getFrom().distanceSquared(e.getTo())>.25){e.setCancelled(true);return;}
        if(s!=null&&(Math.abs(e.getTo().getX()-s.x())>R-1||Math.abs(e.getTo().getZ()-s.z())>R-1))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void change(EntityChangeBlockEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void career(VillagerCareerChangeEvent e){if(village(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void warehouseBreak(org.bukkit.event.block.BlockBreakEvent e){
        if(e.getBlock().getState() instanceof Container b&&(b.getPersistentDataContainer().has(warehouseKey,PersistentDataType.STRING)||b.getPersistentDataContainer().has(workChestKey,PersistentDataType.STRING))){e.setCancelled(true);e.getPlayer().sendMessage("§e村庄建造仓库不可拆除。");}
    }
}
