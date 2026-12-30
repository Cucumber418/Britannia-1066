package io.britannia1066.client;

import com.google.gson.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.function.Supplier;

/** Original full-screen medieval cartographic UI. All interaction is read-only. */
final class AtlasScreen extends Screen {
    private static final int N=1536, GOLD=0xffead39e, PAPER=0xffe8e0cb, DIM=0xffa1b2a5, LINE=0xff586657, PANEL=0xff1e2d27;
    private static final Identifier MAP=Identifier.of("britannia_atlas","dynamic/atlas");
    private static final String[] MODES={"地形","政治","经济","军事"};
    private static final String[] RANKS={"自动","王国","公国","伯爵领"};
    private static final int[] COLORS={0xb87c70,0x7195ac,0xbda56b,0x849271,0xa18cac,0xc0a095,0x649a8a,0xc1ac77,0x8f7c9e,0xa6a877,0x83a3ae,0xd29d7c};
    private static int[] base,mask;
    private JsonObject data;
    private List<JsonObject> counties=List.of(),villages=List.of(),lakes=List.of();
    private Map<String,JsonObject> byId=Map.of();
    private String selected="",layerKey="";
    private int mode,rank,top=45,bottom=22,side,areaW,areaH;
    private double fit,scale,ox,oy,downX,downY;
    private boolean dragging,moved,texture;
    private int ticks;
    private final List<Control> controls=new ArrayList<>();
    private final List<int[]> labelRects=new ArrayList<>();
    private record Control(int x,int y,int w,int h,String text,boolean active,Runnable execute){
        boolean has(double mx,double my){return mx>=x&&my>=y&&mx<x+w&&my<y+h;}
    }
    AtlasScreen(JsonObject data){super(Text.literal("不列颠战略地图"));setData(data);}
    private static String str(JsonObject o,String key){try{return o.get(key).getAsString();}catch(Exception e){return "";}}
    private static int num(JsonObject o,String key){try{return o.get(key).getAsInt();}catch(Exception e){return 0;}}
    private static List<JsonObject> array(JsonObject o,String key){List<JsonObject> result=new ArrayList<>();if(o.has(key)&&o.get(key).isJsonArray())for(JsonElement e:o.getAsJsonArray(key))if(e.isJsonObject())result.add(e.getAsJsonObject());return List.copyOf(result);}
    private void setData(JsonObject state){
        data=state;counties=array(state,"counties");villages=array(state,"villages");lakes=array(state,"lakes");Map<String,JsonObject> map=new HashMap<>();for(JsonObject o:counties)map.put(str(o,"id"),o);for(JsonObject o:villages)map.put(str(o,"id"),o);byId=Map.copyOf(map);
    }
    void update(JsonObject state){setData(state);}
    private static int[] load(String file)throws IOException{
        try(InputStream in=AtlasScreen.class.getResourceAsStream("/assets/britannia_atlas/map/"+file)){
            if(in==null)throw new IOException("Missing atlas resource "+file);
            BufferedImage img=ImageIO.read(in);if(img==null||img.getWidth()!=N||img.getHeight()!=N)throw new IOException("Atlas dimensions");
            return img.getRGB(0,0,N,N,null,0,N);
        }
    }
    @Override protected void init(){
        if(base==null||mask==null)try{base=load("terrain.png");int[] rgb=load("counties.png");mask=new int[rgb.length];for(int i=0;i<rgb.length;i++)mask[i]=((rgb[i]>>>16)&255)-1;}
        catch(IOException e){throw new IllegalStateException(e);}
        side=width>=420?Math.min(190,width/3):0;areaW=Math.max(1,width-side);areaH=Math.max(1,height-top-bottom);
        reset();layerKey="";
    }
    private void reset(){fit=Math.min(areaW,areaH)/(double)N;scale=fit;ox=(areaW-N*scale)/2;oy=top+(areaH-N*scale)/2;}
    private double zoomLevel(){return scale/fit;}
    private int effective(){return rank!=0?rank:zoomLevel()<1.8?1:zoomLevel()<3.6?2:3;}
    private String group(JsonObject c,int r){return str(c,r==1?"kingdom":r==2?"duchy":"id");}
    private int sx(int x){return (int)Math.round(ox+(x-num(data,"x0"))*N/(double)Math.max(1,num(data,"span"))*scale);}
    private int sy(int z){return (int)Math.round(oy+(z-num(data,"z0"))*N/(double)Math.max(1,num(data,"span"))*scale);}
    private boolean inside(double x,double y){return x>=0&&x<areaW&&y>=top&&y<height-bottom;}
    private void zoom(double multiplier,double x,double y){double next=Math.max(fit*.7,Math.min(fit*12,scale*multiplier));ox=x-(x-ox)*next/scale;oy=y-(y-oy)*next/scale;scale=next;boundPan();}
    private void boundPan(){double size=N*scale;ox=Math.max(25-size,Math.min(areaW-25,ox));oy=Math.max(top+25-size,Math.min(height-bottom-25,oy));}
    private void here(){if(client!=null&&client.player!=null){scale=Math.max(scale,fit*4);ox=areaW/2.0-(client.player.getBlockX()-num(data,"x0"))*N/(double)Math.max(1,num(data,"span"))*scale;oy=top+areaH/2.0-(client.player.getBlockZ()-num(data,"z0"))*N/(double)Math.max(1,num(data,"span"))*scale;boundPan();}}
    private static int blend(int c,int tint,int pct){int r=((c>>16&255)*(100-pct)+(tint>>16&255)*pct)/100,g=((c>>8&255)*(100-pct)+(tint>>8&255)*pct)/100,b=((c&255)*(100-pct)+(tint&255)*pct)/100;return 0xff000000|r<<16|g<<8|b;}
    private void layer(){
        int count=counties.size();String key=mode+":"+effective()+":"+count;
        if(mode>=2)for(JsonObject c:counties)key+=","+num(c,mode==2?"score":"guards");
        if(texture&&key.equals(layerKey))return;
        String[] groups=new String[count];int[] tints=new int[count];int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
        for(JsonObject c:counties){int v=num(c,"score");min=Math.min(min,v);max=Math.max(max,v);}
        for(int i=0;i<count;i++){
            JsonObject c=counties.get(i);groups[i]=group(c,mode==1?effective():3);
            double ratio=(num(c,"score")-min)/(double)Math.max(1,max-min);
            tints[i]=switch(mode){
                case 1->COLORS[Math.floorMod(groups[i].hashCode(),COLORS.length)];
                case 2->((int)(157-105*ratio)<<16)|((int)(105+64*ratio)<<8)|72;
                case 3->{int n=Math.min(5,num(c,"guards"));yield (150+15*n)<<16|(158-17*n)<<8|144-15*n;}
                default->0;
            };
        }
        NativeImage image=new NativeImage(N,N,false);
        for(int y=0;y<N;y++)for(int x=0;x<N;x++){
            int p=y*N+x,id=mask[p],c=base[p];
            if(id>=0&&id<count){
                if(mode!=0)c=blend(c,tints[id],65);
                int left=x==0?id:mask[p-1],up=y==0?id:mask[p-N];
                if((left>=0&&left<count&&!groups[id].equals(groups[left]))||(up>=0&&up<count&&!groups[id].equals(groups[up])))c=blend(c,0x162421,mode==0?40:62);
            }image.setColorArgb(x,y,c);
        }
        if(texture)client.getTextureManager().destroyTexture(MAP);
        NativeImageBackedTexture tex=new NativeImageBackedTexture(image);client.getTextureManager().registerTexture(MAP,tex);texture=true;layerKey=key;
    }
    @Override public void tick(){if(++ticks%100==0)AtlasClient.refresh();}
    @Override public boolean shouldPause(){return false;}
    @Override public void removed(){if(texture&&client!=null){client.getTextureManager().destroyTexture(MAP);texture=false;}super.removed();}
    private void text(DrawContext c,String text,int x,int y,int color){c.drawTextWithShadow(textRenderer,text,x,y,color);}
    private void center(DrawContext c,String text,int x,int y,int color){c.drawCenteredTextWithShadow(textRenderer,text,x,y,color);}
    private void label(DrawContext c,String name,int x,int y,int color){
        int tw=textRenderer.getWidth(name),l=x-tw/2-2,r=x+tw/2+2;
        if(!inside(l,y)||!inside(r,y+10))return;
        for(int[] a:labelRects)if(l<a[2]&&r>a[0]&&y<a[3]&&y+11>a[1])return;
        labelRects.add(new int[]{l,y,r,y+11});c.fill(l,y-1,r,y+10,0x9b202c26);center(c,name,x,y,color);
    }
    private void controls(DrawContext c,int mx,int my){
        controls.clear();c.fill(0,0,width,top,PANEL);c.fill(0,top-1,width,top,LINE);
        text(c,"BRITANNIA 1066",8,5,GOLD);text(c,"战略地图",8,18,DIM);
        int w=Math.min(47,Math.max(27,(width-118)/4));int x=Math.max(106,width-4*(w+3)-5);
        for(int i=0;i<4;i++){int n=i;button(c,mx,my,x+i*(w+3),4,w,19,MODES[i],mode==i,()->mode=n);}
        button(c,mx,my,8,26,22,16,"−",false,()->zoom(1/1.25,areaW/2.,top+areaH/2.));
        button(c,mx,my,33,26,22,16,"+",false,()->zoom(1.25,areaW/2.,top+areaH/2.));
        button(c,mx,my,58,26,33,16,"全境",false,this::reset);
        button(c,mx,my,94,26,34,16,"定位",false,this::here);
        button(c,mx,my,131,26,60,16,"层级:"+RANKS[rank],false,()->rank=(rank+1)%4);
        if(width>=320)button(c,mx,my,width-104,26,49,16,"总览",false,RealmClient::hub);
        if(width>=245)button(c,mx,my,width-49,26,43,16,"关闭",false,this::close);
    }
    private void button(DrawContext c,int mx,int my,int x,int y,int w,int h,String label,boolean active,Runnable run){
        Control a=new Control(x,y,w,h,label,active,run);controls.add(a);boolean hover=a.has(mx,my);c.fill(x,y,x+w,y+h,active||hover?0xff6b6848:0xff34443a);c.drawBorder(x,y,w,h,active||hover?GOLD:LINE);center(c,label,x+w/2,y+(h-9)/2,active?GOLD:PAPER);
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        layer();labelRects.clear();c.fill(0,0,width,height,0xff24465b);c.enableScissor(0,top,areaW,height-bottom);
        int size=Math.max(1,(int)Math.round(N*scale));c.drawTexture(RenderLayer::getGuiTextured,MAP,(int)Math.round(ox),(int)Math.round(oy),0,0,size,size,N,N,N,N);
        int grouping=effective();Map<String,int[]> groups=new LinkedHashMap<>();Map<String,String> names=new HashMap<>();
        for(JsonObject co:counties){String id=group(co,grouping);int[] a=groups.computeIfAbsent(id,k->new int[3]);a[0]+=num(co,"x");a[1]+=num(co,"z");a[2]++;names.put(id,str(co,grouping==1?"kingdomName":grouping==2?"duchyName":"name"));}
        for(var en:groups.entrySet()){int[] a=en.getValue();label(c,names.get(en.getKey()).replace("伯爵领",""),sx(a[0]/a[2]),sy(a[1]/a[2])-8,GOLD);}
        for(JsonObject v:villages){
            boolean primary=v.has("primary")&&v.get("primary").getAsBoolean();if(!primary&&zoomLevel()<2.6)continue;
            int x=sx(num(v,"x")),y=sy(num(v,"z"));if(!inside(x,y))continue;
            int radius=primary?3:2;c.fill(x-radius-1,y-radius-1,x+radius+1,y+radius+1,0xff243127);c.fill(x-radius,y-radius,x+radius,y+radius,primary?GOLD:PAPER);
            if(zoomLevel()>=5&&!primary)label(c,str(v,"name"),x,y+5,PAPER);
        }
        if(zoomLevel()>=3)for(JsonObject lake:lakes)label(c,str(lake,"name"),sx(num(lake,"x")),sy(num(lake,"z")),0xffc5e3ef);
        if(client!=null&&client.player!=null){int x=sx(client.player.getBlockX()),y=sy(client.player.getBlockZ());if(inside(x,y)){c.fill(x-4,y-4,x+5,y+5,0xff0e1715);c.fill(x-2,y-2,x+3,y+3,0xffffffff);}}
        JsonObject sel=byId.get(selected);if(sel!=null){int x=sx(num(sel,"x")),y=sy(num(sel,"z"));c.drawBorder(x-6,y-6,13,13,GOLD);}
        // Compass and local scale remain pinned to the viewport.
        int nx=areaW-18,ny=top+17;c.fill(nx-12,ny-12,nx+12,ny+18,0xb91e302c);c.drawBorder(nx-12,ny-12,24,30,LINE);
        center(c,"N",nx,ny-9,GOLD);c.fill(nx-1,ny+1,nx+1,ny+13,GOLD);c.fill(nx-3,ny+5,nx+3,ny+7,GOLD);
        int blocks=zoomLevel()<2?1000:zoomLevel()<5?500:200;
        int sw=(int)Math.round(blocks*N*scale/Math.max(1,num(data,"span")));
        if(sw>5&&sw<areaW/2){int sy=height-bottom-11;c.fill(10,sy-14,22+sw,sy+4,0xc1203029);c.fill(15,sy,15+sw,sy+2,PAPER);c.fill(15,sy-2,16,sy+3,PAPER);c.fill(14+sw,sy-2,15+sw,sy+3,PAPER);text(c,blocks+" 格",15,sy-12,PAPER);}
        c.disableScissor();controls(c,mx,my);
        c.fill(0,height-bottom,width,height,PANEL);c.fill(0,height-bottom,width,height-bottom+1,LINE);
        String foot="滚轮缩放 · 拖动 · "+Math.round(zoomLevel()*100)+"%";
        if(inside(mx,my)){int x=(int)Math.round(num(data,"x0")+(mx-ox)*num(data,"span")/(N*scale)),z=(int)Math.round(num(data,"z0")+(my-oy)*num(data,"span")/(N*scale));foot+="  X "+x+" Z "+z;}
        text(c,foot,8,height-bottom+7,DIM);
        if(side>0)details(c,sel);
        JsonObject hovered=inside(mx,my)&&!dragging?pick(mx,my):null;
        if(hovered!=null)tooltip(c,mx,my,hovered);
    }
    private JsonObject county(JsonObject v){return v.has("county")?byId.get(str(v,"county")):v;}
    private List<String> lines(JsonObject s){
        JsonObject co=county(s);if(co==null)return List.of(str(s,"name"));
        List<String> a=new ArrayList<>();a.add(str(s,"name"));a.add(str(co,"kingdomName")+" · "+str(co,"duchyName"));a.add("领主 / 村长： "+str(s,"owner"));a.add("人口 "+num(s,"pop")+"   粮食 "+num(s,"food"));
        if(s.has("county")){a.add("住房 "+num(s,"housing")+" · "+str(s,"evaluation"));}
        else{a.add("金库 "+str(s,"gold")+"  ·  卫兵 "+num(s,"guards"));a.add("经济 "+num(s,"score"));}
        return a;
    }
    private void details(DrawContext c,JsonObject s){
        c.fill(areaW,top,width,height-bottom,PANEL);c.fill(areaW,top,areaW+1,height-bottom,LINE);
        int x=areaW+8,y=top+10;
        if(s==null){text(c,"不列颠群岛",x,y,GOLD);text(c,counties.size()+" 伯爵领 · "+villages.size()+" 聚落",x,y+18,PAPER);text(c,"悬停或点击地图查看详情",x,y+35,DIM);text(c,"真实高程 · 游戏化领地",x,y+49,DIM);
            int yy=y+74;text(c,"图例 / "+MODES[mode],x,yy,GOLD);yy+=15;
            String[] labels=switch(mode){case 1->new String[]{"色块：行政区域","边线：领地边界"};case 2->new String[]{"绿色：较富裕","褐色：较贫困"};case 3->new String[]{"红色：卫兵较多","灰色：卫兵较少"};default->new String[]{"浅色：较高地势","深绿：低地与森林"};};
            int[] colors=switch(mode){case 1->new int[]{0xffbda56b,0xff536657};case 2->new int[]{0xff399a48,0xff9d6948};case 3->new int[]{0xffdf493e,0xff969e90};default->new int[]{0xffc5b693,0xff41664b};};
            for(int i=0;i<labels.length;i++){c.fill(x,yy+1,x+9,yy+10,colors[i]);text(c,labels[i],x+14,yy,PAPER);yy+=14;}
            return;}
        for(String line:lines(s)){text(c,truncate(line,side-16),x,y,y==top+10?GOLD:PAPER);y+=13;}
        text(c,"坐标 "+num(s,"x")+", "+num(s,"z"),x,y,DIM);y+=19;
        JsonObject co=county(s);if(co==null)return;text(c,"当地聚落",x,y,GOLD);y+=14;
        for(JsonObject v:villages)if(str(v,"county").equals(str(co,"id"))&&y<height-bottom-12){text(c,truncate("· "+str(v,"name")+" "+num(v,"pop")+" 人",side-16),x,y,PAPER);y+=12;}
    }
    private String truncate(String s,int max){return textRenderer.getWidth(s)<=max?s:textRenderer.trimToWidth(s,Math.max(1,max-9))+"…";}
    private void tooltip(DrawContext c,int mx,int my,JsonObject s){
        List<String> ls=lines(s);int w=Math.min(width-8,ls.stream().mapToInt(textRenderer::getWidth).max().orElse(100)+16),h=ls.size()*12+10;
        int x=Math.max(4,Math.min(width-w-4,mx+12)),y=Math.max(top,Math.min(height-h-4,my+10));
        c.fill(x,y,x+w,y+h,0xf51c2b25);c.drawBorder(x,y,w,h,GOLD);int i=0;for(String line:ls){text(c,truncate(line,w-12),x+6,y+5+i*12,i==0?GOLD:PAPER);i++;}
    }
    private JsonObject pick(double x,double y){
        double nearest=49;JsonObject best=null;
        for(JsonObject v:villages){if(!v.get("primary").getAsBoolean()&&zoomLevel()<2.6)continue;double dx=sx(num(v,"x"))-x,dy=sy(num(v,"z"))-y,d=dx*dx+dy*dy;if(d<nearest){nearest=d;best=v;}}
        if(best!=null)return best;int px=(int)Math.floor((x-ox)/scale),py=(int)Math.floor((y-oy)/scale);
        if(px<0||py<0||px>=N||py>=N)return null;int id=mask[py*N+px];return id>=0&&id<counties.size()?counties.get(id):null;
    }
    @Override public boolean mouseClicked(double x,double y,int button){if(button==0){for(Control a:controls)if(a.has(x,y)){a.execute.run();return true;}if(inside(x,y)){dragging=true;moved=false;downX=x;downY=y;return true;}}return super.mouseClicked(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(dragging&&button==0){ox+=dx;oy+=dy;boundPan();if(Math.hypot(x-downX,y-downY)>3)moved=true;return true;}return super.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int button){if(dragging&&button==0){dragging=false;if(!moved){JsonObject s=pick(x,y);selected=s==null?"":str(s,"id");}return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){if(inside(x,y)){zoom(Math.pow(1.2,vertical),x,y);return true;}return super.mouseScrolled(x,y,horizontal,vertical);}
}
