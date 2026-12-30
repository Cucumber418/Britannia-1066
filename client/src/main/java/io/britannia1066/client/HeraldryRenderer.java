package io.britannia1066.client;

import io.britannia1066.core.Heraldry;
import net.minecraft.client.gui.DrawContext;

/** Original geometric heraldry renderer. Integer pixel runs avoid texture filtering and preserve sharp edges. */
final class HeraldryRenderer {
    static Heraldry parse(String encoded){try{return Heraldry.decode(encoded);}catch(IllegalArgumentException e){return null;}}
    private static int sample(Heraldry h,double u,double v){
        boolean other=switch(h.field()){
            case 1->u>=.5;case 2->v>=.5;case 3->(u>=.5)^(v>=.5);case 4->u+v>=1;case 5->v>=1./3&&v<2./3;
            case 6->u>.22&&u<.40;case 7->Math.abs(u-.5)<.075||Math.abs(v-.5)<.11;default->false;
        };
        double cx=switch(h.position()){case 1->.25;case 2->.75;default->.5;},cy=switch(h.position()){case 3->.26;case 4->.74;default->.5;};
        double x=(u-cx)*1.5,y=v-cy,ax=Math.abs(x),ay=Math.abs(y),r=Math.hypot(x,y);
        boolean mark=switch(h.charge()){
            case 1->ax<.065&&ay<.255||ay<.065&&ax<.255;
            case 2->ax+ay<.28;
            case 3->r<.255&&r>.165;
            case 4->y>-.25&&y<.22&&ax<(y+.25)*.55;
            case 5->ax<.04&&y>-.24&&y<.15||y>=-.31&&y<-.22&&ax<(.31+y)*.60||ay<.04&&ax<.16||ax<.075&&y>.14&&y<.25;
            case 6->ax<.045&&y<.22&&y>-.18||y<-.04&&Math.pow(x/.07,2)+Math.pow((y+.125)/.15,2)<1||Math.pow((ax-.115)/.09,2)+Math.pow((y+.035)/.13,2)<1||ax<.17&&y>.055&&y<.10||ax<.11&&y>.17&&y<.22;
            case 7->r<.135||r<.25&&r>.15&&Math.cos(Math.atan2(y,x)*8)>.48;
            case 8->ax<.14&&y>=-.11&&y<.23||ax<.21&&y>=-.19&&y<-.10||y>=-.25&&y<-.19&&(ax<.055||ax>.13&&ax<.21);
            case 9->Math.hypot(x+.125,y+.085)<.085||Math.hypot(x-.125,y+.085)<.085||Math.hypot(x,y-.13)<.085;
            default->false;
        };
        return Heraldry.COLORS[mark?h.ink():other?h.second():h.base()];
    }
    static void draw(DrawContext c,Heraldry h,int x,int y,int w,int height){
        if(h==null||w<3||height<2)return;
        for(int py=0;py<height;py++){
            int start=0,color=sample(h,.5/w,(py+.5)/height);
            for(int px=1;px<=w;px++){
                int next=px==w?0:sample(h,(px+.5)/w,(py+.5)/height);
                if(px==w||next!=color){c.fill(x+start,y+py,x+px,y+py+1,color);start=px;color=next;}
            }
        }
        c.drawBorder(x-1,y-1,w+2,height+2,0xffbd9b64);
    }
    static void draw(DrawContext c,String encoded,int x,int y,int w,int height){draw(c,parse(encoded),x,y,w,height);}
}
