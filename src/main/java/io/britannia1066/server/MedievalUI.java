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
        Atlas.Mode mode=Atlas.Mode.TERRAIN;int zoom=0,cx=Atlas.CENTER_X,cz=Atlas.CENTER_Z,previous=0;String lastFrame="";
    }
    private enum Kind{BIRTH,CONFIRM,MAP,COURT}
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
            Bukkit.getScheduler().runTaskLater(plugin,()->{if(p.isOnline()&&newborn(p)){openAtlas(p);Bukkit.getScheduler().runTaskLater(plugin,()->{if(p.isOnline()&&newborn(p))birth(p);},40);}},15);
        }
    }
    void shutdown(){bars.values().forEach(a->{for(BossBar b:a)b.removeAll();});bars.clear();}
    private void refresh(Player p){
        var q=realm.profile(p.getUniqueId());if(q==null)return;
        BossBar[] pair=bars.computeIfAbsent(p.getUniqueId(),id->{
            BossBar a=Bukkit.createBossBar("金币",BarColor.YELLOW,BarStyle.SOLID),b=Bukkit.createBossBar("声望",BarColor.PURPLE,BarStyle.SOLID);
            a.setProgress(1);b.setProgress(1);a.addPlayer(p);b.addPlayer(p);return new BossBar[]{a,b};});
        pair[0].setTitle("§6金币  §f"+q.coins());pair[1].setTitle("§d声望  §f"+q.prestige());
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
                String key=s.mode+":"+s.zoom+":"+s.cx+":"+s.cz+":"+(s.mode==Atlas.Mode.ECONOMY?day:0)+":"+guardRevision;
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
        if(found>=0){ItemStack item=inv.getItem(found);MapMeta meta=(MapMeta)item.getItemMeta();if(meta.getMapView()==null||meta.getMapView().getId()!=mapView(p).getId()){meta.setMapView(mapView(p));item.setItemMeta(meta);}
            if(found!=ATLAS_SLOT){ItemStack previous=inv.getItem(ATLAS_SLOT);inv.setItem(ATLAS_SLOT,item);inv.setItem(found,previous);}return;}
        int slot=ATLAS_SLOT;
        if(inv.getItem(slot)!=null){int free=inv.firstEmpty();if(free<0)return;inv.setItem(free,inv.getItem(slot));}
        ItemStack item=new ItemStack(Material.FILLED_MAP);MapMeta meta=(MapMeta)item.getItemMeta();
        meta.setDisplayName("§6§l不列颠纪年 · 御用地图");meta.setLore(List.of("§7永久绑定 · 不可丢弃、交易或销毁","§e手持地图滚轮缩放，右键打开图层面板","§7交换副手键呼出 / 收起地图（可自行设为 M）"));
        meta.setMapView(mapView(p));meta.getPersistentDataContainer().set(atlasKey,PersistentDataType.STRING,p.getUniqueId().toString());item.setItemMeta(meta);inv.setItem(slot,item);
    }
    private int atlasSlot(Player p){for(int i=0;i<9;i++)if(owned(p.getInventory().getItem(i),p))return i;return -1;}
    void openAtlas(Player p){
        give(p);int slot=atlasSlot(p);
        if(slot<0){p.sendMessage("§e请将地图快捷栏留出一格，再重新进入地图。");return;}
        State s=state(p);if(p.getInventory().getHeldItemSlot()!=slot)s.previous=p.getInventory().getHeldItemSlot();
        p.getInventory().setHeldItemSlot(slot);hint(p);
    }
    private void hint(Player p){State s=state(p);p.sendActionBar("§6"+MODES[s.mode.ordinal()]+"视图 §8· §e缩放 "+(s.zoom+1)+"/4 §8· §f右键图层 §8· §7滚轮放大/缩小");}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){
        Player p=e.getPlayer();if(p.isSneaking()&&!bound(e.getMainHandItem())&&!bound(e.getOffHandItem()))return;
        e.setCancelled(true);if(owned(p.getInventory().getItemInMainHand(),p)){int prev=state(p).previous;if(prev==atlasSlot(p))prev=0;p.getInventory().setHeldItemSlot(prev);}else openAtlas(p);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void scroll(PlayerItemHeldEvent e){
        Player p=e.getPlayer();if(!owned(p.getInventory().getItem(e.getPreviousSlot()),p))return;
        e.setCancelled(true);State s=state(p);int delta=Math.floorMod(e.getNewSlot()-e.getPreviousSlot(),9);
        int next=Math.max(0,Math.min(3,s.zoom+(delta<=4?1:-1)));if(next==s.zoom)return;s.zoom=next;
        if(next==0){s.cx=Atlas.CENTER_X;s.cz=Atlas.CENTER_Z;}
        else if(s.zoom==1||s.cx==Atlas.CENTER_X&&s.cz==Atlas.CENTER_Z){s.cx=p.getLocation().getBlockX();s.cz=p.getLocation().getBlockZ();}
        s.lastFrame="";hint(p);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND||!owned(e.getItem(),e.getPlayer()))return;
        if(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK){e.setCancelled(true);mapMenu(e.getPlayer());}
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
    private void mapMenu(Player p){
        State s=state(p);Menu m=menu(p,Kind.MAP,"",27,"§6§l不列颠地图 · 图层");
        Material[] icons={Material.GRASS_BLOCK,Material.GOLDEN_HELMET,Material.EMERALD,Material.IRON_SWORD};
        String[] descriptions={"地势、海岸、首府","缩放0：伯爵领；1：公国；2以上：王国","经济总量越高，颜色越绿","实际已登记卫兵数量：越多越红"};
        for(int i=0;i<4;i++)button(m,10+i*2,icons[i],"§e"+MODES[i]+"视图"+(i==s.mode.ordinal()?" §a✔":""),"mode"+i,"§7"+descriptions[i]);
        button(m,22,Material.COMPASS,"§6返回全境","reset","§7恢复全地图及初始缩放");
        button(m,4,Material.PAPER,"§f缩放 "+(s.zoom+1)+"/4",null,"§7手持地图滚轮缩放");
        if(newborn(p))button(m,24,Material.OAK_SIGN,"§a选择出身","birth");p.openInventory(m.inventory);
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
        button(m,40,Material.BOOK,"§e查看内阁","cabinet "+id,"§7查看宫廷现任官员");
        button(m,49,Material.BARRIER,"§c结束对话","close");p.openInventory(m.inventory);
    }
    private void act(Player p,Menu m,String action){
        switch(m.kind){
            case BIRTH -> confirm(p,action);
            case CONFIRM -> {if(action.equals("back"))birth(p);else {if(plugin.chooseBirth(p,m.context))p.closeInventory();}}
            case MAP -> {if(action.equals("birth")){birth(p);return;}State s=state(p);
                if(action.equals("reset")){s.cx=Atlas.CENTER_X;s.cz=Atlas.CENTER_Z;s.zoom=0;}
                else if(action.startsWith("mode"))s.mode=Atlas.Mode.values()[Integer.parseInt(action.substring(4))];
                s.lastFrame="";p.closeInventory();openAtlas(p);}
            case COURT -> {p.closeInventory();if(!action.equals("close")){p.performCommand("realm "+action);refresh(p);}}
        }
    }
}
