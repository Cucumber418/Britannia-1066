package io.britannia1066.server;

import io.britannia1066.core.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** Personal, limited, consumable settlement warrants. The saved ledger is authoritative. */
final class CharterService implements Listener {
    private final NamespacedKey key;
    private final BritanniaPlugin plugin;
    private final Realm realm;
    CharterService(BritanniaPlugin plugin,Realm realm){this.plugin=plugin;this.realm=realm;key=new NamespacedKey(plugin,"settlement_charter");Bukkit.getPluginManager().registerEvents(this,plugin);}
    private boolean charter(ItemStack i){return i!=null&&i.hasItemMeta()&&i.getItemMeta().getPersistentDataContainer().has(key,PersistentDataType.STRING);}
    private boolean owned(ItemStack i,Player p){return charter(i)&&p.getUniqueId().toString().equals(i.getItemMeta().getPersistentDataContainer().get(key,PersistentDataType.STRING));}
    boolean available(Player p){return realm.charters(p.getUniqueId())>0&&Arrays.stream(p.getInventory().getStorageContents()).anyMatch(i->owned(i,p));}
    void sync(Player p){
        if(realm.profile(p.getUniqueId())==null||realm.profile(p.getUniqueId()).origin().isBlank())return;
        var inv=p.getInventory();int remain=realm.charters(p.getUniqueId()),slot=-1;
        for(int i=0;i<inv.getSize();i++)if(charter(inv.getItem(i))){if(owned(inv.getItem(i),p)&&slot<0&&i<36)slot=i;else inv.setItem(i,null);}
        if(remain<=0){if(slot>=0)inv.setItem(slot,null);return;}
        if(slot<0)slot=inv.firstEmpty();if(slot<0){p.sendMessage("§e背包已满；腾出空位后重新打开不列颠纪年领取剩余特许令。");return;}
        ItemStack item=new ItemStack(Material.PAPER,remain);var meta=item.getItemMeta();meta.setDisplayName("§6拓殖特许令");meta.setLore(List.of("§7建立或占有乡村消耗一张","§7本人专属 · 剩余 "+remain+" 次","§7右键查看当前位置及材料"));meta.getPersistentDataContainer().set(key,PersistentDataType.STRING,p.getUniqueId().toString());item.setItemMeta(meta);inv.setItem(slot,item);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void use(PlayerInteractEvent e){if(owned(e.getItem(),e.getPlayer())&&e.getHand()==EquipmentSlot.HAND&&e.getAction().isRightClick()){e.setCancelled(true);plugin.ui().charter(e.getPlayer());}}
    record Cost(String material,String label,int have,int need){}
    record Assessment(String mode,String context,String target,boolean free,List<Cost> costs,List<String> reasons){}
    static int count(Inventory inv,Material mat){int n=0;for(ItemStack i:inv.getStorageContents())if(i!=null&&i.isSimilar(new ItemStack(mat)))n+=i.getAmount();return n;}
    static int take(Inventory inv,Material mat,int amount){int left=amount;ItemStack[] contents=inv.getStorageContents();for(int i=0;i<contents.length&&left>0;i++){ItemStack t=contents[i];if(t==null||!t.isSimilar(new ItemStack(mat)))continue;int n=Math.min(left,t.getAmount());if(n==t.getAmount())inv.setItem(i,null);else{t.setAmount(t.getAmount()-n);inv.setItem(i,t);}left-=n;}return amount-left;}
    Assessment assess(Player p){
        UUID id=p.getUniqueId();var q=realm.profile(id);boolean free=realm.freeCharter(id);Location l=p.getLocation();int x=l.getBlockX(),y=l.getBlockY()-1,z=l.getBlockZ();
        List<String> issues=new ArrayList<>();List<Cost> costs=new ArrayList<>();
        boolean world=p.getWorld().getName().equals(plugin.getConfig().getString("world","britannia_builders"));var site=world?realm.villages().at(x,z):null;
        if(!world)issues.add("须位于不列颠玩法世界");
        if(q==null||q.origin().isBlank())issues.add("尚未选择出生地");
        if(!available(p))issues.add("缺少本人拓殖特许令");
        if(!realm.canOwnVillage(id))issues.add("冒险者最多拥有2个村庄");
        if(site!=null){
            if(site.primary())issues.add("领主府不能用特许令接管");
            if(!site.owner().equals("npc"))issues.add("该村已由玩家拥有");
            costs.add(new Cost("GOLD_NUGGET","金币",q==null?0:q.coins(),free?0:100));
            costs.add(new Cost("EXPERIENCE_BOTTLE","威望（门槛）",q==null?0:q.prestige(),free?0:50));
            return new Assessment("claim","claim|"+site.id(),site.name(),free,List.copyOf(costs),List.copyOf(issues));
        }
        if(world){
            if(realm.geography().countyAt(x,z)==null)issues.add("不在任何伯爵领的陆地上");
            if(Terrain.lake(realm.geography(),x,z)!=null||Terrain.river(x,z))issues.add("选址位于河湖水域");
            if(realm.villages().sites().stream().anyMatch(v->Math.abs(v.x()-x)<150&&Math.abs(v.z()-z)<150))issues.add("距已有聚落不足150格");
            issues.addAll(plugin.residents().starterIssues(p,x,y,z));
        }
        Map<String,Integer> required=new TreeMap<>(plugin.residents().starterCost(p.getWorld(),x,z));required.put("WHEAT",32);
        required.forEach((k,n)->costs.add(new Cost(k,"",count(p.getInventory(),Material.valueOf(k)),free?0:n)));
        return new Assessment("found","found|"+x+"|"+y+"|"+z,"当前位置 "+x+", "+z,free,List.copyOf(costs),List.copyOf(issues));
    }
    void confirm(Player p,String expected,String name){
        Assessment a=assess(p);if(!expected.equals(a.context)){p.sendMessage("§e位置已改变，请重新确认。");plugin.ui().charter(p);return;}
        if(!a.reasons.isEmpty()||a.costs.stream().anyMatch(c->c.have<c.need)){p.sendMessage("§c条件尚未全部满足。");plugin.ui().charter(p);return;}
        UUID id=p.getUniqueId();
        if(a.mode.equals("claim")){
            var result=realm.claimVillage(id,a.context.substring(6));p.sendMessage((result.ok()?"§a":"§c")+result.message());
            if(result.ok()){sync(p);plugin.saveNow();plugin.ui().plan(p,a.context.substring(6));}else plugin.ui().charter(p);return;
        }
        name=name.strip();if(name.isEmpty()||name.length()>20||!name.codePoints().allMatch(c->Character.isLetterOrDigit(c)||c==' '||c=='-'||c=='_')){p.sendMessage("§c村名须为1–20字（文字、数字、空格、连字符）。");plugin.ui().charter(p);return;}
        Location l=p.getLocation();var site=realm.villages().found(id,name,l.getBlockX(),l.getBlockZ());if(site==null){plugin.ui().charter(p);return;}
        for(Cost c:a.costs)if(c.need>0)take(p.getInventory(),Material.valueOf(c.material),c.need);
        plugin.residents().starter(p.getWorld(),site,l.getBlockY()-1);realm.spendCharter(id);sync(p);plugin.saveNow();plugin.residents().sync();
        p.sendMessage("§a已建立 "+site.name()+"（3名居民、初始岗位、住宅、初始仓库）。");plugin.ui().plan(p,site.id());
    }
    @EventHandler public void death(PlayerDeathEvent e){e.getDrops().removeIf(this::charter);}
    @EventHandler public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(plugin,()->sync(e.getPlayer()));}
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(charter(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){if(charter(e.getMainHandItem())||charter(e.getOffHandItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){if(charter(e.getCurrentItem())||charter(e.getCursor())||e.getWhoClicked() instanceof Player p&&e.getHotbarButton()>=0&&charter(p.getInventory().getItem(e.getHotbarButton()))){if(e.getClickedInventory() instanceof PlayerInventory&&e.getSlot()<36&&e.getSlot()>=0&&Set.of(ClickType.LEFT,ClickType.RIGHT,ClickType.NUMBER_KEY).contains(e.getClick())&&!e.isShiftClick())return;e.setCancelled(true);}}
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){if(charter(e.getOldCursor()))e.setCancelled(true);}
}
