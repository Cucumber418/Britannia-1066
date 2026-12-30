package io.britannia1066.server;

import com.sun.net.httpserver.*;
import io.britannia1066.core.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;

/** Read-only, loopback-only atlas. HTTP never reads mutable world state directly. */
final class StrategyAtlasServer implements AutoCloseable {
    private final BritanniaPlugin plugin;private final Geography g;private final Realm realm;
    private HttpServer server;private ExecutorService executor;private volatile byte[] json="{}".getBytes(StandardCharsets.UTF_8);
    private String url;
    static final String CHANNEL="britannia:atlas", REQUEST="britannia:atlas_request";
    private final Map<UUID,Long> requests=new HashMap<>();
    StrategyAtlasServer(BritanniaPlugin p,Geography g,Realm realm){
        plugin=p;this.g=g;this.realm=realm;
        p.getServer().getMessenger().registerOutgoingPluginChannel(p,CHANNEL);
        p.getServer().getMessenger().registerIncomingPluginChannel(p,REQUEST,(channel,player,message)->{
            if(message.length!=1||message[0]!=0||!p.gate().ready(player))return;
            long now=System.currentTimeMillis();
            if(now-requests.getOrDefault(player.getUniqueId(),0L)<1000)return;
            requests.put(player.getUniqueId(),now);sendClient(player,false);
        });
        Bukkit.getScheduler().runTaskTimer(p,()->{snapshot();requests.keySet().removeIf(id->Bukkit.getPlayer(id)==null);},20,100);
        if(!p.getConfig().getBoolean("strategy-atlas",true))return;
        try{
            int port=p.getConfig().getInt("atlas-port",25566);
            Map<String,byte[]> files=new HashMap<>();
            for(String path:List.of("index.html","terrain.png","counties.png"))try(InputStream in=p.getResource("atlas/"+path)){if(in==null)throw new IOException("Atlas asset "+path+" missing");files.put("/"+path,in.readAllBytes());}
            server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),8);
            executor=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"Britannia-atlas");t.setDaemon(true);return t;});server.setExecutor(executor);
            server.createContext("/",exchange->{
                try{
                    if(!exchange.getRequestMethod().equals("GET")){exchange.sendResponseHeaders(405,-1);return;}
                    String path=exchange.getRequestURI().getPath();if(path.equals("/"))path="/index.html";
                    byte[] content=path.equals("/state.json")?json:files.get(path);
                    if(content==null){exchange.sendResponseHeaders(404,-1);return;}
                    exchange.getResponseHeaders().set("Content-Type",path.endsWith(".png")?"image/png":path.endsWith(".json")?"application/json; charset=utf-8":"text/html; charset=utf-8");
                    exchange.getResponseHeaders().set("Cache-Control",path.endsWith(".png")?"public, max-age=3600":"no-store");
                    exchange.getResponseHeaders().set("X-Content-Type-Options","nosniff");
                    exchange.getResponseHeaders().set("Content-Security-Policy","default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'");
                    exchange.sendResponseHeaders(200,content.length);try(OutputStream out=exchange.getResponseBody()){out.write(content);}
                }finally{exchange.close();}
            });
            snapshot();server.start();url="http://127.0.0.1:"+server.getAddress().getPort()+"/";

            p.getLogger().info("Local strategic atlas: "+url);
        }catch(Exception e){p.getLogger().warning("Local atlas unavailable: "+e.getMessage());close();}
    }
    private static String q(String s){if(s==null)return "null";StringBuilder b=new StringBuilder("\"");for(char c:s.toCharArray())switch(c){case '\\'->b.append("\\\\");case '"'->b.append("\\\"");case '\n'->b.append("\\n");case '\r'->b.append("\\r");case '\t'->b.append("\\t");default->{if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}}return b.append('"').toString();}
    private void snapshot(){
        StringBuilder b=new StringBuilder("{\"x0\":"+AtlasExport.X0+",\"z0\":"+AtlasExport.Z0+",\"span\":"+AtlasExport.SPAN+",\"counties\":[");
        boolean comma=false;
        for(var c:g.counties()){
            if(comma)b.append(',');comma=true;var t=g.title(c.id());var d=g.title(t.parent());var k=g.kingdom(c.id());var e=realm.economy(c.id());String dp=realm.politicalGroup(c.id(),Geography.Rank.DUCHY),kp=realm.politicalGroup(c.id(),Geography.Rank.KINGDOM);
            b.append("{\"id\":").append(q(c.id())).append(",\"name\":").append(q(t.name())).append(",\"duchy\":").append(q(d.id())).append(",\"duchyName\":").append(q(d.rank()==Geography.Rank.KINGDOM?"王室直辖":d.name())).append(",\"duchyOwner\":").append(q(realm.displayOwner(d.id()))).append(",\"kingdomOwner\":").append(q(realm.displayOwner(k.id()))).append(",\"duchyPolitical\":").append(q(dp)).append(",\"kingdomPolitical\":").append(q(kp)).append(",\"duchyPoliticalName\":").append(q(g.title(dp).name())).append(",\"kingdomPoliticalName\":").append(q(g.title(kp).name())).append(",\"duchyPoliticalOwner\":").append(q(realm.displayOwner(dp))).append(",\"kingdomPoliticalOwner\":").append(q(realm.displayOwner(kp))).append(",\"kingdom\":").append(q(k.id())).append(",\"kingdomName\":").append(q(k.name())).append(",\"owner\":").append(q(realm.displayOwner(c.id()))).append(",\"x\":").append(c.x()).append(",\"z\":").append(c.z()).append(",\"pop\":").append(e.population()).append(",\"food\":").append(e.food()).append(",\"score\":").append(Atlas.economicScore(e)).append(",\"guards\":").append(realm.guardCount(c.id())).append(",\"gold\":").append(q(VillageEconomy.money(realm.villages().treasury(c.id()).balance()))).append(",\"flag\":").append(q(realm.flag(c.id()).encode())).append(",\"duchyFlag\":").append(q(realm.flag(d.id()).encode())).append(",\"kingdomFlag\":").append(q(realm.flag(k.id()).encode())).append('}');
        }
        b.append("],\"villages\":[");comma=false;
        for(var s:realm.villages().sites()){
            if(comma)b.append(',');comma=true;var v=realm.villages().village(s.id());
            b.append("{\"id\":").append(q(s.id())).append(",\"county\":").append(q(s.county())).append(",\"name\":").append(q(s.name())).append(",\"x\":").append(s.x()).append(",\"z\":").append(s.z()).append(",\"pop\":").append(v.population()).append(",\"food\":").append(v.food()).append(",\"housing\":").append(v.capacity()).append(",\"evaluation\":").append(q(v.evaluation())).append(",\"primary\":").append(s.primary()).append(",\"owner\":").append(q(s.primary()?realm.displayOwner(s.county()):s.owner().equals("npc")?"NPC村长":realm.actorName(s.owner()))).append(",\"flag\":").append(q(realm.flag(s.id()).encode())).append('}');
        }
        b.append("],\"lakes\":[");comma=false;for(var l:Terrain.LAKES){if(comma)b.append(',');comma=true;b.append("{\"name\":").append(q(l.name())).append(",\"x\":").append(l.x()).append(",\"z\":").append(l.z()).append('}');}
        b.append("],\"players\":[");comma=false;for(Player p:Bukkit.getOnlinePlayers()){if(comma)b.append(',');comma=true;b.append("{\"name\":").append(q(p.getName())).append(",\"x\":").append(p.getLocation().getBlockX()).append(",\"z\":").append(p.getLocation().getBlockZ()).append('}');}
        b.append("]}");json=b.toString().getBytes(StandardCharsets.UTF_8);
    }
    boolean openClient(Player p){return sendClient(p,true);}
    private boolean sendClient(Player p,boolean open){
        if(!p.getListeningPluginChannels().contains(CHANNEL))return false;
        try{
            snapshot();ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            bytes.write(open?(realm.profile(p.getUniqueId())!=null&&realm.profile(p.getUniqueId()).origin().isEmpty()?2:1):0);
            try(GZIPOutputStream gzip=new GZIPOutputStream(bytes)){gzip.write(json);}
            byte[] packet=bytes.toByteArray();
            if(packet.length>32766){p.sendMessage("§e地图数据超出传输上限，请使用浏览器地图。");return false;}
            p.sendPluginMessage(plugin,CHANNEL,packet);return true;
        }catch(IOException|IllegalArgumentException error){plugin.getLogger().warning("Atlas packet: "+error.getMessage());return false;}
    }
    void offer(Player p){if(url==null){p.sendMessage("§c高清战略地图未启动，请查看服务器日志。");return;}
        p.sendMessage(Component.text("点击打开高清战略地图："+url,NamedTextColor.GOLD).clickEvent(ClickEvent.openUrl(url)));
        p.sendMessage("§7这是本机浏览器中的只读地图；不会移动角色。");
    }
    @Override public void close(){if(server!=null){server.stop(0);server=null;}if(executor!=null){executor.shutdownNow();executor=null;}url=null;}
}
