package io.britannia1066.core;

import java.util.*;
import static io.britannia1066.core.Geography.*;

/** A village is a single simulated settlement at each county seat. Monetary accounts use hundredths of a coin. */
public final class VillageEconomy {
    public static final int RADIUS=48, VILLAGE_TAX=10, COUNTY_TRIBUTE=20, DUCHY_TRIBUTE=15;
    public record Village(int population,int houses,int beds,int plots,int food,int production,int days,long harvests,long trades,long revenueCents) {
        public int capacity(){return beds*2;}
        public int consumption(){return population*2;}
        public int satisfaction(){
            int housing=population==0?100:Math.min(100,capacity()*100/population);
            int supply=population==0?100:Math.min(100,food*100/Math.max(1,population*4));
            int work=population==0?100:Math.min(100,production*100/Math.max(1,consumption()));
            return (housing*40+supply*35+work*25)/100;
        }
        public String evaluation(){return satisfaction()>=90?"繁荣":satisfaction()>=65?"稳定":satisfaction()>=40?"拮据":"危机";}
        public Village infrastructure(int h,int b,int p){return new Village(population,Math.max(0,h),Math.max(0,b),Math.max(0,p),food,production,days,harvests,trades,revenueCents);}
        public Village activity(boolean harvest,int units,long cents){return new Village(population,houses,beds,plots,Math.min(100000,food+(harvest?units:0)),production,days,harvests+(harvest?1:0),trades+(harvest?0:1),revenueCents+cents);}
        public Village day(){
            int make=population==0?0:Math.min(plots*2,population*5+Math.min(plots,8));
            int stock=Math.max(0,Math.min(100000,food+make-consumption()));
            int p=population;
            if(food+make<consumption())p=Math.max(0,p-Math.max(1,p/20));
            else if(p<capacity()&&make>=consumption()&&stock>=Math.max(6,p*4))p+=Math.min(capacity()-p,Math.max(1,p/30));
            return new Village(p,houses,beds,plots,stock,make,days+1,harvests,trades,revenueCents);
        }
        public String encode(){return population+","+houses+","+beds+","+plots+","+food+","+production+","+days+","+harvests+","+trades+","+revenueCents;}
        public static Village decode(String value){String[] a=value.split(",");return new Village(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),Long.parseLong(a[7]),Long.parseLong(a[8]),Long.parseLong(a[9]));}
    }
    public record Treasury(long balance,long income,long tribute,long withdrawn,long remainder){
        public String encode(){return balance+","+income+","+tribute+","+withdrawn+","+remainder;}
        public static Treasury decode(String value){String[] p=value.split(",");return new Treasury(Long.parseLong(p[0]),Long.parseLong(p[1]),Long.parseLong(p[2]),Long.parseLong(p[3]),Long.parseLong(p[4]));}
    }
    private final Geography geography;
    private final Map<String,Village> villages=new LinkedHashMap<>();
    private final Map<String,Treasury> treasuries=new LinkedHashMap<>();
    public VillageEconomy(Geography map){
        geography=map;
        for(var c:map.counties())villages.put(c.id(),new Village(12,5,10,102,72,60,0,0,0,0));
        for(String title:map.titles().keySet())treasuries.put(title,new Treasury(0,0,0,0,0));
    }
    public static String name(Geography g,String county){return g.title(county).name().replace("伯爵领","")+"聚落";}
    public County at(int x,int z){
        for(County c:geography.counties())if(Math.abs(x-c.x())<=RADIUS&&Math.abs(z-c.z())<=RADIUS&&c.land().equals(geography.landAt(x,z)))return c;
        return null;
    }
    public Village village(String id){return villages.get(id);}
    public Treasury treasury(String id){return treasuries.get(id);}
    public static String money(long cents){return String.format(Locale.ROOT,"%d.%02d",cents/100,cents%100);}
    public static int tributeRate(Rank rank){return switch(rank){case COUNTY->COUNTY_TRIBUTE;case DUCHY->DUCHY_TRIBUTE;default->0;};}
    /** Tax only new income, never repeatedly levy existing balance. Exact cent accounting conserves revenue. */
    private void receive(String id,long amount){
        if(amount<=0)return;Title t=geography.title(id);Treasury old=treasuries.get(id);
        int rate=t.parent()==null?0:tributeRate(t.rank());
        long raw=amount*rate+old.remainder(),up=raw/100,remain=raw%100;
        treasuries.put(id,new Treasury(old.balance()+amount-up,old.income()+amount,old.tribute()+up,old.withdrawn(),remain));
        if(up>0&&t.parent()!=null)receive(t.parent(),up);
    }
    private long tax(String id,int activityValue){long cents=(long)Math.max(0,activityValue)*VILLAGE_TAX;receive(id,cents);return cents;}
    public void activity(String id,boolean harvest,int units,int value){
        Village v=village(id);if(v==null||units<=0||value<=0)return;
        long tax=tax(id,value);villages.put(id,v.activity(harvest,units,tax));
    }
    public void infrastructure(String id,int houses,int beds,int plots){
        Village v=village(id);if(v!=null)villages.put(id,v.infrastructure(houses,beds,plots));
    }
    public void advanceDay(){
        for(String id:villages.keySet()){
            Village v=village(id).day();
            // The simulated economy earns activity value from crops plus subsistence/crafts, not from compulsory player wallet deductions.
            long tax=tax(id,v.production()+v.population()*2);
            villages.put(id,new Village(v.population(),v.houses(),v.beds(),v.plots(),v.food(),v.production(),v.days(),v.harvests(),v.trades(),v.revenueCents()+tax));
        }
    }
    public boolean withdraw(String id,int coins){Treasury t=treasury(id);long cents=(long)coins*100;if(t==null||coins<=0||t.balance()<cents)return false;
        treasuries.put(id,new Treasury(t.balance()-cents,t.income(),t.tribute(),t.withdrawn()+cents,t.remainder()));return true;}
    public void save(Properties p){
        villages.forEach((id,v)->p.setProperty("village."+id,v.encode()));
        treasuries.forEach((id,t)->p.setProperty("treasury."+id,t.encode()));
    }
    public void load(Properties p,Map<String,Realm.Economy> legacy){
        for(String id:villages.keySet()){
            String value=p.getProperty("village."+id);
            if(value!=null)villages.put(id,Village.decode(value));
            else if(legacy.containsKey(id)){var e=legacy.get(id);Village v=village(id);
                // Old county population was an abstract regional statistic, not villagers; preserve old count, stocks and days.
                villages.put(id,new Village(e.population(),v.houses(),v.beds(),v.plots(),e.food(),v.production(),e.days(),0,0,0));}
        }
        for(String id:treasuries.keySet()){
            String value=p.getProperty("treasury."+id);
            if(value!=null)treasuries.put(id,Treasury.decode(value));
            else if(legacy.containsKey(id)){long prior=(long)legacy.get(id).treasury()*100;treasuries.put(id,new Treasury(prior,prior,0,0,0));}
        }
    }
}
