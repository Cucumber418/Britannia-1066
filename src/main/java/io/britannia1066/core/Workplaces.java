package io.britannia1066.core;

import java.util.*;
import static io.britannia1066.core.Residents.Job;

/** Registered workplaces, shared delivery rules, and persistent worksite configuration. */
public final class Workplaces {
    public record Post(String id,String building,Job job,String name){}
    public record Anchor(String id,Construction.Type type,int x,int y,int z,int rx,int rz){
        String encode(){return type+","+x+","+y+","+z+","+rx+","+rz;}
        static Anchor decode(String id,String value){String[] a=value.split(",");return new Anchor(id,Construction.Type.valueOf(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]));}
        public Construction.Building building(){return new Construction.Building(id,type,type.label+"（初始）",x,y,z,rx,rz,0,0,1);}
    }
    public record Zone(int x1,int z1,int x2,int z2){
        public Zone{if(x1>x2||z1>z2)throw new IllegalArgumentException();}
        public boolean contains(int x,int z){return x>=x1&&x<=x2&&z>=z1&&z<=z2;}
        public int width(){return x2-x1+1;}public int depth(){return z2-z1+1;}
        String encode(){return x1+","+z1+","+x2+","+z2;}
        static Zone decode(String v){String[] a=v.split(",");return new Zone(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]));}
    }
    public record Mine(int progress,long lastOutput){public int percent(){return progress*100/MINE_BLOCKS;}}
    public static final int MINE_SIZE=3,MINE_DEPTH=16,MINE_BLOCKS=MINE_SIZE*MINE_SIZE*MINE_DEPTH;
    public enum GuardMode{MONSTERS("仅怪物"),HOSTILE("怪物＋敌对玩家"),NON_FRIENDLY("怪物＋非友好玩家");public final String label;GuardMode(String label){this.label=label;}}
    private final Map<String,Map<String,Anchor>> anchors=new HashMap<>();
    private final Map<String,Zone> zones=new HashMap<>();
    private final Map<String,Mine> mines=new HashMap<>();
    private final Map<String,GuardMode> modes=new HashMap<>();
    private final Map<String,Set<UUID>> friends=new HashMap<>();
    private final Set<String> disabled=new HashSet<>();
    public boolean active(String village,String building){return !disabled.contains(village+"|"+building);}
    public void active(String village,String building,boolean active){String key=village+"|"+building;if(active)disabled.remove(key);else disabled.add(key);}
    public static Job job(Construction.Type type){return switch(type){case FARM,CARROT_FARM,POTATO_FARM,BEET_FARM,PUMPKIN_FARM,MELON_FARM,CANE_FARM,BERRY_FARM->Job.FARMER;case WORKSHOP->Job.BUILDER;case GUARDHOUSE->Job.GUARD;case STOREHOUSE->Job.HAULER;case WOODCAMP->Job.WOODCUTTER;case MINE->Job.MINER;default->Job.UNEMPLOYED;};}
    public static List<Post> posts(List<Construction.Building> buildings){
        List<Post> out=new ArrayList<>();
        for(var b:buildings){Job job=job(b.type());if(job==Job.UNEMPLOYED)continue;
            int n=Math.max(1,b.level());for(int i=0;i<n;i++)out.add(new Post(b.id()+"@"+i,b.id(),job,b.name()+" #"+(i+1)));
        }
        out.sort(Comparator.comparingInt((Post p)->p.job().ordinal()).thenComparing(Post::id));return List.copyOf(out);
    }
    public Anchor anchor(String village,String id){return anchors.getOrDefault(village,Map.of()).get(id);}
    public void anchor(String village,Anchor a){anchors.computeIfAbsent(village,k->new LinkedHashMap<>()).put(a.id(),a);}
    public List<Anchor> anchors(String village){return List.copyOf(anchors.getOrDefault(village,Map.of()).values());}
    public Zone zone(String village,String building){return zones.get(village+"|"+building);}
    public void zone(String village,String building,Zone z){zones.put(village+"|"+building,z);}
    public Mine mine(String village,String building){return mines.getOrDefault(village+"|"+building,new Mine(0,0));}
    public void mine(String village,String building,int progress,long output){mines.put(village+"|"+building,new Mine(Math.max(0,Math.min(MINE_BLOCKS,progress)),Math.max(0,output)));}
    public GuardMode mode(String village){return modes.getOrDefault(village,GuardMode.HOSTILE);}
    public void mode(String village,GuardMode mode){modes.put(village,mode);}
    public boolean friendly(String village,UUID id){return friends.getOrDefault(village,Set.of()).contains(id);}
    public boolean toggleFriend(String village,UUID id){Set<UUID> set=friends.computeIfAbsent(village,k->new HashSet<>());if(set.remove(id))return false;set.add(id);return true;}
    public Set<UUID> friends(String village){return Set.copyOf(friends.getOrDefault(village,Set.of()));}
    public void save(Properties p){
        anchors.forEach((v,map)->map.forEach((id,a)->p.setProperty("work.anchor."+v+"|"+id,a.encode())));
        zones.forEach((k,z)->p.setProperty("work.zone."+k,z.encode()));
        mines.forEach((k,m)->p.setProperty("work.mine."+k,m.progress+","+m.lastOutput));
        modes.forEach((k,m)->p.setProperty("work.guard."+k,m.name()));
        disabled.forEach(k->p.setProperty("work.disabled."+k,"true"));
        friends.forEach((k,f)->p.setProperty("work.friend."+k,String.join(",",f.stream().map(UUID::toString).toList())));
    }
    public void load(Properties p){for(String k:p.stringPropertyNames()){
        try{String v=p.getProperty(k);if(k.startsWith("work.anchor.")){String[] a=k.substring(12).split("\\|",2);anchor(a[0],Anchor.decode(a[1],v));}
        else if(k.startsWith("work.zone."))zones.put(k.substring(10),Zone.decode(v));
        else if(k.startsWith("work.mine.")){String[] a=v.split(",");mines.put(k.substring(10),new Mine(Math.max(0,Math.min(MINE_BLOCKS,Integer.parseInt(a[0]))),Long.parseLong(a[1])));}
        else if(k.startsWith("work.guard."))modes.put(k.substring(11),GuardMode.valueOf(v));
        else if(k.startsWith("work.disabled."))disabled.add(k.substring(14));
        else if(k.startsWith("work.friend.")){Set<UUID> set=new HashSet<>();for(String id:v.split(","))if(!id.isBlank())set.add(UUID.fromString(id));friends.put(k.substring(12),set);}
        }catch(RuntimeException ignored){}
    }}
}
