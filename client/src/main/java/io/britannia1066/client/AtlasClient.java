package io.britannia1066.client;

import com.google.gson.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Paper's plugin messages are opaque payloads. Only the server can request the map screen. */
public final class AtlasClient implements ClientModInitializer {
    static final CustomPayload.Id<AtlasPacket> ATLAS=new CustomPayload.Id<>(Identifier.of("britannia","atlas"));
    static final CustomPayload.Id<Request> REQUEST=new CustomPayload.Id<>(Identifier.of("britannia","atlas_request"));
    public record AtlasPacket(byte[] bytes) implements CustomPayload {
        @Override public Id<AtlasPacket> getId(){return ATLAS;}
        static final PacketCodec<RegistryByteBuf,AtlasPacket> CODEC=new PacketCodec<>(){
            public AtlasPacket decode(RegistryByteBuf b){int n=b.readableBytes();if(n<2||n>32766)throw new IllegalArgumentException("Invalid atlas packet");byte[] a=new byte[n];b.readBytes(a);return new AtlasPacket(a);}
            public void encode(RegistryByteBuf b,AtlasPacket p){b.writeBytes(p.bytes);}
        };
    }
    public record Request() implements CustomPayload {
        @Override public Id<Request> getId(){return REQUEST;}
        static final PacketCodec<RegistryByteBuf,Request> CODEC=new PacketCodec<>(){
            public Request decode(RegistryByteBuf b){b.readByte();return new Request();}
            public void encode(RegistryByteBuf b,Request p){b.writeByte(0);}
        };
    }
    @Override public void onInitializeClient(){
        RealmClient.init();
        PayloadTypeRegistry.playS2C().register(ATLAS,AtlasPacket.CODEC);
        PayloadTypeRegistry.playC2S().register(REQUEST,Request.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(ATLAS,(packet,ctx)->{
            try{
                byte[] a=packet.bytes();if(a[0]!=0&&a[0]!=1&&a[0]!=2)return;
                JsonObject state;
                try(GZIPInputStream in=new GZIPInputStream(new ByteArrayInputStream(a,1,a.length-1))){
                    byte[] json=in.readNBytes(1_000_001);if(json.length>1_000_000)return;
                    state=JsonParser.parseString(new String(json,StandardCharsets.UTF_8)).getAsJsonObject();
                }
                if(!state.has("counties")||!state.has("villages")||!state.has("span"))return;
                ctx.client().execute(()->{
                    try{
                        if(ctx.client().currentScreen instanceof AtlasScreen screen&&(a[0]==0||screen.isBirth()==(a[0]==2)))screen.update(state);
                        else if(a[0]==1||a[0]==2)ctx.client().setScreen(new AtlasScreen(state,a[0]==2));
                    }catch(RuntimeException ex){if(ctx.client().player!=null)ctx.client().player.sendMessage(Text.literal("战略地图无法打开，请检查客户端与服务器版本是否一致。"),false);}
                });
            }catch(IOException|RuntimeException ex){ctx.client().execute(()->{if(ctx.client().player!=null)ctx.client().player.sendMessage(Text.literal("战略地图数据无效。"),false);});}
        });
    }
    static void refresh(){if(ClientPlayNetworking.canSend(REQUEST))ClientPlayNetworking.send(new Request());}
}
