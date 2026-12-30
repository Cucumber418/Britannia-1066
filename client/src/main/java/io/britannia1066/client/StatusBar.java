package io.britannia1066.client;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Same title, coin and prestige strip on every screen and the playing HUD. */
final class StatusBar {
    static final int HEIGHT=18;
    private static String shortText(TextRenderer tr,String s,int w){if(w<=0)return "";return tr.getWidth(s)<=w?s:tr.trimToWidth(s,Math.max(1,w-8))+"…";}
    static void draw(DrawContext c,TextRenderer tr,int width,int y){
        String title=RealmClient.str(RealmClient.hud,"primary"),coins="金币 "+RealmClient.str(RealmClient.hud,"coins"),prestige="威望 "+RealmClient.str(RealmClient.hud,"prestige");
        if(title.isEmpty())title="无籍冒险者";
        if(coins.equals("金币 "))coins="金币 0";if(prestige.equals("威望 "))prestige="威望 0";
        c.fill(0,y,width,y+HEIGHT,0xf21a251f);c.fill(0,y+HEIGHT-1,width,y+HEIGHT,0xffb99a60);
        int third=width/3,right=width-8,tx=8;
        String flag=RealmClient.str(RealmClient.hud,"primaryFlag");if(!flag.isEmpty()&&third>=64){HeraldryRenderer.draw(c,flag,7,y+4,15,10);tx=27;}
        c.drawText(tr,shortText(tr,title,Math.max(1,third-tx-3)),tx,y+5,0xfff3e5be,false);
        c.drawCenteredTextWithShadow(tr,shortText(tr,coins,Math.max(1,third-8)),width/2,y+5,0xffffcf79);
        String p=shortText(tr,prestige,Math.max(1,third-12));c.drawText(tr,p,right-tr.getWidth(p),y+5,0xffddc2f4,false);
        c.fill(third,y+3,third+1,y+HEIGHT-3,0xff485746);c.fill(width-third,y+3,width-third+1,y+HEIGHT-3,0xff485746);
    }
}
