package io.britannia1066.server;

import io.britannia1066.core.*;
import com.google.gson.*;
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
    private final Map<UUID,Menu> active=new HashMap<>();
    private final Map<UUID,String> buildNotices=new HashMap<>();
    private final Map<UUID,String> hudRevision=new HashMap<>();
    private final Map<UUID,String> chatTitles=new java.util.concurrent.ConcurrentHashMap<>();
    String chatTitle(UUID id){return chatTitles.getOrDefault(id,"冒险者");}
    private int tokenCounter;
    private final LinkedHashMap<String,BufferedImage> cache=new LinkedHashMap<>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,BufferedImage> e){return size()>24;}
    };
    private static final String[] MODES={"地形","政治","经济","军事"};
    private static final int ATLAS_SLOT=8;
    private static class State{
        Atlas.Mode mode=Atlas.Mode.TERRAIN;int zoom=0,cx=Atlas.CENTER_X,cz=Atlas.CENTER_Z;String lastFrame="";
    }
    private enum Kind{BIRTH,CONFIRM,MAP,COURT,VILLAGE,TREASURY,PEOPLE,PERSON,BUILD,STYLE,HUB,HELP,CABINET,GOVERNANCE,TITLE,TARGET,VILLAGE_LIST,FOUND,FLAG,PRIMARY,DEMESNE,DEMESNE_CONFIRM,ONLINE,PLAN,FORM_LIST,FORM_CONFIRM}
    private static final class Menu implements InventoryHolder{
        final Kind kind;final String context;final UUID player;final Map<Integer,String> actions=new HashMap<>();Inventory inventory;String title;int token;
        Menu(Kind kind,String context,UUID player){this.kind=kind;this.context=context;this.player=player;}
        @Override public Inventory getInventory(){return inventory;}
    }
    MedievalUI(BritanniaPlugin plugin,Geography geography,Realm realm){
        this.plugin=plugin;this.geography=geography;this.realm=realm;atlasKey=new NamespacedKey(plugin,"bound_atlas");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{for(Player p:Bukkit.getOnlinePlayers()){if(!plugin.gate().ready(p))continue;refresh(p);if(!owned(p.getInventory().getItem(ATLAS_SLOT),p))give(p);}},20,20);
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
    void shutdown(){active.clear();hudRevision.clear();}
    private void refresh(Player p){
        var q=realm.profile(p.getUniqueId());if(q==null||!plugin.gate().ready(p))return;
        County c=p.getWorld().getName().equals(plugin.getConfig().getString("world","britannia_castles"))?geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ()):null;
        String superior=c==null?null:realm.liege(c.id());String area=c==null?"海域 · 未属领地":(superior==null?"独立伯爵领":geography.title(superior).name())+" - "+geography.title(c.id()).name();
        String primary=realm.primaryTitle(p.getUniqueId()),name=realm.primaryName(p.getUniqueId());
        chatTitles.put(p.getUniqueId(),name);
        var local=c==null?null:realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
        if(local!=null)area+=" · "+local.name();
        int mx=p.getLocation().getBlockX(),mz=p.getLocation().getBlockZ();
        String flag=primary.equals(Realm.ADVENTURER)?"":realm.flag(primary).encode();
        var order=local==null?null:realm.villages().construction().current(local.id());
        long queued=local==null?0:realm.villages().construction().orders(local.id()).stream().filter(o->!o.complete()).count();
        String progress=order==null?(queued>0?"自建待验收 · "+queued+" 项":""):order.type().label+" · "+order.status()+" "+order.progress()*100/Math.max(1,order.total())+"%";
        String key=progress+"|"+queued+"|"+area+"|"+q.coins()+"|"+q.prestige()+"|"+realm.economy("c_london").days()+"|"+name+"|"+flag+"|"+Math.floorDiv(mx,10)+"|"+Math.floorDiv(mz,10);
        if(key.equals(hudRevision.get(p.getUniqueId())))return;
        JsonObject json=new JsonObject();json.addProperty("type","hud");json.addProperty("area",area);json.addProperty("primary",name);json.addProperty("primaryFlag",flag);json.addProperty("coins",q.coins());json.addProperty("prestige",q.prestige());json.addProperty("days",realm.economy("c_london").days());
        json.addProperty("settlement",local==null?"":local.name());json.addProperty("construction",progress);json.addProperty("constructionPct",order==null?0:order.progress()*100/Math.max(1,order.total()));json.addProperty("constructionQueue",queued);JsonArray marks=new JsonArray();
        if(c!=null)for(var site:realm.villages().sites())if(Math.abs(site.x()-mx)<=250&&Math.abs(site.z()-mz)<=250){JsonObject mark=new JsonObject();mark.addProperty("x",site.x());mark.addProperty("z",site.z());mark.addProperty("primary",site.primary());marks.add(mark);}
        json.add("nearby",marks);
        if(plugin.gate().send(p,json))hudRevision.put(p.getUniqueId(),key);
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
        meta.setDisplayName("§6§l不列颠纪年");
        meta.setLore(List.of("§7永久绑定于快捷栏第9格","§e右键打开统一纪年：地图、人物、领地、聚落","§7正常滚轮切换物品，不占用副手键"));
    }
    void openAtlas(Player p){if(!plugin.gate().ready(p))return;give(p);closeMenu(p);if(plugin.strategy()==null||!plugin.strategy().openClient(p))p.sendMessage("§c高清地图连接失败，请确保客户端模组版本一致。");}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){
        // No key remapping or hotbar locking. Only prevent the bound item moving into the offhand.
        if(bound(e.getMainHandItem())||bound(e.getOffHandItem()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
        if(!plugin.gate().ready(e.getPlayer())||e.getHand()!=EquipmentSlot.HAND||!owned(e.getItem(),e.getPlayer()))return;
        if(e.getClickedBlock()!=null&&e.getClickedBlock().getState() instanceof org.bukkit.block.Sign sign&&sign.getPersistentDataContainer().has(new NamespacedKey(plugin,"village_board"),PersistentDataType.STRING))return;
        if(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK){e.setCancelled(true);hub(e.getPlayer());}
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(bound(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler public void death(PlayerDeathEvent e){e.getDrops().removeIf(this::bound);}
    @EventHandler public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(plugin,()->give(e.getPlayer()));}
    @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();active.remove(id);hudRevision.remove(id);chatTitles.remove(id);states.remove(id);}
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
        Menu m=new Menu(kind,context,p.getUniqueId());m.title=title;m.inventory=Bukkit.createInventory(m,size,title);
        ItemStack filler=item(Material.BROWN_STAINED_GLASS_PANE,"§8 ",List.of());for(int i=0;i<size;i++)m.inventory.setItem(i,filler);
        return m;
    }
    private ItemStack item(Material type,String name,List<String> lore){
        ItemStack i=new ItemStack(type);var meta=i.getItemMeta();meta.setDisplayName(name);meta.setLore(lore);i.setItemMeta(meta);return i;
    }
    private void button(Menu m,int slot,Material type,String title,String action,String... lore){m.inventory.setItem(slot,item(type,title,List.of(lore)));if(action!=null)m.actions.put(slot,action);}
    private static String clean(String text){return text==null?"":org.bukkit.ChatColor.stripColor(text);}
    private String section(Menu m,int slot,boolean action){
        return switch(m.kind){
            case VILLAGE -> slot==4?"聚落总览":slot<32?"民生与财政":"管理操作";
            case PEOPLE -> slot==49?"导航":"村民名册";
            case PERSON -> slot==4?"人物档案":slot>=19&&slot<=26?"职业适性与指派":"操作";
            case BUILD -> slot<5?"正在施工":slot>=19&&slot<=26?"规划新建筑":"仓库与导航";
            case STYLE -> slot==49?"导航":"选择建筑风格";
            case TREASURY -> slot<29?"金库账目":"领主操作";
            case COURT -> slot==4?"宫廷人物":slot<29?"委托与经济":slot<39?"申请头衔":"宫廷事务";
            case BIRTH -> slot==49?"出身说明":"选择伯爵领";
            case HUB -> slot<20?"我的角色与领地":"王国事务";
            case HELP -> "分类指令";
            case CABINET -> slot<40?"内阁职位":"治理";
            case GOVERNANCE,TITLE,PRIMARY,DEMESNE,DEMESNE_CONFIRM -> slot<20?"领地概要":"治理与权限";
            case VILLAGE_LIST -> slot==49?"导航":"聚落";
            default -> action?"可用操作":"详情";
        };
    }
    private void show(Player p,Menu m){
        if(!plugin.gate().ready(p))return;
        if(p.getOpenInventory().getTopInventory().getType()!=InventoryType.CRAFTING)p.closeInventory();
        m.token=++tokenCounter;active.put(p.getUniqueId(),m);
        JsonObject json=new JsonObject();json.addProperty("type","menu");json.addProperty("token",m.token);json.addProperty("kind",m.kind.name());json.addProperty("context",m.context);json.addProperty("title",clean(m.title));
        if(geography.title(m.context)!=null||realm.villages().site(m.context)!=null)json.addProperty("flag",realm.flag(m.context).encode());
        JsonArray cards=new JsonArray();
        for(int i=0;i<m.inventory.getSize();i++){
            ItemStack item=m.inventory.getItem(i);if(item==null||!item.hasItemMeta())continue;var meta=item.getItemMeta();String name=clean(meta.getDisplayName());
            if(name.isBlank())continue;
            JsonObject card=new JsonObject();card.addProperty("slot",i);card.addProperty("name",name);card.addProperty("material",item.getType().name());card.addProperty("action",m.actions.containsKey(i));card.addProperty("section",section(m,i,m.actions.containsKey(i)));
            String act=m.actions.getOrDefault(i,"");String target=act.startsWith("governance:")?act.substring(11):act.startsWith("village:")?act.substring(8):act.startsWith("primary:")?act.substring(8):act.startsWith("demesne:")?act.substring(8):"";
            if(geography.title(target)!=null||realm.villages().site(target)!=null)card.addProperty("flag",realm.flag(target).encode());
            JsonArray lore=new JsonArray();if(meta.getLore()!=null)for(String line:meta.getLore())lore.add(clean(line));card.add("lore",lore);cards.add(card);
        }
        json.add("cards",cards);
        if(!plugin.gate().send(p,json)){active.remove(p.getUniqueId());p.sendMessage("§c模组界面传输失败，请重新连接。");}
    }
    private void closeMenu(Player p){
        active.remove(p.getUniqueId());JsonObject json=new JsonObject();json.addProperty("type","close");plugin.gate().send(p,json);p.closeInventory();
    }
    void remoteClick(Player p,int token,int slot){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token||!plugin.gate().ready(p))return;
        String action=m.actions.get(slot);if(action==null)return;
        // A previously displayed screen is immutable and scoped to this player. Revalidate all
        // mutations in Realm / ResidentService / the command handlers.
        if(newborn(p)&&m.kind!=Kind.BIRTH&&m.kind!=Kind.CONFIRM){birth(p);return;}
        act(p,m,action);
    }
    void remoteClose(Player p,int token){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token)return;active.remove(p.getUniqueId());
        if(newborn(p))Bukkit.getScheduler().runTaskLater(plugin,()->{if(p.isOnline()&&newborn(p)&&!active.containsKey(p.getUniqueId()))birth(p);},15);
    }
    void remoteRefresh(Player p,int token){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token)return;
        switch(m.kind){
            case VILLAGE -> village(p,m.context);
            case FOUND -> charter(p);
            case PLAN -> plan(p,m.context);
            case ONLINE -> online(p,Integer.parseInt(m.context));
            case PEOPLE -> people(p,m.context);
            case PERSON -> {String[] bits=m.context.split("\\|");person(p,bits[0],Integer.parseInt(bits[1]));}
            case BUILD -> buildMenu(p,m.context);
            case TREASURY -> treasury(p,m.context);
            case HUB -> hub(p);
            case CABINET -> cabinet(p,m.context);
            default -> {}
        }
    }
    private void found(Player p){charter(p);}
    void charter(Player p){
        if(newborn(p)){birth(p);return;}
        var a=plugin.charters().assess(p);Menu m=new Menu(Kind.FOUND,a.context(),p.getUniqueId());m.token=++tokenCounter;active.put(p.getUniqueId(),m);
        JsonObject json=new JsonObject();json.addProperty("type","charter");json.addProperty("token",m.token);json.addProperty("context",a.context());
        json.addProperty("mode",a.mode());json.addProperty("target",a.target());json.addProperty("free",a.free());json.addProperty("remaining",realm.charters(p.getUniqueId()));
        JsonArray costs=new JsonArray();for(var c:a.costs()){JsonObject row=new JsonObject();row.addProperty("material",c.material());row.addProperty("label",c.label());row.addProperty("have",c.have());row.addProperty("need",c.need());costs.add(row);}json.add("costs",costs);
        JsonArray reasons=new JsonArray();a.reasons().forEach(reasons::add);json.add("reasons",reasons);
        if(p.getOpenInventory().getTopInventory().getType()!=InventoryType.CRAFTING)p.closeInventory();
        if(!plugin.gate().send(p,json))active.remove(p.getUniqueId());
    }
    void remoteFound(Player p,int token,String name){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token||m.kind!=Kind.FOUND||newborn(p))return;
        plugin.charters().confirm(p,m.context,name);
    }
    void hub(Player p){
        if(newborn(p)){birth(p);return;}
        plugin.charters().sync(p);Menu m=menu(p,Kind.HUB,"",54,"§6不列颠纪年");
        var q=realm.profile(p.getUniqueId());if(q==null)return;
        County c=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
        button(m,1,Material.PLAYER_HEAD,p.getName(),null,"金币 "+q.coins(),"声望 "+q.prestige(),"出身 "+geography.title(q.origin()).name());
        button(m,3,Material.WRITABLE_BOOK,"当前委托",null,q.quest().isBlank()?"尚未领取":q.quest(),"在宫廷与领主交谈，领取和交付任务");
        button(m,9,Material.PAPER,"拓殖特许令 "+realm.charters(p.getUniqueId())+" 张",null,"每次建村或接管消耗一张；不会因重生补充");
        button(m,5,Material.GOLDEN_HELMET,"主头衔 · "+realm.primaryName(p.getUniqueId()),"primary","点击设置主头衔","当前实际持有 "+realm.holdings(p.getUniqueId()).size()+" 个头衔");
        if(c!=null){
            var e=realm.economy(c.id());button(m,7,Material.COMPASS,geography.title(c.id()).name(),null,geography.title(geography.title(c.id()).parent()).name(),"人口 "+e.population()+" · 粮食 "+e.food(),"领主 "+realm.displayOwner(c.id()));
            button(m,20,Material.OAK_SIGN,"当前伯爵领聚落","villages:"+c.id(),"查看本地全部聚落及坐标");
            button(m,22,Material.GOLD_BLOCK,"当地金库","treasury:"+c.id(),"税收、上缴和领主余额");
            button(m,24,Material.BOOK,"当地内阁","cabinet:"+c.id(),"查看宫廷官员");
            button(m,26,Material.SHIELD,"领地治理","governance:"+c.id(),"领地权限、城堡与卫兵");
            button(m,30,Material.OAK_PLANKS,"建立自己的村庄","found","选址后输入名称","消耗一张拓殖特许令和初始材料");
            var site=realm.villages().at(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
            if(site!=null)button(m,11,Material.OAK_SIGN,"村庄查看/编辑","plan:"+site.id(),site.name(),"点击进入鸟瞰图与建造管理");
            button(m,28,Material.WRITABLE_BOOK,"当地宫廷","court:"+c.id(),"任务、册封、对话；需走到宫廷附近执行");
        }
        button(m,13,Material.PLAYER_HEAD,"在线玩家 "+Bukkit.getOnlinePlayers().size()+" 人","online","查看玩家及主头衔");
        button(m,32,Material.FILLED_MAP,"战略地图","map","全屏地形、政治、经济与军事图层");
        button(m,34,Material.WRITTEN_BOOK,"冒险者手册","help","全部项目指令及玩法");
        button(m,36,Material.GOLDEN_HELMET,"我的领地治理","titles","管理自己持有的头衔");button(m,42,Material.GOLDEN_HELMET,"宣称与建立头衔","formation","查看尚未成立的公国和王国");
        if(realm.hasSuperiorTitle(p.getUniqueId())){
            String direct=realm.demesne(p.getUniqueId());button(m,40,Material.IRON_HELMET,"直辖领地","demesne",direct.isEmpty()?"尚未指定":"现任直辖："+geography.title(direct).name(),"公爵及以上可选择一个下辖伯爵领");
        }
        button(m,49,Material.BARRIER,"返回游戏","close");show(p,m);
    }
    private void online(Player p,int page){
        var players=Bukkit.getOnlinePlayers().stream().filter(q->plugin.gate().ready(q)).sorted(Comparator.comparing(Player::getName)).toList();
        int pages=Math.max(1,(players.size()+39)/40);page=Math.max(0,Math.min(page,pages-1));
        Menu m=menu(p,Kind.ONLINE,String.valueOf(page),54,"§6在线玩家 · "+players.size()+" 人 · "+(page+1)+"/"+pages);
        for(int i=page*40;i<Math.min(players.size(),page*40+40);i++){Player q=players.get(i);button(m,i-page*40,Material.PLAYER_HEAD,q.getName(),null,realm.primaryName(q.getUniqueId()),"在线 · 延迟 "+q.getPing()+"ms");}
        if(page>0)button(m,45,Material.ARROW,"上一页","page:"+(page-1));if(page+1<pages)button(m,53,Material.ARROW,"下一页","page:"+(page+1));button(m,49,Material.BARRIER,"返回纪年","back");show(p,m);
    }
    void plan(Player p,String id){
        var v=realm.villages().village(id);var site=realm.villages().site(id);if(v==null||site==null||!plugin.gate().ready(p))return;
        if(newborn(p)){birth(p);return;}if(p.getOpenInventory().getTopInventory().getType()!=InventoryType.CRAFTING)p.closeInventory();
        Menu m=new Menu(Kind.PLAN,id,p.getUniqueId());m.token=++tokenCounter;active.put(p.getUniqueId(),m);
        boolean local=plugin.residents().local(p,id),edit=local&&plugin.residents().manager(p,id);
        JsonObject json=new JsonObject();json.addProperty("type","plan");json.addProperty("notice",buildNotices.getOrDefault(p.getUniqueId(),""));json.addProperty("token",m.token);json.addProperty("context",id);json.addProperty("title",site.name());
        json.addProperty("cx",site.x());json.addProperty("cz",site.z());json.addProperty("r",VillageEconomy.RADIUS);json.addProperty("edit",edit);json.addProperty("local",local);json.addProperty("pop",v.population());json.addProperty("beds",v.beds());json.addProperty("food",v.food());
        json.addProperty("flag",realm.flag(id).encode());json.addProperty("evaluation",v.evaluation());json.addProperty("centerLevel",realm.villages().centerLevel(id));json.addProperty("buildingLevels",realm.villages().buildingLevels(id));json.addProperty("development",realm.villages().development(id));
        realm.villages().reconcile(id);Location storage=plugin.residents().warehouseLocation(id);if(storage!=null){json.addProperty("warehouseX",storage.getBlockX());json.addProperty("warehouseZ",storage.getBlockZ());}
        StringBuilder tiles=new StringBuilder();for(int z=-48;z<48;z+=3)for(int x=-48;x<48;x+=3){int wx=site.x()+x+1,wz=site.z()+z+1;var layout=site.generated()?geography.layout(id):null;
            int h=geography.elevation(wx,wz);var zone=Ecology.zone(geography,wx,wz,h);
            char tile=layout!=null&&layout.path(wx,wz)?'p':zone==Ecology.Zone.OCEAN||zone==Ecology.Zone.DEEP_OCEAN||zone==Ecology.Zone.LAKE||zone==Ecology.Zone.RIVER?'w':zone==Ecology.Zone.FOREST||zone==Ecology.Zone.DARK_FOREST||zone==Ecology.Zone.BIRCH_FOREST||zone==Ecology.Zone.TAIGA?'t':'g';tiles.append(tile);}
        json.addProperty("tiles",tiles.toString());
        JsonArray structures=new JsonArray();int slot=1000;
        for(var b:realm.villages().buildings(id)){
            JsonObject o=new JsonObject();o.addProperty("id",b.id());o.addProperty("name",b.name());o.addProperty("kind",b.type().name());o.addProperty("farm",b.type().farm());o.addProperty("x",b.x());o.addProperty("z",b.z());o.addProperty("rx",b.halfX());o.addProperty("rz",b.halfZ());o.addProperty("level",b.level());o.addProperty("effect",b.effect());if(b.level()<3)o.addProperty("nextEffect",b.nextLevel().effect());
            var job=Workplaces.job(b.type());if(job!=Residents.Job.UNEMPLOYED){
                long occupied=realm.villages().residents().people(id,v.population()).stream().filter(q->q.post().startsWith(b.id()+"@")).count();
                o.addProperty("posts",realm.villages().workplaces().active(id,b.id())?occupied+"/"+realm.villages().posts(id).stream().filter(post->post.building().equals(b.id())).count()+" "+job.label:"建筑缺失 · 岗位停用");
                if(b.type()==Construction.Type.GUARDHOUSE){o.addProperty("policy",realm.villages().workplaces().mode(id).label);if(edit){o.addProperty("guardAction",slot);m.actions.put(slot++,"guardmode");}}
                if(b.type()==Construction.Type.WOODCAMP){var zone=realm.villages().workplaces().zone(id,b.id());o.addProperty("zone",zone==null?"未划定":zone.width()+"×"+zone.depth()+" 格");if(zone!=null){o.addProperty("zx1",zone.x1());o.addProperty("zz1",zone.z1());o.addProperty("zx2",zone.x2());o.addProperty("zz2",zone.z2());}if(edit){o.addProperty("wandAction",slot);m.actions.put(slot++,"wand:"+b.id());}}
                if(b.type()==Construction.Type.MINE)o.addProperty("mineProgress",realm.villages().workplaces().mine(id,b.id()).percent());
            }
            var pending=realm.villages().construction().pending(id,b.id());o.addProperty("pending",pending==null?"":pending.status()+" "+pending.progress()+"/"+pending.total());
            o.addProperty("upgrade",edit&&b.level()<realm.villages().centerLevel(id)&&pending==null?slot:-1);if(edit&&b.level()<realm.villages().centerLevel(id)&&pending==null)m.actions.put(slot,"upgrade:"+b.id());slot++;
            if(edit&&b.level()<realm.villages().centerLevel(id)&&pending==null){o.addProperty("manualUpgrade",slot);m.actions.put(slot++,"manualupgrade:"+b.id());}
            JsonArray costs=new JsonArray();Construction.cost(b.upgradePlan()).forEach((k,n)->costs.add(k+" × "+n));o.add("cost",costs);structures.add(o);
        }
        json.add("buildings",structures);JsonArray orders=new JsonArray();
        for(var q:realm.villages().construction().orders(id))if(!q.complete()){
            JsonObject o=new JsonObject();o.addProperty("id",q.id());o.addProperty("name",(q.upgrade()?"升级 ":"建造 ")+q.type().label);o.addProperty("kind",q.type().name());o.addProperty("farm",q.type().farm());o.addProperty("manual",q.manual());o.addProperty("level",q.tier());o.addProperty("y",q.y());o.addProperty("x",q.x());o.addProperty("z",q.z());o.addProperty("rx",q.halfX());o.addProperty("rz",q.halfZ());o.addProperty("target",q.target());o.addProperty("status",q.status());o.addProperty("progress",q.progress());o.addProperty("total",q.total());o.addProperty("cancel",edit?slot:-1);if(edit)m.actions.put(slot,"cancel:"+q.id());slot++;
            JsonArray remaining=new JsonArray();if(q.manual()){
                for(String line:plugin.residents().manualCheck(id,q))remaining.add(line);
                if(edit){o.addProperty("confirm",slot);m.actions.put(slot++,"confirmmanual:"+q.id());}
            }else Construction.cost(q.plan().subList(q.progress(),q.total())).forEach((k,n)->remaining.add(k+" × "+n));
            o.add("remaining",remaining);orders.add(o);
        }json.add("queue",orders);
        JsonArray types=new JsonArray();for(var type:Construction.Type.values()){JsonObject o=new JsonObject();o.addProperty("name",type.label);o.addProperty("kind",type.name());o.addProperty("enabled",!type.castle()||site.primary());o.addProperty("farm",type.farm());if(type.farm())o.addProperty("seed",type.crop().seed);JsonArray styles=new JsonArray();for(var style:Construction.Style.values()){JsonObject st=new JsonObject();st.addProperty("name",style.label);st.addProperty("enabled",style.allowed(geography.kingdom(site.county()).id()));st.addProperty("rx",Construction.halfX(type,style));st.addProperty("rz",Construction.halfZ(type,style));JsonArray cost=new JsonArray();Construction.cost(type,style).forEach((k,n)->cost.add(k+" × "+n));st.add("cost",cost);styles.add(st);}o.add("styles",styles);types.add(o);}json.add("types",types);
        m.actions.put(0,"back");m.actions.put(1,"details");m.actions.put(2,"people");m.actions.put(3,"warehouse");m.actions.put(4,"flag");m.actions.put(5,"claim");
        json.addProperty("flagEdit",local&&realm.canDesignFlag(p.getUniqueId(),id));json.addProperty("claim",local&&!site.primary()&&site.owner().equals("npc"));
        if(!plugin.gate().send(p,json)){active.remove(p.getUniqueId());p.sendMessage("§c聚落地图传输失败。");}
    }
    void remoteBuild(Player p,int token,int x,int z,int type,int style,int rotation,int rx,int rz,boolean manual,boolean recognize){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token||m.kind!=Kind.PLAN||newborn(p)||type<0||type>=Construction.Type.values().length||style<0||style>=Construction.Style.values().length)return;
        int before=realm.villages().construction().orders(m.context).size();
        String notice=plugin.residents().queueAt(p,m.context,Construction.Type.values()[type],Construction.Style.values()[style],x,z,rotation,rx,rz,manual);
        var orders=realm.villages().construction().orders(m.context);
        if(recognize&&orders.size()>before){var order=orders.get(orders.size()-1);notice=plugin.residents().confirmManual(p,m.context,order.id());}
        buildNotices.put(p.getUniqueId(),notice);plan(p,m.context);
    }
    void help(Player p){
        Menu m=menu(p,Kind.HELP,"",27,"§6冒险者手册");
        for(int i=1;i<HelpPages.PAGES.size();i++){String[] lines=clean(HelpPages.PAGES.get(i)).split("\n");button(m,i-1,Material.WRITTEN_BOOK,lines[0],null,Arrays.copyOfRange(lines,1,lines.length));}
        button(m,26,Material.BARRIER,"返回总览","back");show(p,m);
    }
    void cabinet(Player p,String id){
        Title t=geography.title(id);if(t==null)return;Menu m=menu(p,Kind.CABINET,id,27,"§6"+t.name()+" · 内阁");
        int i=0;for(Realm.Office office:Realm.Office.values()){
            String name=switch(office){case DIPLOMACY->"外交";case MILITARY->"军事";case STEWARDSHIP->"财政";case INTRIGUE->"密谋";case LEARNING->"学识";};
            button(m,i++,Material.BOOK,name,realm.isLord(p.getUniqueId(),id)?"appoint:"+office.name():null,"现任 "+realm.actorName(realm.office(id,office)),"领主可任命在线玩家或NPC");
        }
        button(m,22,Material.BARRIER,"返回总览","back");show(p,m);
    }
    private void villageList(Player p,String county){
        Menu m=menu(p,Kind.VILLAGE_LIST,county,54,"§6"+geography.title(county).name()+" · 聚落");
        int i=0;for(var site:realm.villages().countySites(county)){if(i>=45)break;var v=realm.villages().village(site.id());button(m,i++,Material.OAK_SIGN,site.name(),"village:"+site.id(),"人口 "+v.population()+" · "+v.evaluation(),"坐标 "+site.x()+", "+site.z(),"仅查看和管理有权限的聚落，不传送");}
        button(m,49,Material.BARRIER,"返回总览","back");show(p,m);
    }
    private void governance(Player p,String id){
        Title t=geography.title(id);if(t==null)return;Menu m=menu(p,Kind.GOVERNANCE,id,54,"§6"+t.name()+" · 治理");
        boolean lord=realm.isLord(p.getUniqueId(),id);button(m,4,Material.GOLDEN_HELMET,realm.displayOwner(id),null,lord?"你是本头衔领主":"仅本头衔领主可执行治理事务");
        button(m,20,Material.GOLD_BLOCK,"头衔金库","treasury:"+id);
        button(m,22,Material.BOOK,"内阁","cabinet:"+id);
        if(lord){
            button(m,18,Material.WHITE_BANNER,"领地旗帜设计","flag","实时预览、自选底色、分割与徽记");
            if(t.rank().ordinal()<=Rank.DUCHY.ordinal())button(m,19,Material.IRON_HELMET,"选择直辖伯爵领","demesne","从自己法理下辖的伯爵领选择");
            button(m,24,Material.WRITABLE_BOOK,"授予直属头衔","grant","选择直属头衔，再选择在线玩家");
            if(t.rank()==Rank.COUNTY){
                button(m,27,Material.STICK,"城堡第一角","cmd:castle pos1","站在拟定城堡第一角");
                button(m,28,Material.STICK,"城堡第二角","cmd:castle pos2","站在拟定城堡第二角");
                button(m,29,Material.COBBLESTONE,"建立城堡区","cmd:castle create","已有两角；最多128×128");
                button(m,30,Material.IRON_DOOR,"允许建造","allow","选择在线玩家");
                button(m,31,Material.IRON_DOOR,"撤销建造权","deny","选择在线玩家");
                button(m,32,Material.IRON_SWORD,"部署卫兵","cmd:guard spawn","仅在当地伯爵领生效");
                button(m,33,Material.SHIELD,"开启卫兵执法","cmd:guard on");
                button(m,34,Material.SHIELD,"关闭卫兵执法","cmd:guard off");
            }
        }
        button(m,49,Material.BARRIER,"返回总览","back");show(p,m);
    }
    void primary(Player p,int page){
        if(newborn(p)){birth(p);return;}
        List<String> choices=new ArrayList<>();choices.add(Realm.ADVENTURER);choices.addAll(realm.holdings(p.getUniqueId()).stream().sorted(Comparator.comparingInt((String t)->geography.title(t).rank().ordinal()).thenComparing(t->t)).toList());
        int pages=Math.max(1,(choices.size()+44)/45);page=Math.max(0,Math.min(pages-1,page));
        Menu m=menu(p,Kind.PRIMARY,String.valueOf(page),54,"§6选择主头衔 · "+(page+1)+"/"+pages);
        String current=realm.primaryTitle(p.getUniqueId());
        for(int i=page*45,j=0;i<choices.size()&&j<45;i++,j++){
            String id=choices.get(i);boolean adventurer=id.equals(Realm.ADVENTURER);
            button(m,j,adventurer?Material.LEATHER_HELMET:Material.GOLDEN_HELMET,(adventurer?"冒险者身份":geography.title(id).rulerName())+(current.equals(id)?" · 当前":""),"primary:"+id,"选择后立即更新顶部主头衔");
        }
        if(page>0)button(m,45,Material.ARROW,"上一页","page:"+(page-1));
        if(page+1<pages)button(m,53,Material.ARROW,"下一页","page:"+(page+1));
        button(m,49,Material.BARRIER,"返回总览","back");show(p,m);
    }
    void demesne(Player p){
        if(!realm.hasSuperiorTitle(p.getUniqueId())){p.sendMessage("§c仅公爵及以上领主可选择直辖领地。");return;}
        Menu m=menu(p,Kind.DEMESNE,"",54,"§6指定直辖伯爵领");
        int i=0;String current=realm.demesne(p.getUniqueId());
        for(County county:geography.counties())if(realm.canSelectDemesne(p.getUniqueId(),county.id())){
            String id=county.id();button(m,i++,Material.IRON_HELMET,geography.title(id).name()+(id.equals(current)?" · 当前":""),"demesne:"+id,"现任 "+realm.displayOwner(id),"点击查看并确认；不会传送");
        }
        button(m,49,Material.BARRIER,"返回总览","back");show(p,m);
    }
    private void confirmDemesne(Player p,String id){
        if(!realm.canSelectDemesne(p.getUniqueId(),id)){demesne(p);return;}
        Menu m=menu(p,Kind.DEMESNE_CONFIRM,id,27,"§6确认直辖领地");
        button(m,4,Material.IRON_HELMET,geography.title(id).name(),null,"现任 "+realm.displayOwner(id),realm.isLord(p.getUniqueId(),id)?"你已持有此伯爵领":"确认将NPC伯爵领转为你的直接所有；原领主会产生不满","不会传送");
        button(m,11,Material.RED_WOOL,"返回","back");button(m,15,Material.LIME_WOOL,"确认直辖","confirm");show(p,m);
    }
    void flagDesigner(Player p,String id){
        if(newborn(p)||!realm.canDesignFlag(p.getUniqueId(),id)){p.sendMessage("§c只有领地现任所有者可以设计旗帜。");return;}
        Menu m=new Menu(Kind.FLAG,id,p.getUniqueId());m.token=++tokenCounter;active.put(p.getUniqueId(),m);m.actions.put(49,"back");
        JsonObject json=new JsonObject();json.addProperty("type","flag");json.addProperty("token",m.token);json.addProperty("id",id);
        json.addProperty("title",geography.title(id)!=null?geography.title(id).name():realm.villages().name(id));json.addProperty("design",realm.flag(id).encode());
        if(!plugin.gate().send(p,json))active.remove(p.getUniqueId());
    }
    private void flagBack(Player p,String id){if(geography.title(id)!=null)governance(p,id);else village(p,id);}
    void remoteFlag(Player p,int token,String encoded){
        Menu m=active.get(p.getUniqueId());if(m==null||m.token!=token||m.kind!=Kind.FLAG||newborn(p))return;
        try{
            var result=realm.designFlag(p.getUniqueId(),m.context,Heraldry.decode(encoded));
            p.sendMessage((result.ok()?"§a":"§c")+result.message());
            if(result.ok()){plugin.saveNow();refresh(p);flagBack(p,m.context);}
        }catch(IllegalArgumentException e){p.sendMessage("§c旗帜参数无效。");}
    }
    private void titles(Player p,String parent,boolean grant){
        Menu m=menu(p,Kind.TITLE,(grant?"grant|":"own|")+parent,54,grant?"§6选择直属头衔":"§6我的头衔");
        int i=0;for(Title t:geography.titles().values()){
            if(grant?(!realm.exists(t.id())||!Objects.equals(realm.liege(t.id()),parent)):!realm.isLord(p.getUniqueId(),t.id()))continue;
            if(i>=45)break;button(m,i++,Material.GOLDEN_HELMET,t.name(),(grant?"grant:":"governance:")+t.id(),realm.displayOwner(t.id()));
        }button(m,49,Material.BARRIER,"返回","back");show(p,m);
    }
    private void formation(Player p){
        Menu m=menu(p,Kind.FORM_LIST,"",54,"§6宣称与建立头衔");
        int i=0;for(Title t:geography.titles().values())if(!realm.exists(t.id())&&t.rank()!=Rank.COUNTY){
            List<String> requirements=realm.formationRequirements(p.getUniqueId(),t.id());
            button(m,i++,t.rank()==Rank.KINGDOM?Material.GOLDEN_HELMET:Material.IRON_HELMET,t.name()+" · 未成立","form:"+t.id(),requirements.toArray(String[]::new));
        }
        button(m,49,Material.BARRIER,"返回","back");show(p,m);
    }
    private void confirmFormation(Player p,String id){
        if(realm.exists(id)||geography.title(id)==null){formation(p);return;}
        Menu m=menu(p,Kind.FORM_CONFIRM,id,27,"§6加冕 · "+geography.title(id).name());
        List<String> requirements=realm.formationRequirements(p.getUniqueId(),id);
        button(m,4,Material.GOLDEN_HELMET,geography.title(id).rulerName(),null,requirements.toArray(String[]::new));
        if(requirements.stream().allMatch(q->q.startsWith("✓")))button(m,15,Material.LIME_WOOL,"确认建立头衔","confirm");
        button(m,11,Material.BARRIER,"返回","back");show(p,m);
    }
    private void targets(Player p,String command,String back){
        Menu m=menu(p,Kind.TARGET,command+"|"+back,54,"§6选择任命或授权对象");int i=0;
        if(command.startsWith("appoint "))button(m,i++,Material.PLAYER_HEAD,"NPC","target:NPC","由NPC担任");
        for(Player q:Bukkit.getOnlinePlayers()){if(i>=45)break;button(m,i++,Material.PLAYER_HEAD,q.getName(),"target:"+q.getName(),"在线玩家");}
        button(m,49,Material.BARRIER,"返回","back");show(p,m);
    }
    void birth(Player p){
        if(!newborn(p)){hub(p);return;}
        active.remove(p.getUniqueId());
        if(plugin.strategy()==null||!plugin.strategy().openClient(p))birthFallback(p);
    }
    void remoteBirth(Player p,String id){
        if(!newborn(p)||geography.county(id)==null)return;
        if(plugin.chooseBirth(p,id)){closeMenu(p);refresh(p);}
    }
    private void birthFallback(Player p){
        Menu m=menu(p,Kind.BIRTH,"",54,"§6§l1066  ·  选择你的出身");
        int i=0;for(County c:geography.counties()){
            Title t=geography.title(c.id()),d=geography.title(t.parent()),k=geography.kingdom(c.id());
            button(m,i++,Material.OAK_SIGN,"§e"+t.name(),c.id(),"§7"+k.name()+" · "+(d.rank()==Rank.KINGDOM?"王室直辖":d.name()),"§f"+realm.displayOwner(c.id()),"§7坐标 "+c.x()+", "+c.z(),"§a点击选择此地");
        }
        button(m,49,Material.COMPASS,"§6你是一名冒险者",null,"§7选择一个伯爵领作为唯一初次出生地","§7此后无法传送");show(p,m);
    }
    private void confirm(Player p,String id){
        Menu m=menu(p,Kind.CONFIRM,id,27,"§6确认出身 · "+geography.title(id).name());
        button(m,11,Material.RED_WOOL,"§c返回","back");
        button(m,13,Material.WRITABLE_BOOK,"§e"+geography.title(id).name(),null,"§7初次出生于当地聚落","§7出生后只能步行、乘马或乘船旅行");
        button(m,15,Material.LIME_WOOL,"§a确认出身","confirm");show(p,m);
    }
    private static final Material[] POLITICAL={Material.RED_WOOL,Material.ORANGE_WOOL,Material.YELLOW_WOOL,Material.LIME_WOOL,Material.GREEN_WOOL,Material.CYAN_WOOL,Material.LIGHT_BLUE_WOOL,Material.BLUE_WOOL,Material.PURPLE_WOOL,Material.MAGENTA_WOOL,Material.PINK_WOOL,Material.BROWN_WOOL};
    private Material tile(County c,State s,int x,int z,int minimum,int maximum){
        if(c==null)return Material.BLUE_STAINED_GLASS_PANE;
        return switch(s.mode){
            case TERRAIN -> {int h=geography.elevation(x,z);yield h<87?Material.GREEN_WOOL:h<125?Material.LIME_TERRACOTTA:h<170?Material.BROWN_TERRACOTTA:Material.WHITE_WOOL;}
            case POLITICAL -> POLITICAL[Math.floorMod(realm.politicalGroup(c.id(),s.zoom==0?Rank.COUNTY:s.zoom==1?Rank.DUCHY:Rank.KINGDOM).hashCode(),POLITICAL.length)];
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
        button(m,52,Material.SPYGLASS,"§6实时卫星地图（网页）","strategy","§7浏览器查看方块地表、领地、聚落和在线玩家");
        button(m,53,Material.BARRIER,"§c关闭","close");show(p,m);
    }
    void village(Player p,String id){
        var v=realm.villages().village(id);if(v==null)return;
        var site=realm.villages().site(id);
        Menu m=menu(p,Kind.VILLAGE,id,54,"§6§l"+realm.villages().name(id)+" · 公告栏");
        button(m,4,Material.OAK_SIGN,"§e"+realm.villages().name(id),null,"§7"+geography.title(site.county()).name()+" · "+(site.primary()?realm.displayOwner(site.county()):site.owner().equals("npc")?"NPC村长":realm.actorName(site.owner())),"§f模拟第 "+v.days()+" 日");
        button(m,19,Material.PLAYER_HEAD,"§e人口 "+v.population(),null,"§7住房容量 "+v.capacity(),"§7虚拟人口；最多16名具名实体村民");
        button(m,21,Material.WHITE_BED,"§e合格住房 "+v.houses(),null,"§7床位 "+v.beds()+" 张；一人一床","§7需要床、实心地板、屋顶、封闭墙与门");
        button(m,23,Material.WHEAT,"§e粮食储备 "+v.food(),null,"§7种植格 "+v.plots(),"§7上日生产 "+v.production()+" / 每日消耗 "+v.consumption());
        button(m,25,Material.WRITABLE_BOOK,"§e村庄评价 "+v.evaluation(),null,"§7综合评分 "+v.satisfaction()+"/100","§7住房40% · 粮食储备35% · 生产25%","§7有空床且粮食生产与储备充足，人口增长");
        button(m,31,Material.GOLD_INGOT,"§e累计村庄税 "+VillageEconomy.money(v.revenueCents()),"treasury:"+site.county(),"§7成熟作物收获 "+v.harvests()+" 次 · 交易 "+v.trades()+" 次","§7生产及活动税10%；私属村庄领主分得20%，村长保留80%");
        button(m,38,Material.PLAYER_HEAD,"§e村民名册与职业","people","§7查看每位村民的适性、体力和职责");
        button(m,40,Material.OAK_PLANKS,"§e村庄鸟瞰图","plan","§7选址建造、升级及施工队列");
        button(m,42,Material.CHEST,"§e公共仓库","warehouse","§7默认初始仓库；建成仓库后优先使用","§7将建材放入公共仓储");
        if(realm.canDesignFlag(p.getUniqueId(),id))button(m,44,Material.WHITE_BANNER,"领地旗帜设计","flag","保存后显示在地图与领地资料");
        if(!site.primary()&&site.owner().equals("npc"))button(m,46,Material.GOLD_NUGGET,"§e接管NPC村庄","claim","§7首次免费；此后100金币、50声望门槛","§7冒险者最多拥有2村");
        button(m,49,Material.BARRIER,"§e返回鸟瞰图","plan");show(p,m);
    }
    private static Material jobIcon(Residents.Job j){return switch(j){case FARMER->Material.WHEAT;case WOODCUTTER->Material.IRON_AXE;case MINER->Material.IRON_PICKAXE;case HAULER->Material.CHEST;case BUILDER->Material.OAK_PLANKS;case GUARD->Material.IRON_SWORD;case UNEMPLOYED->Material.GRAY_DYE;};}
    private void people(Player p,String id){
        var v=realm.villages().village(id);if(v==null)return;realm.villages().reconcile(id);Menu m=menu(p,Kind.PEOPLE,id,54,"§6§l"+realm.villages().name(id)+" · 村民");
        int i=0;for(var person:realm.villages().residents().people(id,v.population())){
            int slot=person.slot(),pos=i++;button(m,10+(pos/7)*9+pos%7,jobIcon(person.job()),"§e"+person.name()+" · "+person.job().label,"person:"+slot,"§7体力 "+person.stamina()+" · 饱食 "+person.hunger(),"§7本职适性 "+person.aptitude(person.job())+"/100","§7"+realm.villages().residents().duty(person));
        }
        button(m,49,Material.BARRIER,"§e返回公告栏","back");show(p,m);
    }
    void person(Player p,String id,int slot){
        var village=realm.villages().village(id);if(village==null)return;realm.villages().reconcile(id);var person=realm.villages().residents().person(id,slot,village.population());if(person==null)return;
        Menu m=new Menu(Kind.PERSON,id+"|"+slot,p.getUniqueId());m.token=++tokenCounter;active.put(p.getUniqueId(),m);
        JsonObject json=new JsonObject();json.addProperty("type","resident");json.addProperty("token",m.token);json.addProperty("context",m.context);
        json.addProperty("name",person.name());json.addProperty("job",person.job().label);json.addProperty("stamina",person.stamina());json.addProperty("hunger",person.hunger());var workplace=realm.villages().workplace(person);json.addProperty("workplace",workplace==null?(person.job()==Residents.Job.UNEMPLOYED?"未分配":"待建筑就绪"):workplace.name()+" ("+workplace.x()+", "+workplace.z()+")");json.addProperty("best",person.best().label);json.addProperty("efficiency",person.efficiency());json.addProperty("duty",realm.villages().residents().duty(person));
        boolean manager=plugin.residents().manager(p,id);json.addProperty("manager",manager);
        var posts=realm.villages().posts(id);var roster=realm.villages().residents().people(id,village.population());
        JsonArray jobs=new JsonArray();for(var j:Residents.Job.values()){
            long vacant=posts.stream().filter(q->q.job()==j&&roster.stream().noneMatch(r->r.slot()!=slot&&r.post().equals(q.id()))).count();
            long total=posts.stream().filter(q->q.job()==j).count();
            JsonObject row=new JsonObject();row.addProperty("name",j.label);row.addProperty("material",jobIcon(j).name());row.addProperty("aptitude",person.aptitude(j));row.addProperty("current",j==person.job());row.addProperty("slot",j.ordinal());row.addProperty("available",j==Residents.Job.UNEMPLOYED||vacant>0);row.addProperty("vacancy",vacant);row.addProperty("total",total);jobs.add(row);
            if(manager&&(j==Residents.Job.UNEMPLOYED||vacant>0))m.actions.put(j.ordinal(),"job:"+j.name());
        }json.add("jobs",jobs);
        JsonArray pack=new JsonArray();for(var stack:realm.villages().residents().pack(person).contents()){JsonObject row=new JsonObject();row.addProperty("slot",stack.slot());row.addProperty("material",stack.material());row.addProperty("amount",stack.amount());pack.add(row);}json.add("pack",pack);
        if(manager&&workplace!=null)m.actions.put(40,"workbox");m.actions.put(49,"back");
        if(p.getOpenInventory().getTopInventory().getType()!=InventoryType.CRAFTING)p.closeInventory();
        if(!plugin.gate().send(p,json))active.remove(p.getUniqueId());
    }
    private void postMenu(Player p,String id,int slot,Residents.Job job){
        var v=realm.villages().village(id);if(v==null||!plugin.residents().manager(p,id)){person(p,id,slot);return;}
        realm.villages().reconcile(id);var roster=realm.villages().residents().people(id,v.population());
        Menu m=menu(p,Kind.PERSON,id+"|"+slot,54,"§6选择"+job.label+"岗位");int i=0;
        for(var post:realm.villages().posts(id))if(post.job()==job&&i<45){
            var occupant=roster.stream().filter(q->q.post().equals(post.id())).findFirst().orElse(null);var b=realm.villages().building(id,post.building());
            boolean available=occupant==null||occupant.slot()==slot;
            button(m,i++,jobIcon(job),post.name(),available?"post:"+post.id():null,occupant==null?"§a空缺":occupant.slot()==slot?"§a本人现岗位":"§7在岗："+occupant.name(),b==null?"§7待加载初始工作点":"§7坐标 "+b.x()+", "+b.z());
        }
        button(m,49,Material.BARRIER,"返回村民档案","personback");show(p,m);
    }
    private void buildMenu(Player p,String id){
        Menu m=menu(p,Kind.BUILD,id,54,"§6§l"+realm.villages().name(id)+" · 建造队列");
        int i=0;for(var o:realm.villages().construction().orders(id).stream().filter(x->!x.complete()).limit(5).toList()){
            button(m,i++,Material.WRITABLE_BOOK,"§e#"+o.id()+" "+o.type().label+" · "+o.style().label,plugin.residents().manager(p,id)?"cancel:"+o.id():null,"§7"+o.progress()+"/"+o.total(),"§7"+o.status(),"§7点击取消剩余施工");
        }
        Material[] icons={Material.WHITE_BED,Material.HAY_BLOCK,Material.CRAFTING_TABLE,Material.FURNACE,Material.SHIELD,Material.BARREL,Material.EMERALD,Material.WHEAT,Material.COBBLESTONE,Material.COBBLESTONE,Material.IRON_AXE,Material.IRON_PICKAXE};
        for(Construction.Type type:Construction.Type.values()){int n=type.ordinal();button(m,19+n,n<icons.length?icons[n]:type.farm()?Material.WHEAT:Material.COBBLESTONE,"§e"+type.label,plugin.residents().manager(p,id)?"type:"+type.name():null,"§7选择风格并提交订单","§7在你站立处建造，AI 自动选高与整地");}
        int complete=(int)realm.villages().construction().orders(id).stream().filter(Construction.Order::complete).count();
        button(m,40,Material.BARREL,"§e仓库与材料","warehouse","§7已完工建筑 "+complete+" 栋");button(m,49,Material.BARRIER,"§e返回公告栏","back");show(p,m);
    }
    private void style(Player p,String id,Construction.Type type){
        Menu m=menu(p,Kind.STYLE,id+"|"+type.name(),54,"§6§l建造 "+type.label+" · 选择风格");
        for(Construction.Style style:Construction.Style.values()){
            List<String> lore=new ArrayList<>();lore.add("§7仓库所需材料（整栋）");Construction.cost(type,style).forEach((k,n)->lore.add("§f"+k+" × "+n));lore.add("§a点击提交；以当前位置为建筑中心");
            button(m,20+style.ordinal()*2,new Material[]{Material.HAY_BLOCK,Material.SPRUCE_PLANKS,Material.STONE_BRICKS}[style.ordinal()],"§e"+style.label,"style:"+style.name(),lore.toArray(String[]::new));
        }button(m,49,Material.BARRIER,"§e返回建造队列","back");show(p,m);
    }
    void treasury(Player p,String id){
        Title title=geography.title(id);if(title==null)return;var t=realm.villages().treasury(id);
        Menu m=menu(p,Kind.TREASURY,id,54,"§6§l"+title.name()+" · 金库");
        button(m,4,Material.GOLD_BLOCK,"§6余额 "+VillageEconomy.money(t.balance()),null,"§7持有人 "+realm.displayOwner(id),"§7头衔金库独立于玩家私人金币");
        button(m,20,Material.GOLD_INGOT,"§e总收入 "+VillageEconomy.money(t.income()),null,"§7全部税收及下级上缴");
        button(m,22,Material.MAP,"§e上缴 "+VillageEconomy.money(t.tribute()),realm.liege(id)==null?null:"treasury:"+realm.liege(id),"§7新收入上缴率 "+(realm.liege(id)==null?0:VillageEconomy.tributeRate(title.rank()))+"%");
        button(m,24,Material.CHEST,"§e已支取 "+VillageEconomy.money(t.withdrawn()),null,"§7头衔转让后，金库仍属于该头衔");
        if(realm.isLord(p.getUniqueId(),id))for(int i=0;i<3;i++){int amount=new int[]{10,100,1000}[i];button(m,29+i*2,Material.GOLD_NUGGET,"§a支取 "+amount+" 金币","withdraw:"+amount,"§7转入个人钱包");button(m,38+i*2,Material.GOLD_INGOT,"§a存入 "+amount+" 金币","deposit:"+amount,"§7私人钱包转入头衔金库 · 不重复收税");}
        button(m,49,Material.BARRIER,"§c关闭","close");show(p,m);
    }
    void court(Player p,String id){
        if(newborn(p)){birth(p);return;}Title t=geography.title(id);Menu m=menu(p,Kind.COURT,id,54,"§6§l宫廷 · "+t.name());
        button(m,4,Material.PLAYER_HEAD,"§6"+realm.displayOwner(id),null,"§7"+t.name(),"§f“旅人，我们需要物资与可靠的人才。”");
        County c=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ());
        if(c!=null){var e=realm.economy(c.id());
            button(m,20,Material.WHEAT,"§e领取委托","quest accept","§7交付16个小麦","§a奖励 40 金币 · 25 声望");
            button(m,22,Material.CHEST,"§e交付委托","quest turnin","§7向当地宫廷交付物资");
            button(m,24,Material.EMERALD,"§e领地经济",null,"§7人口 "+e.population(),"§7粮食 "+e.food()+" · 木材 "+e.timber(),"§7矿石 "+e.ore()+" · 国库 "+e.treasury(),"§7卫兵 "+realm.guardCount(c.id()));
            int i=29;String title=c.id();while(title!=null){
                Title tt=geography.title(title);int needed=tt.rank()==Rank.COUNTY?100:400;
                button(m,i++,Material.GOLDEN_HELMET,"§e申请 "+tt.name(),"petition "+title,realm.liege(title)==null?"§7独立领主需获得当地贵族承认":"§7需要实际存在的上级领主批准","§7威望 ≥ "+needed+"，领主好感 ≥ 10");title=realm.liege(title);
            }
        }
        button(m,39,Material.OAK_SIGN,"§e村庄公告栏","village:"+id,"§7人口、住房、粮食及评价");
        button(m,40,Material.BOOK,"§e查看内阁","cabinet "+id,"§7查看宫廷现任官员");
        button(m,43,Material.GOLDEN_HELMET,"建立新头衔","formation");
        button(m,41,Material.GOLD_BLOCK,"§e领主金库","treasury:"+id,"§7收税记录、金库和上缴");
        button(m,49,Material.BARRIER,"§c结束对话","close");show(p,m);
    }
    private void act(Player p,Menu m,String action){
        switch(m.kind){
            case HUB -> {
                if(action.equals("formation"))formation(p);
                else if(action.equals("online"))online(p,0);
                else if(action.startsWith("plan:"))plan(p,action.substring(5));
                else if(action.startsWith("court:"))court(p,action.substring(6));
                else if(action.startsWith("villages:"))villageList(p,action.substring(9));
                else if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.startsWith("cabinet:"))cabinet(p,action.substring(8));
                else if(action.startsWith("governance:"))governance(p,action.substring(11));
                else if(action.equals("titles"))titles(p,"",false);
                else if(action.equals("primary"))primary(p,0);
                else if(action.equals("demesne"))demesne(p);
                else if(action.equals("found"))found(p);
                else if(action.equals("map"))openAtlas(p);
                else if(action.equals("help"))help(p);else closeMenu(p);
            }
            case FORM_LIST -> {if(action.startsWith("form:"))confirmFormation(p,action.substring(5));else hub(p);}
            case FORM_CONFIRM -> {if(action.equals("confirm")){var result=realm.form(p.getUniqueId(),m.context);p.sendMessage((result.ok()?"§a":"§c")+result.message());if(result.ok()){plugin.saveNow();refresh(p);governance(p,m.context);}else confirmFormation(p,m.context);}else formation(p);}
            case ONLINE -> {if(action.startsWith("page:"))online(p,Integer.parseInt(action.substring(5)));else hub(p);}
            case PLAN -> {
                if(action.equals("guardmode")){plugin.residents().guardMode(p,m.context);plan(p,m.context);}
                else if(action.startsWith("wand:")){closeMenu(p);plugin.residents().wand(p,m.context,action.substring(5));}
                else if(action.startsWith("confirmmanual:")){buildNotices.put(p.getUniqueId(),plugin.residents().confirmManual(p,m.context,Integer.parseInt(action.substring(14))));plan(p,m.context);}
                else if(action.startsWith("manualupgrade:")){buildNotices.put(p.getUniqueId(),plugin.residents().manualUpgrade(p,m.context,action.substring(14)));plan(p,m.context);}
                else if(action.startsWith("upgrade:")){plugin.residents().upgrade(p,m.context,action.substring(8));plan(p,m.context);}
                else if(action.startsWith("cancel:")){if(plugin.residents().local(p,m.context)&&plugin.residents().manager(p,m.context))realm.villages().construction().cancel(m.context,Integer.parseInt(action.substring(7)));plugin.saveNow();plan(p,m.context);}
                else if(action.equals("details"))village(p,m.context);
                else if(action.equals("people"))people(p,m.context);
                else if(action.equals("warehouse")){closeMenu(p);plugin.residents().warehouse(p,m.context);}
                else if(action.equals("flag")&&plugin.residents().local(p,m.context)&&realm.canDesignFlag(p.getUniqueId(),m.context))flagDesigner(p,m.context);
                else if(action.equals("claim")&&plugin.residents().local(p,m.context))charter(p);
                else hub(p);
            }
            case HELP -> hub(p);
            case VILLAGE_LIST -> {if(action.startsWith("village:"))plan(p,action.substring(8));else hub(p);}
            case CABINET -> {if(action.startsWith("appoint:")&&realm.isLord(p.getUniqueId(),m.context))targets(p,"appoint "+m.context+" "+action.substring(8),"cabinet:"+m.context);else hub(p);}
            case GOVERNANCE -> {
                if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.startsWith("cabinet:"))cabinet(p,action.substring(8));
                else if(action.equals("flag"))flagDesigner(p,m.context);
                else if(action.equals("demesne"))demesne(p);
                else if(action.equals("grant")&&realm.isLord(p.getUniqueId(),m.context))titles(p,m.context,true);
                else if((action.equals("allow")||action.equals("deny"))&&realm.isLord(p.getUniqueId(),m.context))targets(p,"castle "+action,"governance:"+m.context);
                else if(action.startsWith("cmd:")&&realm.isLord(p.getUniqueId(),m.context)){
                    County here=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ());if(here!=null&&here.id().equals(m.context))p.performCommand("realm "+action.substring(4));else p.sendMessage("§c请到对应伯爵领再执行。");
                    governance(p,m.context);
                }else hub(p);
            }
            case PRIMARY -> {
                if(action.startsWith("primary:")){var result=realm.setPrimaryTitle(p.getUniqueId(),action.substring(8));p.sendMessage((result.ok()?"§a":"§c")+result.message());if(result.ok()){plugin.saveNow();refresh(p);}primary(p,Integer.parseInt(m.context));}
                else if(action.startsWith("page:"))primary(p,Integer.parseInt(action.substring(5)));else hub(p);
            }
            case DEMESNE -> {if(action.startsWith("demesne:"))confirmDemesne(p,action.substring(8));else hub(p);}
            case DEMESNE_CONFIRM -> {
                if(action.equals("confirm")){var result=realm.selectDemesne(p.getUniqueId(),m.context);p.sendMessage((result.ok()?"§a":"§c")+result.message());if(result.ok()){plugin.saveNow();refresh(p);governance(p,m.context);}else demesne(p);}else demesne(p);
            }
            case FLAG -> flagBack(p,m.context);
            case TITLE -> {
                if(action.startsWith("governance:"))governance(p,action.substring(11));
                else if(action.startsWith("grant:"))targets(p,"grant "+action.substring(6),"governance:"+m.context.split("\\|",2)[1]);
                else if(m.context.startsWith("grant|"))governance(p,m.context.split("\\|",2)[1]);else hub(p);
            }
            case TARGET -> {
                String[] parts=m.context.split("\\|",2);String back=parts[1];
                if(action.startsWith("target:")){
                    if(parts[0].startsWith("castle ")){County here=geography.countyAt(p.getLocation().getBlockX(),p.getLocation().getBlockZ());if(here==null||!back.equals("governance:"+here.id())){p.sendMessage("§c请进入目标伯爵领。");return;}}
                    p.performCommand("realm "+parts[0]+" "+action.substring(7));
                }
                if(back.startsWith("cabinet:"))cabinet(p,back.substring(8));else governance(p,back.substring(11));
            }
            case FOUND -> {if(action.equals("back"))hub(p);}

            case BIRTH -> confirm(p,action);
            case CONFIRM -> {if(action.equals("back"))birth(p);else {if(plugin.chooseBirth(p,m.context))closeMenu(p);}}
            case MAP -> {
                if(action.equals("birth")){birth(p);return;}
                if(action.equals("close")){closeMenu(p);return;}
                if(action.equals("detail")){closeMenu(p);p.getInventory().setHeldItemSlot(ATLAS_SLOT);return;}
                if(action.equals("strategy")){closeMenu(p);if(plugin.strategy()!=null)plugin.strategy().offer(p);return;}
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
            case COURT -> {if(action.equals("formation")){formation(p);return;}if(action.startsWith("village:")){village(p,action.substring(8));return;}if(action.startsWith("treasury:")){treasury(p,action.substring(9));return;}if(action.startsWith("cabinet ")){cabinet(p,action.substring(8));return;}closeMenu(p);if(!action.equals("close")){p.performCommand("realm "+action);refresh(p);}}
            case VILLAGE -> {
                if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.equals("flag"))flagDesigner(p,m.context);
                else if(action.equals("people"))people(p,m.context);
                else if(action.equals("plan")||action.equals("build"))plan(p,m.context);
                else if(action.equals("warehouse")){closeMenu(p);plugin.residents().warehouse(p,m.context);}
                else if(action.equals("claim")){charter(p);}
                else closeMenu(p);
            }
            case PEOPLE -> {if(action.startsWith("person:"))person(p,m.context,Integer.parseInt(action.substring(7)));else village(p,m.context);}
            case PERSON -> {String[] c=m.context.split("\\|");int slot=Integer.parseInt(c[1]);
                if(action.startsWith("job:")){Residents.Job j=Residents.Job.valueOf(action.substring(4));if(j==Residents.Job.UNEMPLOYED){plugin.residents().assign(p,c[0],slot,"");person(p,c[0],slot);}else postMenu(p,c[0],slot,j);}
                else if(action.startsWith("post:")){plugin.residents().assign(p,c[0],slot,action.substring(5));person(p,c[0],slot);}
                else if(action.equals("personback"))person(p,c[0],slot);
                else if(action.equals("workbox")){closeMenu(p);plugin.residents().workInventory(p,c[0],slot);}else people(p,c[0]);}
            case BUILD -> {if(action.startsWith("type:"))style(p,m.context,Construction.Type.valueOf(action.substring(5)));
                else if(action.startsWith("cancel:")){if(plugin.residents().manager(p,m.context))realm.villages().construction().cancel(m.context,Integer.parseInt(action.substring(7)));plugin.saveNow();buildMenu(p,m.context);}
                else if(action.equals("warehouse")){closeMenu(p);plugin.residents().warehouse(p,m.context);}else plan(p,m.context);}
            case STYLE -> {String[] c=m.context.split("\\|");plan(p,c[0]);}
            case TREASURY -> {if(action.startsWith("treasury:"))treasury(p,action.substring(9));
                else if(action.startsWith("deposit:")){p.performCommand("realm deposit "+m.context+" "+action.substring(8));refresh(p);treasury(p,m.context);}
                else if(action.startsWith("withdraw:")){p.performCommand("realm withdraw "+m.context+" "+action.substring(9));refresh(p);treasury(p,m.context);}
                else closeMenu(p);}

        }
    }
}
