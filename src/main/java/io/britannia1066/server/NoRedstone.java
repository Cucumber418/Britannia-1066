package io.britannia1066.server;

import io.papermc.paper.event.player.PlayerTradeEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

/** Remove redstone ores and circuit components. Keep mundane manually operated doors, fences and ordinary rails. */
final class NoRedstone implements Listener {
    private final BritanniaPlugin plugin;private final NamespacedKey clean;
    private final ArrayDeque<Chunk> queue=new ArrayDeque<>();
    private final Set<String> queued=new HashSet<>();
    private static final Set<String> COMPONENTS=Set.of("REPEATER","COMPARATOR","OBSERVER","PISTON","STICKY_PISTON","PISTON_HEAD","MOVING_PISTON","DISPENSER","DROPPER","HOPPER","HOPPER_MINECART","DAYLIGHT_DETECTOR","TARGET","TRIPWIRE_HOOK","TRIPWIRE","LEVER","POWERED_RAIL","DETECTOR_RAIL","ACTIVATOR_RAIL","SCULK_SENSOR","CALIBRATED_SCULK_SENSOR","CRAFTER","NOTE_BLOCK","LIGHTNING_ROD","TRAPPED_CHEST");
    static boolean banned(Material m){
        if(m==null)return false;String n=m.name();return n.contains("REDSTONE")||n.endsWith("_BUTTON")||n.endsWith("_PRESSURE_PLATE")||COMPONENTS.contains(n);
    }
    private static boolean banned(ItemStack s){return s!=null&&banned(s.getType());}
    NoRedstone(BritanniaPlugin plugin){
        this.plugin=plugin;clean=new NamespacedKey(plugin,"no_redstone_v1");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTask(plugin,()->{
            Iterator<Recipe> recipes=Bukkit.recipeIterator();List<NamespacedKey> remove=new ArrayList<>();while(recipes.hasNext()){Recipe r=recipes.next();if(banned(r.getResult())&&r instanceof Keyed k)remove.add(k.getKey());}remove.forEach(Bukkit::removeRecipe);
            for(World w:Bukkit.getWorlds())for(Chunk c:w.getLoadedChunks())enqueue(c,false);
        });
        Bukkit.getScheduler().runTaskTimer(plugin,()->{for(Player p:Bukkit.getOnlinePlayers())purge(p.getInventory());},20,20);
        Bukkit.getScheduler().runTaskTimer(plugin,this::cleanChunk,1,1);
    }
    private void purge(Inventory inventory){for(int i=0;i<inventory.getSize();i++)if(banned(inventory.getItem(i)))inventory.setItem(i,null);}
    private String key(Chunk c){return c.getWorld().getUID()+":"+c.getX()+":"+c.getZ();}
    private void enqueue(Chunk c,boolean fresh){
        if(c.getPersistentDataContainer().has(clean,PersistentDataType.BYTE))return;
        if(fresh&&c.getWorld().getName().equals(plugin.getConfig().getString("world","britannia_geographic"))){c.getPersistentDataContainer().set(clean,PersistentDataType.BYTE,(byte)1);return;}
        if(queued.add(key(c)))queue.add(c);
    }
    private void cleanChunk(){
        Chunk c=queue.poll();if(c==null)return;queued.remove(key(c));if(!c.isLoaded())return;
        ChunkSnapshot snap=c.getChunkSnapshot(false,false,false);
        World w=c.getWorld();
        for(int y=w.getMinHeight();y<w.getMaxHeight();y++)for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            Material m=snap.getBlockType(x,y,z);if(!banned(m))continue;Block b=c.getBlock(x,y,z);
            if(banned(b.getType()))b.setType(m==Material.REDSTONE_ORE?Material.STONE:m==Material.DEEPSLATE_REDSTONE_ORE?Material.DEEPSLATE:Material.AIR,false);
        }
        for(Entity e:c.getEntities()){
            if(e instanceof Item item&&banned(item.getItemStack()))e.remove();
            if(e instanceof ItemFrame frame&&banned(frame.getItem()))frame.setItem(new ItemStack(Material.AIR),false);
            if(e.getType().name().equals("HOPPER_MINECART"))e.remove();
        }
        for(var state:c.getTileEntities())if(state instanceof org.bukkit.block.Container container)purge(container.getInventory());
        c.getPersistentDataContainer().set(clean,PersistentDataType.BYTE,(byte)1);
    }
    @EventHandler public void load(ChunkLoadEvent e){enqueue(e.getChunk(),e.isNewChunk());}
    @EventHandler(priority=EventPriority.HIGHEST) public void redstone(BlockRedstoneEvent e){e.setNewCurrent(0);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void place(BlockPlaceEvent e){if(banned(e.getBlockPlaced().getType())||banned(e.getItemInHand())){e.setCancelled(true);e.getPlayer().sendMessage("§c中世纪模式已移除红石与电路组件。");}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void drop(BlockDropItemEvent e){e.getItems().removeIf(item->banned(item.getItemStack()));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void item(ItemSpawnEvent e){if(banned(e.getEntity().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void pickup(EntityPickupItemEvent e){if(banned(e.getItem().getItemStack())){e.setCancelled(true);e.getItem().remove();}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void piston(BlockPistonExtendEvent e){e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void retract(BlockPistonRetractEvent e){e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void dispense(BlockDispenseEvent e){if(banned(e.getBlock().getType())||banned(e.getItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(InventoryMoveItemEvent e){if(banned(e.getItem())||e.getSource().getType()==InventoryType.HOPPER||e.getDestination().getType()==InventoryType.HOPPER)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void craft(PrepareItemCraftEvent e){if(banned(e.getInventory().getResult()))e.getInventory().setResult(null);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void click(InventoryClickEvent e){if(banned(e.getCurrentItem())||banned(e.getCursor())){e.setCancelled(true);if(banned(e.getCurrentItem()))e.setCurrentItem(null);if(banned(e.getCursor()))e.getWhoClicked().setItemOnCursor(null);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void drag(InventoryDragEvent e){if(banned(e.getOldCursor()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void entityInteract(PlayerInteractEntityEvent e){if(banned(e.getPlayer().getInventory().getItemInMainHand())||banned(e.getPlayer().getInventory().getItemInOffHand()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void open(InventoryOpenEvent e){purge(e.getInventory());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void trade(PlayerTradeEvent e){if(banned(e.getTrade().getResult())||e.getTrade().getIngredients().stream().anyMatch(NoRedstone::banned))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void interact(PlayerInteractEvent e){if(banned(e.getItem())||e.getClickedBlock()!=null&&banned(e.getClickedBlock().getType()))e.setCancelled(true);}
    @EventHandler public void join(PlayerJoinEvent e){purge(e.getPlayer().getInventory());}
    @EventHandler public void loot(LootGenerateEvent e){e.getLoot().removeIf(NoRedstone::banned);}
    @EventHandler public void death(EntityDeathEvent e){e.getDrops().removeIf(NoRedstone::banned);}
}
