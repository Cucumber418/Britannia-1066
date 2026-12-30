package io.britannia1066.core;

import java.util.*;
import static io.britannia1066.core.Geography.*;

/** A village is a single simulated settlement at each county seat. Monetary accounts use hundredths of a coin. */
public final class VillageEconomy {
    public static final int RADIUS=48, VILLAGE_TAX=10, COUNTY_TRIBUTE=20, DUCHY_TRIBUTE=15;
    public record Site(String id,String county,String name,int x,int z,String owner,boolean primary,boolean generated){
        String encode(){return county+","+name+","+x+","+z+","+owner+","+primary+","+generated;}
        static Site decode(String id,String value){String[] p=value.split(",",7);return new Site(id,p[0],p[1],Integer.parseInt(p[2]),Integer.parseInt(p[3]),p[4],Boolean.parseBoolean(p[5]),Boolean.parseBoolean(p[6]));}
    }
    public record Village(int population,int houses,int beds,int plots,int food,int production,int days,long harvests,long trades,long revenueCents) {
        public int capacity(){return beds;}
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
        public Village day(int farmWork,int storage){
            int make=population==0?0:Math.min(plots*2,farmWork);
            int stock=Math.max(0,Math.min(storage,food+make-consumption()));
            int p=population;
            if(p>capacity())p=capacity();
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
    private java.util.function.Predicate<String> titleExists;
    public void titleExists(java.util.function.Predicate<String> exists){titleExists=exists;}
    public String taxParent(String id){Title t=geography.title(id);for(String parent=t==null?null:t.parent();parent!=null;parent=geography.title(parent).parent())if(titleExists.test(parent))return parent;return null;}

    private final Residents residents=new Residents();
    private final Construction construction=new Construction();
    private final Workplaces workplaces=new Workplaces();
    public Workplaces workplaces(){return workplaces;}
    private final Map<String,Village> villages=new LinkedHashMap<>();
    private final Map<String,Site> sites=new LinkedHashMap<>();
    private final Set<String> physicallyLoaded=new HashSet<>();
    public void unload(String id){physicallyLoaded.remove(id);}
    public void physicalFood(String id,int food){Village v=village(id);if(v==null)return;physicallyLoaded.add(id);villages.put(id,new Village(v.population(),v.houses(),v.beds(),v.plots(),Math.max(0,food),v.production(),v.days(),v.harvests(),v.trades(),v.revenueCents()));}
    private int nextVillage=1;
    private final Map<UUID,Long> privateIncome=new HashMap<>();
    public long privateIncome(UUID player){return privateIncome.getOrDefault(player,0L);}
    public int collectPrivate(UUID player,int max){long cents=privateIncome(player);int coins=(int)Math.min(Math.max(0,max),cents/100);if(coins>0)privateIncome.put(player,cents-coins*100L);return coins;}
    private final Map<String,Treasury> treasuries=new LinkedHashMap<>();
    public VillageEconomy(Geography map){
        geography=map;titleExists=map::initialTitle;
        for(var c:map.settlements()){
            sites.put(c.id(),new Site(c.id(),c.county(),c.name(),c.x(),c.z(),"npc",c.primary(),true));
            var plan=map.layout(c.id());int pop=plan.population(),plots=plan.plots();
            villages.put(c.id(),new Village(pop,plan.houses(),plan.beds(),plots,pop*6,0,0,0,0,0));
            reconcile(c.id());
        }
        for(String title:map.titles().keySet())treasuries.put(title,new Treasury(0,0,0,0,0));
    }
    public String name(String id){Site s=sites.get(id);return s==null?id:s.name();}
    public Site site(String id){return sites.get(id);}
    public List<Site> sites(){return List.copyOf(sites.values());}
    public List<Site> countySites(String county){return sites.values().stream().filter(s->s.county().equals(county)).toList();}
    public int owned(UUID uuid){String actor=Realm.actor(uuid);return (int)sites.values().stream().filter(s->!s.primary()&&s.owner().equals(actor)).count();}
    public Site at(int x,int z){
        for(Site c:sites.values())if(Math.abs(x-c.x())<=RADIUS&&Math.abs(z-c.z())<=RADIUS)return c;
        return null;
    }
    public boolean canFound(int x,int z){
        County c=geography.countyAt(x,z);return c!=null&&Terrain.lake(geography,x,z)==null&&!Terrain.river(x,z)&&sites.values().stream().noneMatch(s->Math.abs(s.x()-x)<150&&Math.abs(s.z()-z)<150);
    }
    public Site found(UUID owner,String name,int x,int z){
        if(!canFound(x,z)||name==null||name.isBlank()||name.length()>20||name.contains(",")||name.contains(";"))return null;
        County c=geography.countyAt(x,z);String id="p_village_"+nextVillage++;
        Site site=new Site(id,c.id(),name,x,z,Realm.actor(owner),false,false);sites.put(id,site);
        villages.put(id,new Village(3,1,3,9,40,0,0,0,0,0));reconcile(id);
        return site;
    }
    public boolean claim(UUID owner,String id){Site s=sites.get(id);if(s==null||s.primary()||!s.owner().equals("npc"))return false;
        sites.put(id,new Site(s.id(),s.county(),s.name(),s.x(),s.z(),Realm.actor(owner),false,s.generated()));return true;
    }
    public Village village(String id){return villages.get(id);}
    public boolean residentDeath(String id,int slot){
        Village v=village(id);if(v==null||v.population()==0||!residents.remove(id,slot,v.population()))return false;
        villages.put(id,new Village(v.population()-1,v.houses(),v.beds(),v.plots(),v.food(),v.production(),v.days(),v.harvests(),v.trades(),v.revenueCents()));return true;
    }
    public Residents residents(){return residents;}
    public Construction construction(){return construction;}
    public List<Construction.Building> buildings(String id){
        Site s=site(id);if(s==null)return List.of();List<Construction.Building> out=new ArrayList<>();
        if(s.generated()){
            var layout=geography.layout(id);int i=0;
            for(var b:layout.buildings()){String k="house_"+i++;var type=b.hall()?layout.manorType():Construction.Type.COTTAGE;
                out.add(new Construction.Building(k,type,b.hall()?"城堡（初始）":"民居（初始）",b.x(),b.floor(),b.z(),b.rx(),b.rz(),b.rotation(),b.beds(),construction.level(id,k)));}
            i=0;for(var f:layout.fields()){String k="field_"+i++;var type=layout.fieldType(f);out.add(new Construction.Building(k,type,type.label+"（初始）",(f.x1()+f.x2())/2,f.floor(),(f.z1()+f.z2())/2,(f.x2()-f.x1())/2,(f.z2()-f.z1())/2,0,0,construction.level(id,k)));}
        }
        for(var o:construction.orders(id))if(o.complete()&&!o.upgrade()){
            String k="built_"+o.id();int rx=o.rotation()%2==0?o.halfX():o.halfZ(),rz=o.rotation()%2==0?o.halfZ():o.halfX();
            out.add(new Construction.Building(k,o.type(),o.type().label,o.x(),o.y(),o.z(),rx,rz,o.rotation(),o.type()==Construction.Type.COTTAGE?(int)o.plan().stream().filter(q->q.block().startsWith("BED_FOOT")).count():0,construction.level(id,k)));
        }
        for(var a:workplaces.anchors(id)){
            var b=a.building();int level=construction.level(id,b.id());
            out.add(new Construction.Building(b.id(),b.type(),b.name(),b.x(),b.y(),b.z(),b.rx(),b.rz(),b.rotation(),b.beds(),level));
        }
        return List.copyOf(out);
    }
    public List<Workplaces.Post> posts(String id){
        List<Construction.Building> all=new ArrayList<>(buildings(id));
        Site s=site(id);if(s==null)return List.of();
        for(var t:List.of(Construction.Type.WORKSHOP,Construction.Type.GUARDHOUSE,Construction.Type.STOREHOUSE,Construction.Type.FARM)){
            String k=baseId(t);if(t==Construction.Type.FARM&&all.stream().anyMatch(b->b.type().farm()))continue;
            if(all.stream().noneMatch(b->b.id().equals(k)))all.add(new Construction.Building(k,t,t.label+"（初始 · 待加载）",s.x(),0,s.z(),0,0,0,0,1));
        }
        List<Workplaces.Post> result=new ArrayList<>(Workplaces.posts(all.stream().filter(b->workplaces.active(id,b.id())).toList()));
        // A larger initial village can have several builder posts at one workshop without giving it higher building level.
        String workshop=baseId(Construction.Type.WORKSHOP);int extra=baseLevel(s,Construction.Type.WORKSHOP)-1;
        if(extra>0&&workplaces.active(id,workshop)){int cap=construction.level(id,workshop);for(int i=0;i<extra;i++)result.add(new Workplaces.Post(workshop+"@"+(cap+i),workshop,Residents.Job.BUILDER,"建造部门（初始） #"+(cap+i+1)));}
        result.sort(Comparator.comparingInt((Workplaces.Post post)->post.job().ordinal()).thenComparing(Workplaces.Post::id));return List.copyOf(result);
    }
    private int baseLevel(Site s,Construction.Type type){
        if(s.generated()&&type==Construction.Type.WORKSHOP){
            var layout=geography.layout(s.id());
            return 1+Math.max(0,layout.beds()-3-Math.max(1,layout.fields().size()));
        }
        return 1;
    }
    public static String baseId(Construction.Type t){return "base_"+t.name().toLowerCase(Locale.ROOT);}
    public void reconcile(String id){Village v=village(id);if(v!=null)residents.reconcile(id,v.population(),posts(id));}
    public boolean assignPost(String id,int slot,String post){var v=village(id);return v!=null&&residents.assignPost(id,slot,v.population(),post,posts(id));}
    public Construction.Building workplace(Residents.Person p){return posts(p.county()).stream().filter(q->q.id().equals(p.post())).findFirst().map(q->building(p.county(),q.building())).orElse(null);}
    public Construction.Building building(String village,String building){return buildings(village).stream().filter(b->b.id().equals(building)).findFirst().orElse(null);}
    public int improvements(String id,Construction.Type type){return buildings(id).stream().filter(b->b.type()==type).mapToInt(b->b.level()-1).sum();}
    private final Map<String,Integer> centerLevels=new HashMap<>();
    public int buildingLevels(String id){return buildings(id).stream().mapToInt(Construction.Building::level).sum();}
    public int levelSum(String id,Construction.Type type){return buildings(id).stream().filter(b->b.type()==type).mapToInt(Construction.Building::level).sum();}
    public int development(String id){Village v=village(id);return v==null?0:Math.min(100,v.satisfaction()+levelSum(id,Construction.Type.CHAPEL)*3+levelSum(id,Construction.Type.WELL)*2+levelSum(id,Construction.Type.INN)*2);}
    public int centerLevel(String id){
        Village v=village(id);if(v==null)return 1;int total=buildingLevels(id),pop=v.population(),dev=development(id);
        int level=total>=12&&pop>=6&&dev>=70?3:total>=5&&pop>=3&&dev>=55?2:1;
        return centerLevels.merge(id,level,Math::max);
    }
    public boolean requestUpgrade(String id,Construction.Building b,boolean manual){return requestUpgrade(id,b,manual,b==null?List.of():b.upgradePlan());}
    public boolean requestUpgrade(String id,Construction.Building b,boolean manual,List<Construction.Placement> plan){
        if(b==null||b.level()>=centerLevel(id))return false;
        return manual?construction.manualUpgrade(id,b):construction.upgrade(id,b,plan);
    }
    public int storage(String id){return 64+village(id).population()*12+buildings(id).stream().filter(b->b.type()==Construction.Type.GRANARY).mapToInt(b->b.level()*48).sum();}
    public Residents.Output workforce(String id){
        reconcile(id);Residents.Output o=residents.output(id,village(id).population());
        int logistics=improvements(id,Construction.Type.STOREHOUSE)*10,smith=improvements(id,Construction.Type.SMITHY)*15,craft=improvements(id,Construction.Type.WORKSHOP)*15;
        return new Residents.Output(o.food()*(100+buildings(id).stream().filter(b->b.type().farm()).mapToInt(b->Math.max(0,b.level()-1)).sum()*15)/100,o.timber()*(100+logistics)/100,o.ore()*(100+logistics+smith)/100,o.market()*(100+improvements(id,Construction.Type.MARKET)*15)/100,o.craft()*(100+smith+craft)/100,o.guard());
    }
    public Treasury treasury(String id){return treasuries.get(id);}
    public static String money(long cents){return String.format(Locale.ROOT,"%d.%02d",cents/100,cents%100);}
    public static int tributeRate(Rank rank){return switch(rank){case COUNTY->COUNTY_TRIBUTE;case DUCHY->DUCHY_TRIBUTE;default->0;};}
    /** Tax only new income, never repeatedly levy existing balance. Exact cent accounting conserves revenue. */
    private void receive(String id,long amount){
        if(amount<=0)return;Title t=geography.title(id);Treasury old=treasuries.get(id);
        String parent=taxParent(id);int rate=parent==null?0:tributeRate(t.rank());
        long raw=amount*rate+old.remainder(),up=raw/100,remain=raw%100;
        treasuries.put(id,new Treasury(old.balance()+amount-up,old.income()+amount,old.tribute()+up,old.withdrawn(),remain));
        if(up>0&&parent!=null)receive(parent,up);
    }
    private long tax(String id,int activityValue){long cents=(long)Math.max(0,activityValue)*VILLAGE_TAX*(100+improvements(id,Construction.Type.MARKET)*15)/100;Site site=sites.get(id);
        if(site.owner().startsWith("player:")){long lord=cents*COUNTY_TRIBUTE/100;privateIncome.merge(UUID.fromString(site.owner().substring(7)),cents-lord,Long::sum);receive(site.county(),lord);}
        else receive(site.county(),cents);return cents;
    }
    public boolean deposit(String id,int coins){Treasury t=treasury(id);if(t==null||coins<=0)return false;long cents=coins*100L;treasuries.put(id,new Treasury(t.balance()+cents,t.income(),t.tribute(),t.withdrawn(),t.remainder()));return true;}
    public void activity(String id,boolean harvest,int units,int value){
        Village v=village(id);if(v==null||units<=0||value<=0)return;
        long tax=tax(id,value);villages.put(id,v.activity(harvest,units,tax));
    }
    public void infrastructure(String id,int houses,int beds,int plots){
        Village v=village(id);if(v!=null){Village newV=v.infrastructure(houses,beds,plots);villages.put(id,newV);reconcile(id);}
    }
    public void advanceDay(){
        for(String id:villages.keySet()){
            Residents.Output work=workforce(id);Village prior=village(id);boolean physical=physicallyLoaded.contains(id);Village v;
            if(physical){
                // Actual residents eat physical inventory items. The daily simulation must not consume
                // a second imaginary ration or kill them again. Keep growth limited by beds and food.
                int population=prior.population(),make=Math.min(prior.plots()*2,work.food());
                if(population<prior.capacity()&&make>=prior.consumption()&&prior.food()>=Math.max(6,population*4))population++;
                v=new Village(population,prior.houses(),prior.beds(),prior.plots(),prior.food(),make,prior.days()+1,prior.harvests(),prior.trades(),prior.revenueCents());
            }else v=prior.day(work.food(),storage(id));
            long tax=tax(id,(physical?0:v.production()+work.market()+work.craft()+work.ore()+work.timber())+levelSum(id,Construction.Type.INN)*5);
            villages.put(id,new Village(v.population(),v.houses(),v.beds(),v.plots(),v.food(),v.production(),v.days(),v.harvests(),v.trades(),v.revenueCents()+tax));reconcile(id);centerLevel(id);
        }
    }
    public boolean withdraw(String id,int coins){Treasury t=treasury(id);long cents=(long)coins*100;if(t==null||coins<=0||t.balance()<cents)return false;
        treasuries.put(id,new Treasury(t.balance()-cents,t.income(),t.tribute(),t.withdrawn()+cents,t.remainder()));return true;}
    public void save(Properties p){
        villages.forEach((id,v)->p.setProperty("village."+id,v.encode()));
        treasuries.forEach((id,t)->p.setProperty("treasury."+id,t.encode()));privateIncome.forEach((id,n)->p.setProperty("privateIncome."+id,Long.toString(n)));centerLevels.forEach((id,n)->p.setProperty("centerLevel."+id,Integer.toString(n)));
        residents.save(p);construction.save(p);workplaces.save(p);p.setProperty("village.next",String.valueOf(nextVillage));
        sites.forEach((id,s)->p.setProperty("village.site."+id,s.encode()));
    }
    public void load(Properties p,Map<String,Realm.Economy> legacy){
        for(String key:p.stringPropertyNames())if(key.startsWith("privateIncome."))privateIncome.put(UUID.fromString(key.substring(14)),Long.parseLong(p.getProperty(key)));
        for(String key:p.stringPropertyNames())if(key.startsWith("centerLevel."))centerLevels.put(key.substring(12),Integer.parseInt(p.getProperty(key)));
        residents.load(p);construction.load(p);workplaces.load(p);nextVillage=Integer.parseInt(p.getProperty("village.next","1"));
        for(String k:p.stringPropertyNames())if(k.startsWith("village.site.")){
            String id=k.substring(13);Site site=Site.decode(id,p.getProperty(k));if(geography.county(site.county())==null)continue;
            sites.put(id,site);villages.putIfAbsent(id,new Village(4,0,0,0,40,0,0,0,0,0));
        }
        for(String id:villages.keySet()){
            String value=p.getProperty("village."+id);
            if(value!=null)villages.put(id,Village.decode(value));
            else if(legacy.containsKey(id)){var e=legacy.get(id);Village v=village(id);
                // Old county population was an abstract regional statistic, not villagers; preserve old count, stocks and days.
                villages.put(id,new Village(e.population(),v.houses(),v.beds(),v.plots(),e.food(),v.production(),e.days(),0,0,0));}
        }
        for(String id:villages.keySet())reconcile(id);
        for(String id:treasuries.keySet()){
            String value=p.getProperty("treasury."+id);
            if(value!=null)treasuries.put(id,Treasury.decode(value));
            else if(legacy.containsKey(id)){long prior=(long)legacy.get(id).treasury()*100;treasuries.put(id,new Treasury(prior,prior,0,0,0));}
        }
    }
}
