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
    private static final int N=3072, GOLD=0xffead39e, PAPER=0xffe8e0cb, DIM=0xffa1b2a5, LINE=0xff586657, PANEL=0xff1e2d27;
    private static final Identifier MAP=Identifier.of("britannia_atlas","dynamic/atlas");
    private static final String[] MODES={"地形","政治","经济","军事"};
    private static final String[] RANKS={"自动","王国","公国","伯爵领"};
    private static final int[] COLORS={0xb87c70,0x7195ac,0xbda56b,0x849271,0xa18cac,0xc0a095,0x649a8a,0xc1ac77,0x8f7c9e,0xa6a877,0x83a3ae,0xd29d7c};
    private static int[] base;
    private static byte[] mask;
    private static int landX1,landX2,landZ1,landZ2;
    private JsonObject data;
    private List<JsonObject> counties=List.of(),villages=List.of(),lakes=List.of();
    private Map<String,JsonObject> byId=Map.of();
    private String selected="",layerKey="";
    private int mode,rank,top=53,bottom=17,side,areaW,areaH,detailScroll,detailMax;
    private final boolean birth;private int birthWait;
    private double fit,scale,ox,oy,downX,downY;
    private boolean dragging,moved,texture;
    private int ticks;
    private final List<Control> controls=new ArrayList<>();
    private final List<int[]> labelRects=new ArrayList<>();
    private record Control(int x,int y,int w,int h,String text,boolean active,Runnable execute){
        boolean has(double mx,double my){return mx>=x&&my>=y&&mx<x+w&&my<y+h;}
    }
    AtlasScreen(JsonObject data,boolean birth){super(Text.literal(birth?"选择出生地":"不列颠战略地图"));this.birth=birth;if(birth){mode=1;rank=3;}setData(data);}
    boolean isBirth(){return birth;}
    @Override public void renderBackground(DrawContext c,int mx,int my,float delta){}
    @Override public boolean shouldCloseOnEsc(){return !birth;}
    @Override public void close(){if(!birth)super.close();}
    private static String str(JsonObject o,String key){try{return o.get(key).getAsString();}catch(Exception e){return "";}}
    private static int num(JsonObject o,String key){try{return o.get(key).getAsInt();}catch(Exception e){return 0;}}
    private static List<JsonObject> array(JsonObject o,String key){List<JsonObject> result=new ArrayList<>();if(o.has(key)&&o.get(key).isJsonArray())for(JsonElement e:o.getAsJsonArray(key))if(e.isJsonObject())result.add(e.getAsJsonObject());return List.copyOf(result);}
    private void setData(JsonObject state){
        data=state;counties=array(state,"counties");villages=array(state,"villages");lakes=array(state,"lakes");Map<String,JsonObject> map=new HashMap<>();for(JsonObject o:villages)map.put(str(o,"id"),o);for(JsonObject o:counties)map.put(str(o,"id"),o);byId=Map.copyOf(map);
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
        if(base==null||mask==null)try{base=load("terrain.png");int[] rgb=load("counties.png");mask=new byte[rgb.length];landX1=N;landZ1=N;landX2=0;landZ2=0;for(int i=0;i<rgb.length;i++){mask[i]=(byte)(((rgb[i]>>>16)&255)-1);if(mask[i]>=0){int x=i%N,z=i/N;landX1=Math.min(landX1,x);landX2=Math.max(landX2,x);landZ1=Math.min(landZ1,z);landZ2=Math.max(landZ2,z);}}}
        catch(IOException e){throw new IllegalStateException(e);}
        side=Math.min(220,Math.max(95,width*35/100));if(!birth&&width<280)side=0;areaW=Math.max(1,width-side);areaH=Math.max(1,height-top-bottom);
        reset();layerKey="";
    }
    private void reset(){fit=.94*Math.min(areaW/(double)Math.max(1,landX2-landX1+1),areaH/(double)Math.max(1,landZ2-landZ1+1));scale=fit;ox=areaW/2.0-(landX1+landX2)*scale/2;oy=top+areaH/2.0-(landZ1+landZ2)*scale/2;}
    private double zoomLevel(){return scale/fit;}
    private int effective(){return birth?3:rank!=0?rank:zoomLevel()<1.8?1:zoomLevel()<3.6?2:3;}
    private String group(JsonObject c,int r){return str(c,r==1?"kingdomPolitical":r==2?"duchyPolitical":"id");}
    private int sx(int x){return (int)Math.round(ox+(x-num(data,"x0"))*N/(double)Math.max(1,num(data,"span"))*scale);}
    private int sy(int z){return (int)Math.round(oy+(z-num(data,"z0"))*N/(double)Math.max(1,num(data,"span"))*scale);}
    private boolean inside(double x,double y){return x>=0&&x<areaW&&y>=top&&y<height-bottom;}
    private void zoom(double multiplier,double x,double y){double next=Math.max(fit*.7,Math.min(fit*12,scale*multiplier));ox=x-(x-ox)*next/scale;oy=y-(y-oy)*next/scale;scale=next;boundPan();}
    private void boundPan(){double size=N*scale;ox=Math.max(25-size,Math.min(areaW-25,ox));oy=Math.max(top+25-size,Math.min(height-bottom-25,oy));}
    private void here(){if(client!=null&&client.player!=null){scale=Math.max(scale,fit*4);ox=areaW/2.0-(client.player.getBlockX()-num(data,"x0"))*N/(double)Math.max(1,num(data,"span"))*scale;oy=top+areaH/2.0-(client.player.getBlockZ()-num(data,"z0"))*N/(double)Math.max(1,num(data,"span"))*scale;boundPan();}}
    private static int blend(int c,int tint,int pct){int r=((c>>16&255)*(100-pct)+(tint>>16&255)*pct)/100,g=((c>>8&255)*(100-pct)+(tint>>8&255)*pct)/100,b=((c&255)*(100-pct)+(tint&255)*pct)/100;return 0xff000000|r<<16|g<<8|b;}
    private void layer(){
        int count=counties.size();JsonObject chosen=byId.get(selected);String countyId=chosen==null?"":str(county(chosen),"id");int chosenIndex=-1;
        for(int i=0;i<count;i++)if(str(counties.get(i),"id").equals(countyId)){chosenIndex=i;break;}
        String key=mode+":"+effective()+":"+count+":"+chosenIndex;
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
                if(id==chosenIndex){
                    int right=x==N-1?-1:mask[p+1],down=y==N-1?-1:mask[p+N];
                    c=left!=id||right!=id||up!=id||down!=id?0xffffd27a:blend(c,0xdfba69,38);
                }
            }image.setColorArgb(x,y,c);
        }
        if(texture)client.getTextureManager().destroyTexture(MAP);
        NativeImageBackedTexture tex=new NativeImageBackedTexture(image);tex.setFilter(false,false);client.getTextureManager().registerTexture(MAP,tex);texture=true;layerKey=key;
    }
    @Override public void tick(){if(birthWait>0)birthWait--;if(++ticks%100==0)AtlasClient.refresh();}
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
        controls.clear();c.fill(0,0,width,top,PANEL);StatusBar.draw(c,textRenderer,width,0);c.fill(0,top-1,width,top,LINE);
        text(c,birth?"选择出生地":"不列颠战略地图",8,22,GOLD);
        int w=Math.min(46,Math.max(22,(width-112)/4));int x=Math.max(101,width-4*(w+3)-4);
        for(int i=0;i<4;i++){int n=i;button(c,mx,my,x+i*(w+3),20,w,16,MODES[i],mode==i,()->mode=n);}
        button(c,mx,my,8,35,22,15,"−",false,()->zoom(1/1.25,areaW/2.,top+areaH/2.));
        button(c,mx,my,33,35,22,15,"+",false,()->zoom(1.25,areaW/2.,top+areaH/2.));
        button(c,mx,my,58,35,33,15,"全境",false,this::reset);
        if(birth){
            if(width>=265)text(c,"点击伯爵领查看 · 确认后出生",101,39,DIM);
        }else{
            button(c,mx,my,94,35,34,15,"定位",false,this::here);
            if(width>=250)button(c,mx,my,131,35,60,15,"层级:"+RANKS[rank],false,()->rank=(rank+1)%4);
            if(width>=320)button(c,mx,my,width-104,35,49,15,"总览",false,RealmClient::hub);
            if(width>=245)button(c,mx,my,width-49,35,43,15,"关闭",false,this::close);
        }
    }
    private void button(DrawContext c,int mx,int my,int x,int y,int w,int h,String label,boolean active,Runnable run){
        Control a=new Control(x,y,w,h,label,active,run);controls.add(a);boolean hover=a.has(mx,my);c.fill(x,y,x+w,y+h,active||hover?0xff6b6848:0xff34443a);c.drawBorder(x,y,w,h,active||hover?GOLD:LINE);center(c,label,x+w/2,y+(h-9)/2,active?GOLD:PAPER);
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        layer();labelRects.clear();c.fill(0,0,width,height,0xff24465b);c.enableScissor(0,top,areaW,height-bottom);
        int size=Math.max(1,(int)Math.round(N*scale));c.drawTexture(RenderLayer::getGuiTextured,MAP,(int)Math.round(ox),(int)Math.round(oy),0,0,size,size,N,N,N,N);
        int grouping=effective();Map<String,int[]> groups=new LinkedHashMap<>();Map<String,String> names=new HashMap<>(),rulers=new HashMap<>();
        for(JsonObject co:counties){String id=group(co,grouping);int[] a=groups.computeIfAbsent(id,k->new int[3]);a[0]+=num(co,"x");a[1]+=num(co,"z");a[2]++;names.put(id,str(co,grouping==1?"kingdomPoliticalName":grouping==2?"duchyPoliticalName":"name"));rulers.put(id,str(co,grouping==1?"kingdomPoliticalOwner":grouping==2?"duchyPoliticalOwner":"owner"));}
        for(var en:groups.entrySet()){int[] a=en.getValue();label(c,names.get(en.getKey()).replace("伯爵领",""),sx(a[0]/a[2]),sy(a[1]/a[2])-8,GOLD);if(mode==1&&grouping<3)label(c,rulers.get(en.getKey()),sx(a[0]/a[2]),sy(a[1]/a[2])+4,PAPER);}
        if(grouping==3&&zoomLevel()>=2.4)for(JsonObject co:counties){
            int fx=sx(num(co,"x")),fy=sy(num(co,"z"));if(inside(fx,fy))HeraldryRenderer.draw(c,str(co,"flag"),fx-8,fy-6,16,10);
        }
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
        if(hovered!=null&&!birth)tooltip(c,mx,my,hovered);
    }
    private JsonObject county(JsonObject v){return v.has("county")?byId.get(str(v,"county")):v;}
    private List<String> lines(JsonObject s){
        JsonObject co=county(s);if(co==null)return List.of(str(s,"name"));
        List<String> a=new ArrayList<>();a.add(str(s,"name"));a.add("法理："+str(co,"kingdomName")+" · "+str(co,"duchyName"));a.add("领主 / 村长： "+str(s,"owner"));if(!birth&&effective()<3){a.add("国王："+str(co,"kingdomOwner"));if(effective()==2&&!str(co,"duchy").equals(str(co,"kingdom")))a.add("公爵："+str(co,"duchyOwner"));}a.add("人口 "+num(s,"pop")+"   粮食 "+num(s,"food"));
        if(s.has("county")){a.add("住房 "+num(s,"housing")+" · "+str(s,"evaluation"));}
        else{a.add("金库 "+str(s,"gold")+"  ·  卫兵 "+num(s,"guards"));a.add("经济 "+num(s,"score"));}
        return a;
    }
    private void details(DrawContext c,JsonObject s){
        c.fill(areaW,top,width,height-bottom,PANEL);c.fill(areaW,top,areaW+1,height-bottom,LINE);
        int x=areaW+8,y=top+8;int contentEnd=height-bottom-(birth?26:0);
        c.enableScissor(areaW+2,top,width,contentEnd);
        y-=detailScroll;
        if(s==null){
            text(c,birth?"选择你的出身":"不列颠群岛",x,y,GOLD);y+=20;
            text(c,counties.size()+" 伯爵领",x,y,PAPER);y+=12;text(c,villages.size()+" 聚落",x,y,PAPER);y+=20;
            text(c,truncate("点击地图中的领地",side-16),x,y,DIM);y+=12;text(c,truncate(birth?"查看详情后确认出生":"查看详细信息",side-16),x,y,DIM);y+=14;
            if(birth){text(c,truncate("你将以冒险者身份开始",side-16),x,y,DIM);y+=13;}
            else {text(c,truncate("图层 / "+MODES[mode],side-16),x,y,GOLD);y+=15;}
        }else{
            String name=str(s,"name");text(c,truncate(name,side-16),x,y,GOLD);y+=16;
            int fw=Math.min(54,side-20),fh=fw*2/3;HeraldryRenderer.draw(c,str(s,"flag"),x+1,y+1,fw,fh);y+=fh+8;
            List<String> details=lines(s);
            for(int i=1;i<details.size();i++){String line=details.get(i);for(var wrapped:textRenderer.wrapLines(Text.literal(line),Math.max(32,side-16))){c.drawText(textRenderer,wrapped,x,y,i==1?GOLD:PAPER,false);y+=11;}y+=3;}
            text(c,"坐标 "+num(s,"x")+", "+num(s,"z"),x,y,DIM);y+=17;
            JsonObject co=county(s);
            if(co!=null){text(c,"当地聚落",x,y,GOLD);y+=14;
                for(JsonObject v:villages)if(str(v,"county").equals(str(co,"id"))){text(c,truncate("· "+str(v,"name")+" "+num(v,"pop")+"人",side-16),x,y,PAPER);y+=12;}
            }
        }
        detailMax=Math.max(0,y+detailScroll-contentEnd+6);detailScroll=Math.max(0,Math.min(detailMax,detailScroll));
        c.disableScissor();
        if(birth){
            c.fill(areaW+1,contentEnd,width,height-bottom,PANEL);c.fill(areaW+1,contentEnd,width,contentEnd+1,LINE);
            boolean valid=s!=null&&byId.get(selected)!=null&&!str(s,"id").isBlank();
            button(c,-1,-1,areaW+6,contentEnd+4,side-12,18,birthWait>0?"正在出生…":valid?"确认出生地":"请先选择",valid&&birthWait==0,()->{
                if(valid&&birthWait==0){JsonObject co=county(s);if(co!=null){birthWait=80;RealmClient.birth(str(co,"id"));}}
            });
        }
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
        if(best!=null)return birth?county(best):best;int px=(int)Math.floor((x-ox)/scale),py=(int)Math.floor((y-oy)/scale);
        if(px<0||py<0||px>=N||py>=N)return null;int id=mask[py*N+px];return id>=0&&id<counties.size()?counties.get(id):null;
    }
    @Override public boolean mouseClicked(double x,double y,int button){if(button==0){for(Control a:controls)if(a.has(x,y)){a.execute.run();return true;}if(inside(x,y)){dragging=true;moved=false;downX=x;downY=y;return true;}}return super.mouseClicked(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(dragging&&button==0){ox+=dx;oy+=dy;boundPan();if(Math.hypot(x-downX,y-downY)>3)moved=true;return true;}return super.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int button){if(dragging&&button==0){dragging=false;if(!moved){JsonObject s=pick(x,y);selected=s==null?"":str(s,"id");detailScroll=0;}return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){if(inside(x,y)){zoom(Math.pow(1.2,vertical),x,y);return true;}if(side>0&&x>=areaW&&y>=top&&y<height-bottom){detailScroll=Math.max(0,Math.min(detailMax,detailScroll-(int)Math.round(vertical*30)));return true;}return super.mouseScrolled(x,y,horizontal,vertical);}
}
