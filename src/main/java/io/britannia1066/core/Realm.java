package io.britannia1066.core;

import java.io.*;
import java.nio.file.*;
import java.util.*;

import static io.britannia1066.core.Geography.*;

/** Server-thread-only game state; no Minecraft dependencies. */
public final class Realm {
    public record Profile(UUID id, String name, String origin, int coins, int prestige, String quest, long nextQuest) {}
    public enum Office { DIPLOMACY, MILITARY, STEWARDSHIP, INTRIGUE, LEARNING }
    public record Economy(int population,int food,int timber,int ore,int treasury,int days) {
        // A compatibility/economic-map snapshot; village growth and income are owned by VillageEconomy.
    }

    public record Result(boolean ok,String message) {
        static Result yes(String s){return new Result(true,s);}
        static Result no(String s){return new Result(false,s);}
    }
    public record Castle(Rect bounds,Set<UUID> builders) {
        public Castle { Objects.requireNonNull(bounds); builders=Set.copyOf(builders); }
    }
    private final Geography map;
    private final VillageEconomy villages;
    private final Map<String,String> owners=new HashMap<>();
    private final Map<String,Heraldry> flags=new HashMap<>();
    private final Map<UUID,String> primaryTitles=new HashMap<>(),demesnes=new HashMap<>();
    private final Map<UUID,Integer> charters=new HashMap<>();
    private final Map<UUID,Profile> players=new HashMap<>();
    private final Map<String,Castle> castles=new HashMap<>();
    private final Map<String,Integer> opinions=new HashMap<>();
    private final Set<String> guardLaw=new HashSet<>();
    private final Map<String,Economy> economies=new HashMap<>();
    private final Map<String,String> offices=new HashMap<>();
    private final Map<String,Set<UUID>> guards=new HashMap<>();
    public Realm(Geography geo) {
        map=geo; villages=new VillageEconomy(geo); for(String id:map.titles().keySet())owners.put(id,geo.initialTitle(id)?"npc:"+(geo.county(id)!=null&&geo.initialTitle(geo.capitalLord(id))?geo.capitalLord(id):id):"inactive");
        villages.titleExists(this::exists);
        for(County c:map.counties()){
            var v=villages.village(c.id());
            economies.put(c.id(),new Economy(v.population(),v.food(),30,10,0,0));
            Rect keep=map.layout(c.id()).manor().bounds();
            if(map.containsCounty(c.id(),keep))castles.put(c.id(),new Castle(keep,Set.of()));
        }
    }
    public Geography geography(){return map;}
    public static String actor(UUID id){return "player:"+id;}
    public String owner(String title){return owners.get(title);}
    public boolean exists(String title){String holder=owner(title);return holder!=null&&!holder.equals("inactive");}
    public String liege(String title){Title t=map.title(title);for(String parent=t==null?null:t.parent();parent!=null;parent=map.title(parent).parent())if(exists(parent))return parent;return null;}
    public String politicalGroup(String county,Rank desired){String result=county;for(String parent=liege(county);parent!=null;parent=liege(parent)){if(map.title(parent).rank().ordinal()<desired.ordinal())break;result=parent;}return result;}
    public boolean isLord(UUID p,String title){return actor(p).equals(owner(title));}
    public static final String ADVENTURER="adventurer";
    public String primaryTitle(UUID id){
        String selected=primaryTitles.get(id);
        if(ADVENTURER.equals(selected)||selected!=null&&isLord(id,selected))return selected;
        return holdings(id).stream().sorted(Comparator.comparingInt((String t)->map.title(t).rank().ordinal()).thenComparing(t->t)).findFirst().orElse(ADVENTURER);
    }
    public String primaryName(UUID id){
        String t=primaryTitle(id);if(!ADVENTURER.equals(t))return map.title(t).rulerName();
        Profile p=profile(id);if(p==null||p.origin().isBlank())return "无籍冒险者";
        Title origin=map.title(p.origin());
        return origin==null?p.name()+"冒险者":origin.name().replace("伯爵领","")+"冒险者";
    }
    public Result setPrimaryTitle(UUID id,String title){
        Profile p=profile(id);if(p==null||p.origin().isBlank())return Result.no("请先选择出生地");
        if(!ADVENTURER.equals(title)&&!isLord(id,title))return Result.no("只能选择自己实际持有的头衔");
        primaryTitles.put(id,title);return Result.yes("主头衔已设置为 "+primaryName(id));
    }
    public String demesne(UUID id){
        String county=demesnes.get(id);
        return county!=null&&isLord(id,county)&&withinHeldSuperior(id,county)?county:"";
    }
    public boolean hasSuperiorTitle(UUID id){return holdings(id).stream().anyMatch(t->map.title(t).rank().ordinal()<=Rank.DUCHY.ordinal());}
    private boolean withinHeldSuperior(UUID id,String county){
        Title t=map.title(county);if(t==null||t.rank()!=Rank.COUNTY)return false;
        for(String parent=t.parent();parent!=null;parent=map.title(parent).parent())if(isLord(id,parent)&&map.title(parent).rank().ordinal()<=Rank.DUCHY.ordinal())return true;
        return false;
    }
    public boolean canSelectDemesne(UUID id,String county){
        if(!withinHeldSuperior(id,county))return false;
        String old=demesne(id);
        String superior=map.title(county).parent();
        boolean inherited=!old.isEmpty()&&holdings(id).stream().anyMatch(t->map.title(t).rank().ordinal()<=Rank.DUCHY.ordinal()&&map.capital(t).equals(old));
        return isLord(id,county)||((old.isEmpty()||inherited)&&isLord(id,superior)&&owner(county)!=null&&owner(county).startsWith("npc:"));
    }
    public Result selectDemesne(UUID id,String county){
        Profile p=profile(id);if(p==null||p.origin().isEmpty()||!withinHeldSuperior(id,county))return Result.no("仅公爵及以上领主可选择自身法理领地内的伯爵领");
        if(!canSelectDemesne(id,county))return Result.no("此地由其他真人持有，或你已有直辖领地。换领时只能选择自己已持有的伯爵领。");
        if(!isLord(id,county)){
            String old=demesne(id);
            // The inherited seat can be exchanged once; no second free county is accumulated.
            if(!old.isEmpty()){
                owners.put(old,"npc:"+old);Castle keep=castles.get(old);if(keep!=null)castles.put(old,new Castle(keep.bounds(),Set.of()));
                guardLaw.remove(old);guards.remove(old);for(Office off:Office.values())offices.remove(old+"."+off.name());
            }
            transfer(actor(id),county,id);
        }
        demesnes.put(id,county);return Result.yes("已指定 "+map.title(county).name()+" 为你的直辖领地");
    }
    private String flagKey(String id){
        if(map.title(id)!=null)return id;
        var s=villages.site(id);return s!=null&&s.primary()?s.county():id;
    }
    public Heraldry flag(String id){String key=flagKey(id);return flags.getOrDefault(key,Heraldry.defaultFor(key));}
    public boolean canDesignFlag(UUID id,String target){
        String key=flagKey(target);
        if(map.title(key)!=null)return isLord(id,key);
        var s=villages.site(key);return s!=null&&!s.primary()&&actor(id).equals(s.owner());
    }
    public Result designFlag(UUID id,String target,Heraldry design){
        if(design==null||!canDesignFlag(id,target))return Result.no("只有领地现任所有者可修改旗帜");
        flags.put(flagKey(target),design);return Result.yes("领地旗帜已保存");
    }
    public Profile profile(UUID p){Profile old=players.get(p);if(old==null)return null;int n=villages.collectPrivate(p,Integer.MAX_VALUE-old.coins());if(n==0)return old;Profile next=new Profile(p,old.name(),old.origin(),old.coins()+n,old.prestige(),old.quest(),old.nextQuest());players.put(p,next);return next;}
    public Castle castle(String county){return castles.get(county);}
    public VillageEconomy villages(){return villages;}
    public Economy economy(String county){Economy e=economies.get(county);var t=villages.treasury(county);if(e==null||t==null)return null;
        int people=0,food=0,days=0;for(var site:villages.countySites(county)){var v=villages.village(site.id());people+=v.population();food+=v.food();days=Math.max(days,v.days());}
        return new Economy(people,food,e.timber(),e.ore(),(int)Math.min(Integer.MAX_VALUE,t.balance()/100),days);}
    public void advanceDay(){villages.advanceDay();economies.replaceAll((id,e)->{var v=villages.village(id);
        int timber=0,ore=0;for(var site:villages.countySites(id)){var out=villages.workforce(site.id());timber+=out.timber();ore+=out.ore();}
        return new Economy(v.population(),v.food(),Math.min(100000,e.timber()+timber),Math.min(100000,e.ore()+ore),0,v.days());});}
    public boolean villageManager(UUID player,String id){var s=villages.site(id);return s!=null&&(isLord(player,s.county())||actor(player).equals(s.owner())||actor(player).equals(office(s.county(),Office.STEWARDSHIP)));}
    public int charters(UUID id){return profile(id)==null?0:charters.getOrDefault(id,2);}
    public boolean freeCharter(UUID id){return charters(id)==2;}
    public boolean spendCharter(UUID id){int n=charters(id);if(n<=0)return false;charters.put(id,n-1);return true;}
    public boolean canOwnVillage(UUID id){Profile p=profile(id);return p!=null&&!p.origin().isEmpty()&&(!holdings(id).isEmpty()||villages.owned(id)<2);}
    public Result claimVillage(UUID id,String village){
        Profile p=profile(id);if(!canOwnVillage(id))return Result.no("冒险者最多拥有2个村庄");
        if(charters(id)<=0)return Result.no("没有剩余拓殖特许令");
        boolean free=freeCharter(id);if(!free&&(p.coins()<100||p.prestige()<50))return Result.no("接管需要100金币、至少50声望");
        if(!villages.claim(id,village))return Result.no("只能接管NPC管理的乡村，不能夺取领主府或真人村庄");
        spendCharter(id);players.put(id,new Profile(id,p.name(),p.origin(),p.coins()-(free?0:100),p.prestige(),p.quest(),p.nextQuest()));return Result.yes("已接管 "+villages.name(village));
    }
    public Result deposit(UUID player,String title,int amount){
        Profile p=profile(player);if(p==null||!isLord(player,title))return Result.no("仅该头衔的现任领主可存入金库");
        if(amount<=0||p.coins()<amount||!villages.deposit(title,amount))return Result.no("金额无效或私人金币不足");
        players.put(player,new Profile(player,p.name(),p.origin(),p.coins()-amount,p.prestige(),p.quest(),p.nextQuest()));
        return Result.yes("已存入 "+map.title(title).name()+" 金库 "+amount+" 金币");
    }
    public Result withdraw(UUID player,String title,int amount){
        Profile p=profile(player);
        if(p==null||!isLord(player,title))return Result.no("仅该头衔的现任领主可支取金库");
        if(amount<=0||(long)p.coins()+amount>Integer.MAX_VALUE||!villages.withdraw(title,amount))return Result.no("金额无效或金库余额不足");
        players.put(player,new Profile(player,p.name(),p.origin(),p.coins()+amount,p.prestige(),p.quest(),p.nextQuest()));
        return Result.yes("从 "+map.title(title).name()+" 金库支取 "+amount+" 金币至私人钱包");
    }
    public String office(String title,Office office){return offices.getOrDefault(title+"."+office.name(),"npc");}
    public Result appoint(UUID lord,String title,Office office,UUID target){
        if(!isLord(lord,title))return Result.no("仅头衔持有人可任命内阁");
        if(target!=null&&(players.get(target)==null||players.get(target).origin().isEmpty()))return Result.no("目标尚未成为冒险者");
        offices.put(title+"."+office.name(),target==null?"npc":actor(target));
        return Result.yes("内阁任命完成");
    }
    public String actorName(String actor){
        if(actor.equals("inactive"))return "未建立";
        if(actor.equals("npc"))return "NPC";
        if(actor.startsWith("npc:"))return map.title(actor.substring(4)).rulerName();
        Profile p=players.get(UUID.fromString(actor.substring(7)));
        return p==null?actor:p.name();
    }
    public int guardCount(String county){return guards.getOrDefault(county,Set.of()).size();}
    public boolean isGuard(String county,UUID guard){return guards.getOrDefault(county,Set.of()).contains(guard);}
    public boolean addGuard(UUID lord,String county,UUID guard){
        if(!isLord(lord,county)||map.county(county)==null||guardCount(county)>=5)return false;
        return guards.computeIfAbsent(county,k->new HashSet<>()).add(guard);
    }
    public void removeGuard(String county,UUID guard){Set<UUID> set=guards.get(county);if(set!=null)set.remove(guard);}
    public boolean guardLaw(String county){return guardLaw.contains(county);}
    public Map<String,Castle> castles(){return Collections.unmodifiableMap(castles);}
    public int opinion(String from,String to){return opinions.getOrDefault(from+"|"+to,0);}
    public List<String> holdings(UUID p){
        return map.titles().keySet().stream().filter(t->isLord(p,t)).toList();
    }
    public String displayOwner(String title) {
        String id=owner(title); if(id==null)return "无";if(id.equals("inactive"))return "未建立";
        if(id.startsWith("npc:"))return map.title(id.substring(4)).rulerName()+" [NPC]";
        Profile p=players.get(UUID.fromString(id.substring(7)));
        return p==null?id:p.name();
    }
    public Profile register(UUID id,String name){
        Profile p=players.get(id);
        if(p==null)p=new Profile(id,name,"",0,0,"",0);
        else p=new Profile(id,name,p.origin(),p.coins(),p.prestige(),p.quest(),p.nextQuest());
        players.put(id,p);return p;
    }
    public Result chooseOrigin(UUID id,String county) {
        Profile p=players.get(id);
        if(p==null)return Result.no("缺少人物档案");
        if(map.county(county)==null)return Result.no("未知伯爵领");
        if(!p.origin().isEmpty())return Result.no("你已选择出身地");
        players.put(id,new Profile(id,p.name(),county,p.coins(),p.prestige(),p.quest(),p.nextQuest()));
        return Result.yes("你成为 "+map.title(county).name()+" 的冒险者。");
    }
    public Result acceptQuest(UUID id,String county,long now){
        Profile p=players.get(id);
        if(p==null||p.origin().isEmpty())return Result.no("先选择出身地");
        if(map.county(county)==null)return Result.no("必须在伯爵领陆地内");
        if(!p.quest().isEmpty())return Result.no("已有委托："+map.title(p.quest()).name());
        if(now<p.nextQuest())return Result.no("暂时没有新委托");
        players.put(id,new Profile(id,p.name(),p.origin(),p.coins(),p.prestige(),county,p.nextQuest()));
        return Result.yes("委托：向当地领主交付16个小麦。奖励40金币、25声望。");
    }
    public Result completeQuest(UUID id,String county,long now){
        Profile p=players.get(id);
        if(p==null||!county.equals(p.quest()))return Result.no("这不是你的委托所在地");
        if(now<p.nextQuest())return Result.no("委托冷却中");
        players.put(id,new Profile(id,p.name(),p.origin(),p.coins()+40,p.prestige()+25,"",now+60_000));
        adjust(owner(county), actor(id), 5);
        int goodwill=3;for(String parent=liege(county);parent!=null;parent=liege(parent)){adjust(owner(parent),actor(id),Math.max(1,goodwill));goodwill--;}
        return Result.yes("委托完成：+40金币、+25声望、当地贵族好感提升。");
    }
    private void adjust(String from,String to,int delta){
        if(from==null||to==null)return;
        opinions.put(from+"|"+to,Math.max(-100,Math.min(100,opinion(from,to)+delta)));
    }
    public Result petition(UUID player,String title) {
        Profile p=players.get(player);Title t=map.title(title);
        if(p==null||p.origin().isEmpty()||t==null)return Result.no("该头衔不接受此类册封申请");
        if(!exists(title))return Result.no("该头衔尚未成立，请使用宣称与建立头衔。");
        if(isLord(player,title))return Result.no("你已持有此头衔");
        String parent=liege(title);String superior=parent==null?owner(title):owner(parent);
        if(!superior.startsWith("npc:"))return Result.no("上级由玩家担任：请当面协商，由该玩家执行册封");
        if(!owner(title).startsWith("npc:"))return Result.no("NPC不会自动剥夺真人玩家的头衔");
        if(parent!=null&&Objects.equals(owner(title),superior))return Result.no("这是上级领主的直辖领地，不接受普通册封申请");
        int prestige=switch(t.rank()){case COUNTY->100;case DUCHY->400;default->1000;};
        if(p.prestige()<prestige || opinion(superior,actor(player))<10)
            return Result.no("需要至少 "+prestige+" 声望、上级好感 +10；当前 "+p.prestige()+" / "+opinion(superior,actor(player)));
        transfer(superior,title,player);
        return Result.yes((parent==null?"当地贵族承认你的宣称：":"上级领主批准册封：")+t.name()+"。原持有人被剥夺头衔。");
    }
    public List<String> formationRequirements(UUID player,String title){
        Title t=map.title(title);if(t==null||exists(title)||t.rank()==Rank.COUNTY)return List.of("头衔已存在或不能建立");
        Profile p=profile(player);if(p==null||p.origin().isBlank())return List.of("先选择出生地");
        List<String> lines=new ArrayList<>();
        int cost=t.rank()==Rank.DUCHY?0:1000,prestige=t.rank()==Rank.DUCHY?600:1000;
        if(cost>0)lines.add((p.coins()>=cost?"✓ ":"缺 ")+"金币 "+p.coins()+"/"+cost);
        lines.add((p.prestige()>=prestige?"✓ ":"缺 ")+"威望 "+p.prestige()+"/"+prestige);
        if(t.rank()==Rank.DUCHY){
            var counties=map.counties().stream().filter(c->Objects.equals(map.title(c.id()).parent(),title)).toList();
            long owned=counties.stream().filter(c->isLord(player,c.id())).count();int need=counties.size()*60/100+1;
            lines.add((owned>=need?"✓ ":"缺 ")+"持有法理伯爵领 "+owned+"/"+counties.size()+"（需至少 "+need+"，严格超过60%）");
        }else{
            long duchies=map.titles().values().stream().filter(d->d.rank()==Rank.DUCHY&&Objects.equals(d.parent(),title)&&isLord(player,d.id())).count();
            lines.add((duchies>=2?"✓ ":"缺 ")+"持有本王国公国 "+duchies+"/2");
            String royal=map.capital(title);lines.add((isLord(player,royal)?"✓ ":"缺 ")+"王室直辖伯爵领 "+map.title(royal).name());
        }
        return List.copyOf(lines);
    }
    public Result form(UUID player,String title){
        List<String> req=formationRequirements(player,title);if(req.stream().anyMatch(q->!q.startsWith("✓")))return Result.no(String.join("；",req));
        Profile p=profile(player);Title t=map.title(title);int cost=t.rank()==Rank.DUCHY?0:1000,prestige=t.rank()==Rank.DUCHY?600:1000;
        owners.put(title,actor(player));players.put(player,new Profile(player,p.name(),p.origin(),p.coins()-cost,p.prestige()-prestige,p.quest(),p.nextQuest()));
        String seat=map.capital(title);
        if(!isLord(player,seat))seat=map.counties().stream().filter(c->Objects.equals(map.title(c.id()).parent(),title)&&isLord(player,c.id())).map(County::id).findFirst().orElse("");
        if(!seat.isEmpty())demesnes.put(player,seat);
        return Result.yes("已正式建立 "+t.name()+"；直属头衔金库与封建税链生效。");
    }
    public Result grant(UUID superior,String title,UUID target){
        Title t=map.title(title); Profile p=players.get(target);
        if(t==null||!exists(title)||liege(title)==null||!isLord(superior,liege(title)))return Result.no("只有直接上级持有人可册封");
        if(p==null||p.origin().isEmpty())return Result.no("目标尚未成为冒险者");
        if(isLord(target,title))return Result.no("目标已持有头衔");
        transfer(actor(superior),title,target);return Result.yes("已册封 "+p.name()+" 为 "+t.name()+" 的领主");
    }
    private void transfer(String superior,String title,UUID player) {
        String former=owner(title),next=actor(player);
        owners.put(title,next);
        if(map.title(title).rank().ordinal()<=Rank.DUCHY.ordinal()){
            String seat=map.capital(title);
            if(!seat.isEmpty()&&Objects.equals(owner(seat),former)){owners.put(seat,next);demesnes.put(player,seat);Castle oldSeat=castles.get(seat);if(oldSeat!=null)castles.put(seat,new Castle(oldSeat.bounds(),Set.of()));for(Office off:Office.values())offices.remove(seat+"."+off.name());}
        }
        if(former!=null&&former.startsWith("player:")&&!former.equals(next)){
            UUID oldPlayer=UUID.fromString(former.substring(7));
            if(title.equals(primaryTitles.get(oldPlayer)))primaryTitles.remove(oldPlayer);
            if(!demesnes.containsKey(oldPlayer)||demesne(oldPlayer).isEmpty())demesnes.remove(oldPlayer);
        }
        // Ownership-specific access never leaks across a succession.
        Castle old=castles.get(title);
        if(old!=null)castles.put(title,new Castle(old.bounds(),Set.of()));
        guardLaw.remove(title);guards.remove(title);for(Office office:Office.values())offices.remove(title+"."+office.name());
        adjust(former,superior,-50);adjust(former,next,-60);
    }
    public Result defineCastle(UUID lord,String county,Rect bounds){
        if(!isLord(lord,county)||map.county(county)==null)return Result.no("你不是该伯爵领的持有人");
        if(!map.containsCounty(county,bounds))return Result.no("城堡须完全位于本伯爵领，且长宽不超过128格");
        Castle old=castles.get(county);
        castles.put(county,new Castle(bounds,old==null?Set.of():old.builders()));
        return Result.yes("城堡保护区已设置（覆盖全高度）");
    }
    public Result allowBuilder(UUID lord,String county,UUID target,boolean allow){
        if(!isLord(lord,county))return Result.no("你不是该伯爵领的持有人");
        Castle c=castles.get(county);if(c==null)return Result.no("尚未划定城堡");
        Set<UUID> b=new HashSet<>(c.builders());
        if(allow)b.add(target);else b.remove(target);
        castles.put(county,new Castle(c.bounds(),b));
        return Result.yes(allow?"已授权建设":"已撤销授权");
    }
    public boolean canBuild(UUID player,int x,int z){
        County county=map.countyAt(x,z);
        if(county==null)return true;
        Castle c=castles.get(county.id());
        return c==null||!c.bounds().contains(x,z)||isLord(player,county.id())||c.builders().contains(player);
    }
    public boolean protectedBlock(int x,int z){
        County c=map.countyAt(x,z);if(c==null)return false;
        Castle castle=castles.get(c.id());return castle!=null&&castle.bounds().contains(x,z);
    }
    public Result toggleGuardLaw(UUID lord,String county,boolean enabled){
        if(!isLord(lord,county)||map.county(county)==null)return Result.no("仅本地领主可下令");
        if(enabled)guardLaw.add(county);else guardLaw.remove(county);
        return Result.yes(enabled?"卫兵就地执法已开启":"卫兵就地执法已关闭");
    }
    public void save(Path path)throws IOException{
        Properties prop=new Properties();prop.setProperty("geography.version","7");
        owners.forEach((k,v)->prop.setProperty("owner."+k,v));
        flags.forEach((k,v)->prop.setProperty("flag."+k,v.encode()));
        primaryTitles.forEach((k,v)->prop.setProperty("primary."+k,v));
        demesnes.forEach((k,v)->prop.setProperty("demesne."+k,v));
        for(Profile p:players.values()){
            String pre="player."+p.id()+".";
            prop.setProperty(pre+"name",p.name());prop.setProperty(pre+"origin",p.origin());
            prop.setProperty(pre+"coins",String.valueOf(p.coins()));prop.setProperty(pre+"prestige",String.valueOf(p.prestige()));
            prop.setProperty(pre+"charters",String.valueOf(charters(p.id())));prop.setProperty(pre+"quest",p.quest());prop.setProperty(pre+"nextQuest",String.valueOf(p.nextQuest()));
        }
        castles.forEach((id,c)->{Rect r=c.bounds();prop.setProperty("castle."+id,r.x1()+","+r.z1()+","+r.x2()+","+r.z2());
            prop.setProperty("builders."+id,String.join(",",c.builders().stream().map(UUID::toString).toList()));});
        opinions.forEach((k,v)->prop.setProperty("opinion."+k,String.valueOf(v)));
        prop.setProperty("guardLaw",String.join(",",guardLaw));
        economies.forEach((id,old)->{var e=economy(id);prop.setProperty("economy."+id,e.population()+","+e.food()+","+e.timber()+","+e.ore()+","+e.treasury()+","+e.days());});
        villages.save(prop);
        offices.forEach((id,actor)->prop.setProperty("office."+id,actor));
        guards.forEach((id,set)->prop.setProperty("guards."+id,String.join(",",set.stream().map(UUID::toString).toList())));
        Path parent=path.toAbsolutePath().getParent();Files.createDirectories(parent);
        Path tmp=Files.createTempFile(parent,"realm-",".tmp");
        try{
            try(OutputStream out=Files.newOutputStream(tmp)){prop.store(out,"Britannia1066 state");}
            try{Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    public static Realm load(Geography map,Path path)throws IOException{
        Realm r=new Realm(map);if(!Files.exists(path))return r;
        Properties p=new Properties();try(InputStream in=Files.newInputStream(path)){p.load(in);}
        if(!"7".equals(p.getProperty("geography.version")))throw new IOException("旧版地理坐标不兼容，请使用全新测试服目录；旧存档不会被覆盖。");
        for(String id:map.titles().keySet())r.owners.put(id,p.getProperty("owner."+id,r.owner(id)));
        for(String k:p.stringPropertyNames()){
            if(k.startsWith("player.")&&k.endsWith(".name")){
                UUID id=UUID.fromString(k.split("\\.")[1]);String pre="player."+id+".";
                r.charters.put(id,Math.max(0,Math.min(2,Integer.parseInt(p.getProperty(pre+"charters","2")))));
                r.players.put(id,new Profile(id,p.getProperty(k),p.getProperty(pre+"origin",""),
                    Integer.parseInt(p.getProperty(pre+"coins","0")),Integer.parseInt(p.getProperty(pre+"prestige","0")),
                    p.getProperty(pre+"quest",""),Long.parseLong(p.getProperty(pre+"nextQuest","0"))));
            }else if(k.startsWith("castle.")){
                String id=k.substring(7);String[] a=p.getProperty(k).split(",");
                Rect rect=new Rect(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]));
                Set<UUID> b=new HashSet<>();String builders=p.getProperty("builders."+id,"");
                if(!builders.isEmpty())for(String u:builders.split(","))b.add(UUID.fromString(u));
                if(!map.containsCounty(id,rect))throw new IOException("Invalid saved castle "+id);
                r.castles.put(id,new Castle(rect,b));
            }else if(k.startsWith("economy.")){
                String id=k.substring(8);int[] a=Arrays.stream(p.getProperty(k).split(",")).mapToInt(Integer::parseInt).toArray();
                r.economies.put(id,new Economy(a[0],a[1],a[2],a[3],a[4],a[5]));
            }else if(k.startsWith("office.")){
                r.offices.put(k.substring(7),p.getProperty(k));
            }else if(k.startsWith("guards.")){
                Set<UUID> ids=new HashSet<>();String value=p.getProperty(k);
                if(!value.isEmpty())for(String id:value.split(","))ids.add(UUID.fromString(id));
                r.guards.put(k.substring(7),ids);
            }else if(k.startsWith("opinion.")){
                r.opinions.put(k.substring(8),Integer.parseInt(p.getProperty(k)));
            }
        }
        r.villages.load(p,r.economies);
        for(String key:p.stringPropertyNames()){
            if(key.startsWith("flag.")){
                String id=key.substring(5);if(map.title(id)!=null||r.villages.site(id)!=null)try{r.flags.put(id,Heraldry.decode(p.getProperty(key)));}catch(IllegalArgumentException e){throw new IOException("Invalid flag "+id,e);}
            }else if(key.startsWith("primary.")){
                UUID id=UUID.fromString(key.substring(8));String title=p.getProperty(key);
                if(ADVENTURER.equals(title)||r.isLord(id,title))r.primaryTitles.put(id,title);
            }else if(key.startsWith("demesne.")){
                UUID id=UUID.fromString(key.substring(8));String county=p.getProperty(key);
                if(r.isLord(id,county)&&r.withinHeldSuperior(id,county))r.demesnes.put(id,county);
            }
        }
        String laws=p.getProperty("guardLaw","");if(!laws.isEmpty())r.guardLaw.addAll(List.of(laws.split(",")));
        return r;
    }
}
