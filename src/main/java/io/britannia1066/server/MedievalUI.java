package io.britannia1066.server;

import io.britannia1066.core.*;
import io.britannia1066.core.Geography.*;
import org.bukkit.*;
import org.bukkit.boss.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.*;
import org.bukkit.persistence.PersistentDataType;
import java.awt.image.BufferedImage;
import java.util.*;

/** Vanilla-client UI: persistent atlas, royal resource bars, menus and local conversations. */
public final class MedievalUI implements Listener {
    private final BritanniaPlugin plugin;private final Geography geography;private final Realm realm;
    private final NamespacedKey atlasKey;
    private MapView view;
    private final Map<UUID,State> states=new HashMap<>();
    private final Map<UUID,BossBar[]> bars=new HashMap<>();
    private final LinkedHashMap<String,BufferedImage> cache=new LinkedHashMap<>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,BufferedImage> e){return size()>24;}
    };
    private static final String[] MODES={"地形","政治","经济","军事"};
    private static final int ATLAS_SLOT=8;
    private static class State{
        Atlas.Mode mode=Atlas.Mode.TERRAIN;int zoom=0,cx=Atlas.CENTER_X,cz=Atlas.CENTER_Z;String lastFrame="";
    }
    private enum Kind{BIRTH,CONFIRM,MAP,COURT,VILLAGE,TREASURY,PEOPLE,PERSON,BUILD,STYLE}
    private static final class Menu implements InventoryHolder{
        final Kind kind;final String context;final UUID player;final Map<Integer,String> actions=new HashMap<>();Inventory inventory;
        Menu(Kind kind,String context,UUID player){this.kind=kind;this.context=context;this.player=player;}
        @Override public Inventory getInventory(){return inventory;}
    }
    MedievalUI(BritanniaPlugin plugin,Geography geography,Realm realm){
        this.plugin=plugin;this.geography=geography;this.realm=realm;atlasKey=new NamespacedKey(plugin,"bound_atlas");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{for(Player p:Bukkit.getOnlinePlayers()){refresh(p);if(!owned(p.getInventory().getItem(ATLAS_SLOT),p))give(p);}},20,20);
    }
    private State state(Player p){return states.computeIfAbsent(p.getUniqueId(),id->new State());}
    private boolean newborn(Player p){var q=realm.profile(p.getUniqueId());return q!=null&&q.origin().isEmpty();}
    void register(Player p){
        give(p);refresh(p);
        if(newborn(p)){
            p.sendTitle("§6你是一名冒险者","§e选择你将在1066年诞生的伯爵领",10,100,15);
            Bukkit.getScheduler().runTaskLater(plugin,()->{if(p.isOnline()&&newborn(p))birth(p);},15);
        }
    }
    void shutdown(){bars.values().forEach(a->{for(BossBar b:a)b.removeAll();});bars.clear();}
    private void refresh(Player p){
        var q=realm.profile(p.getUniqueId());if(q==null)return;
        BossBar[] pair=bars.computeIfAbsent(p.getUniqueId(),id->{
            BossBar a=Bukkit.createBossBar("领地",BarColor.WHITE,BarStyle.SOLID),b=Bukkit.createBossBar("资源",BarColor.YELLOW,BarStyle.SOLID);
            a.setProgress(1);b.setProgress(1);a.addPlayer(p);b.addPlayer(p);return new BossBar[]{a,b};});
        County c=p.getWorld().getName().equals(plugin.getConfig().getString("world","britannia"))?geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ()):null;
        String area=c==null?"海域 / 未属领地":geography.title(geography.title(c.id()).parent()).name()+" - "+geography.title(c.id()).name();
        pair[0].setTitle("§f"+area);
        pair[1].setTitle("§6金币 §f"+q.coins()+"   §8|   §d声望 §f"+q.prestige());
    }
    private boolean bound(ItemStack stack){return stack!=null&&stack.hasItemMeta()&&stack.getItemMeta().getPersistentDataContainer().has(atlasKey,PersistentDataType.STRING);}
    private boolean owned(ItemStack s,Player p){return bound(s)&&p.getUniqueId().toString().equals(s.getItemMeta().getPersistentDataContainer().get(atlasKey,PersistentDataType.STRING));}
    private MapView mapView(Player p){
        if(view!=null)return view;
        int id=plugin.getConfig().getInt("atlas-map-id",-1);
        if(id>=0)view=Bukkit.getMap(id);
        if(view==null){view=Bukkit.createMap(p.getWorld());plugin.getConfig().set("atlas-map-id",view.getId());plugin.saveConfig();}
        for(MapRenderer r:new ArrayList<>(view.getRenderers()))view.removeRenderer(r);
        view.setTrackingPosition(false);view.setUnlimitedTracking(false);view.setLocked(true);
        view.addRenderer(new MapRenderer(true){
            @Override public void render(MapView v,MapCanvas canvas,Player p){
                State s=state(p);int day=realm.economy("c_london").days();
                String guardRevision=s.mode==Atlas.Mode.MILITARY?geography.counties().stream().map(c->String.valueOf(realm.guardCount(c.id()))).reduce("",String::concat):"";
                String economicRevision=s.mode==Atlas.Mode.ECONOMY?geography.counties().stream().map(c->String.valueOf(Atlas.economicScore(realm.economy(c.id())))).reduce("",(a,b)->a+","+b):"";
                String key=s.mode+":"+s.zoom+":"+s.cx+":"+s.cz+":"+economicRevision+":"+guardRevision;
                int px=Atlas.project(p.getLocation().getBlockX(),s.cx,s.zoom),pz=Atlas.project(p.getLocation().getBlockZ(),s.cz,s.zoom);
                String frame=key+":"+px+":"+pz;if(frame.equals(s.lastFrame))return;
                BufferedImage base=cache.computeIfAbsent(key,k->Atlas.render(geography,realm,s.mode,s.zoom,s.cx,s.cz));
                canvas.drawImage(0,0,base);
                if(px>=3&&px<=124&&pz>=3&&pz<=124){for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)canvas.setPixelColor(px+dx,pz+dz,java.awt.Color.WHITE);canvas.setPixelColor(px,pz,java.awt.Color.BLACK);}
                s.lastFrame=frame;
            }
        });
        return view;
    }
    private void give(Player p){
        PlayerInventory inv=p.getInventory();int found=-1;
        for(int i=0;i<inv.getSize();i++)if(bound(inv.getItem(i))){
            if(owned(inv.getItem(i),p)&&found<0&&i<36)found=i;else inv.setItem(i,null);
        }
        if(found>=0){ItemStack item=inv.getItem(found);MapMeta meta=(MapMeta)item.getItemMeta();meta.setMapView(mapView(p));atlasLore(meta);item.setItemMeta(meta);
            if(found!=ATLAS_SLOT){ItemStack previous=inv.getItem(ATLAS_SLOT);inv.setItem(ATLAS_SLOT,item);inv.setItem(found,previous);}return;}
        int slot=ATLAS_SLOT;
        if(inv.getItem(slot)!=null){int free=inv.firstEmpty();if(free<0)return;inv.setItem(free,inv.getItem(slot));}
        ItemStack item=new ItemStack(Material.FILLED_MAP);MapMeta meta=(MapMeta)item.getItemMeta();
        atlasLore(meta);
        meta.setMapView(mapView(p));meta.getPersistentDataContainer().set(atlasKey,PersistentDataType.STRING,p.getUniqueId().toString());item.setItemMeta(meta);inv.setItem(slot,item);
    }
    private void atlasLore(MapMeta meta){
        meta.setDisplayName("§6§l不列颠纪年 · 御用地图");
        meta.setLore(List.of("§7永久绑定于快捷栏第9格","§e右键打开战略地图（高清客户端可全屏）","§7正常滚轮切换物品，不占用副手键"));
    }
    void openAtlas(Player p){give(p);if(plugin.strategy()==null||!plugin.strategy().openClient(p))mapMenu(p);}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){
        // No key remapping or hotbar locking. Only prevent the bound item moving into the offhand.
        if(bound(e.getMainHandItem())||bound(e.getOffHandItem()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||!owned(e.getItem(),e.getPlayer()))return;
        if(e.getClickedBlock()!=null&&e.getClickedBlock().getState() instanceof org.bukkit.block.Sign sign&&sign.getPersistentDataContainer().has(new NamespacedKey(plugin,"village_board"),PersistentDataType.STRING))return;
        if(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK){e.setCancelled(true);openAtlas(e.getPlayer());}
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(bound(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler public void death(PlayerDeathEvent e){e.getDrops().removeIf(this::bound);}
    @EventHandler public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(plugin,()->give(e.getPlayer()));}
    @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();BossBar[] pair=bars.remove(id);if(pair!=null)for(BossBar b:pair)b.removeAll();states.remove(id);}
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Menu||bound(e.getOldCursor()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player p))return;
        if(e.getView().getTopInventory().getHolder() instanceof Menu m){
            e.setCancelled(true);if(!m.player.equals(p.getUniqueId())||e.getRawSlot()<0||e.getRawSlot()>=m.inventory.getSize())return;
            String action=m.actions.get(e.getRawSlot());if(action!=null)Bukkit.getScheduler().runTask(plugin,()->{if(p.isOnline()&&p.getOpenInventory().getTopInventory().getHolder()==m)act(p,m,action);});return;
        }
        if(bound(e.getCurrentItem())||bound(e.getCursor())||(e.getHotbarButton()>=0&&bound(p.getInventory().getItem(e.getHotbarButton())))||e.getClick()==ClickType.SWAP_OFFHAND&&bound(p.getInventory().getItemInOffHand()))e.setCancelled(true);
    }
    @EventHandler public void close(InventoryCloseEvent e){
        if(!(e.getPlayer() instanceof Player p)||!(e.getInventory().getHolder() instanceof Menu m))return;
        if(newborn(p)&&(m.kind==Kind.BIRTH||m.kind==Kind.CONFIRM))Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(p.isOnline()&&newborn(p)&&p.getOpenInventory().getTopInventory().getType()==InventoryType.CRAFTING)birth(p);
        },20);
    }
    private Menu menu(Player p,Kind kind,String context,int size,String title){
        Menu m=new Menu(kind,context,p.getUniqueId());m.inventory=Bukkit.createInventory(m,size,title);
        ItemStack filler=item(Material.BROWN_STAINED_GLASS_PANE,"§8 ",List.of());for(int i=0;i<size;i++)m.inventory.setItem(i,filler);
        return m;
    }
    private ItemStack item(Material type,String name,List<String> lore){
        ItemStack i=new ItemStack(type);var meta=i.getItemMeta();meta.setDisplayName(name);meta.setLore(lore);i.setItemMeta(meta);return i;
    }
    private void button(Menu m,int slot,Material type,String title,String action,String... lore){m.inventory.setItem(slot,item(type,title,List.of(lore)));if(action!=null)m.actions.put(slot,action);}
    void birth(Player p){
        Menu m=menu(p,Kind.BIRTH,"",54,"§6§l1066  ·  选择你的出身");
        int i=0;for(County c:geography.counties()){
            Title t=geography.title(c.id()),d=geography.title(t.parent()),k=geography.title(d.parent());
            button(m,i++,Material.OAK_SIGN,"§e"+t.name(),c.id(),"§7"+k.name()+" · "+d.name(),"§f"+realm.displayOwner(c.id()),"§7坐标 "+c.x()+", "+c.z(),"§a点击选择此地");
        }
        button(m,49,Material.COMPASS,"§6你是一名冒险者",null,"§7选择一个伯爵领作为唯一初次出生地","§7此后无法传送");p.openInventory(m.inventory);
    }
    private void confirm(Player p,String id){
        Menu m=menu(p,Kind.CONFIRM,id,27,"§6确认出身 · "+geography.title(id).name());
        button(m,11,Material.RED_WOOL,"§c返回","back");
        button(m,13,Material.WRITABLE_BOOK,"§e"+geography.title(id).name(),null,"§7初次出生于当地聚落","§7出生后只能步行、乘马或乘船旅行");
        button(m,15,Material.LIME_WOOL,"§a确认出身","confirm");p.openInventory(m.inventory);
    }
    private static final Material[] POLITICAL={Material.RED_WOOL,Material.ORANGE_WOOL,Material.YELLOW_WOOL,Material.LIME_WOOL,Material.GREEN_WOOL,Material.CYAN_WOOL,Material.LIGHT_BLUE_WOOL,Material.BLUE_WOOL,Material.PURPLE_WOOL,Material.MAGENTA_WOOL,Material.PINK_WOOL,Material.BROWN_WOOL};
    private Material tile(County c,State s,int x,int z,int minimum,int maximum){
        if(c==null)return Material.BLUE_STAINED_GLASS_PANE;
        return switch(s.mode){
            case TERRAIN -> {int h=geography.elevation(x,z);yield h<87?Material.GREEN_WOOL:h<125?Material.LIME_TERRACOTTA:h<170?Material.BROWN_TERRACOTTA:Material.WHITE_WOOL;}
            case POLITICAL -> POLITICAL[Math.floorMod(Atlas.politicalGroup(geography,c,s.zoom).hashCode(),POLITICAL.length)];
            case ECONOMY -> {double ratio=(Atlas.economicScore(realm.economy(c.id()))-minimum)/(double)Math.max(1,maximum-minimum);yield ratio<.25?Material.BROWN_TERRACOTTA:ratio<.5?Material.YELLOW_TERRACOTTA:ratio<.75?Material.LIME_WOOL:Material.GREEN_WOOL;}
            case MILITARY -> realm.guardCount(c.id())==0?Material.LIGHT_GRAY_WOOL:realm.guardCount(c.id())<3?Material.ORANGE_WOOL:Material.RED_WOOL;
        };
    }
    private void mapMenu(Player p){
        State s=state(p);Menu m=menu(p,Kind.MAP,"",54,"§6§l不列颠地图  ·  "+MODES[s.mode.ordinal()]+"  "+(s.zoom+1)+"/4");
        int span=Atlas.SPANS[s.zoom],min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
        for(County c:geography.counties()){int v=Atlas.economicScore(realm.economy(c.id()));min=Math.min(min,v);max=Math.max(max,v);}
        for(int row=0;row<6;row++)for(int col=0;col<7;col++){
            int x=s.cx+(int)((col+.5-3.5)*span/7),z=s.cz+(int)((row+.5-3)*span/6);County c=geography.countyAt(x,z);
            // Choose a land point within the cell when the centre is offshore, for a usable coastline overview.
            if(c==null)for(int dz=-1;dz<=1&&c==null;dz++)for(int dx=-1;dx<=1&&c==null;dx++){
                int sx=x+dx*span/21,sz=z+dz*span/18;County nearby=geography.countyAt(sx,sz);if(nearby!=null){c=nearby;x=sx;z=sz;}
            }
            int slot=row*9+col;
            if(c==null){button(m,slot,Material.BLUE_STAINED_GLASS_PANE,"§7海域",null,"§7"+x+", "+z);continue;}
            var v=realm.villages().village(c.id());Title t=geography.title(s.mode==Atlas.Mode.POLITICAL?Atlas.politicalGroup(geography,c,s.zoom):c.id());
            boolean here=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ())!=null&&geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ()).id().equals(c.id());
            button(m,slot,tile(c,s,x,z,min,max),"§e"+t.name()+(here?" §f●":""),"focus:"+c.id(),"§7"+realm.displayOwner(t.id()),"§7村庄人口 "+v.population()+" · "+v.evaluation(),"§7"+x+", "+z,"§a点击聚焦该领地");
        }
        Material[] icons={Material.GRASS_BLOCK,Material.GOLDEN_HELMET,Material.EMERALD,Material.IRON_SWORD};
        for(int i=0;i<4;i++)button(m,7+9*i,icons[i],"§e"+MODES[i]+(i==s.mode.ordinal()?" §a✔":""),"mode"+i);
        button(m,8,Material.SPYGLASS,"§a放大","zoom+");button(m,17,Material.COMPASS,"§e缩小","zoom-");
        button(m,26,Material.SUNFLOWER,"§6全境","reset");button(m,35,Material.ENDER_EYE,"§e当前位置","here");
        button(m,43,Material.FILLED_MAP,"§6查看手持高清地图","detail","§7关闭面板并选中第9格；仍可正常切换物品");
        button(m,44,Material.OAK_SIGN,newborn(p)?"§a选择出身":"§e附近聚落",newborn(p)?"birth":"village");
        button(m,52,Material.SPYGLASS,"§6打开高清战略地图","strategy","§7浏览器中缩放、拖动、查看领地与村庄");
        button(m,53,Material.BARRIER,"§c关闭","close");p.openInventory(m.inventory);
    }
    void village(Player p,String id){
        var v=realm.villages().village(id);if(v==null)return;
        var site=realm.villages().site(id);
        Menu m=menu(p,Kind.VILLAGE,id,54,"§6§l"+realm.villages().name(id)+" · 公告栏");
        button(m,4,Material.OAK_SIGN,"§e"+realm.villages().name(id),null,"§7"+geography.title(site.county()).name()+" · "+(site.primary()?realm.displayOwner(site.county()):site.owner().equals("npc")?"NPC村长":realm.actorName(site.owner())),"§f模拟第 "+v.days()+" 日");
        button(m,19,Material.PLAYER_HEAD,"§e人口 "+v.population(),null,"§7住房容量 "+v.capacity(),"§7虚拟人口；最多16名具名实体村民");
        button(m,21,Material.WHITE_BED,"§e合格住房 "+v.houses(),null,"§7床位 "+v.beds()+" 张；每床容纳2人","§7需要床、实心地板、屋顶、封闭墙与门");
        button(m,23,Material.WHEAT,"§e粮食储备 "+v.food(),null,"§7种植格 "+v.plots(),"§7上日生产 "+v.production()+" / 每日消耗 "+v.consumption());
        button(m,25,Material.WRITABLE_BOOK,"§e村庄评价 "+v.evaluation(),null,"§7综合评分 "+v.satisfaction()+"/100","§7住房40% · 粮食储备35% · 生产25%","§7有空床且粮食生产与储备充足，人口增长");
        button(m,31,Material.GOLD_INGOT,"§e累计村庄税 "+VillageEconomy.money(v.revenueCents()),"treasury:"+site.county(),"§7成熟作物收获 "+v.harvests()+" 次 · 交易 "+v.trades()+" 次","§7村庄生产及活动价值的10%进入封建税收链");
        button(m,38,Material.PLAYER_HEAD,"§e村民名册与职业","people","§7查看每位村民的适性、体力和职责");
        button(m,40,Material.OAK_PLANKS,"§e建筑队列","build","§7施工订单、建筑风格和材料");
        button(m,42,Material.BARREL,"§e公共建造仓库","warehouse","§7坐标 "+(site.x()+4)+", "+(site.z()-4),"§7将材料放入仓库");
        if(!site.primary()&&site.owner().equals("npc"))button(m,46,Material.GOLD_NUGGET,"§e接管NPC村庄","claim","§7需现场100金币和50声望","§7冒险者最多拥有2村");
        button(m,49,Material.BARRIER,"§c关闭","close");p.openInventory(m.inventory);
    }
    private static Material jobIcon(Residents.Job j){return switch(j){case FARMER->Material.WHEAT;case WOODCUTTER->Material.IRON_AXE;case MINER->Material.IRON_PICKAXE;case SMITH->Material.ANVIL;case TRADER->Material.EMERALD;case BUILDER->Material.OAK_PLANKS;case GUARD->Material.SHIELD;case LABORER->Material.STICK;};}
    private void people(Player p,String id){
        var v=realm.villages().village(id);if(v==null)return;Menu m=menu(p,Kind.PEOPLE,id,54,"§6§l"+realm.villages().name(id)+" · 村民");
        for(var person:realm.villages().residents().people(id,v.population())){
            int slot=person.slot();button(m,10+(slot/7)*9+slot%7,jobIcon(person.job()),"§e"+person.name()+" · "+person.job().label,"person:"+slot,"§7体力 "+person.stamina()+"/100","§7本职适性 "+person.aptitude(person.job())+"/100","§7"+realm.villages().residents().duty(person));
        }
        button(m,49,Material.BARRIER,"§e返回公告栏","back");p.openInventory(m.inventory);
    }
    void person(Player p,String id,int slot){
        var village=realm.villages().village(id);if(village==null)return;var person=realm.villages().residents().person(id,slot,village.population());if(person==null)return;
        Menu m=menu(p,Kind.PERSON,id+"|"+slot,54,"§6§l"+person.name()+" · "+person.job().label);
        button(m,4,Material.PLAYER_HEAD,"§e"+person.name(),null,"§7体力 "+person.stamina()+"/100","§7当前："+realm.villages().residents().duty(person),"§7最适合："+person.best().label);
        for(Residents.Job j:Residents.Job.values()){int i=j.ordinal();button(m,19+i,jobIcon(j),"§e"+j.label+" · "+person.aptitude(j)+(person.job()==j?" §a✔":""),plugin.residents().manager(p,id)?"job:"+j.name():null,"§7职业适性 "+person.aptitude(j)+"/100",plugin.residents().manager(p,id)?"§a点击指派":"§7需村庄管理权限");}
        button(m,40,Material.EMERALD,"§e交易","trade","§7须在村民旁边");
        button(m,49,Material.BARRIER,"§e返回村民名册","back");p.openInventory(m.inventory);
    }
    private void buildMenu(Player p,String id){
        Menu m=menu(p,Kind.BUILD,id,54,"§6§l"+realm.villages().name(id)+" · 建造队列");
        int i=0;for(var o:realm.villages().construction().orders(id).stream().filter(x->!x.complete()).limit(5).toList()){
            button(m,i++,Material.WRITABLE_BOOK,"§e#"+o.id()+" "+o.type().label+" · "+o.style().label,plugin.residents().manager(p,id)?"cancel:"+o.id():null,"§7"+o.progress()+"/"+o.total(),"§7"+o.status(),"§7点击取消剩余施工");
        }
        Material[] icons={Material.WHITE_BED,Material.HAY_BLOCK,Material.CRAFTING_TABLE,Material.FURNACE,Material.SHIELD,Material.BARREL,Material.EMERALD,Material.WHEAT};
        for(Construction.Type type:Construction.Type.values()){int n=type.ordinal();button(m,19+n,icons[n],"§e"+type.label,plugin.residents().manager(p,id)?"type:"+type.name():null,"§7选择风格并提交订单","§7在你站立处建造，须提前选择平坦空地");}
        int complete=(int)realm.villages().construction().orders(id).stream().filter(Construction.Order::complete).count();
        button(m,40,Material.BARREL,"§e仓库与材料","warehouse","§7已完工建筑 "+complete+" 栋");button(m,49,Material.BARRIER,"§e返回公告栏","back");p.openInventory(m.inventory);
    }
    private void style(Player p,String id,Construction.Type type){
        Menu m=menu(p,Kind.STYLE,id+"|"+type.name(),54,"§6§l建造 "+type.label+" · 选择风格");
        for(Construction.Style style:Construction.Style.values()){
            List<String> lore=new ArrayList<>();lore.add("§7仓库所需材料（整栋）");Construction.cost(type,style).forEach((k,n)->lore.add("§f"+k+" × "+n));lore.add("§a点击提交；以当前位置为建筑中心");
            button(m,20+style.ordinal()*2,new Material[]{Material.HAY_BLOCK,Material.SPRUCE_PLANKS,Material.STONE_BRICKS}[style.ordinal()],"§e"+style.label,"style:"+style.name(),lore.toArray(String[]::new));
        }button(m,49,Material.BARRIER,"§e返回建造队列","back");p.openInventory(m.inventory);
    }
    void treasury(Player p,String id){
        Title title=geography.title(id);if(title==null)return;var t=realm.villages().treasury(id);
        Menu m=menu(p,Kind.TREASURY,id,54,"§6§l"+title.name()+" · 金库");
        button(m,4,Material.GOLD_BLOCK,"§6余额 "+VillageEconomy.money(t.balance()),null,"§7持有人 "+realm.displayOwner(id),"§7头衔金库独立于玩家私人金币");
        button(m,20,Material.GOLD_INGOT,"§e总收入 "+VillageEconomy.money(t.income()),null,"§7全部税收及下级上缴");
        button(m,22,Material.MAP,"§e上缴 "+VillageEconomy.money(t.tribute()),title.parent()==null?null:"treasury:"+title.parent(),"§7新收入上缴率 "+VillageEconomy.tributeRate(title.rank())+"%");
        button(m,24,Material.CHEST,"§e已支取 "+VillageEconomy.money(t.withdrawn()),null,"§7头衔转让后，金库仍属于该头衔");
        if(realm.isLord(p.getUniqueId(),id))for(int i=0;i<3;i++){int amount=new int[]{10,100,1000}[i];button(m,29+i*2,Material.GOLD_NUGGET,"§a支取 "+amount+" 金币","withdraw:"+amount,"§7转入个人钱包");}
        button(m,49,Material.BARRIER,"§c关闭","close");p.openInventory(m.inventory);
    }
    void court(Player p,String id){
        if(newborn(p)){birth(p);return;}Title t=geography.title(id);Menu m=menu(p,Kind.COURT,id,54,"§6§l宫廷 · "+t.name());
        button(m,4,Material.PLAYER_HEAD,"§6"+realm.displayOwner(id),null,"§7"+t.name(),"§f“旅人，我们需要物资与可靠的人才。”");
        County c=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
        if(c!=null){var e=realm.economy(c.id());
            button(m,20,Material.WHEAT,"§e领取委托","quest accept","§7交付16个小麦","§a奖励 40 金币 · 25 声望");
            button(m,22,Material.CHEST,"§e交付委托","quest turnin","§7向当地宫廷交付物资");
            button(m,24,Material.EMERALD,"§e领地经济",null,"§7人口 "+e.population(),"§7粮食 "+e.food()+" · 木材 "+e.timber(),"§7矿石 "+e.ore()+" · 国库 "+e.treasury(),"§7卫兵 "+realm.guardCount(c.id()));
            int i=29;String title=c.id();while(title!=null&&geography.title(title).parent()!=null){
                Title tt=geography.title(title);int needed=tt.rank()==Rank.COUNTY?100:400;
                button(m,i++,Material.GOLDEN_HELMET,"§e申请 "+tt.name(),"petition "+title,"§7需要上级领主批准","§7声望 ≥ "+needed+"，上级好感 ≥ 10");title=tt.parent();
            }
        }
        button(m,39,Material.OAK_SIGN,"§e村庄公告栏","village:"+id,"§7人口、住房、粮食及评价");
        button(m,40,Material.BOOK,"§e查看内阁","cabinet "+id,"§7查看宫廷现任官员");
        button(m,41,Material.GOLD_BLOCK,"§e领主金库","treasury:"+id,"§7收税记录、金库和上缴");
        button(m,49,Material.BARRIER,"§c结束对话","close");p.openInventory(m.inventory);
    }
    private void act(Player p,Menu m,String action){
        switch(m.kind){
            case BIRTH -> confirm(p,action);
            case CONFIRM -> {if(action.equals("back"))birth(p);else {if(plugin.chooseBirth(p,m.context))p.closeInventory();}}
            case MAP -> {
                if(action.equals("birth")){birth(p);return;}
                if(action.equals("close")){p.closeInventory();return;}
                if(action.equals("detail")){p.closeInventory();p.getInventory().setHeldItemSlot(ATLAS_SLOT);return;}
                if(action.equals("strategy")){p.closeInventory();if(plugin.strategy()!=null)plugin.strategy().offer(p);return;}
                if(action.equals("village")){var c=realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());if(c!=null)village(p,c.id());return;}
                State s=state(p);
                if(action.equals("reset")){s.cx=Atlas.CENTER_X;s.cz=Atlas.CENTER_Z;s.zoom=0;}
                else if(action.equals("here")){s.cx=p.getLocation().getBlockX();s.cz=p.getLocation().getBlockZ();s.zoom=Math.max(1,s.zoom);}
                else if(action.equals("zoom+"))s.zoom=Math.min(3,s.zoom+1);
                else if(action.equals("zoom-")){s.zoom=Math.max(0,s.zoom-1);if(s.zoom==0){s.cx=Atlas.CENTER_X;s.cz=Atlas.CENTER_Z;}}
                else if(action.startsWith("mode"))s.mode=Atlas.Mode.values()[Integer.parseInt(action.substring(4))];
                else if(action.startsWith("focus:")){County c=geography.county(action.substring(6));if(c!=null){s.cx=c.x();s.cz=c.z();s.zoom=Math.max(1,s.zoom);}}
                s.lastFrame="";mapMenu(p);
            }
            case COURT -> {if(action.startsWith("village:")){village(p,action.substring(8));return;}if(action.startsWith("treasury:")){treasury(p,action.substring(9));return;}p.closeInventory();if(!action.equals("close")){p.performCommand("realm "+action);refresh(p);}}
            case VILLAGE -> {
                if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.equals("people"))people(p,m.context);
                else if(action.equals("build"))buildMenu(p,m.context);
                else if(action.equals("warehouse")){p.closeInventory();plugin.residents().warehouse(p,m.context);}
                else if(action.equals("claim")){p.closeInventory();p.performCommand("realm claim");}
                else p.closeInventory();
            }
            case PEOPLE -> {if(action.startsWith("person:"))person(p,m.context,Integer.parseInt(action.substring(7)));else village(p,m.context);}
            case PERSON -> {String[] c=m.context.split("\\|");int slot=Integer.parseInt(c[1]);
                if(action.startsWith("job:")){plugin.residents().assign(p,c[0],slot,Residents.Job.valueOf(action.substring(4)));person(p,c[0],slot);}
                else if(action.equals("trade")){p.closeInventory();plugin.residents().trade(p,c[0],slot);}else people(p,c[0]);}
            case BUILD -> {if(action.startsWith("type:"))style(p,m.context,Construction.Type.valueOf(action.substring(5)));
                else if(action.startsWith("cancel:")){if(plugin.residents().manager(p,m.context))realm.villages().construction().cancel(m.context,Integer.parseInt(action.substring(7)));plugin.saveNow();buildMenu(p,m.context);}
                else if(action.equals("warehouse")){p.closeInventory();plugin.residents().warehouse(p,m.context);}else village(p,m.context);}
            case STYLE -> {String[] c=m.context.split("\\|");if(action.startsWith("style:"))plugin.residents().queue(p,c[0],Construction.Type.valueOf(c[1]),Construction.Style.valueOf(action.substring(6)));buildMenu(p,c[0]);}
            case TREASURY -> {if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.startsWith("withdraw:")){p.performCommand("realm withdraw "+m.context+" "+action.substring(9));refresh(p);treasury(p,m.context);}
                else p.closeInventory();}

        }
    }
}
