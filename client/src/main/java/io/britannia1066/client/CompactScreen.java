package io.britannia1066.client;

import com.google.gson.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import java.util.*;

/** Compact one-page resident dossier and context-sensitive charter confirmation. */
final class CompactScreen extends Screen {
    private static final int BG=0xff18211c,PANEL=0xff26352b,EDGE=0xff776745,GOLD=0xffeed39a,INK=0xffe4e0cb,DIM=0xffa0ac9b,GREEN=0xff9bc99c,RED=0xffe3a09a;
    private record Hit(int x,int y,int w,int h,Runnable action){boolean contains(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}}
    private JsonObject data;private TextFieldWidget name;private final List<Hit> hits=new ArrayList<>();private int ticks;private String tip="";
    CompactScreen(JsonObject data){super(Text.literal("不列颠纪年"));this.data=data;}
    boolean same(JsonObject next){return str("type").equals(RealmClient.str(next,"type"))&&str("context").equals(RealmClient.str(next,"context"));}
    void update(JsonObject next){data=next;}
    private String str(String k){return RealmClient.str(data,k);}
    private int num(String k){return RealmClient.num(data,k);}
    private boolean bool(JsonObject o,String k){return o.has(k)&&o.get(k).getAsBoolean();}
    private boolean charter(){return str("type").equals("charter");}
    private boolean founding(){return charter()&&str("mode").equals("found");}
    private int token(){return num("token");}
    private JsonArray arr(String k){return data.getAsJsonArray(k);}
    private ItemStack stack(String material){return new ItemStack(Registries.ITEM.get(Identifier.ofVanilla(material.toLowerCase(Locale.ROOT))));}
    private String itemName(String material){return stack(material).getName().getString();}
    private void text(DrawContext g,String t,int x,int y,int max,int color){g.drawText(textRenderer,textRenderer.trimToWidth(t,Math.max(1,max)),x,y,color,false);}
    private void panel(DrawContext g,int x,int y,int w,int h,int fill,int edge){g.fill(x,y,x+w,y+h,fill);g.drawBorder(x,y,w,h,edge);}
    private void btn(DrawContext g,String t,int x,int y,int w,int h,boolean enabled,int mx,int my,Runnable run){
        boolean hover=mx>=x&&mx<x+w&&my>=y&&my<y+h;panel(g,x,y,w,h,enabled?(hover?0xff465741:PANEL):0xff303630,enabled&&hover?GOLD:EDGE);
        g.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(t,w-4),x+w/2,y+(h-8)/2,enabled?GOLD:DIM);
        if(enabled)hits.add(new Hit(x,y,w,h,run));
    }
    @Override protected void init(){
        String previous=name==null?"":name.getText();name=null;
        if(founding()){name=new TextFieldWidget(textRenderer,10,height-43,Math.max(80,width-20),17,Text.literal("村庄名称"));name.setMaxLength(20);name.setPlaceholder(Text.literal("输入村庄名称"));name.setText(previous);addDrawableChild(name);}
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext g,int mx,int my,float delta){}
    @Override public void render(DrawContext g,int mx,int my,float delta){
        hits.clear();tip="";g.fill(0,0,width,height,BG);StatusBar.draw(g,textRenderer,width,0);
        if(charter())drawCharter(g,mx,my);else drawPerson(g,mx,my);
        if(name!=null)name.render(g,mx,my,delta);
        if(!tip.isEmpty())g.drawTooltip(textRenderer,Text.literal(tip),mx,my);
    }
    private void drawCharter(DrawContext g,int mx,int my){
        boolean free=bool(data,"free"),ok=arr("reasons").size()==0;
        text(g,founding()?"新建村庄":"接管现有村庄",10,22,width-100,GOLD);text(g,"剩余 "+num("remaining")+" 张",width-75,22,70,INK);
        text(g,str("target"),10,35,width-20,INK);text(g,free?"首次免费 · 消耗1张特许令":"消耗1张特许令 · 按下列条件结算",10,48,width-20,free?GREEN:DIM);
        int cols=width>=250?2:1,w=(width-20-(cols-1)*5)/cols,i=0,y=63;
        for(JsonElement e:arr("costs")){JsonObject r=e.getAsJsonObject();int need=RealmClient.num(r,"need"),have=RealmClient.num(r,"have"),missing=Math.max(0,need-have);boolean enough=missing==0;ok&=enough;
            int x=10+i%cols*(w+5),yy=y+i/cols*23;panel(g,x,yy,w,21,enough?0xff304936:0xff303530,enough?0xff789966:0xff62665e);
            String material=RealmClient.str(r,"material"),label=RealmClient.str(r,"label");g.drawItem(stack(material),x+2,yy+2);if(label.isBlank())label=itemName(material);
            text(g,label,x+20,yy+2,w-24,enough?GREEN:DIM);text(g,free?"免除":have+"/"+need+(missing>0?"  缺 "+missing:"  ✓"),x+20,yy+11,w-24,enough?GREEN:RED);i++;
        }
        y+=((i+cols-1)/cols)*23+2;for(JsonElement e:arr("reasons")){String reason=e.getAsString();text(g,"× "+reason,10,y,width-20,RED);y+=11;}
        if(ok)text(g,"✓ 当前条件均满足",10,y,width-20,GREEN);
        if(founding()&&(name==null||name.getText().isBlank()))ok=false;
        int bw=(width-24)/2;btn(g,"取消",10,height-22,bw,17,true,mx,my,this::close);btn(g,founding()?"确认新建":"确认接管",14+bw,height-22,bw,17,ok,mx,my,()->RealmClient.found(token(),founding()?name.getText():"claim"));
    }
    private void drawPerson(DrawContext g,int mx,int my){
        text(g,str("name")+"  ·  "+str("job"),8,22,width-16,GOLD);int stamina=num("stamina"),hunger=num("hunger");
        int meterW=(width-22)/2;text(g,"体力 "+stamina+"/100",8,35,meterW,INK);text(g,"饱食 "+hunger+"/100",14+meterW,35,meterW,INK);
        g.fill(8,46,8+meterW,49,0xff111b14);g.fill(8,46,8+meterW*stamina/100,49,stamina<25?RED:GREEN);
        g.fill(14+meterW,46,14+meterW*2,49,0xff111b14);g.fill(14+meterW,46,14+meterW+meterW*hunger/100,49,hunger<25?RED:0xffd5b16b);
        text(g,"岗位："+str("workplace"),8,53,width-16,GOLD);text(g,str("duty"),8,64,width-16,DIM);
        int mid=width/2,cell=18;boolean side=width>=276||height<270;int jw=side?mid-12:width-16,jobCols=2,jobW=(jw-4)/2,y=78;
        text(g,bool(data,"manager")?"岗位 · 空缺/总数":"岗位 · 查看适性",8,y,jw,GOLD);
        int j=0;for(JsonElement e:arr("jobs")){JsonObject r=e.getAsJsonObject();int x=8+(j%jobCols)*(jobW+4),yy=y+12+j/jobCols*21;boolean current=bool(r,"current"),manager=bool(data,"manager")&&bool(r,"available"),hover=mx>=x&&mx<x+jobW&&my>=yy&&my<yy+19;
            panel(g,x,yy,jobW,19,current?0xff395440:hover&&manager?0xff39473b:PANEL,current?GREEN:EDGE);
            g.drawItem(stack(RealmClient.str(r,"material")),x+1,yy+1);text(g,RealmClient.str(r,"name")+" "+RealmClient.num(r,"aptitude")+(current?" ✓":" /"+RealmClient.num(r,"vacancy")),x+19,yy+5,jobW-21,current?GREEN:bool(r,"available")?INK:DIM);
            if(hover)tip=RealmClient.str(r,"name")+" · 适性 "+RealmClient.num(r,"aptitude")+" · 可选 "+RealmClient.num(r,"vacancy")+"/"+RealmClient.num(r,"total")+(bool(r,"available")?"":" · 无空缺");
            if(manager)hits.add(new Hit(x,yy,jobW,19,()->RealmClient.click(token(),RealmClient.num(r,"slot"))));j++;
        }
        int packX=side?mid+4:8,packY=side?y:y+101;int available=side?width-packX-8:width-16;cell=Math.max(10,Math.min(19,available/9));
        text(g,"背包 "+arr("pack").size()+"/36",packX,packY,available,GOLD);Map<Integer,JsonObject> contents=new HashMap<>();for(JsonElement e:arr("pack")){JsonObject r=e.getAsJsonObject();contents.put(RealmClient.num(r,"slot"),r);}
        for(int i=0;i<36;i++){int x=packX+i%9*cell,yy=packY+12+i/9*cell;panel(g,x,yy,cell,cell,0xff101b15,0xff53624e);JsonObject r=contents.get(i);
            if(r!=null){String mat=RealmClient.str(r,"material");int count=RealmClient.num(r,"amount");ItemStack item=stack(mat);item.setCount(count);g.getMatrices().push();g.getMatrices().translate(x+1,yy+1,0);float scale=Math.min(1f,(cell-2)/16f);g.getMatrices().scale(scale,scale,1);g.drawItem(item,0,0);g.drawStackOverlay(textRenderer,item,0,0);g.getMatrices().pop();if(mx>=x&&mx<x+cell&&my>=yy&&my<yy+cell)tip=itemName(mat)+" × "+count;}
        }
        int bw=(width-24)/2;btn(g,"村民名册",8,height-22,bw,17,true,mx,my,()->RealmClient.click(token(),49));btn(g,"岗位物资箱",12+bw,height-22,bw,17,bool(data,"manager")&&!str("job").equals("待业"),mx,my,()->RealmClient.click(token(),40));
    }
    @Override public boolean mouseClicked(double x,double y,int button){if(button==0)for(Hit hit:hits)if(hit.contains(x,y)){hit.action.run();return true;}return super.mouseClicked(x,y,button);}
    @Override public void tick(){if(++ticks%80==0)RealmClient.refresh(token());}
    @Override public void close(){RealmClient.close(token());super.close();}
}
