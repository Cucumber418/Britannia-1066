package io.britannia1066.client;

import com.google.gson.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.*;
import net.minecraft.util.Identifier;
import java.util.*;
import java.util.regex.*;

/** Structured, scrollable dark-medieval panels. Server sends immutable action IDs, never raw commands. */
final class RealmScreen extends Screen {
    private static final int BG=0xff141c1a,FRAME=0xff333d31,GOLD=0xffd9b678,GOLD_BRIGHT=0xfff4dca1,INK=0xffeee5cd,DIM=0xffaab6a6,CARD=0xff24302a,ACCENT=0xff53755b,EDGE=0xff625940;
    private static final Pattern BAR=Pattern.compile("(体力|本职适性|职业适性|综合评分)\\s*(\\d+)/100");
    private record Card(int slot,String name,String material,String section,boolean action,String flag,List<String> lore){}
    private record Placed(Card card,int x,int y,int w,int h,List<OrderedText> name,List<OrderedText> lines){}
    private record Heading(String text,int y){}
    private record Nav(String text,int x,int y,int w,int h,int target){boolean contains(double px,double py){return px>=x&&px<x+w&&py>=y&&py<y+h;}}
    private JsonObject data;
    private List<Card> cards;
    private final List<Placed> placed=new ArrayList<>();
    private final List<Heading> headings=new ArrayList<>();
    private final List<Nav> nav=new ArrayList<>();
    private int top=47,bottom=6,left,contentW,total,cols,ticks,sinceClick,scroll;
    private TextFieldWidget nameField;
    RealmScreen(JsonObject data){super(Text.literal(RealmClient.str(data,"title")));update(data);}
    boolean same(JsonObject next){return RealmClient.str(data,"kind").equals(RealmClient.str(next,"kind"))&&RealmClient.str(data,"context").equals(RealmClient.str(next,"context"));}
    void update(JsonObject next){
        data=next;List<Card> result=new ArrayList<>();
        if(next.has("cards"))for(JsonElement element:next.getAsJsonArray("cards")){JsonObject o=element.getAsJsonObject();List<String> lore=new ArrayList<>();for(JsonElement e:o.getAsJsonArray("lore"))lore.add(e.getAsString());
            result.add(new Card(RealmClient.num(o,"slot"),RealmClient.str(o,"name"),RealmClient.str(o,"material"),RealmClient.str(o,"section"),o.get("action").getAsBoolean(),RealmClient.str(o,"flag"),List.copyOf(lore)));
        }cards=List.copyOf(result);if(textRenderer!=null&&width>0)layout();
    }
    private String kind(){return RealmClient.str(data,"kind");}
    private int token(){return RealmClient.num(data,"token");}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext g,int mx,int my,float delta){}
    @Override protected void init(){
        nameField=null;layout();
        if(kind().equals("FOUND")){int fieldW=Math.min(180,width-30);nameField=new TextFieldWidget(textRenderer,(width-fieldW)/2,height-26,fieldW,18,Text.literal("村庄名称"));nameField.setMaxLength(20);nameField.setPlaceholder(Text.literal("输入村庄名称"));addDrawableChild(nameField);setInitialFocus(nameField);}
    }
    private List<OrderedText> wrap(String text,int w){return textRenderer.wrapLines(Text.literal(text),Math.max(12,w));}
    private String localize(String s){
        // Construction bill of materials uses actual Minecraft item names.
        int k=s.indexOf(" × ");if(k>0&&s.substring(0,k).matches("[A-Z0-9_]+")){
            try{var item=Registries.ITEM.get(Identifier.ofVanilla(s.substring(0,k).toLowerCase(Locale.ROOT)));return new ItemStack(item).getName().getString()+s.substring(k);}catch(Exception ignored){}
        }return s;
    }
    private void layout(){
        placed.clear();headings.clear();nav.clear();bottom=kind().equals("FOUND")?34:6;
        left=8;contentW=Math.max(100,width-left-12);cols=kind().equals("HELP")?Math.max(1,contentW/190):kind().equals("PEOPLE")?Math.max(1,Math.min(5,contentW/83)):kind().equals("STYLE")?Math.max(1,Math.min(3,contentW/105)):Math.max(1,Math.min(6,contentW/100));
        int cw=(contentW-(cols-1)*4)/cols;int y=4;
        Map<String,List<Card>> groups=new LinkedHashMap<>();for(Card card:cards)groups.computeIfAbsent(card.section,k->new ArrayList<>()).add(card);
        for(var e:groups.entrySet()){
            headings.add(new Heading(e.getKey(),y));y+=13;
            List<Card> group=e.getValue();
            for(int i=0;i<group.size();i+=cols){
                List<Placed> row=new ArrayList<>();int rowH=0;
                for(int j=0;j<cols&&i+j<group.size();j++){
                    Card card=group.get(i+j);List<OrderedText> title=wrap(card.name,cw-23),lines=new ArrayList<>();
                    if(kind().equals("PEOPLE")){
                        title=List.of(Text.literal(truncate(card.name,cw-23)).asOrderedText());
                        for(String lore:card.lore.stream().limit(2).toList())lines.add(Text.literal(truncate(lore,cw-8)).asOrderedText());
                    }else for(String lore:card.lore)lines.addAll(wrap(localize(lore),cw-8));
                    int h=Math.max(23,Math.max(19,title.size()*10+5)+lines.size()*10+(bar(card)!=null?6:0)+4);
                    row.add(new Placed(card,left+j*(cw+4),y,cw,h,title,lines));rowH=Math.max(rowH,h);
                }
                for(Placed p:row)placed.add(new Placed(p.card,p.x,p.y,p.w,rowH,p.name,p.lines));y+=rowH+4;
            }y+=4;
        }
        total=y;scroll=Math.max(0,Math.min(scroll,maxScroll()));
    }
    private int maxScroll(){return Math.max(0,total-(height-top-bottom));}
    private static int[] bar(Card c){
        for(String line:c.lore){Matcher m=BAR.matcher(line);if(m.find())return new int[]{Math.max(0,Math.min(100,Integer.parseInt(m.group(2)))),m.group(1).equals("体力")?0:1};}
        return null;
    }
    private void label(DrawContext g,String text,int x,int y,int color){g.drawText(textRenderer,text,x,y,color,false);}
    private String truncate(String s,int max){return textRenderer.getWidth(s)<=max?s:textRenderer.trimToWidth(s,Math.max(1,max-8))+"…";}
    private void rect(DrawContext g,int x,int y,int w,int h,int fill,int border){g.fill(x,y,x+w,y+h,fill);g.drawBorder(x,y,w,h,border);}
    private void icon(DrawContext g,Card card,int x,int y){
        rect(g,x,y,18,18,0xff17241d,0xff71634b);
        if(!card.flag().isEmpty()){HeraldryRenderer.draw(g,card.flag(),x+1,y+4,16,10);return;}
        try{ItemStack icon=new ItemStack(Registries.ITEM.get(Identifier.ofVanilla(card.material.toLowerCase(Locale.ROOT))));g.drawItem(icon,x+1,y+1);}catch(RuntimeException ignored){}
    }
    private void card(DrawContext g,Placed p,int mx,int my){
        int y=top+p.y-scroll;if(y+p.h<=top||y>=height-bottom)return;Card c=p.card;
        boolean hover=c.action&&mx>=p.x&&mx<p.x+p.w&&my>=y&&my<y+p.h&&my>=top&&my<height-bottom;
        rect(g,p.x,y,p.w,p.h,hover?0xff354439:CARD,hover?GOLD_BRIGHT:EDGE);
        g.fill(p.x+1,y+1,p.x+p.w-1,y+3,c.action?0xff9b8050:0xff546953);
        if(y+2>=top&&y+20<=height-bottom)icon(g,c,p.x+2,y+2);int yy=y+4;
        for(OrderedText t:p.name){g.drawText(textRenderer,t,p.x+22,yy,c.action?GOLD_BRIGHT:INK,false);yy+=10;}
        yy=Math.max(y+20,yy+2);
        for(OrderedText line:p.lines){g.drawText(textRenderer,line,p.x+4,yy,DIM,false);yy+=10;}
        int[] b=bar(c);if(b!=null){int x=p.x+4,w=p.w-8;g.fill(x,yy+1,x+w,yy+4,0xff101c17);g.fill(x,yy+1,x+w*b[0]/100,yy+4,b[0]<25?0xffbd6659:b[1]==0?0xff76ad79:0xffd3ad66);yy+=10;}

    }
    private int controlWidth(){return Math.min(62,Math.max(38,(width-16)/3));}
    private int controlX(int i){return width-6-(3-i)*(controlWidth()+3);}
    private int controlY(){return top-19;}
    private void header(DrawContext g,int mx,int my){
        g.fill(0,0,width,top,0xff222a22);g.fill(0,top-2,width,top,0xff8a704a);
        StatusBar.draw(g,textRenderer,width,0);
        String title=RealmClient.str(data,"title"),flag=RealmClient.str(data,"flag");int tx=10;
        if(!flag.isBlank()){HeraldryRenderer.draw(g,flag,10,22,22,14);tx=39;}
        label(g,truncate(title,Math.max(25,controlX(0)-tx-5)),tx,26,GOLD_BRIGHT);
        String[] names={"总览","刷新","关闭"};
        for(int i=0;i<3;i++){int x=controlX(i),y=controlY(),w=controlWidth();boolean h=mx>=x&&mx<x+w&&my>=y&&my<y+17;rect(g,x,y,w,17,i==2?0xff362b27:0xff26392f,h?GOLD:EDGE);g.drawCenteredTextWithShadow(textRenderer,names[i],x+w/2,y+4,GOLD);}
        int available=controlX(0)-15;

    }
    @Override public void render(DrawContext g,int mx,int my,float delta){
        g.fill(0,0,width,height,BG);header(g,mx,my);
        if(left>20){
            g.fill(0,top,left-7,height-bottom,0xff202923);g.fill(left-7,top,left-6,height-bottom,0xff796443);
            nav.clear();int yy=top+9;for(Heading h:headings){if(yy+19>height-bottom)break;Nav n=new Nav(h.text,7,yy,left-20,19,h.y);nav.add(n);boolean hovered=n.contains(mx,my);rect(g,n.x,n.y,n.w,n.h,hovered?0xff40503b:0xff2a362d,hovered?GOLD:EDGE);label(g,truncate(h.text,n.w-10),n.x+5,n.y+5,hovered?GOLD_BRIGHT:DIM);yy+=24;}
        }
        g.enableScissor(left,top,width-7,height-bottom);
        for(Heading h:headings){int yy=top+h.y-scroll;if(yy>=top-12&&yy<height-bottom){label(g,h.text,left,yy,GOLD);int a=left+textRenderer.getWidth(h.text)+8;g.fill(a,yy+5,left+contentW,yy+4,0xff625940);}}
        for(Placed p:placed)card(g,p,mx,my);
        g.disableScissor();
        if(maxScroll()>0){int h=height-top-bottom;int thumb=Math.max(13,h*h/Math.max(h,total));int y=top+(h-thumb)*scroll/maxScroll();g.fill(width-7,top,width-4,height-bottom,0xff27362a);g.fill(width-7,y,width-4,y+thumb,GOLD);}
        g.fill(0,height-bottom,width,height,0xff222a22);g.fill(0,height-bottom,width,height-bottom+1,0xff796443);
        // Screen.render calls renderBackground in current Minecraft versions; never blur already drawn widgets.
        if(nameField!=null)nameField.render(g,mx,my,delta);
    }
    @Override public void tick(){if(++ticks%100==0&&ticks-sinceClick>60&&Set.of("VILLAGE","PEOPLE","PERSON","BUILD","TREASURY","HUB").contains(kind()))RealmClient.refresh(token());}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){scroll=Math.max(0,Math.min(maxScroll(),scroll-(int)Math.round(vertical*44)));return true;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0){
            sinceClick=ticks;
            if(y>=controlY()&&y<controlY()+17){for(int i=0;i<3;i++)if(x>=controlX(i)&&x<controlX(i)+controlWidth()){if(i==0)RealmClient.hub();else if(i==1)RealmClient.refresh(token());else close();return true;}}
            for(Nav n:nav)if(n.contains(x,y)){scroll=Math.max(0,Math.min(maxScroll(),n.target));return true;}
            if(y>=top&&y<height-bottom)for(Placed p:placed){int py=top+p.y-scroll;if(x>=p.x&&x<p.x+p.w&&y>=py&&y<py+p.h&&p.card.action){
                if(kind().equals("FOUND")&&p.card.slot==13&&nameField!=null)RealmClient.found(token(),nameField.getText());else RealmClient.click(token(),p.card.slot);return true;
            }}
        }return super.mouseClicked(x,y,button);
    }
    @Override public void close(){RealmClient.close(token());super.close();}
}
