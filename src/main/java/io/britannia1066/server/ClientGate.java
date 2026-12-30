package io.britannia1066.server;

import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Mandatory, versioned mod handshake and server-owned menu action transport. */
final class ClientGate implements Listener {
    static final String OUT="britannia:ui", IN="britannia:ui_request";
    static final int PROTOCOL=13;
    private final BritanniaPlugin plugin;
    private final Set<UUID> pending=new HashSet<>(),ready=new HashSet<>();
    private final Map<UUID,Long> lastAction=new HashMap<>();
    ClientGate(BritanniaPlugin plugin){
        this.plugin=plugin;
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin,OUT);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin,IN,(ch,p,bytes)->{
            byte[] copy=bytes.clone();if(Bukkit.isPrimaryThread())receive(p,copy);else Bukkit.getScheduler().runTask(plugin,()->receive(p,copy));
        });
        Bukkit.getPluginManager().registerEvents(this,plugin);
    }
    boolean ready(Player p){return ready.contains(p.getUniqueId());}
    void join(Player p){
        UUID id=p.getUniqueId();if(ready(p)||!pending.add(id))return;
        p.sendMessage("§6Britannia 1066 · 正在验证 v0.13 客户端模组…");
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(p.isOnline()&&!ready(p)){
                pending.remove(id);p.kickPlayer("§6Britannia 1066\n§f必须安装对应版本的 Britannia 1066 客户端模组。\n§7Minecraft 1.21.4 + Fabric + Fabric API\n§7请使用新版游玩包提供的客户端 JAR。");
            }
        },220);
    }
    private void receive(Player p,byte[] bytes){
        if(!p.isOnline()||bytes.length==0||bytes.length>100)return;
        ByteBuffer b=ByteBuffer.wrap(bytes);int opcode=Byte.toUnsignedInt(b.get());
        if(opcode==0&&bytes.length==2){
            if(!pending.contains(p.getUniqueId())&&!ready(p))return;
            if(Byte.toUnsignedInt(b.get())!=PROTOCOL){p.kickPlayer("§cBritannia 模组版本不匹配，请安装 v0.13.0。");return;}
            if(!p.getListeningPluginChannels().contains(OUT)||!p.getListeningPluginChannels().contains(StrategyAtlasServer.CHANNEL))return;
            JsonObject ack=new JsonObject();ack.addProperty("type","ack");ack.addProperty("protocol",PROTOCOL);
            if(!send(p,ack))return;
            if(pending.remove(p.getUniqueId())&&ready.add(p.getUniqueId()))plugin.clientReady(p);
            return;
        }
        if(!ready(p))return;
        long now=System.currentTimeMillis();if(now-lastAction.getOrDefault(p.getUniqueId(),0L)<120)return;
        lastAction.put(p.getUniqueId(),now);
        if(opcode==1&&bytes.length==9)plugin.ui().remoteClick(p,b.getInt(),b.getInt());
        else if(opcode==2&&bytes.length==5)plugin.ui().remoteClose(p,b.getInt());
        else if(opcode==3&&bytes.length==1)plugin.ui().hub(p);
        else if(opcode==4&&bytes.length==5)plugin.ui().remoteRefresh(p,b.getInt());
        else if(opcode==5&&bytes.length>=6){int token=b.getInt();byte[] name=new byte[b.remaining()];b.get(name);plugin.ui().remoteFound(p,token,new String(name,StandardCharsets.UTF_8));}
        else if(opcode==6&&bytes.length>=3&&bytes.length<=65){byte[] id=new byte[b.remaining()];b.get(id);plugin.ui().remoteBirth(p,new String(id,StandardCharsets.UTF_8));}
        else if((opcode==8||opcode==9||opcode==10)&&bytes.length==18)plugin.ui().remoteBuild(p,b.getInt(),b.getInt(),b.getInt(),Byte.toUnsignedInt(b.get()),Byte.toUnsignedInt(b.get()),Byte.toUnsignedInt(b.get()),b.get(),b.get(),opcode!=8,opcode==10);
        else if(opcode==7&&bytes.length>=6){int token=b.getInt();byte[] design=new byte[b.remaining()];b.get(design);plugin.ui().remoteFlag(p,token,new String(design,StandardCharsets.UTF_8));}
    }
    boolean send(Player p,JsonObject body){
        if(!p.getListeningPluginChannels().contains(OUT))return false;
        try{
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(GZIPOutputStream gzip=new GZIPOutputStream(bytes)){gzip.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            byte[] result=bytes.toByteArray();if(result.length>32766)return false;
            p.sendPluginMessage(plugin,OUT,result);return true;
        }catch(IOException|IllegalArgumentException ex){plugin.getLogger().warning("Mod UI packet: "+ex.getMessage());return false;}
    }
    @EventHandler public void leave(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();pending.remove(id);ready.remove(id);lastAction.remove(id);}
    @EventHandler(priority=EventPriority.LOWEST) public void move(PlayerMoveEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void interact(PlayerInteractEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void interactEntity(PlayerInteractEntityEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void place(BlockPlaceEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void breakBlock(BlockBreakEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void click(InventoryClickEvent e){if(e.getWhoClicked() instanceof Player p&&!ready(p))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void drag(InventoryDragEvent e){if(e.getWhoClicked() instanceof Player p&&!ready(p))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void drop(PlayerDropItemEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent e){if(!ready(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.LOWEST) public void damage(EntityDamageByEntityEvent e){if(e.getDamager() instanceof Player p&&!ready(p)||e.getEntity() instanceof Player q&&!ready(q))e.setCancelled(true);}
}
