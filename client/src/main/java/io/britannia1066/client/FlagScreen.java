package io.britannia1066.client;

import com.google.gson.JsonObject;
import io.britannia1066.core.Heraldry;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import java.util.*;

/** A real editable heraldry screen, with sticky preview, independently scrolling controls and authoritative save. */
final class FlagScreen extends Screen {
    private static final int GOLD=0xffe5bf78,INK=0xfff0e7cd,DIM=0xffa9b6a6,EDGE=0xff675942,PANEL=0xff243229;
    private final int token;
    private final String id,name;
    private final Heraldry initial;
    private Heraldry design;
    private int scroll=0,total=0,split,bodyW,top=45,bottom=28;
    private boolean submitting;
    private int waitTicks;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable action){boolean has(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}}
    FlagScreen(JsonObject data){
        super(Text.literal("领地旗帜设计器"));token=RealmClient.num(data,"token");id=RealmClient.str(data,"id");name=RealmClient.str(data,"title");
        Heraldry h=HeraldryRenderer.parse(RealmClient.str(data,"design"));initial=h==null?Heraldry.defaultFor(id):h;design=initial;
    }
    @Override protected void init(){split=Math.max(94,Math.min(215,width*42/100));bodyW=Math.max(72,width-split-18);}
    @Override public void renderBackground(DrawContext c,int mx,int my,float delta){}
    @Override public boolean shouldPause(){return false;}
    @Override public void tick(){if(submitting&&++waitTicks>60)submitting=false;}
    private void label(DrawContext c,String s,int x,int y,int color){c.drawText(textRenderer,s,x,y,color,false);}
    private String fit(String s,int w){return textRenderer.getWidth(s)<=w?s:textRenderer.trimToWidth(s,Math.max(1,w-8))+"…";}
    private void button(DrawContext c,String s,int x,int y,int w,int h,boolean selected,Runnable a,int mx,int my,boolean clipped){
        boolean available=!clipped||y+h>top&&y<height-bottom;
        if(!available)return;boolean hover=mx>=x&&mx<x+w&&my>=y&&my<y+h&&(!clipped||my>=top&&my<height-bottom);
        c.fill(x,y,x+w,y+h,selected||hover?0xff4f5840:PANEL);c.drawBorder(x,y,w,h,selected||hover?GOLD:EDGE);
        c.drawCenteredTextWithShadow(textRenderer,fit(s,w-4),x+w/2,y+(h-9)/2,selected?GOLD:INK);
        int clippedTop=clipped?Math.max(y,top):y,clippedBottom=clipped?Math.min(y+h,height-bottom):y+h;
        if(clippedBottom>clippedTop)hits.add(new Hit(x,clippedTop,w,clippedBottom-clippedTop,a));
    }
    private int palette(DrawContext c,String title,int index,int selected,int y,int mx,int my){
        int x=split+9;label(c,title+" · "+Heraldry.COLOR_NAMES[selected],x,y,GOLD);y+=14;
        int cols=Math.max(4,Math.min(8,bodyW/15)),cell=Math.max(8,(bodyW-(cols-1)*3)/cols);
        for(int i=0;i<Heraldry.COLORS.length;i++){
            int val=i,xx=x+(i%cols)*(cell+3),yy=y+(i/cols)*19;
            if(yy+16<=top||yy>=height-bottom)continue;
            c.fill(xx,yy,xx+cell,yy+16,Heraldry.COLORS[i]);c.drawBorder(xx,yy,cell,16,i==selected?0xffffe1a1:EDGE);
            if(i==selected&&cell>10)c.drawBorder(xx+2,yy+2,cell-4,12,0xff1b231f);
            int y0=Math.max(top,yy),y1=Math.min(height-bottom,yy+16);if(y1>y0)hits.add(new Hit(xx,y0,cell,y1-y0,()->design=design.change(index,val)));
        }
        return y+((Heraldry.COLORS.length+cols-1)/cols)*19+10;
    }
    private int choices(DrawContext c,String title,String[] values,int index,int selected,int y,int mx,int my){
        int x=split+9;label(c,title,x,y,GOLD);y+=14;
        int cols=Math.max(2,Math.min(4,bodyW/52)),cell=(bodyW-(cols-1)*4)/cols;
        for(int i=0;i<values.length;i++){int n=i;button(c,values[i],x+(i%cols)*(cell+4),y+(i/cols)*20,cell,17,i==selected,()->design=design.change(index,n),mx,my,true);}
        return y+((values.length+cols-1)/cols)*20+9;
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        hits.clear();c.fill(0,0,width,height,0xff141e19);StatusBar.draw(c,textRenderer,width,0);
        c.fill(0,StatusBar.HEIGHT,width,top,0xff25322a);label(c,"旗帜设计器 · "+fit(name,width-115),9,26,GOLD);c.fill(0,top-1,width,top,EDGE);
        c.fill(0,top,split,height-bottom,0xff1c2921);c.fill(split,top,split+1,height-bottom,EDGE);
        int previewW=Math.max(36,Math.min(split-20,(height-top-bottom-34)*3/2)),previewH=previewW*2/3;
        int x=(split-previewW)/2,y=top+17;
        c.drawCenteredTextWithShadow(textRenderer,"实时预览",split/2,top+5,DIM);
        HeraldryRenderer.draw(c,design,x,y,previewW,previewH);
        if(y+previewH+12<height-bottom)c.drawCenteredTextWithShadow(textRenderer,fit(name,split-14),split/2,y+previewH+5,INK);
        c.enableScissor(split+3,top,width,height-bottom);
        int yy=top+7-scroll;
        yy=palette(c,"底色",0,design.base(),yy,mx,my);yy=choices(c,"旗面分割",Heraldry.FIELDS,2,design.field(),yy,mx,my);
        yy=palette(c,"分割颜色",1,design.second(),yy,mx,my);yy=choices(c,"徽记图案",Heraldry.CHARGES,3,design.charge(),yy,mx,my);
        yy=palette(c,"徽记颜色",4,design.ink(),yy,mx,my);yy=choices(c,"徽记位置",Heraldry.POSITIONS,5,design.position(),yy,mx,my);
        total=yy+scroll-top; c.disableScissor();
        int visible=Math.max(1,height-top-bottom),max=Math.max(0,total-visible);
        scroll=Math.max(0,Math.min(scroll,max));
        if(max>0){int th=Math.max(9,visible*visible/Math.max(visible,total));int sy=top+(visible-th)*scroll/max;c.fill(width-5,top,width-2,height-bottom,0xff26362c);c.fill(width-5,sy,width-2,sy+th,GOLD);}
        c.fill(0,height-bottom,width,height,0xff25322a);c.fill(0,height-bottom,width,height-bottom+1,EDGE);
        int w=Math.min(100,(width-25)/3),by=height-23;
        button(c,"还原已保存",7,by,w,18,false,()->design=initial,mx,my,false);
        button(c,"取消",(width-w)/2,by,w,18,false,this::back,mx,my,false);
        button(c,submitting?"正在保存…":"保存旗帜",width-w-7,by,w,18,!submitting,()->{if(!submitting){submitting=true;waitTicks=0;RealmClient.saveFlag(token,design.encode());}},mx,my,false);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){if(x<split)return false;scroll=Math.max(0,Math.min(Math.max(0,total-(height-top-bottom)),scroll-(int)Math.round(vertical*38)));return true;}
    @Override public boolean mouseClicked(double x,double y,int b){if(b==0)for(Hit h:List.copyOf(hits))if(h.has(x,y)){h.action.run();return true;}return super.mouseClicked(x,y,b);}
    private void back(){RealmClient.click(token,49);}
    @Override public void close(){RealmClient.close(token);super.close();}
}
