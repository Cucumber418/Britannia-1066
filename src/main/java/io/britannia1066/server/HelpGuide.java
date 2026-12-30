package io.britannia1066.server;

import io.britannia1066.core.HelpPages;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;

/** The initial handbook is given once. /helper is idempotent and updates old copies. */
final class HelpGuide {
    private final NamespacedKey bookKey,initialKey;
    HelpGuide(BritanniaPlugin plugin){bookKey=new NamespacedKey(plugin,"helper_book");initialKey=new NamespacedKey(plugin,"helper_received");}
    private boolean handbook(ItemStack item){return item!=null&&item.hasItemMeta()&&item.getItemMeta().getPersistentDataContainer().has(bookKey,PersistentDataType.BYTE);}
    private ItemStack book(){
        ItemStack item=new ItemStack(Material.WRITTEN_BOOK);BookMeta meta=(BookMeta)item.getItemMeta();
        meta.setTitle("不列颠纪年 · 冒险者手册");meta.setAuthor("Britannia 1066");meta.setGeneration(BookMeta.Generation.ORIGINAL);
        meta.setPages(HelpPages.PAGES);meta.getPersistentDataContainer().set(bookKey,PersistentDataType.BYTE,(byte)1);item.setItemMeta(meta);return item;
    }
    void firstJoin(Player p){
        if(!p.getPersistentDataContainer().has(initialKey,PersistentDataType.BYTE))give(p,false);
    }
    void give(Player p,boolean open){
        ItemStack item=book();var inv=p.getInventory();int slot=-1;
        for(int i=0;i<36;i++)if(handbook(inv.getItem(i))){slot=i;break;}
        if(slot<0&&handbook(inv.getItemInOffHand()))slot=40;
        if(slot<0)slot=inv.firstEmpty();
        if(slot>=0){inv.setItem(slot,item);p.getPersistentDataContainer().set(initialKey,PersistentDataType.BYTE,(byte)1);
            if(!open)p.sendMessage("§6已领取冒险者手册。遗失后可用 /helper 重新领取。");}
        else p.sendMessage("§e背包已满。清理一个空格后使用 /helper 领取手册。");
        if(open)p.openBook(item);
    }
}
