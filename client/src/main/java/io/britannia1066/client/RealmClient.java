package io.britannia1066.client;

import com.google.gson.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Unified client UI, negotiated with the authoritative server. */
final class RealmClient {
    static final CustomPayload.Id<UiPacket> UI=new CustomPayload.Id<>(Identifier.of("britannia","ui"));
    static final CustomPayload.Id<UiRequest> REQ=new CustomPayload.Id<>(Identifier.of("britannia","ui_request"));
    private static boolean ready;
    private static KeyBinding overviewKey;
    static String keyName(){return overviewKey==null?"O":overviewKey.getBoundKeyLocalizedText().getString();}
    private static int ticks;
    static JsonObject hud=new JsonObject();
    public record UiPacket(byte[] data) implements CustomPayload{
        public Id<UiPacket> getId(){return UI;}
        static final PacketCodec<RegistryByteBuf,UiPacket> CODEC=new PacketCodec<>(){
            public UiPacket decode(RegistryByteBuf b){int n=b.readableBytes();if(n<1||n>32766)throw new IllegalArgumentException("Invalid UI packet");byte[] a=new byte[n];b.readBytes(a);return new UiPacket(a);}
            public void encode(RegistryByteBuf b,UiPacket p){b.writeBytes(p.data);}
        };
    }
    public record UiRequest(byte[] data) implements CustomPayload{
        public Id<UiRequest> getId(){return REQ;}
        static final PacketCodec<RegistryByteBuf,UiRequest> CODEC=new PacketCodec<>(){
            public UiRequest decode(RegistryByteBuf b){byte[] a=new byte[b.readableBytes()];b.readBytes(a);return new UiRequest(a);}
            public void encode(RegistryByteBuf b,UiRequest p){b.writeBytes(p.data);}
        };
    }
    static void init(){
        PayloadTypeRegistry.playS2C().register(UI,UiPacket.CODEC);
        PayloadTypeRegistry.playC2S().register(REQ,UiRequest.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(UI,(packet,ctx)->{
            try(GZIPInputStream in=new GZIPInputStream(new ByteArrayInputStream(packet.data))){
                byte[] data=in.readNBytes(1_000_001);if(data.length>1_000_000)return;
                JsonObject msg=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
                ctx.client().execute(()->{
                    try{
                        switch(str(msg,"type")){
                            case "ack" -> ready=num(msg,"protocol")==13;
                            case "hud" -> hud=msg;
                            case "menu" -> {
                                if(ctx.client().currentScreen instanceof RealmScreen s&&s.same(msg))s.update(msg);
                                else ctx.client().setScreen(new RealmScreen(msg));
                            }
                            case "plan" -> {if(ctx.client().currentScreen instanceof SettlementScreen scene&&scene.same(msg))scene.update(msg);else ctx.client().setScreen(new SettlementScreen(msg));}
                            case "charter","resident" -> {if(ctx.client().currentScreen instanceof CompactScreen c&&c.same(msg))c.update(msg);else ctx.client().setScreen(new CompactScreen(msg));}
                            case "flag" -> ctx.client().setScreen(new FlagScreen(msg));
                            case "close" -> {if(ctx.client().currentScreen instanceof CompactScreen||ctx.client().currentScreen instanceof RealmScreen||ctx.client().currentScreen instanceof FlagScreen||ctx.client().currentScreen instanceof SettlementScreen||ctx.client().currentScreen instanceof AtlasScreen map&&map.isBirth())ctx.client().setScreen(null);}
                        }
                    }catch(RuntimeException ex){if(ctx.client().player!=null)ctx.client().player.sendMessage(Text.literal("§c不列颠界面数据无效，请重新打开。"),false);}
                });
            }catch(IOException|RuntimeException ignored){}
        });
        ClientPlayConnectionEvents.JOIN.register((handler,sender,client)->{ready=false;ticks=0;hud=new JsonObject();});
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{ready=false;hud=new JsonObject();});
        KeyBinding key=overviewKey=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.britannia_atlas.realm_overview",InputUtil.Type.KEYSYM,GLFW.GLFW_KEY_O,"category.britannia_atlas"));
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(client.player==null)return;
            if(!ready&&++ticks%15==0&&ClientPlayNetworking.canSend(REQ))send(new byte[]{0,13});
            while(key.wasPressed()){if(ready&&client.currentScreen==null)send(new byte[]{3});}
        });
        HudRenderCallback.EVENT.register((context,tickCounter)->renderHud(context));
    }
    static void send(byte[] bytes){if(ClientPlayNetworking.canSend(REQ))ClientPlayNetworking.send(new UiRequest(bytes));}
    static void click(int token,int slot){send(ByteBuffer.allocate(9).put((byte)1).putInt(token).putInt(slot).array());}
    static void close(int token){send(ByteBuffer.allocate(5).put((byte)2).putInt(token).array());}
    static void hub(){send(new byte[]{3});}
    static void refresh(int token){send(ByteBuffer.allocate(5).put((byte)4).putInt(token).array());}
    static void found(int token,String name){byte[] a=name.getBytes(StandardCharsets.UTF_8);if(a.length<=80)send(ByteBuffer.allocate(5+a.length).put((byte)5).putInt(token).put(a).array());}
    static void birth(String id){byte[] a=id.getBytes(StandardCharsets.UTF_8);if(a.length<=64)send(ByteBuffer.allocate(1+a.length).put((byte)6).put(a).array());}
    static void build(int token,int x,int z,int type,int style,int rotation,int rx,int rz,boolean manual){build(token,x,z,type,style,rotation,rx,rz,manual?9:8);}
    static void build(int token,int x,int z,int type,int style,int rotation,int rx,int rz,int opcode){send(ByteBuffer.allocate(18).put((byte)opcode).putInt(token).putInt(x).putInt(z).put((byte)type).put((byte)style).put((byte)rotation).put((byte)rx).put((byte)rz).array());}
    static void saveFlag(int token,String design){byte[] a=design.getBytes(StandardCharsets.UTF_8);if(a.length<=32)send(ByteBuffer.allocate(5+a.length).put((byte)7).putInt(token).put(a).array());}
    static String str(JsonObject o,String k){try{return o.get(k).getAsString();}catch(Exception e){return "";}}
    static int num(JsonObject o,String k){try{return o.get(k).getAsInt();}catch(Exception e){return 0;}}
    private static void renderHud(DrawContext c){
        MinecraftClient client=MinecraftClient.getInstance();if(!ready||client.player==null||client.options.hudHidden||client.currentScreen!=null||!hud.has("area"))return;
        var tr=client.textRenderer;int w=client.getWindow().getScaledWidth(),mid=w/2;
        StatusBar.draw(c,tr,w,0);
        MiniMap.draw(c,client,hud);
        String area=str(hud,"area");int mapSize=Math.min(88,Math.min(w/4,client.getWindow().getScaledHeight()/3));int margin=mapSize>=37?mapSize+15:6;int sw=Math.min(w-margin-6,tr.getWidth(area)+16);int start=Math.max(margin,mid-sw/2);
        c.fill(start,StatusBar.HEIGHT+2,start+sw,StatusBar.HEIGHT+15,0xc9212b22);
        c.drawCenteredTextWithShadow(tr,tr.trimToWidth(area,Math.max(1,sw-8)),start+sw/2,StatusBar.HEIGHT+4,0xffd0c6a8);
        String construction=str(hud,"construction");
        if(!construction.isBlank()&&w-margin>40){
            int bw=Math.min(w-margin-8,Math.max(90,Math.min(245,tr.getWidth(construction)+16))),x=Math.max(margin,mid-bw/2),y=StatusBar.HEIGHT+18;
            c.fill(x,y,x+bw,y+20,0xe3243126);c.drawBorder(x,y,bw,20,0xff9b865e);
            c.drawCenteredTextWithShadow(tr,tr.trimToWidth(construction,bw-8),x+bw/2,y+3,0xffedd2a0);
            c.fill(x+4,y+15,x+bw-4,y+17,0xff182318);c.fill(x+4,y+15,x+4+(bw-8)*Math.min(100,num(hud,"constructionPct"))/100,y+17,0xff8ec174);
        }
    }
}
