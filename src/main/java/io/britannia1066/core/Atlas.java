package io.britannia1066.core;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import static io.britannia1066.core.Geography.*;

/** Original parchment-like geographic/political/economic/guard map. */
public final class Atlas {
    public enum Mode { TERRAIN, POLITICAL, ECONOMY, MILITARY }
    public static final int[] SPANS={10000,6000,3000,1500};
    public static final int CENTER_X=0,CENTER_Z=0;
    public static String politicalGroup(Geography g,County c,int zoom){
        Title t=g.title(c.id());
        Rank rank=zoom==0?Rank.COUNTY:zoom==1?Rank.DUCHY:zoom==2?Rank.KINGDOM:Rank.EMPIRE;
        while(t.rank().ordinal()>rank.ordinal()&&t.parent()!=null)t=g.title(t.parent());
        return t.id();
    }
    public static int economicScore(Realm.Economy e){return e.population()+e.treasury()/10+e.food()/20+e.timber()/10+e.ore()/10;}
    private static Color blend(Color a,Color b,double p){
        p=Math.max(0,Math.min(1,p));
        return new Color((int)(a.getRed()*(1-p)+b.getRed()*p),(int)(a.getGreen()*(1-p)+b.getGreen()*p),(int)(a.getBlue()*(1-p)+b.getBlue()*p));
    }
    public static int project(int value,int center,int zoom){return 64+(int)Math.floor((value-center)*128.0/SPANS[zoom]);}
    public static BufferedImage render(Geography g,Realm realm,Mode mode,int zoom,int cx,int cz){
        BufferedImage image=new BufferedImage(128,128,BufferedImage.TYPE_INT_RGB);
        String[][] borders=new String[128][128];
        int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
        for(County c:g.counties()){int s=economicScore(realm.economy(c.id()));min=Math.min(min,s);max=Math.max(max,s);}
        Map<String,Color> colors=new HashMap<>();
        for(int py=0;py<128;py++)for(int px=0;px<128;px++){
            int x=cx+(int)Math.round((px-64)*SPANS[zoom]/128.0),z=cz+(int)Math.round((py-64)*SPANS[zoom]/128.0);
            County c=g.countyAt(x,z);Color col=new Color(65,91,105);
            if(c!=null){
                String group=c.id();
                switch(mode){
                    case TERRAIN -> {int h=g.elevation(x,z);col=h<95?blend(new Color(124,148,91),new Color(169,152,99),(h-65)/30.0):blend(new Color(169,152,99),new Color(213,211,190),(h-95)/130.0);}
                    case POLITICAL -> {group=realm.politicalGroup(c.id(),zoom==0?Rank.COUNTY:zoom==1?Rank.DUCHY:Rank.KINGDOM);String k=group;col=colors.computeIfAbsent(k,id->Color.getHSBColor((Math.floorMod(id.hashCode()*137,360))/360f,.52f,.76f));}
                    case ECONOMY -> col=blend(new Color(151,123,84),new Color(38,139,62),(economicScore(realm.economy(c.id()))-min)/(double)Math.max(1,max-min));
                    case MILITARY -> col=blend(new Color(166,159,140),new Color(161,49,39),realm.guardCount(c.id())/5.0);
                }
                borders[px][py]=group;
            }
            image.setRGB(px,py,col.getRGB());
        }
        for(int py=1;py<127;py++)for(int px=1;px<127;px++){
            String here=borders[px][py];if(here==null)continue;
            if(!Objects.equals(here,borders[px-1][py])||!Objects.equals(here,borders[px][py-1]))
                image.setRGB(px,py,blend(new Color(image.getRGB(px,py)),new Color(50,45,32),.57).getRGB());
        }
        Graphics2D a=image.createGraphics();
        a.setColor(new Color(226,207,158));a.drawRect(0,0,127,127);a.drawRect(1,1,125,125);
        a.setColor(new Color(56,45,32));a.fillRect(3,3,73,10);a.setColor(new Color(239,219,165));
        a.setFont(new Font(Font.SERIF,Font.BOLD,9));a.drawString(switch(mode){case TERRAIN->"BRITANNIA";case POLITICAL->"POLITICA";case ECONOMY->"ECONOMIA";case MILITARY->"MILITIA";},5,11);
        for(County c:g.counties()){int x=project(c.x(),cx,zoom),z=project(c.z(),cz,zoom);if(x>=3&&z>=15&&x<=124&&z<=124){a.setColor(new Color(55,43,30));a.fillRect(x-1,z-1,3,3);a.setColor(new Color(244,219,147));a.fillRect(x,z,1,1);}}
        a.dispose();return image;
    }
}
