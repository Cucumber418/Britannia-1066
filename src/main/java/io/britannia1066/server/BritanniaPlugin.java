package io.britannia1066.server;

import io.britannia1066.core.*;
import io.britannia1066.core.Geography.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;

public final class BritanniaPlugin extends JavaPlugin implements Listener,CommandExecutor,TabCompleter {
    private final Geography map=new Geography();
    private Realm realm;
    private MedievalUI ui;
    private ResidentService residents;
    private StrategyAtlasServer strategy;
    private final Map<UUID,Location> birthDestinations=new HashMap<>();
    private String playWorld;
    private NamespacedKey courtKey,guardKey,guardOwnerKey;
    private final Map<UUID,Location> pointA=new HashMap<>();
    private final Map<UUID,Location> pointB=new HashMap<>();
    private HelpGuide guide;
    private ClientGate gate;
    private CharterService charters;
    private final Map<UUID,Long> lastWarning=new HashMap<>();

    @Override public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String worldName,String id){
        return new BritanniaGenerator(map);
    }
    @Override public void onEnable(){
        saveDefaultConfig();playWorld=getConfig().getString("world","britannia_chronicle");
        if(!playWorld.equals("britannia_chronicle")){getLogger().severe("v0.9 requires a new geographic world directory; unpack the new playtest package.");getServer().getPluginManager().disablePlugin(this);getServer().shutdown();return;}
        courtKey=new NamespacedKey(this,"court");guardKey=new NamespacedKey(this,"guard");guardOwnerKey=new NamespacedKey(this,"guard_owner");
        try{realm=Realm.load(map,statePath());}catch(Exception e){
            getLogger().severe("不能安全读取存档，拒绝启动玩法插件："+e.getMessage());
            getServer().getPluginManager().disablePlugin(this);getServer().shutdown();return;
        }
        getServer().getPluginManager().registerEvents(this,this);
        gate=new ClientGate(this);
        ui=new MedievalUI(this,map,realm);
        charters=new CharterService(this,realm);
        guide=new HelpGuide(this);
        VillageService villages=new VillageService(this,map,realm,ui);
        residents=new ResidentService(this,map,realm,villages,ui);
        strategy=new StrategyAtlasServer(this,map,realm);
        new NoRedstone(this);
        var command=Objects.requireNonNull(getCommand("realm"));command.setExecutor(this);command.setTabCompleter(this);
        Objects.requireNonNull(getCommand("helper")).setExecutor((sender,cmd,label,args)->{if(sender instanceof Player p&&gate.ready(p)){guide.give(p,false);ui.help(p);}else sender.sendMessage("请在游戏中领取手册。");return true;});
        getServer().getScheduler().runTaskTimer(this,this::save,1200,1200);
        getServer().getScheduler().runTaskTimer(this,()->{realm.advanceDay();save();},6000,6000);
        getServer().getScheduler().runTask(this,()->{
            for(World w:Bukkit.getWorlds())if(inWorld(w))for(Chunk c:w.getLoadedChunks())ensureCourt(c);
            for(Player p:Bukkit.getOnlinePlayers())gate.join(p);
        });
        getLogger().info("Britannia1066: "+map.counties().size()+" counties loaded. NOAA relief: "+ReliefGrid.available());
    }
    @Override public void onDisable(){if(strategy!=null)strategy.close();if(ui!=null)ui.shutdown();if(realm!=null)save();}
    ClientGate gate(){return gate;}
    MedievalUI ui(){return ui;}
    ResidentService residents(){return residents;}
    CharterService charters(){return charters;}
    StrategyAtlasServer strategy(){return strategy;}
    void saveNow(){save();}
    private Path statePath(){return getDataFolder().toPath().resolve("realm.properties");}
    private void save(){if(realm==null)return;try{realm.save(statePath());}catch(IOException e){getLogger().severe("保存失败："+e.getMessage());}}
    private boolean inWorld(World w){return w!=null&&w.getName().equals(playWorld);}
    private County county(Location l){return inWorld(l.getWorld())?map.countyAt(l.getBlockX(),l.getBlockZ()):null;}
    private boolean protectedBlock(Block b){return inWorld(b.getWorld())&&realm.protectedBlock(b.getX(),b.getZ());}
    private boolean allowed(Player p,Block b){return !inWorld(b.getWorld())||realm.canBuild(p.getUniqueId(),b.getX(),b.getZ());}
    private void tell(Player p,String s){p.sendMessage("§6[不列颠] §r"+s);}
    private void result(Player p,Realm.Result r){tell(p,(r.ok()?"§a":"§c")+r.message());if(r.ok())save();}
    void clientReady(Player p){
        var profile=realm.register(p.getUniqueId(),p.getName());save();
        ui.register(p);charters.sync(p);guide.firstJoin(p);
    }
    @EventHandler public void chat(io.papermc.paper.event.player.AsyncChatEvent e){
        String title=ui.chatTitle(e.getPlayer().getUniqueId());
        e.renderer((source,displayName,message,viewer)->net.kyori.adventure.text.Component.text("["+title+"] ",net.kyori.adventure.text.format.NamedTextColor.GOLD).append(displayName).append(net.kyori.adventure.text.Component.text("：")).append(message));
    }
    @EventHandler public void join(PlayerJoinEvent e){gate.join(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){pointA.remove(e.getPlayer().getUniqueId());pointB.remove(e.getPlayer().getUniqueId());lastWarning.remove(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e){
        Location destination=birthDestinations.get(e.getPlayer().getUniqueId());
        if(destination!=null&&destination.equals(e.getTo())&&e.getCause()==PlayerTeleportEvent.TeleportCause.PLUGIN)return;
        e.setCancelled(true);tell(e.getPlayer(),"自由旅行只能通过实际移动；传送已禁用。");
    }
    private boolean unformed(Player p){var q=realm.profile(p.getUniqueId());return q!=null&&q.origin().isEmpty();}
    boolean chooseBirth(Player p,String id){
        County c=map.county(id);
        if(c==null||!unformed(p)){tell(p,"无效的出身选择，或你已选择出身。");return false;}
        World w=Bukkit.getWorld(playWorld);if(w==null){tell(p,"玩法世界尚未准备完成。");return false;}
        // Choose a safe wilderness site inside the selected county, clear of every settlement.
        Random rng=new Random(p.getUniqueId().getMostSignificantBits()^c.id().hashCode()^System.nanoTime());
        Location target=null;
        for(int attempt=0;attempt<180&&target==null;attempt++){
            double angle=rng.nextDouble()*Math.PI*2;int dist=65+rng.nextInt(170);
            int x=c.x()+(int)Math.round(Math.cos(angle)*dist),z=c.z()+(int)Math.round(Math.sin(angle)*dist);
            County here=map.countyAt(x,z);if(here==null||!here.id().equals(id)||realm.villages().at(x,z)!=null||Terrain.riverDistance(x,z)<8||Terrain.lake(map,x,z)!=null)continue;
            int h=map.elevation(x,z);if(h<67||h>140)continue;
            boolean flat=true;for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)if(Math.abs(map.elevation(x+dx,z+dz)-h)>2)flat=false;if(!flat)continue;
            w.getChunkAt(Math.floorDiv(x,16),Math.floorDiv(z,16)).load();
            Block ground=w.getBlockAt(x,h,z);if(ground.getType()!=Material.GRASS_BLOCK&&ground.getType()!=Material.DIRT&&ground.getType()!=Material.STONE&&ground.getType()!=Material.PODZOL)continue;
            if(!w.getBlockAt(x,h+1,z).isPassable()||!w.getBlockAt(x,h+2,z).isPassable()||w.getBlockAt(x,h+1,z).isLiquid())continue;
            target=new Location(w,x+.5,h+1,z+.5);
        }
        if(target==null){tell(p,"暂未找到该伯爵领内的安全野外出生点，请选择其他领地或重新尝试。");return false;}
        boolean moved;birthDestinations.put(p.getUniqueId(),target);
        try{moved=p.teleport(target,PlayerTeleportEvent.TeleportCause.PLUGIN);}finally{birthDestinations.remove(p.getUniqueId());}
        if(!moved){tell(p,"出生位置未成功加载，请重试。");return false;}
        Realm.Result r=realm.chooseOrigin(p.getUniqueId(),id);result(p,r);if(r.ok())charters.sync(p);return r.ok();
    }
    @EventHandler(ignoreCancelled=true) public void noWalkBeforeBirth(PlayerMoveEvent e){
        if(e instanceof PlayerTeleportEvent||!unformed(e.getPlayer())||e.getTo()==null)return;
        if(e.getFrom().getBlockX()!=e.getTo().getBlockX()||e.getFrom().getBlockZ()!=e.getTo().getBlockZ())e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pearl(PlayerInteractEvent e){
        if(e.getItem()!=null&&(e.getItem().getType()==Material.ENDER_PEARL||e.getItem().getType()==Material.CHORUS_FRUIT)){
            e.setCancelled(true);tell(e.getPlayer(),"传送物品已禁用。");return;
        }
        if(e.getClickedBlock()!=null&&!allowed(e.getPlayer(),e.getClickedBlock())
            && (e.getAction()==Action.RIGHT_CLICK_BLOCK||e.getAction()==Action.PHYSICAL)){e.setCancelled(true);}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void place(BlockPlaceEvent e){
        if(unformed(e.getPlayer())||!allowed(e.getPlayer(),e.getBlock()) || guarded(e.getPlayer(),e.getBlock()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void breakBlock(BlockBreakEvent e){
        if(unformed(e.getPlayer())||!allowed(e.getPlayer(),e.getBlock()) || guarded(e.getPlayer(),e.getBlock()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void multiPlace(BlockMultiPlaceEvent e){
        if(e.getReplacedBlockStates().stream().anyMatch(s->!allowed(e.getPlayer(),s.getBlock())))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fill(PlayerBucketFillEvent e){if(!allowed(e.getPlayer(),e.getBlock()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void empty(PlayerBucketEmptyEvent e){if(!allowed(e.getPlayer(),e.getBlock()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void explode(EntityExplodeEvent e){e.blockList().removeIf(this::protectedBlock);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void explode(BlockExplodeEvent e){e.blockList().removeIf(this::protectedBlock);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void change(EntityChangeBlockEvent e){if(protectedBlock(e.getBlock()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void flow(BlockFromToEvent e){if(protectedBlock(e.getToBlock())&&!protectedBlock(e.getBlock()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fire(BlockBurnEvent e){if(protectedBlock(e.getBlock()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void ignite(BlockIgniteEvent e){if(protectedBlock(e.getBlock())&&(e.getPlayer()==null||!allowed(e.getPlayer(),e.getBlock())))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void extend(BlockPistonExtendEvent e){
        if(e.getBlocks().stream().anyMatch(b->protectedBlock(b)||protectedBlock(b.getRelative(e.getDirection()))) || protectedBlock(e.getBlock().getRelative(e.getDirection())))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void retract(BlockPistonRetractEvent e){
        if(e.getBlocks().stream().anyMatch(b->protectedBlock(b)||protectedBlock(b.getRelative(e.getDirection()))||protectedBlock(b.getRelative(e.getDirection().getOppositeFace()))))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hangingBreak(HangingBreakByEntityEvent e){
        if(!inWorld(e.getEntity().getWorld()))return;
        Location l=e.getEntity().getLocation();
        if(e.getRemover() instanceof Player p){if(!realm.canBuild(p.getUniqueId(),l.getBlockX(),l.getBlockZ()))e.setCancelled(true);}
        else if(realm.protectedBlock(l.getBlockX(),l.getBlockZ()))e.setCancelled(true);
    }
    private boolean guarded(Player p,Block b){
        County c=county(b.getLocation());if(c==null||!realm.guardLaw(c.id())||realm.isLord(p.getUniqueId(),c.id()))return false;
        var castle=realm.castle(c.id());
        if(castle!=null&&(castle.bounds().contains(b.getX(),b.getZ())||castle.builders().contains(p.getUniqueId())))return false;
        for(Entity ent:b.getWorld().getNearbyEntities(b.getLocation(),12,8,12)){
            if(ent instanceof IronGolem g && c.id().equals(g.getPersistentDataContainer().get(guardKey,PersistentDataType.STRING))
                && realm.isGuard(c.id(),g.getUniqueId())
                && Objects.equals(realm.owner(c.id()),g.getPersistentDataContainer().get(guardOwnerKey,PersistentDataType.STRING))
                && g.hasLineOfSight(p)){
                g.setTarget(p);long now=System.currentTimeMillis();
                if(now-lastWarning.getOrDefault(p.getUniqueId(),0L)>3000){tell(p,"卫兵阻止了你的施工！离开卫兵的管辖范围或取得授权。");lastWarning.put(p.getUniqueId(),now);}
                return true;
            }
        }return false;
    }
    @EventHandler public void guardDeath(EntityDeathEvent e){
        String id=e.getEntity().getPersistentDataContainer().get(guardKey,PersistentDataType.STRING);
        if(id!=null){realm.removeGuard(id,e.getEntity().getUniqueId());save();}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hangingPlace(HangingPlaceEvent e){
        if(e.getPlayer()!=null&&!allowed(e.getPlayer(),e.getBlock()))e.setCancelled(true);
    }
    @EventHandler public void load(ChunkLoadEvent e){
        if(inWorld(e.getWorld()))getServer().getScheduler().runTask(this,()->{
            if(e.getChunk().isLoaded())ensureCourt(e.getChunk());
        });
    }
    private void ensureCourt(Chunk chunk){
        if(!inWorld(chunk.getWorld()))return;
        World w=chunk.getWorld();
        for(County c:map.counties()){
            int sx=Math.floorDiv(c.x(),16),sz=Math.floorDiv(c.z(),16),kx=map.layout(c.id()).manor().x(),kz=map.layout(c.id()).manor().z();
            int cx=Math.floorDiv(kx,16),cz=Math.floorDiv(kz,16);
            if(!((chunk.getX()==sx&&chunk.getZ()==sz)||(chunk.getX()==cx&&chunk.getZ()==cz)))continue;
            if(!w.isChunkLoaded(sx,sz)||!w.isChunkLoaded(cx,cz))continue;
            boolean present=false;
            for(Chunk area:List.of(w.getChunkAt(sx,sz),w.getChunkAt(cx,cz)))
                if(Arrays.stream(area.getEntities()).anyMatch(ent->c.id().equals(ent.getPersistentDataContainer().get(courtKey,PersistentDataType.STRING))))present=true;
            if(present)continue;
            int floor=map.elevation(kx,kz);
            if(w.getBlockAt(kx,floor,kz).getType().isSolid()&&w.getBlockAt(kx,floor+1,kz).isPassable())spawnCourt(new Location(w,kx+.5,floor+1,kz+.5),c.id());
            else spawnCourt(new Location(w,c.x()+.5,w.getHighestBlockYAt(c.x(),c.z())+1,c.z()+.5),c.id());
        }
    }
    private void spawnCourt(Location loc,String title){
        loc.getWorld().spawn(loc,Villager.class,v->{
            v.setCustomName("§6"+map.title(title).name()+" · 宫廷领主/代表");
            v.setCustomNameVisible(true);v.setAI(false);v.setInvulnerable(true);v.setPersistent(true);
            v.getPersistentDataContainer().set(courtKey,PersistentDataType.STRING,title);
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void talk(PlayerInteractEntityEvent e){
        if(e.getHand()!=EquipmentSlot.HAND)return;
        String id=e.getRightClicked().getPersistentDataContainer().get(courtKey,PersistentDataType.STRING);
        if(id==null||map.title(id)==null)return;e.setCancelled(true);
        ui.court(e.getPlayer(),id);
    }
    private boolean nearCourt(Player p,String county){
        for(Entity ent:p.getNearbyEntities(10,6,10))if(county.equals(ent.getPersistentDataContainer().get(courtKey,PersistentDataType.STRING)))return true;return false;
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] a){
        if(!(sender instanceof Player p)){sender.sendMessage("请在游戏中执行。");return true;}
        if(!gate.ready(p)){tell(p,"客户端模组尚未通过验证。");return true;}
        UUID uuid=p.getUniqueId();County c=county(p.getLocation());String current=c==null?null:c.id();
        try{
            String op=a.length==0?"help":a[0].toLowerCase(Locale.ROOT);
            switch(op){
                case "help" -> {guide.give(p,false);ui.help(p);}
                case "panel" -> ui.hub(p);
                case "where" -> {
                    if(c==null){tell(p,"当前位置是海域或非玩法世界");break;}
                    String id=current;List<String> chain=new ArrayList<>();
                    while(id!=null){Title t=map.title(id);chain.add(t.name()+" ["+realm.displayOwner(id)+"]");id=t.parent();}
                    Collections.reverse(chain);tell(p,String.join(" > ",chain)+"；"+current);
                }
                case "list" -> {for(County county:map.counties())tell(p,county.id()+" "+map.title(county.id()).name()+" ("+county.x()+", "+county.z()+")");}
                case "map" -> ui.openAtlas(p);
                case "atlas" -> ui.openAtlas(p);
                case "village" -> {
                    var site=realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
                    String target=a.length>=2?a[1]:site==null?current:site.id();
                    if(realm.villages().site(target)==null){tell(p,"请指定村庄ID");break;}
                    ui.plan(p,target);
                }
                case "villages" -> {
                    var site=realm.villages().sites();for(var v:site)if(current==null||v.county().equals(current))tell(p,v.id()+" "+v.name()+" ("+v.x()+", "+v.z()+")");
                }
                case "found" -> {
                    if(a.length<2||current==null||!realm.canOwnVillage(uuid)){tell(p,"/realm found <村名>；冒险者最多拥有2个村庄");break;}
                    String name=String.join(" ",Arrays.copyOfRange(a,1,a.length));
                    int x=p.getLocation().getBlockX(),z=p.getLocation().getBlockZ();
                    if(!realm.villages().canFound(x,z)||!p.getLocation().subtract(0,1,0).getBlock().getType().isSolid()){tell(p,"须在距离既有村庄至少150格的陆地上建立");break;}
                    if(!charters.available(p)){tell(p,"需要一张本人拓殖特许令");break;}
                    int y=p.getLocation().getBlockY()-1;if(!residents.starterSpace(p,x,y,z)){tell(p,"请选择平坦、无障碍的5×7格空地（清理草木后再试）");break;}
                    List<ItemStack> cost=new ArrayList<>();Construction.cost(Construction.starterPlan()).forEach((k,n)->cost.add(new ItemStack(Material.valueOf(k),n)));cost.add(new ItemStack(Material.WHEAT,32));
                    if(cost.stream().anyMatch(i->!p.getInventory().containsAtLeast(i,i.getAmount()))){tell(p,"建村材料："+Construction.cost(Construction.starterPlan())+"，32小麦");break;}
                    var site=realm.villages().found(uuid,name,x,z);if(site==null){tell(p,"村名或位置无效");break;}
                    for(ItemStack i:cost)p.getInventory().removeItem(i);residents.starter(p.getWorld(),site,y);realm.spendCharter(uuid);charters.sync(p);save();tell(p,"建立 "+site.name()+"，初始住宅与2名人口，消耗一张拓殖特许令。");residents.sync();ui.plan(p,site.id());

                }
                case "claim" -> {
                    if(current==null){tell(p,"必须位于玩法世界陆地");break;}
                    var site=realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
                    if(site==null){tell(p,"必须到达目标乡村");break;}if(!charters.available(p)){tell(p,"需要一张本人拓殖特许令");break;}var claim=realm.claimVillage(uuid,site.id());result(p,claim);if(claim.ok()){charters.sync(p);ui.plan(p,site.id());}
                }
                case "treasury" -> {
                    String target=a.length>=2?a[1]:current;
                    if(map.title(target)==null){tell(p,"请指定头衔ID");break;}
                    ui.treasury(p,target);
                }
                case "withdraw" -> {
                    if(a.length<3||map.title(a[1])==null){tell(p,"/realm withdraw <头衔ID> <金币数>");break;}
                    result(p,realm.withdraw(uuid,a[1],Integer.parseInt(a[2])));
                }
                case "economy" -> {
                    if(current==null){tell(p,"须进入伯爵领");break;}
                    var e=realm.economy(current);tell(p,map.title(current).name()+" · 虚拟人口 "+e.population()+" · 粮食 "+e.food()+" · 木材 "+e.timber()+" · 矿石 "+e.ore()+" · 国库 "+e.treasury()+" · 模拟第 "+e.days()+" 日");
                }
                case "cabinet" -> {
                    if(a.length<2||map.title(a[1])==null){tell(p,"/realm cabinet <头衔ID>");break;}
                    ui.cabinet(p,a[1]);
                }
                case "appoint" -> {
                    if(a.length<4){tell(p,"/realm appoint <头衔ID> <DIPLOMACY/MILITARY/STEWARDSHIP/INTRIGUE/LEARNING> <在线玩家/NPC>");break;}
                    Realm.Office office=Realm.Office.valueOf(a[2].toUpperCase(Locale.ROOT));
                    Player target=Bukkit.getPlayerExact(a[3]);if(!a[3].equalsIgnoreCase("npc")&&target==null){tell(p,"目标不在线");break;}
                    result(p,realm.appoint(uuid,a[1],office,a[3].equalsIgnoreCase("npc")?null:target.getUniqueId()));
                }
                case "origin" -> {if(a.length<2)ui.birth(p);else ui.remoteBirth(p,a[1]);}
                case "primary" -> {if(a.length<2)ui.primary(p,0);else result(p,realm.setPrimaryTitle(uuid,a[1]));}
                case "flag" -> {if(a.length<2){tell(p,"/realm flag <你持有的领地ID>");break;}ui.flagDesigner(p,a[1]);}
                case "demesne" -> ui.demesne(p);
                case "profile" -> {var profile=realm.profile(uuid);tell(p,"出身："+profile.origin()+" | 金币："+profile.coins()+" | 声望："+profile.prestige()+" | 任务："+profile.quest()+" | 头衔："+String.join(", ",realm.holdings(uuid)));}
                case "petition" -> {
                    if(a.length<2||current==null||!nearCourt(p,current)){tell(p,"须在当地宫廷代表旁执行 /realm petition <头衔ID>");break;}
                    // Petition at the target's local court, or at a subordinate court for its duchy.
                    String id=current;boolean local=false;
                    while(id!=null){if(id.equals(a[1]))local=true;id=map.title(id).parent();}
                    if(!local){tell(p,"只能申请当前宫廷所在层级的头衔");break;}
                    result(p,realm.petition(uuid,a[1]));
                }
                case "grant" -> {
                    if(a.length<3){tell(p,"用法：/realm grant <头衔ID> <在线玩家>");break;}
                    Player target=Bukkit.getPlayerExact(a[2]);if(target==null){tell(p,"目标必须在线");break;}
                    result(p,realm.grant(uuid,a[1],target.getUniqueId()));tell(target,"请使用 /realm profile 查看头衔。");
                }
                case "quest" -> {
                    if(current==null||a.length<2||!nearCourt(p,current)){tell(p,"请到当地宫廷代表十格内领取或交付委托");break;}
                    if(a[1].equals("accept"))result(p,realm.acceptQuest(uuid,current,System.currentTimeMillis()));
                    else if(a[1].equals("turnin")){
                        if(!p.getInventory().containsAtLeast(new ItemStack(Material.WHEAT),16)){tell(p,"需要携带16个小麦");break;}
                        Realm.Result r=realm.completeQuest(uuid,current,System.currentTimeMillis());
                        if(r.ok())p.getInventory().removeItem(new ItemStack(Material.WHEAT,16));result(p,r);
                    }else tell(p,"/realm quest accept 或 turnin");
                }
                case "castle" -> {if(current==null||a.length<2){tell(p,"须位于伯爵领陆地内；/realm castle pos1/pos2/create/allow/deny");break;}
                    if(!realm.isLord(uuid,current)){tell(p,"只有该伯爵领领主能管理城堡");break;}
                    switch(a[1]){
                        case "pos1" -> {pointA.put(uuid,p.getLocation().clone());tell(p,"已记录第一角");}
                        case "pos2" -> {pointB.put(uuid,p.getLocation().clone());tell(p,"已记录第二角");}
                        case "create" -> {
                            Location l=pointA.get(uuid),r=pointB.get(uuid);
                            if(l==null||r==null||!inWorld(l.getWorld())||!inWorld(r.getWorld())){tell(p,"先设置两个角");break;}
                            result(p,realm.defineCastle(uuid,current,new Rect(Math.min(l.getBlockX(),r.getBlockX()),Math.min(l.getBlockZ(),r.getBlockZ()),Math.max(l.getBlockX(),r.getBlockX()),Math.max(l.getBlockZ(),r.getBlockZ()))));
                        }
                        case "allow","deny" -> {if(a.length<3){tell(p,"提供在线玩家名");break;}
                            Player target=Bukkit.getPlayerExact(a[2]);if(target==null){tell(p,"玩家不在线");break;}
                            result(p,realm.allowBuilder(uuid,current,target.getUniqueId(),a[1].equals("allow")));
                        }
                        default -> tell(p,"未知城堡命令");
                    }
                }
                case "guard" -> {
                    if(current==null||a.length<2||!realm.isLord(uuid,current)){tell(p,"只有本地伯爵能下达卫兵命令");break;}
                    if(a[1].equals("on")||a[1].equals("off"))result(p,realm.toggleGuardLaw(uuid,current,a[1].equals("on")));
                    else if(a[1].equals("spawn")){
                        if(realm.guardCount(current)>=5){tell(p,"伯爵领卫兵数量已达上限");break;}
                        IronGolem guard=p.getWorld().spawn(p.getLocation(),IronGolem.class,g->{g.setCustomName("§b"+map.title(current).name()+" 卫兵");
                            g.setCustomNameVisible(true);g.setPersistent(true);g.setPlayerCreated(true);
                            g.getPersistentDataContainer().set(guardKey,PersistentDataType.STRING,current);
                            g.getPersistentDataContainer().set(guardOwnerKey,PersistentDataType.STRING,Realm.actor(uuid));});
                        if(!realm.addGuard(uuid,current,guard.getUniqueId())){guard.remove();tell(p,"无法登记卫兵");break;}save();tell(p,"卫兵已部署，守卫附近区域。");
                    }
                }
                case "npc" -> {
                    if(!p.hasPermission("britannia.admin")){tell(p,"没有管理权限");break;}
                    if(a.length<2||map.title(a[1])==null||current==null){tell(p,"/realm npc <头衔ID>");break;}
                    spawnCourt(p.getLocation(),a[1]);tell(p,"已部署测试宫廷NPC");
                }
                default -> tell(p,"未知命令，使用 /realm help");
            }
        }catch(IllegalArgumentException e){tell(p,"参数无效："+e.getMessage());}
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender s,Command c,String alias,String[] a){
        List<String> candidates=List.of();
        if(a.length==1)candidates=List.of("help","panel","where","map","atlas","list","origin","profile","primary","flag","demesne","quest","petition","grant","castle","guard","npc","economy","village","villages","found","claim","treasury","withdraw","cabinet","appoint");
        else if(a.length==2)switch(a[0]){
            case "origin" -> candidates=map.counties().stream().map(County::id).toList();
            case "village" -> candidates=realm.villages().sites().stream().map(VillageEconomy.Site::id).toList();
            case "petition","grant","npc","cabinet","appoint","treasury","withdraw" -> candidates=new ArrayList<>(map.titles().keySet());
            case "quest" -> candidates=List.of("accept","turnin");
            case "castle" -> candidates=List.of("pos1","pos2","create","allow","deny");
            case "guard" -> candidates=List.of("on","off","spawn");
            default -> {}
        }
        else if(a.length==3&&(a[0].equals("grant")||a[0].equals("castle")))candidates=Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        String lower=a[a.length-1].toLowerCase(Locale.ROOT);
        return candidates.stream().filter(v->v.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
