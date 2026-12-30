package io.britannia1066.client;

import com.google.gson.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import java.util.*;

/** North-up settlement plan: server-authored building footprints, live queue, coordinate-based placement. */
final class SettlementScreen extends Screen {
    private static final int GOLD=0xffe3c58c,INK=0xffeee3c7,DIM=0xffa9b5a2,BORDER=0xff75674c,PANEL=0xff26362d;
    private JsonObject data;
    private int cx,cz,r,token,type=0,style=0,sx,sz,scroll,ticks,rotation,claimX=-1,claimZ=-1,startX,startZ,endX,endZ,typeGroup;
    private boolean plot,dragging,moved;
    private String selected="",queued="";
    private int mapX,mapY,mapSize,sideX,sideW,top=51,footer=23,maxScroll;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run){boolean has(double a,double b){return a>=x&&b>=y&&a<x+w&&b<y+h;}}
    SettlementScreen(JsonObject data){super(Text.literal("村庄查看/编辑"));update(data);}
    boolean same(JsonObject next){return str(data,"context").equals(str(next,"context"));}
    void update(JsonObject next){if(data!=null&&plot&&next.has("queue")&&data.has("queue")&&next.getAsJsonArray("queue").size()>data.getAsJsonArray("queue").size()){var q=next.getAsJsonArray("queue");queued=str(q.get(q.size()-1).getAsJsonObject(),"id");plot=false;selected="";scroll=0;}data=next;token=num(data,"token");cx=num(data,"cx");cz=num(data,"cz");r=num(data,"r");}
    private static String str(JsonObject o,String k){return RealmClient.str(o,k);}
    private static int num(JsonObject o,String k){return RealmClient.num(o,k);}
    private static boolean yes(JsonObject o,String k){return o.has(k)&&o.get(k).getAsBoolean();}
    private List<JsonObject> list(String k){List<JsonObject> a=new ArrayList<>();if(data.has(k))for(JsonElement e:data.getAsJsonArray(k))a.add(e.getAsJsonObject());return a;}
    private JsonObject get(String k,String id){for(JsonObject o:list(k))if(str(o,"id").equals(id))return o;return null;}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext c,int mx,int my,float d){}
    @Override public void tick(){if(++ticks%70==0)RealmClient.refresh(token);}
    @Override protected void init(){layout();}
    private void layout(){sideW=Math.max(105,Math.min(226,width/3));sideX=width-sideW-5;mapSize=Math.max(30,Math.min(sideX-18,height-top-footer-8));mapX=Math.max(5,(sideX-mapSize)/2);mapY=top+Math.max(3,(height-top-footer-mapSize)/2);}
    private String fit(String s,int w){return textRenderer.getWidth(s)<=w?s:textRenderer.trimToWidth(s,Math.max(1,w-8))+"…";}
    private void text(DrawContext c,String s,int x,int y,int color){c.drawText(textRenderer,s,x,y,color,false);}
    private int px(int x){return mapX+(int)Math.floor((x-cx+r)*mapSize/(double)(2*r));}
    private int pz(int z){return mapY+(int)Math.floor((z-cz+r)*mapSize/(double)(2*r));}
    private int xAt(double x){return cx-r+(int)Math.floor((x-mapX)*2*r/mapSize);}
    private int zAt(double y){return cz-r+(int)Math.floor((y-mapY)*2*r/mapSize);}
    private void button(DrawContext c,String s,int x,int y,int w,int h,boolean enabled,boolean active,Runnable run,int mx,int my,boolean clipped){
        if(w<8)return;int t=clipped?Math.max(top,y):y,b=clipped?Math.min(height-footer,y+h):y+h;if(b<=t)return;
        boolean hover=mx>=x&&mx<x+w&&my>=t&&my<b;c.fill(x,y,x+w,y+h,active?0xff58634a:hover&&enabled?0xff405241:0xff2d3c32);c.drawBorder(x,y,w,h,active||hover&&enabled?GOLD:BORDER);c.drawCenteredTextWithShadow(textRenderer,fit(s,w-4),x+w/2,y+(h-9)/2,enabled?INK:DIM);
        if(enabled)hits.add(new Hit(x,t,w,b-t,run));
    }
    private JsonObject styleInfo(){return list("types").get(type).getAsJsonArray("styles").get(style).getAsJsonObject();}
    private int blueprintX(){return num(styleInfo(),rotation%2==0?"rx":"rz");}
    private int blueprintZ(){return num(styleInfo(),rotation%2==0?"rz":"rx");}
    private int rx(){return claimX<0?blueprintX():claimX;}
    private int rz(){return claimZ<0?blueprintZ():claimZ;}
    private boolean validPlot(){return yes(list("types").get(type),"enabled")&&yes(styleInfo(),"enabled")&&rx()>=blueprintX()&&rz()>=blueprintZ()&&rx()<=24&&rz()<=24;}
    private void selectArea(int x,int z){
        endX=x;endZ=z;int minX=Math.min(startX,x),minZ=Math.min(startZ,z),maxX=Math.max(startX,x),maxZ=Math.max(startZ,z);
        sx=(minX+maxX)/2;sz=(minZ+maxZ)/2;claimX=Math.max(sx-minX,maxX-sx);claimZ=Math.max(sz-minZ,maxZ-sz);
    }
    private int category(JsonObject o){String k=str(o,"kind");if(yes(o,"farm"))return 2;if(k.startsWith("CASTLE")||k.startsWith("WALL"))return 3;return List.of("WORKSHOP","GUARDHOUSE","STOREHOUSE","WOODCAMP","MINE","SMITHY","GRANARY").contains(k)?1:0;}
    private int roof(String kind){return switch(kind){case "FARM"->0xffa5a85a;case "WALL","WALL_NS"->0xff9d9b88;case "GUARDHOUSE"->0xff8e8073;case "SMITHY"->0xff828180;case "MARKET"->0xffa58063;default->0xffc39858;};}
    private void rect(DrawContext c,JsonObject b,boolean pending,boolean active){
        int xx=num(b,"x"),zz=num(b,"z"),rx=num(b,"rx"),rz=num(b,"rz");
        int x=px(xx-rx),y=pz(zz-rz),w=Math.max(3,px(xx+rx+1)-x),h=Math.max(3,pz(zz+rz+1)-y);
        c.fill(x+1,y+1,x+w+2,y+h+2,0x90313226);c.fill(x,y,x+w,y+h,pending?0xaacd9951:yes(b,"farm")?0xffa5a85a:roof(str(b,"kind")));c.drawBorder(x,y,w,h,active?0xffffe3a0:pending?0xffe7bc6e:0xff534e3b);
        if(yes(b,"farm")){for(int yy=y+2;yy<y+h-1;yy+=3)c.fill(x+1,yy,x+w-1,yy+1,0xff697848);}
        else if(h>6&&w>5){c.fill(x+1,y+h/2,x+w-1,y+h/2+1,0xffe0ba7d);}
        if(w>=14&&h>=11&&!pending)c.drawCenteredTextWithShadow(textRenderer,""+num(b,"level"),x+w/2,y+(h-9)/2,0xfff8ecd1);
    }
    private String material(String s){int i=s.indexOf(" × ");if(i<0)return s;try{return new ItemStack(Registries.ITEM.get(Identifier.ofVanilla(s.substring(0,i).toLowerCase(Locale.ROOT)))).getName().getString()+s.substring(i);}catch(RuntimeException e){return s;}}
    private int cost(DrawContext c,JsonArray a,int x,int y){if(a==null)return y;for(JsonElement e:a){text(c,fit(material(e.getAsString()),sideW-14),x,y,DIM);y+=11;}return y;}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        layout();hits.clear();c.fill(0,0,width,height,0xff17231c);StatusBar.draw(c,textRenderer,width,0);
        c.fill(0,18,width,top,0xff28372c);HeraldryRenderer.draw(c,str(data,"flag"),7,24,24,16);
        text(c,fit(str(data,"title")+" · 村庄查看/编辑",width-114),36,25,GOLD);text(c,"中心 Lv."+num(data,"centerLevel")+"  人口 "+num(data,"pop")+"/"+num(data,"beds")+"  粮食 "+num(data,"food")+"  "+str(data,"evaluation"),8,40,DIM);
        button(c,"纪年",width-52,22,44,17,true,false,RealmClient::hub,mx,my,false);c.fill(0,top-1,width,top,BORDER);
        c.fill(mapX-3,mapY-3,mapX+mapSize+3,mapY+mapSize+3,0xffc1a576);c.drawBorder(mapX-3,mapY-3,mapSize+6,mapSize+6,0xff695231);
        c.enableScissor(mapX,mapY,mapX+mapSize,mapY+mapSize);String tiles=str(data,"tiles");
        for(int z=0;z<32;z++)for(int x=0;x<32;x++){int at=z*32+x;char t=at<tiles.length()?tiles.charAt(at):'g';int color=switch(t){case 'w'->0xff638d9b;case 'p'->0xffc8b185;case 't'->0xff647b50;default->((x+z)%2==0?0xff8c9c66:0xff8a9a64);};int a=mapX+x*mapSize/32,b=mapY+z*mapSize/32;c.fill(a,b,mapX+(x+1)*mapSize/32,mapY+(z+1)*mapSize/32,color);}
        for(JsonObject b:list("buildings"))if(b.has("zx1")){int x=px(num(b,"zx1")),z=pz(num(b,"zz1")),w=Math.max(2,px(num(b,"zx2")+1)-x),h=Math.max(2,pz(num(b,"zz2")+1)-z);c.fill(x,z,x+w,z+h,0x4557b45a);c.drawBorder(x,z,w,h,0xffa8c989);}
        for(JsonObject b:list("buildings"))rect(c,b,false,selected.equals(str(b,"id")));
        for(JsonObject b:list("queue"))if(str(b,"target").isEmpty())rect(c,b,true,queued.equals(str(b,"id")));
        if(data.has("warehouseX")){int wx=px(num(data,"warehouseX")),wz=pz(num(data,"warehouseZ"));c.fill(wx-3,wz-3,wx+4,wz+4,0xff3b2e18);c.fill(wx-2,wz-2,wx+3,wz+3,0xfff1ce74);if(mx>=wx-4&&mx<=wx+4&&my>=wz-4&&my<=wz+4)text(c,"初始仓库",wx+5,wz-5,0xfff8e6be);}
        if(plot){
            int a=px(sx-rx()),b=pz(sz-rz()),w=Math.max(2,px(sx+rx()+1)-a),h=Math.max(2,pz(sz+rz()+1)-b);
            c.fill(a,b,a+w,b+h,validPlot()?0x77e7d594:0x88d96660);c.drawBorder(a,b,w,h,validPlot()?0xffffe9a9:0xffe8756d);
            int bx=px(sx-blueprintX()),bz=pz(sz-blueprintZ()),bw=Math.max(2,px(sx+blueprintX()+1)-bx),bh=Math.max(2,pz(sz+blueprintZ()+1)-bz);
            c.drawBorder(bx,bz,bw,bh,0xfffce6a0);int fx=px(sx),fz=pz(sz);
            int[] dx={0,-1,0,1},dz={1,0,-1,0};c.fill(fx+dx[rotation]*3-1,fz+dz[rotation]*3-1,fx+dx[rotation]*3+2,fz+dz[rotation]*3+2,0xfff8edb6);
        }
        if(client!=null&&client.player!=null){int x=px(client.player.getBlockX()),z=pz(client.player.getBlockZ());if(x>=mapX&&x<mapX+mapSize&&z>=mapY&&z<mapY+mapSize){c.fill(x-2,z-2,x+3,z+3,0xfffbf5eb);c.fill(x-1,z-1,x+2,z+2,0xff274638);}}
        c.disableScissor();text(c,"N",mapX+mapSize-10,mapY+3,GOLD);
        if(mx>=mapX&&mx<mapX+mapSize&&my>=mapY&&my<mapY+mapSize){
            int wx=xAt(mx),wz=zAt(my);JsonObject hover=null;List<JsonObject> all=new ArrayList<>(list("buildings"));all.addAll(list("queue"));
            for(JsonObject item:all)if(Math.abs(wx-num(item,"x"))<=num(item,"rx")&&Math.abs(wz-num(item,"z"))<=num(item,"rz")){hover=item;break;}
            if(hover!=null){int xx=num(hover,"x"),zz=num(hover,"z"),rx=num(hover,"rx"),rz=num(hover,"rz");
                int xa=px(xx-rx),za=pz(zz-rz),ww=Math.max(2,px(xx+rx+1)-xa),hh=Math.max(2,pz(zz+rz+1)-za);
                c.drawBorder(xa,za,ww,hh,0xfffff1b8);
                String a=str(hover,"name")+" · Lv."+Math.max(1,num(hover,"level")),b="宣称区域 "+(2*rx+1)+"×"+(2*rz+1)+"（"+((2*rx+1)*(2*rz+1))+"格）",d="X "+(xx-rx)+"~"+(xx+rx)+" / Z "+(zz-rz)+"~"+(zz+rz);
                int tw=Math.min(sideX-6,Math.max(textRenderer.getWidth(a),Math.max(textRenderer.getWidth(b),textRenderer.getWidth(d)))+12),tx=Math.max(2,Math.min(mx+9,sideX-tw-3)),ty=Math.min(my+9,height-43);
                c.fill(tx,ty,tx+tw,ty+39,0xf3202d23);c.drawBorder(tx,ty,tw,39,GOLD);text(c,fit(a,tw-8),tx+4,ty+4,GOLD);text(c,fit(b,tw-8),tx+4,ty+15,INK);text(c,fit(d,tw-8),tx+4,ty+26,DIM);
            }
        }
        c.fill(sideX,top,width,height-footer,0xff202f25);c.fill(sideX,top,sideX+1,height-footer,BORDER);
        c.enableScissor(sideX+2,top,width,height-footer);
        int x=sideX+7,w=sideW-12,y=top+5-scroll;boolean edit=yes(data,"edit");String notice=str(data,"notice");if(!notice.isEmpty()){String first=textRenderer.trimToWidth(notice,w);text(c,first,x,y,GOLD);y+=12;if(first.length()<notice.length()){text(c,fit(notice.substring(first.length()),w),x,y,GOLD);y+=12;}}
        JsonObject b=get("buildings",selected),q=get("queue",queued);
        if(b!=null){
            text(c,fit(str(b,"name")+" · Lv."+num(b,"level"),w),x,y,GOLD);y+=14;text(c,"三级预留 "+(2*num(b,"rx")+1)+"×"+(2*num(b,"rz")+1)+" 格",x,y,DIM);y+=12;text(c,fit(str(b,"effect"),w),x,y,INK);y+=14;if(b.has("nextEffect")){String next=str(b,"nextEffect");String line=textRenderer.trimToWidth("下一级："+next,w);text(c,line,x,y,GOLD);y+=12;if(line.length()<("下一级："+next).length()){text(c,fit(("下一级："+next).substring(line.length()),w),x,y,GOLD);y+=12;}}
            if(b.has("posts")){text(c,fit("岗位 "+str(b,"posts"),w),x,y,GOLD);y+=13;}
            if(b.has("policy")){text(c,fit(str(b,"policy"),w),x,y,DIM);y+=12;if(b.has("guardAction")){button(c,"切换卫兵政策",x,y,w,16,true,false,()->RealmClient.click(token,num(b,"guardAction")),mx,my,true);y+=19;}}
            if(b.has("zone")){text(c,fit("伐木区 "+str(b,"zone"),w),x,y,DIM);y+=12;if(b.has("wandAction")){button(c,"领取选区魔棒",x,y,w,16,true,false,()->RealmClient.click(token,num(b,"wandAction")),mx,my,true);y+=19;}}
            if(b.has("mineProgress")){text(c,"竖井开掘 "+num(b,"mineProgress")+"%",x,y,GOLD);y+=12;}
            String pending=str(b,"pending");if(!pending.isEmpty()){text(c,fit(pending,w),x,y,DIM);y+=13;}
            else if(num(b,"upgrade")>=0){text(c,"升级至 "+(num(b,"level")+1)+"级",x,y,GOLD);y+=13;y=cost(c,b.getAsJsonArray("cost"),x,y);button(c,"AI 升级",x,y,w,17,true,false,()->RealmClient.click(token,num(b,"upgrade")),mx,my,true);y+=19;if(b.has("manualUpgrade")){button(c,"自建升级 · 验收",x,y,w,17,true,false,()->RealmClient.click(token,num(b,"manualUpgrade")),mx,my,true);y+=20;}}
            else{text(c,num(b,"level")>=3?"已达最高等级":num(b,"level")>=num(data,"centerLevel")?"受聚落中心等级限制":"仅管理者可升级",x,y,DIM);y+=14;}
        }else if(q!=null){
            text(c,fit(str(q,"name"),w),x,y,GOLD);y+=14;text(c,fit(str(q,"status"),w),x,y,DIM);y+=12;
            text(c,"宣称 "+(2*num(q,"rx")+1)+"×"+(2*num(q,"rz")+1)+" · Y "+num(q,"y"),x,y,DIM);y+=12;
            if(yes(q,"manual")){
                text(c,"按以下要求自行建造",x,y,GOLD);y+=13;y=cost(c,q.getAsJsonArray("remaining"),x,y);
                if(q.has("confirm")){button(c,"确认完成 · 验收",x,y,w,18,true,false,()->RealmClient.click(token,num(q,"confirm")),mx,my,true);y+=21;}
            }else{
                int pct=100*num(q,"progress")/Math.max(1,num(q,"total"));c.fill(x,y,x+w,y+5,0xff111b16);c.fill(x,y,x+w*pct/100,y+5,0xff83ad78);y+=8;text(c,pct+"% · "+num(q,"progress")+"/"+num(q,"total"),x,y,GOLD);y+=13;text(c,"剩余施工用料",x,y,GOLD);y+=12;y=cost(c,q.getAsJsonArray("remaining"),x,y);
            }
            if(num(q,"cancel")>=0){button(c,"取消规划",x,y,w,17,true,false,()->RealmClient.click(token,num(q,"cancel")),mx,my,true);y+=22;}
        }
        else if(plot&&edit){
            text(c,"选址 "+sx+" / "+sz,x,y,GOLD);y+=13;List<JsonObject> types=list("types");int half=(w-3)/2;
            String[] groups={"民生","生产","农场","防御"};
            for(int i=0;i<4;i++){int n=i;button(c,groups[i],x+(i%2)*(half+3),y+(i/2)*17,half,15,true,typeGroup==i,()->{typeGroup=n;for(int j=0;j<types.size();j++)if(category(types.get(j))==n&&yes(types.get(j),"enabled")){type=j;break;}},mx,my,true);}y+=36;
            int count=0;for(int i=0;i<types.size();i++){if(category(types.get(i))!=typeGroup)continue;int n=i;button(c,str(types.get(i),"name"),x+(count%2)*(half+3),y+(count/2)*17,half,15,yes(types.get(i),"enabled"),i==type,()->{type=n;if(!yes(styleInfo(),"enabled"))style=0;},mx,my,true);count++;}y+=((count+1)/2)*17+4;
            JsonArray styles=types.get(type).getAsJsonArray("styles");for(int i=0;i<styles.size();i++){int n=i;if(!yes(styles.get(i).getAsJsonObject(),"enabled"))continue;button(c,str(styles.get(i).getAsJsonObject(),"name"),x,y,w,15,yes(styles.get(i).getAsJsonObject(),"enabled"),style==i,()->style=n,mx,my,true);y+=17;}
            button(c,"↻ 旋转 "+rotation*90+"°",x,y,half,17,true,false,()->rotation=(rotation+1)%4,mx,my,true);
            button(c,"适配图纸",x+half+3,y,half,17,true,false,()->{claimX=-1;claimZ=-1;},mx,my,true);y+=20;
            text(c,"三级预留 "+(rx()*2+1)+"×"+(rz()*2+1)+" · 拖动地图选区",x,y,validPlot()?GOLD:0xffe8756d);y+=13;
            y+=3;text(c,"基础用料（整地另计）",x,y,GOLD);y+=12;y=cost(c,styles.get(style).getAsJsonObject().getAsJsonArray("cost"),x,y);
            if(types.get(type).has("seed")){text(c,fit("播种后供种："+material(str(types.get(type),"seed")+" × 1"),w),x,y,DIM);y+=13;}
            button(c,"AI 建造 · 自动整地",x,y,w,17,validPlot(),false,()->RealmClient.build(token,sx,sz,type,style,rotation,rx(),rz(),false),mx,my,true);y+=19;
            button(c,"宣称区域 · 自行建造",x,y,w,17,validPlot(),false,()->RealmClient.build(token,sx,sz,type,style,rotation,rx(),rz(),true),mx,my,true);y+=19;button(c,"认定已建建筑 · 验收",x,y,w,17,validPlot(),false,()->RealmClient.build(token,sx,sz,type,style,rotation,rx(),rz(),10),mx,my,true);y+=22;
        }else{text(c,edit?"点击建筑查看升级":"聚落只读查看",x,y,GOLD);y+=14;text(c,edit?"点击空地或拖出宣称区域":yes(data,"local")?"需要村庄管理权限":"进入聚落才可管理",x,y,DIM);y+=14;}
        y+=6;c.fill(x,y,x+w,y+1,BORDER);y+=6;
        int cv=num(data,"centerLevel");text(c,"聚落中心 Lv."+cv,x,y,GOLD);y+=12;
        text(c,"建筑总等级 "+num(data,"buildingLevels")+" / "+(cv<2?5:12),x,y,DIM);y+=12;
        text(c,"人口 "+num(data,"pop")+" / "+(cv<2?3:6)+"  发展 "+num(data,"development")+" / "+(cv<2?55:70),x,y,DIM);y+=14;
        if(cv>=3){text(c,"中心已达最高级",x,y,DIM);y+=12;}
        text(c,"建造队列",x,y,GOLD);y+=13;
        for(JsonObject order:list("queue")){String id=str(order,"id");button(c,str(order,"name")+" "+num(order,"progress")+"/"+num(order,"total"),x,y,w,18,true,queued.equals(id),()->{queued=id;selected="";plot=false;scroll=0;},mx,my,true);y+=21;}
        if(list("queue").isEmpty()){text(c,"暂无施工订单",x,y,DIM);y+=13;}
        maxScroll=Math.max(0,y+scroll+5-(height-footer));c.disableScissor();scroll=Math.max(0,Math.min(scroll,maxScroll));
        c.fill(0,height-footer,width,height,0xff28372c);c.fill(0,height-footer,width,height-footer+1,BORDER);
        String[] names={"概况","村民","仓库","旗帜","接管"};int[] slots={1,2,3,4,5};boolean[] allowed={true,true,yes(data,"local"),yes(data,"flagEdit"),yes(data,"claim")};
        int bw=Math.min(65,(width-14)/5);for(int i=0;i<5;i++){int n=i;button(c,names[i],7+i*bw,height-19,bw-3,15,allowed[i],false,()->RealmClient.click(token,slots[n]),mx,my,false);}
    }
    @Override public boolean mouseClicked(double x,double y,int b){if(b!=0)return super.mouseClicked(x,y,b);for(Hit h:List.copyOf(hits))if(h.has(x,y)){h.run.run();return true;}
        if(x>=mapX&&x<mapX+mapSize&&y>=mapY&&y<mapY+mapSize){int a=xAt(x),z=zAt(y);selected="";queued="";plot=false;scroll=0;
            for(JsonObject s:list("buildings"))if(Math.abs(a-num(s,"x"))<=num(s,"rx")&&Math.abs(z-num(s,"z"))<=num(s,"rz")){selected=str(s,"id");return true;}
            for(JsonObject s:list("queue"))if(str(s,"target").isEmpty()&&Math.abs(a-num(s,"x"))<=num(s,"rx")&&Math.abs(z-num(s,"z"))<=num(s,"rz")){queued=str(s,"id");return true;}
            if(yes(data,"edit")){sx=a;sz=z;startX=a;startZ=z;claimX=-1;claimZ=-1;dragging=true;moved=false;plot=true;}return true;}return super.mouseClicked(x,y,b);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(dragging&&button==0){int wx=xAt(Math.max(mapX,Math.min(mapX+mapSize-1,x))),wz=zAt(Math.max(mapY,Math.min(mapY+mapSize-1,y)));
            moved|=wx!=startX||wz!=startZ;if(moved)selectArea(wx,wz);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(dragging&&button==0){dragging=false;return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double h,double v){if(x>=sideX){scroll=Math.max(0,Math.min(maxScroll,scroll-(int)Math.round(v*32)));return true;}return false;}
    @Override public void close(){RealmClient.close(token);super.close();}
}
