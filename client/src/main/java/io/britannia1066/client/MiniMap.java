package io.britannia1066.client;

import com.google.gson.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;

/** Compact north-up parchment cartography. Uses the same geographical raster as the strategy atlas. */
final class MiniMap {
    private static final Identifier TERRAIN=Identifier.of("britannia_atlas","map/terrain.png");
    static void draw(DrawContext c,MinecraftClient client,JsonObject hud){
        if(client.player==null)return;
        int width=client.getWindow().getScaledWidth(),height=client.getWindow().getScaledHeight();
        int size=Math.min(88,Math.min(width/4,height/3)),x=7,y=StatusBar.HEIGHT+5;if(size<37)return;
        int wx=client.player.getBlockX(),wz=client.player.getBlockZ(),extent=320;
        c.fill(x-3,y-3,x+size+3,y+size+3,0xffb79b6b);c.drawBorder(x-3,y-3,size+6,size+6,0xff51412a);
        c.fill(x,y,x+size,y+size,0xff426478);c.enableScissor(x,y,x+size,y+size);
        // Map spans 10,000 blocks centred on the world origin.
        double ratio=3072.0/10000;int count=(int)Math.round(extent*ratio);
        float u=(float)((wx-extent/2+5000)*ratio),v=(float)((wz-extent/2+5000)*ratio);
        if(u>=0&&v>=0&&u+count<=3072&&v+count<=3072)c.drawTexture(RenderLayer::getGuiTextured,TERRAIN,x,y,u,v,size,size,count,count,3072,3072);
        if(hud.has("nearby"))for(JsonElement e:hud.getAsJsonArray("nearby")){JsonObject m=e.getAsJsonObject();int a=x+size/2+(RealmClient.num(m,"x")-wx)*size/extent,b=y+size/2+(RealmClient.num(m,"z")-wz)*size/extent;if(a<x||a>=x+size||b<y||b>=y+size)continue;int n=m.get("primary").getAsBoolean()?3:2;c.fill(a-n,b-n,a+n+1,b+n+1,0xff54412a);c.fill(a-n+1,b-n+1,a+n,b+n,0xffe8ca81);}
        int mid=x+size/2,cy=y+size/2;double angle=Math.toRadians(client.player.getYaw());int dx=(int)Math.round(-Math.sin(angle)*7),dz=(int)Math.round(Math.cos(angle)*7);
        c.fill(mid-3,cy-3,mid+4,cy+4,0xff26342b);c.fill(mid-2,cy-2,mid+3,cy+3,0xfff8e7be);
        for(int i=1;i<=5;i++){int ax=mid+dx*i/5,az=cy+dz*i/5;c.fill(ax,az,ax+2,az+2,0xfff8e7be);}
        c.disableScissor();c.drawText(client.textRenderer,"N",x+size-10,y+3,0xffffdf9b,true);
        c.fill(x-2,y+size+3,x+size+2,y+size+17,0xe51b2a20);
        String loc=RealmClient.str(hud,"settlement");String label=loc.isBlank()?wx+", "+wz:loc;
        c.drawCenteredTextWithShadow(client.textRenderer,client.textRenderer.trimToWidth(label,size-2),x+size/2,y+size+6,0xffe3c58c);
    }
}
