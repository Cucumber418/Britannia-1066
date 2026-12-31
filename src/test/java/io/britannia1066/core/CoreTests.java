package io.britannia1066.core;

import java.nio.file.*;
import java.util.*;
import static io.britannia1066.core.Geography.*;

public final class CoreTests {
    private static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        Geography g=new Geography();Realm r=new Realm(g);
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        r.register(a,"Alice");r.register(b,"Bob");
        String c="c_durham",d="d_northumbria";
        check(g.counties().size()==46,"county count");
        check(g.settlements().size()>g.counties().size()*2,"scattered secondary settlements");
        for(var site:g.settlements())check(g.countyAt(site.x(),site.z()).id().equals(site.county())&&g.settlementAt(site.x(),site.z()).id().equals(site.id()),"village geographical ownership "+site.id());
        int lakes=0;for(var lake:Terrain.LAKES)if(Terrain.lake(g,lake.x(),lake.z())!=null){lakes++;check(g.elevation(lake.x(),lake.z())<lake.surface(),"lake basin below level");}
        check(lakes>=4,"real lake basins");
        Set<Ecology.Zone> zones=EnumSet.noneOf(Ecology.Zone.class);for(int x=-3300;x<3100;x+=100)for(int z=-4700;z<4200;z+=100)zones.add(Ecology.zone(g,x,z,g.elevation(x,z)));
        check(zones.size()>=9&&zones.contains(Ecology.Zone.FOREST)&&zones.contains(Ecology.Zone.OCEAN),"diverse biomes");
        Residents residents=new Residents();List<Workplaces.Post> jobs=List.of(new Workplaces.Post("b@0","b",Residents.Job.BUILDER,"Builder"),new Workplaces.Post("f@0","f",Residents.Job.FARMER,"Farm"),new Workplaces.Post("g@0","g",Residents.Job.GUARD,"Guard"),new Workplaces.Post("g@1","g",Residents.Job.GUARD,"Guard2"));
        residents.reconcile(c,12,jobs);check(residents.person(c,0,12).job()==Residents.Job.BUILDER&&residents.person(c,1,12).job()==Residents.Job.FARMER&&residents.person(c,2,12).job()==Residents.Job.GUARD,"first three posts");
        var person=residents.person(c,1,12);int aptitude=person.aptitude(Residents.Job.FARMER);
        check(!person.name().isBlank()&&aptitude>=35&&aptitude<=100,"stable name and aptitude");
        int farmBefore=residents.output(c,12).food();residents.energy(person,-100);
        check(residents.person(c,1,12).stamina()==0&&residents.output(c,12).food()<farmBefore,"exhaustion reduces production");
        residents.energy(person,100);check(residents.person(c,1,12).stamina()==100,"rest restores stamina");
        check(!residents.assignPost(c,1,12,"missing",jobs)&&!residents.assignPost(c,1,12,"g@0",jobs),"cannot assign missing or occupied job");
        check(residents.assignPost(c,3,12,"",jobs)&&residents.assignPost(c,1,12,"g@1",jobs)&&residents.person(c,1,12).job()==Residents.Job.GUARD,"vacant post assignment");
        residents.hunger(person,-67);check(residents.person(c,1,12).hunger()==33,"hunger drain");residents.hunger(person,30);check(residents.person(c,1,12).hunger()==63,"meal restores hunger");
        check(residents.output(c,12).food()<farmBefore&&residents.output(c,12).guard()>0,"profession output changes");
        Properties rp=new Properties();residents.save(rp);Residents rr=new Residents();rr.load(rp);check(rr.person(c,1,12).equals(residents.person(c,1,12)),"resident save persistence");
        Backpack bag=residents.pack(person);
        check(bag.add("OAK_LOG",130,64)==130&&bag.contents().size()==3,"36-slot stack splitting");
        check(bag.take("OAK_LOG",65)==65&&bag.count("OAK_LOG")==65,"exact material removal");
        check(bag.add("WATER_BUCKET",40,1)==34&&bag.contents().size()==36,"unstackable items occupy slots");
        check(bag.add("OAK_PLANKS",1,64)==0,"full pack rejects excess");
        Properties inventorySave=new Properties();residents.save(inventorySave);Residents inventoryReload=new Residents();inventoryReload.load(inventorySave);
        check(inventoryReload.pack(person).contents().equals(bag.contents()),"backpack persistence");
        check(inventoryReload.remove(c,person.slot(),12)&&inventoryReload.pack(person).empty(),"dead resident pack cleared");
        Workplaces works=new Workplaces();works.mode(c,Workplaces.GuardMode.NON_FRIENDLY);works.zone(c,"wood",new Workplaces.Zone(1,2,5,7));works.mine(c,"mine",36,400);works.anchor(c,new Workplaces.Anchor("b",Construction.Type.WORKSHOP,10,70,20,1,1));works.toggleFriend(c,a);
        Properties ws=new Properties();works.save(ws);Workplaces loadedWorks=new Workplaces();loadedWorks.load(ws);
        check(loadedWorks.mode(c)==Workplaces.GuardMode.NON_FRIENDLY&&loadedWorks.zone(c,"wood").width()==5&&loadedWorks.mine(c,"mine").progress()==36&&loadedWorks.friendly(c,a)&&loadedWorks.anchor(c,"b")!=null,"persistent worksite state");
        check(Construction.cost(Construction.Type.MINE).containsKey("CHEST")&&Construction.cost(Construction.Type.WOODCAMP).containsKey("CHEST"),"worksite blueprints include chest");
        Construction queue=new Construction();
        check(queue.enqueue(c,Construction.Type.COTTAGE,Construction.Style.STONE,100,70,100),"construction order");
        check(!queue.enqueue(c,Construction.Type.FARM,Construction.Style.THATCH,101,70,101),"reject overlapping plot");
        for(var type:Construction.Type.values())for(var style:Construction.Style.values()){
            var materials=Construction.cost(type,style);
            check(!materials.containsKey("HAY_BLOCK")&&!materials.containsKey("DEEPSLATE_TILES")&&!materials.containsKey("SMITHING_TABLE"),"simple initial ingredients "+type);
            if(type.farm())check(Workplaces.job(type)==Residents.Job.FARMER&&materials.getOrDefault("WATER_BUCKET",0)<=1,"farm job and irrigation "+type);
        }
        var grade=Construction.grade(List.of(new Construction.Column(0,0,65),new Construction.Column(1,0,68),new Construction.Column(2,0,66)),66,6);
        check(grade!=null&&grade.y()>=65&&grade.y()<=68&&grade.work().stream().anyMatch(q->q.block().equals("GRADE_CUT")),"grade a non-flat plot");
        check(Construction.grade(List.of(new Construction.Column(0,0,60),new Construction.Column(1,0,70)),65,6)==null,"reject extreme cliff");
        check(queue.manual("manual",Construction.Type.COTTAGE,Construction.Style.THATCH,0,70,0)&&queue.current("manual")==null,"manual claim does not block AI queue");
        var manual=queue.orders("manual").get(0);queue.confirmManual("manual",manual,List.of(new Construction.Placement(0,0,0,"MANUAL_AREA","")));check(queue.orders("manual").get(0).complete(),"manual confirmation");
        var order=queue.current(c);check(Construction.cost(order.type(),order.style()).containsKey("COBBLESTONE"),"stone style material list");
        check(!Construction.cost(Construction.Type.COTTAGE,Construction.Style.TIMBER).equals(Construction.cost(Construction.Type.COTTAGE,Construction.Style.THATCH)),"distinct style requirements");
        queue.replace(c,order.step());Properties cp=new Properties();queue.save(cp);Construction cq=new Construction();cq.load(cp);check(cq.current(c).progress()==1&&cq.current(c).style()==Construction.Style.STONE,"construction persistence");

        check(g.title("c_wessex").parent().equals("k_england")&&g.capital("k_england").equals("c_wessex"),"royal county belongs directly to the kingdom");
        check(!r.exists("k_england")&&!r.exists("d_kent")&&r.owner("c_york").equals(r.owner(d))&&r.owner("c_wessex").equals("npc:c_wessex"),"only existing duke holds opening capital");
        check(Construction.Style.ENGLISH.allowed("k_england")&&!Construction.Style.ENGLISH.allowed("k_scotland")&&Construction.Style.SCOTTISH.allowed("k_scotland"),"regional style restrictions");
        var rotated=Construction.rotate(Construction.blueprint(Construction.Type.COTTAGE,Construction.Style.ENGLISH),1);
        check(rotated.stream().anyMatch(p->p.block().equals("DOOR_BOTTOM_WEST")&&p.dx()==-3&&p.dz()==0),"rotated door and footprint");
        check(Construction.rotate(rotated,3).stream().anyMatch(p->p.block().equals("DOOR_BOTTOM_SOUTH")&&p.dx()==0&&p.dz()==3),"four turns restore facing");
        check(queue.enqueue("claim",Construction.Type.COTTAGE,Construction.Style.ENGLISH,0,70,0,rotated,5,4,1,false),"custom rectangle");
        check(!queue.enqueue("claim",Construction.Type.FARM,Construction.Style.THATCH,5,70,0),"overlapping claimed margin rejected");
        Properties rotatedSave=new Properties();queue.save(rotatedSave);Construction rotatedLoad=new Construction();rotatedLoad.load(rotatedSave);check(rotatedLoad.current("claim").halfX()==5&&rotatedLoad.current("claim").rotation()==1,"rotation/claim persistence");
        for(var type:Construction.Type.values())for(var style:Construction.Style.values()){
            Set<String> positions=new HashSet<>();for(var p:Construction.blueprint(type,style))check(positions.add(p.dx()+","+p.dy()+","+p.dz()),"blueprint has unique cells "+type);
        }
        var ve=new VillageEconomy(g);String kingdom=g.title(d).parent();
        VillageEconomy physicalModel=new VillageEconomy(g);int beforePhysical=physicalModel.village(c).population();physicalModel.physicalFood(c,0);physicalModel.advanceDay();
        check(physicalModel.village(c).population()==beforePhysical&&physicalModel.village(c).food()==0,"loaded village does not double-consume abstract food or kill residents");
        physicalModel.unload(c);physicalModel.advanceDay();check(physicalModel.village(c).food()>=0,"unloaded daily model resumes");
        for(var site:g.settlements()){var v=ve.village(site.id());check(v.population()==v.beds()&&ve.posts(site.id()).size()==v.population(),"natural village population bed post equality "+site.id());check(site.name().contains("(")&&site.name().endsWith(")"),"bilingual location "+site.id());}
        var londonPlan=g.layout("c_london");var localPlan=g.layout(c);
        int initialPop=ve.village(c).population(),initialFood=ve.village(c).food();
        check(initialPop==localPlan.population()&&ve.village(c).capacity()==localPlan.beds()&&ve.village(c).plots()==localPlan.plots(),"initial economy uses physical buildings and fields");
        int farms=0,homes=0;Set<Integer> counts=new HashSet<>();
        for(var site:g.settlements()){
            var layout=g.layout(site.id());counts.add(layout.houses());
            if(layout.kind()==SettlementLayout.Kind.FARMSTEAD){farms++;check(layout.houses()<=2,"farmstead has at most two cottages");}
            if(site.primary())check(layout.manor()!=null&&r.castle(site.id()).bounds().equals(layout.manor().bounds()),"castle follows actual manor "+site.id());
            for(var bld:layout.buildings()){
                var bounds=bld.bounds();homes++;
                for(int bx=bounds.x1();bx<=bounds.x2();bx++)for(int bz=bounds.z1();bz<=bounds.z2();bz++)
                    check(g.landAt(bx,bz)!=null&&Terrain.lake(g,bx,bz)==null&&!Terrain.river(bx,bz)&&g.elevation(bx,bz)==bld.floor(),"dry level house "+site.id());
            }
            for(var field:layout.fields())for(int bx=field.x1();bx<=field.x2();bx++)for(int bz=field.z1();bz<=field.z2();bz++)
                check(g.landAt(bx,bz)!=null&&Terrain.lake(g,bx,bz)==null&&!Terrain.river(bx,bz)&&g.elevation(bx,bz)==field.floor(),"dry farm "+site.id());
        }
        check(farms>=120&&g.settlements().size()>=220&&counts.size()>=5&&londonPlan.houses()>=5,"settlement scale variety");
        int londonRiver=0;
        for(int xx=g.county("c_london").x()-60;xx<=g.county("c_london").x()+60;xx++)for(int zz=g.county("c_london").z()-60;zz<=g.county("c_london").z()+60;zz++)
            if(Terrain.river(xx,zz)){londonRiver++;check(Terrain.settlement(g,xx,zz)==null||!londonPlan.entranceOrPlot(xx,zz),"Thames channel not occupied");}
        check(londonRiver>100&&g.county("c_london").z()<ReliefGrid.z(51.51),"London lies north of flowing Thames and near it");
        System.out.println("Settlement plan: "+g.settlements().size()+" sites; "+farms+" farmsteads; "+homes+" buildings; "+londonRiver+" Thames channel columns near London");
        check(ve.at(g.county(c).x(),g.county(c).z()).id().equals(c),"physical village radius");
        check(ve.at(g.county(c).x()+49,g.county(c).z())==null,"no countryside activity tax");
        ve.activity(c,true,10,100);
        check(ve.treasury(c).balance()==800,"count retains 80 percent");
        check(ve.treasury(d).balance()==200,"sovereign duke retains full tribute");
        check(ve.treasury(kingdom).balance()==0,"unformed kingdom receives no tribute");
        var hamlet=ve.countySites(c).stream().filter(s->!s.primary()).findFirst().orElseThrow();
        VillageEconomy independent=new VillageEconomy(g);independent.activity(hamlet.id(),true,1,100);
        check(independent.treasury(c).balance()==800,"secondary village taxes county");
        check(independent.claim(a,hamlet.id())&&independent.owned(a)==1,"village ownership");
        check(!independent.claim(b,hamlet.id()),"no takeover of player property");
        check(ve.village(c).food()==initialFood+10&&ve.village(c).harvests()==1,"physical harvest");
        ve.activity(c,false,1,1);
        check(ve.village(c).trades()==1,"physical trade");
        long total=ve.treasury(c).balance()+ve.treasury(d).balance()+ve.treasury(kingdom).balance();
        check(total==1010,"tax conservation and fractions");
        ve.infrastructure(c,12,initialPop+4,180);ve.advanceDay();
        check(ve.village(c).population()>initialPop,"housing and food trigger immigration");
        int pop=ve.village(c).population();ve.infrastructure(c,0,0,120);ve.advanceDay();
        check(ve.village(c).population()==0,"one bed per resident, no population beyond available beds");
        ve.infrastructure(c,0,0,0);for(int i=0;i<30;i++)ve.advanceDay();
        check(ve.village(c).population()<pop,"food shortage or housing shortage reduces population");
        Properties model=new Properties();ve.save(model);var restored=new VillageEconomy(g);restored.load(model,Map.of());
        check(restored.village(c).equals(ve.village(c))&&restored.treasury(kingdom).equals(ve.treasury(kingdom)),"village and tribute persist");
        check(!r.withdraw(a,c,1).ok(),"adventurer cannot withdraw");
        var local=new VillageEconomy(g);var home=local.buildings(c).stream().filter(x->x.type()==Construction.Type.COTTAGE).findFirst().orElseThrow();
        check(home.level()==1&&home.upgradePlan().stream().anyMatch(x->x.block().startsWith("BED_FOOT")),"physical bed upgrade");
        check(local.construction().upgrade(c,home)&&!local.construction().upgrade(c,home),"one pending upgrade per building");
        var up=local.construction().current(c);check(up.upgrade()&&up.tier()==2&&up.target().equals(home.id()),"upgrade linked to building");
        while(!up.complete()){up=up.step();local.construction().replace(c,up);}
        var upgraded=local.building(c,home.id());check(upgraded.level()==2&&upgraded.capacity()==home.capacity()+1,"finished home upgrade adds bed capacity");
        Properties upgradeModel=new Properties();local.save(upgradeModel);var reloaded=new VillageEconomy(g);reloaded.load(upgradeModel,Map.of());
        check(reloaded.building(c,home.id()).level()==2,"building upgrade persisted");
        var dead=local.residents().people(c,local.village(c).population()).get(0);int beforeDeath=local.village(c).population();
        check(local.residentDeath(c,dead.slot())&&local.village(c).population()==beforeDeath-1&&!local.residentDeath(c,dead.slot()),"resident death exact and idempotent");
        check(local.residents().person(c,dead.slot(),local.village(c).population())==null,"dead identity absent");
        local.infrastructure(c,12,beforeDeath+3,180);local.advanceDay();
        check(local.residents().person(c,dead.slot(),local.village(c).population())==null,"immigration never reuses dead identity");
        Realm freeRealm=new Realm(g);freeRealm.register(a,"A");freeRealm.chooseOrigin(a,c);
        var freeTargets=freeRealm.villages().sites().stream().filter(site->!site.primary()).limit(2).toList();
        check(freeRealm.freeCharter(a)&&freeRealm.claimVillage(a,freeTargets.get(0).id()).ok(),"first claim free with zero wealth");
        check(freeRealm.profile(a).coins()==0&&freeRealm.charters(a)==1&&!freeRealm.freeCharter(a),"free charter consumes one use");
        check(!freeRealm.claimVillage(a,freeTargets.get(1).id()).ok()&&freeRealm.charters(a)==1,"second claim requires wealth");
        check(order.step().rewind(0).progress()==0,"blueprint verification can rewind");
        check(r.charters(a)==2,"two new settlement charters");check(r.spendCharter(a)&&r.spendCharter(a)&&!r.spendCharter(a),"charters cannot exceed two uses");
        check(queue.enqueue("wall",Construction.Type.WALL,Construction.Style.STONE,100,70,100)&&queue.enqueue("wall",Construction.Type.WALL,Construction.Style.STONE,109,70,100),"adjacent wall segments");
        check(Construction.halfX(Construction.Type.WALL_NS,Construction.Style.STONE)==0&&Construction.halfZ(Construction.Type.WALL_NS,Construction.Style.STONE)==4&&queue.enqueue("wall",Construction.Type.WALL_NS,Construction.Style.STONE,104,70,105),"north-south wall joins horizontal wall");

        int minHill=300,maxHill=0;
        for(double lon=-6.5;lon<=-3.0;lon+=.07)for(double lat=56.2;lat<=58.0;lat+=.07){
            int sx=ReliefGrid.x(lon),sz=ReliefGrid.z(lat);
            if(g.landAt(sx,sz)!=null){int height=g.elevation(sx,sz);minHill=Math.min(minHill,height);maxHill=Math.max(maxHill,height);}
        }
        check(maxHill-minHill>65,"real highlands have significant relief");
        check(maxHill>140,"mountains above lowlands");
        check(g.landAt(ReliefGrid.x(-.13),ReliefGrid.z(51.50)).equals("britain"),"London geographic position");
        check(g.landAt(ReliefGrid.x(-6.26),ReliefGrid.z(53.35)).equals("ireland"),"Dublin geographic position");
        check(g.landAt(ReliefGrid.x(1.85),ReliefGrid.z(50.96))==null,"continental Europe excluded");
        check(g.landAt(ReliefGrid.x(-7.0),ReliefGrid.z(56.0))==null,"Atlantic is sea");
        Random sample=new Random(1066);int maxStep=0,steep=0;
        for(int i=0;i<100000;i++){
            int xx=sample.nextInt(10000)-5000,zz=sample.nextInt(10000)-5000,h=g.elevation(xx,zz);
            int step=Math.max(Math.abs(h-g.elevation(xx+1,zz)),Math.abs(h-g.elevation(xx,zz+1)));maxStep=Math.max(maxStep,step);if(step>3)steep++;
        }
        System.out.println("Terrain gradient sample: worst "+maxStep+" blocks; >3 blocks: "+steep);
        check(maxStep<=5&&steep<40,"no isolated vertical terrain walls");
        check(Terrain.settlement(g,g.county(c).x(),g.county(c).z())!=null,"settlement plan");
        int cave=0,stone=0;Set<Terrain.Ore> ores=new HashSet<>();
        for(int sx=0;sx<100;sx+=2)for(int sz=0;sz<100;sz+=2)for(int sy=-55;sy<60;sy+=2){
            if(Terrain.cave(sx,sy,sz,100,false))cave++;else stone++;ores.add(Terrain.ore(sx,sy,sz));
        }
        check(cave>500&&stone>cave*3,"caverns and solid rock");
        check(ores.containsAll(EnumSet.allOf(Terrain.Ore.class)),"all mineral types");
        check(Atlas.politicalGroup(g,g.county(c),0).equals(c),"county view");
        check(Atlas.politicalGroup(g,g.county(c),1).equals(d),"duchy view");
        check(Atlas.politicalGroup(g,g.county(c),3).equals("k_england"),"kingdom cap");
        for(Atlas.Mode mode:Atlas.Mode.values())check(Atlas.render(g,r,mode,0,Atlas.CENTER_X,Atlas.CENTER_Z).getWidth()==128,"atlas render "+mode);

        check(g.countyAt(g.county(c).x(),g.county(c).z()).id().equals(c),"county lookup");
        check(g.countyAt(100000,100000)==null,"sea");
        for(County k:g.counties())check(g.countyAt(k.x(),k.z()).id().equals(k.id()),"seed ownership "+k.id());
        check(r.chooseOrigin(a,c).ok(),"origin");
        check(!r.chooseOrigin(a,"c_kent").ok(),"origin immutable");
        check(r.chooseOrigin(b,c).ok(),"second origin");
        check(!r.petition(a,c).ok(),"no easy grant");
        check(!r.grant(b,c,a).ok(),"non-superior rejected");
        long now=1000;
        for(int i=0;i<4;i++){
            check(r.acceptQuest(a,c,now).ok(),"accept");
            check(!r.acceptQuest(a,c,now).ok(),"duplicate quest");
            check(!r.completeQuest(a,"c_kent",now).ok(),"wrong county");
            check(r.completeQuest(a,c,now).ok(),"complete");
            check(!r.completeQuest(a,c,now).ok(),"duplicate reward");
            if(i<3)check(!r.acceptQuest(a,c,now).ok(),"cooldown");
            now+=60_001;
        }
        check(r.profile(a).prestige()==100,"prestige");
        check(r.opinion(r.owner(d),Realm.actor(a))==12,"ducal opinion");
        check(r.petition(a,c).ok(),"NPC grant");
        check(r.isLord(a,c),"holder changes");
        check(r.opinion("npc:"+c,Realm.actor(a))==-40,"former ruler grievances after earlier quest goodwill");
        int x=g.county(c).x(),z=g.county(c).z();
        Rect rect=new Rect(x-10,z-10,x+10,z+10);
        check(!r.defineCastle(b,c,rect).ok(),"non lord cannot define castle");
        check(!r.defineCastle(a,c,new Rect(x-100,z-100,x+100,z+100)).ok(),"area cap");
        check(r.defineCastle(a,c,rect).ok(),"define");
        check(r.protectedBlock(x,z),"protected");
        check(r.canBuild(a,x,z),"lord build");
        check(!r.canBuild(b,x,z),"stranger denied");
        check(r.canBuild(b,x+11,z),"free area");
        check(r.allowBuilder(a,c,b,true).ok()&&r.canBuild(b,x,z),"authorize");
        check(r.allowBuilder(a,c,b,false).ok()&&!r.canBuild(b,x,z),"revoke");
        check(r.toggleGuardLaw(a,c,true).ok()&&r.guardLaw(c),"law");
        var before=r.economy(c);
        r.advanceDay();
        check(r.economy(c).food()>before.food(),"offline agricultural production");
        check(r.economy(c).treasury()>before.treasury(),"tax revenue");
        check(!r.appoint(b,c,Realm.Office.MILITARY,a).ok(),"non-holder appointment rejected");
        check(r.appoint(a,c,Realm.Office.MILITARY,b).ok(),"appoint player");
        check(r.office(c,Realm.Office.MILITARY).equals(Realm.actor(b)),"office holder");
        UUID guard=UUID.randomUUID();
        check(r.addGuard(a,c,guard)&&r.isGuard(c,guard),"guard registered");
        for(int i=0;i<4;i++)check(r.addGuard(a,c,UUID.randomUUID()),"guard slot");
        check(!r.addGuard(a,c,UUID.randomUUID()),"guard cap");
        Path temp=Files.createTempDirectory("britannia-test").resolve("realm.properties");
        r.save(temp);Realm loaded=Realm.load(g,temp);check(loaded.charters(a)==0,"consumed charters persist across restart");
        check(loaded.owner(c).equals(Realm.actor(a)),"persistent title");
        check(loaded.profile(a).coins()==160,"persistent reward");
        check(!loaded.canBuild(b,x,z)&&loaded.canBuild(a,x,z),"persistent castle");
        check(loaded.guardLaw(c),"persistent law");
        check(loaded.guardCount(c)==5&&loaded.isGuard(c,guard),"persistent guards");
        check(loaded.economy(c).days()==1,"persistent economy");
        check(loaded.office(c,Realm.Office.MILITARY).equals(Realm.actor(b)),"persistent office");
        check(loaded.opinion("npc:"+c,Realm.actor(a))==-40,"persistent opinion");
        check(loaded.villages().village(c).equals(r.villages().village(c)),"realm village persist");
        check(loaded.villages().treasury(d).equals(r.villages().treasury(d)),"ducal treasury persist");
        check(!loaded.withdraw(b,c,1).ok(),"non-lord cannot withdraw");
        long balance=loaded.villages().treasury(c).balance();int wallet=loaded.profile(a).coins();
        check(loaded.withdraw(a,c,1).ok()&&loaded.profile(a).coins()==wallet+1&&loaded.villages().treasury(c).balance()==balance-100,"authorized withdrawal transfers money");
        check(!loaded.withdraw(a,c,Integer.MAX_VALUE).ok(),"withdrawal overdraft and overflow rejected");
        // Flags must survive a save and sovereignty change, and only owners may edit them.
        Heraldry custom=new Heraldry(2,9,3,6,8,0);check(Heraldry.decode(custom.encode()).equals(custom),"flag network codec");
        boolean invalid=false;try{Heraldry.decode("2,9,99,6,8,0");}catch(IllegalArgumentException e){invalid=true;}check(invalid,"reject invalid flag index");
        check(!r.designFlag(b,c,custom).ok(),"non-owner cannot set flag");
        check(r.designFlag(a,c,custom).ok()&&r.flag(c).equals(custom),"owner can set flag");
        check(r.primaryTitle(a).equals(c)&&r.primaryName(a).contains("伯爵"),"default highest held title");
        check(!r.setPrimaryTitle(b,c).ok(),"cannot impersonate holder");
        check(r.setPrimaryTitle(a,Realm.ADVENTURER).ok()&&r.primaryName(a).contains("冒险者"),"select adventurer display");
        check(!r.selectDemesne(a,c).ok(),"count cannot choose direct holding");
        Realm duke=new Realm(g);UUID lord=UUID.randomUUID(),vassal=UUID.randomUUID();
        duke.register(lord,"Duke");duke.chooseOrigin(lord,c);duke.register(vassal,"Vassal");duke.chooseOrigin(vassal,c);
        long clock=1_000_000;
        for(int j=0;j<16;j++){check(duke.acceptQuest(lord,c,clock).ok(),"ducal progression task");check(duke.completeQuest(lord,c,clock).ok(),"ducal progression reward");clock+=60_001;}
        check(duke.petition(lord,d).ok(),"earn duchy through ancestor goodwill");
        check(duke.primaryTitle(lord).equals(d),"default duke primary");
        check(!duke.selectDemesne(lord,"c_kent").ok(),"outside legal superior domain rejected");
        check(duke.selectDemesne(lord,c).ok()&&duke.isLord(lord,c)&&duke.demesne(lord).equals(c),"duke directly owns chosen county");
        check(!duke.selectDemesne(lord,"c_northumberland").ok(),"no second free direct holding");
        check(duke.setPrimaryTitle(lord,c).ok()&&duke.primaryTitle(lord).equals(c),"choose owned lower title");
        check(duke.designFlag(lord,c,custom).ok(),"direct lord designs flag");
        duke.save(temp);Realm saved=Realm.load(g,temp);check(saved.flag(c).equals(custom)&&saved.primaryTitle(lord).equals(c)&&saved.demesne(lord).equals(c),"flag/primary/demesne persistence");
        check(saved.grant(lord,c,vassal).ok()&&saved.demesne(lord).isEmpty()&&saved.primaryTitle(lord).equals(d),"losing county clears direct and primary");
        check(saved.flag(c).equals(custom)&&!saved.designFlag(lord,c,Heraldry.defaultFor(c)).ok(),"flag stays with land, old lord cannot edit");
        check(!saved.selectDemesne(lord,c).ok(),"direct selection cannot evict another player");
        check(new Realm(g).owner("c_perth").equals("npc:c_perth"),"royal seat remains independent until kingdom exists");
        Realm founding=new Realm(g);UUID founder=UUID.randomUUID();founding.register(founder,"Founder");founding.chooseOrigin(founder,"c_norfolk");
        long date=10_000_000;for(String land:List.of("c_norfolk","c_suffolk")){for(int i=0;i<14;i++){check(founding.acceptQuest(founder,land,date).ok()&&founding.completeQuest(founder,land,date).ok(),"founding progression");date+=60_001;}check(founding.petition(founder,land).ok(),"independent county local acclaim");if(land.equals("c_norfolk"))check(!founding.form(founder,"d_anglia").ok(),"exactly half not over sixty percent");}
        check(founding.form(founder,"d_anglia").ok()&&founding.exists("d_anglia")&&founding.isLord(founder,"d_anglia")&&founding.liege("c_norfolk").equals("d_anglia"),"form duchy with >60% counties and prestige");
        check(founding.profile(founder).prestige()==100&&!founding.form(founder,"d_anglia").ok(),"600 prestige charged exactly once");
        founding.villages().activity("c_norfolk",false,1,100);check(founding.villages().treasury("d_anglia").balance()==200&&founding.villages().treasury("k_england").balance()==0,"formation activates only real tax chain");
        founding.save(temp);Realm founded=Realm.load(g,temp);check(founded.exists("d_anglia")&&!founded.exists("k_england"),"formation persistence");
        check(founded.politicalGroup("c_norfolk",Rank.KINGDOM).equals("d_anglia")&&founded.politicalGroup("c_london",Rank.KINGDOM).equals("c_london"),"political map does not invent sovereigns");
        var villageId=g.settlements().stream().filter(site->!site.primary()&&g.layout(site.id()).houses()==1).findFirst().orElseThrow().id();
        VillageEconomy levels=new VillageEconomy(g);var tiny=levels.buildings(villageId).get(0);check(levels.centerLevel(villageId)==1&&!levels.requestUpgrade(villageId,tiny,false),"level one center prevents upgrade");
        Realm fiscal=new Realm(g);UUID taxpayer=UUID.randomUUID();fiscal.register(taxpayer,"Owner");fiscal.chooseOrigin(taxpayer,c);
        check(fiscal.claimVillage(taxpayer,hamlet.id()).ok(),"own village for private taxes");
        fiscal.villages().activity(hamlet.id(),false,1,100);
        check(fiscal.profile(taxpayer).coins()==8&&fiscal.villages().treasury(c).income()==200,"private net tax income and lord levy");
        long oldBalance=loaded.villages().treasury(c).balance();int oldWallet=loaded.profile(a).coins();
        check(loaded.deposit(a,c,1).ok()&&loaded.profile(a).coins()==oldWallet-1&&loaded.villages().treasury(c).balance()==oldBalance+100,"deposit transfers exact sum without tax");
        check(!loaded.deposit(b,c,1).ok()&&!loaded.deposit(a,c,Integer.MAX_VALUE).ok(),"deposit access and balance checks");
        Files.deleteIfExists(temp);Files.deleteIfExists(temp.getParent());
        satelliteChecks();
        System.out.println("PASS: "+checks+" checks");
    }
    private static void satelliteChecks()throws Exception{
        Path tmp=Files.createTempDirectory("britannia-satellite-test");
        try{
            check(SatelliteTiles.tile(-1,-8).equals(new SatelliteTiles.Cell(-1,-1))&&SatelliteTiles.offset(-1)==112&&SatelliteTiles.offset(-8)==0,"negative chunk tile coordinates");
            check(!SatelliteTiles.inBounds(1000,1000)&&SatelliteTiles.inBounds(-40,-40),"atlas extent");
            String[] colors=new String[256];Arrays.fill(colors,"GRASS_BLOCK");int[] height=new int[256];Arrays.fill(height,65);
            int[] grass=SatelliteTiles.raster(colors,height);colors[0]="COBBLESTONE";colors[1]="WATER";colors[2]="OAK_LEAVES";height[0]=70;
            int[] built=SatelliteTiles.raster(colors,height);
            check(grass[0]!=built[0]&&built[1]!=built[2]&&(built[0]>>>24)==255,"material rendering and relief");
            SatelliteTiles tiles=new SatelliteTiles(tmp);var chunk=new SatelliteTiles.Cell(-1,-1);var key=SatelliteTiles.tile(-1,-1);
            tiles.update(Map.of(chunk,grass));
            var image=javax.imageio.ImageIO.read(tiles.path(key).toFile());
            check(image.getRGB(112,112)==grass[0]&&image.getRGB(0,0)==0,"exact block pixel and transparent unexplored chunk");
            byte[] manifest=tiles.manifest().clone();tiles.update(Map.of(chunk,grass));check(Arrays.equals(manifest,tiles.manifest()),"unchanged tile keeps revision");
            tiles.update(Map.of(chunk,built));image=javax.imageio.ImageIO.read(tiles.path(key).toFile());
            check(image.getRGB(112,112)==built[0]&&!Arrays.equals(manifest,tiles.manifest()),"construction updates real tile");
            check(Files.isRegularFile(tiles.overviewPath()),"overview PNG published");
            var reopened=new SatelliteTiles(tmp);check(new String(reopened.manifest(),java.nio.charset.StandardCharsets.UTF_8).contains("[-1,-1,")&&javax.imageio.ImageIO.read(reopened.path(key).toFile()).getRGB(112,112)==built[0],"persistent satellite cache");
            reopened.update(Map.of(new SatelliteTiles.Cell(-2,-2),grass));
            image=javax.imageio.ImageIO.read(reopened.path(key).toFile());check(image.getRGB(96,96)==grass[0]&&image.getRGB(112,112)==built[0],"adjacent chunks merge without erasing previously mapped terrain");
            reopened.update(Map.of(chunk,grass));check(javax.imageio.ImageIO.read(reopened.path(key).toFile()).getRGB(112,112)==grass[0],"demolition updates surface");
        }finally{try(var files=Files.walk(tmp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
