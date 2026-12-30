package io.britannia1066.server;

import io.britannia1066.core.Realm;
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
        ItemStack item=new ItemStack(Material.PAPER,remain);var meta=item.getItemMeta();meta.setDisplayName("§6拓殖特许令");meta.setLore(List.of("§7建立或占有乡村消耗一张","§7本人专属 · 剩余 "+remain+" 次","§7右键打开不列颠纪年"));meta.getPersistentDataContainer().set(key,PersistentDataType.STRING,p.getUniqueId().toString());item.setItemMeta(meta);inv.setItem(slot,item);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void use(PlayerInteractEvent e){if(owned(e.getItem(),e.getPlayer())&&e.getHand()==EquipmentSlot.HAND&&e.getAction().isRightClick()){e.setCancelled(true);plugin.ui().hub(e.getPlayer());}}
    @EventHandler public void death(PlayerDeathEvent e){e.getDrops().removeIf(this::charter);}
    @EventHandler public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(plugin,()->sync(e.getPlayer()));}
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(charter(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){if(charter(e.getMainHandItem())||charter(e.getOffHandItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){if(charter(e.getCurrentItem())||charter(e.getCursor())||e.getWhoClicked() instanceof Player p&&e.getHotbarButton()>=0&&charter(p.getInventory().getItem(e.getHotbarButton())))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){if(charter(e.getOldCursor()))e.setCancelled(true);}
}
