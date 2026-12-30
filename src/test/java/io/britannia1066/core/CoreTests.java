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
        String c="c_london",d="d_kent";
        check(g.counties().size()==46,"county count");
        var ve=new VillageEconomy(g);String kingdom=g.title(d).parent();
        check(ve.village(c).population()==12&&ve.village(c).capacity()==20,"village initial housing");
        check(ve.at(g.county(c).x(),g.county(c).z()).id().equals(c),"physical village radius");
        check(ve.at(g.county(c).x()+49,g.county(c).z())==null,"no countryside activity tax");
        ve.activity(c,true,10,100);
        check(ve.treasury(c).balance()==800,"count retains 80 percent");
        check(ve.treasury(d).balance()==170,"duke retains 85 percent of tribute");
        check(ve.treasury(kingdom).balance()==30,"king receives indirect tribute");
        check(ve.village(c).food()==82&&ve.village(c).harvests()==1,"physical harvest");
        ve.activity(c,false,1,1);
        check(ve.village(c).trades()==1,"physical trade");
        long total=ve.treasury(c).balance()+ve.treasury(d).balance()+ve.treasury(kingdom).balance();
        check(total==1010,"tax conservation and fractions");
        ve.infrastructure(c,6,12,120);ve.advanceDay();
        check(ve.village(c).population()>12,"housing and food trigger immigration");
        int pop=ve.village(c).population();ve.infrastructure(c,0,0,120);ve.advanceDay();
        check(ve.village(c).population()==pop,"insufficient housing stops immigration");
        ve.infrastructure(c,0,0,0);for(int i=0;i<30;i++)ve.advanceDay();
        check(ve.village(c).population()<pop,"food shortage reduces population");
        Properties model=new Properties();ve.save(model);var restored=new VillageEconomy(g);restored.load(model,Map.of());
        check(restored.village(c).equals(ve.village(c))&&restored.treasury(kingdom).equals(ve.treasury(kingdom)),"village and tribute persist");
        check(!r.withdraw(a,c,1).ok(),"adventurer cannot withdraw");

        int minHill=300,maxHill=0;
        for(int sx=-1500;sx<=-600;sx+=60)for(int sz=-5400;sz<=-4100;sz+=60){
            if(g.landAt(sx,sz)!=null){int height=g.elevation(sx,sz);minHill=Math.min(minHill,height);maxHill=Math.max(maxHill,height);}
        }
        check(maxHill-minHill>45,"highlands have significant relief");
        check(maxHill>130,"mountains above lowlands");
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
        r.save(temp);Realm loaded=Realm.load(g,temp);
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
        Files.deleteIfExists(temp);Files.deleteIfExists(temp.getParent());
        System.out.println("PASS: "+checks+" checks");
    }
}
