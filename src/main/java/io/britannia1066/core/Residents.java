package io.britannia1066.core;

import java.util.*;
/** Persistent individual residents; only a bounded number have physical entities. */
public final class Residents {
    public static final int MAX_PHYSICAL=16;
    public enum Job {
        BUILDER("建造工"), FARMER("农民"), GUARD("卫兵"), HAULER("搬运工"), WOODCUTTER("伐木工"), MINER("矿工"), UNEMPLOYED("待业");
        public final String label;Job(String label){this.label=label;}
    }
    public record Person(String county,int slot,String name,Job job,int stamina,int hunger,String post){
        public String id(){return county+"#"+slot;}
        public int aptitude(Job j){return 35+Math.floorMod(Terrain.hash(county.hashCode(),slot*73+7,j.ordinal()*107+13),66);}
        public Job best(){return Arrays.stream(Job.values()).filter(j->j!=Job.UNEMPLOYED).max(Comparator.comparingInt(this::aptitude)).orElse(Job.UNEMPLOYED);}
        public int efficiency(){return (int)Math.round(65+aptitude(job)*.75);} // aptitude productivity multiplier
    }
    public record Output(int food,int timber,int ore,int market,int craft,int guard){}
    private final Map<String,List<Integer>> living=new HashMap<>();
    private final Map<String,Integer> nextSlot=new HashMap<>();
    private final Map<String,Job> choices=new HashMap<>();
    private final Map<String,Integer> stamina=new HashMap<>(),hunger=new HashMap<>(),wear=new HashMap<>();
    private final Map<String,String> assigned=new HashMap<>();
    private final Map<String,Backpack> packs=new HashMap<>();
    public Backpack pack(Person p){return pack(p.county(),p.slot());}
    public Backpack pack(String id,int slot){return packs.computeIfAbsent(id+"#"+slot,k->new Backpack());}
    private final Map<String,String> duties=new HashMap<>();
    private static final String[] NAMES={"埃德温","阿尔弗雷德","威廉","哈罗德","奥斯温","奥斯伯特","戈德里克","埃塞尔沃德","莱奥弗里克","伍尔夫","艾德加","埃尔夫里克","奥斯蒙德","埃德里克","托斯蒂格","艾尔文","布里赫特","西格里德","格温","马尔科姆","伊恩","芬恩","布兰","艾丹","奥拉夫","罗兰"};
    public int count(int population){return Math.min(MAX_PHYSICAL,Math.max(0,population));}
    private List<Integer> roster(String village,int population){
        List<Integer> list=living.computeIfAbsent(village,k->new ArrayList<>());
        int target=count(population);
        while(list.size()>target)list.remove(list.size()-1);
        while(list.size()<target){int n=nextSlot.getOrDefault(village,0);list.add(n);nextSlot.put(village,n+1);}
        return list;
    }
    public boolean remove(String village,int slot,int population){
        if(!roster(village,population).remove(Integer.valueOf(slot)))return false;
        String id=village+"#"+slot;choices.remove(id);assigned.remove(id);stamina.remove(id);hunger.remove(id);wear.keySet().removeIf(k->k.startsWith(id+"|"));duties.remove(id);packs.remove(id);return true;
    }
    public Person person(String county,int slot,int population){
        if(slot<0||!roster(county,population).contains(slot))return null;
        String id=county+"#"+slot;
        // Unique names within a village even when the first names coincide across counties.
        int base=Math.floorMod(county.hashCode(),NAMES.length);
        return new Person(county,slot,NAMES[Math.floorMod(base+slot,NAMES.length)]+(slot>=NAMES.length?"·"+(slot/NAMES.length+1):""),choices.getOrDefault(id,Job.UNEMPLOYED),stamina.getOrDefault(id,100),hunger.getOrDefault(id,100),assigned.getOrDefault(id,""));
    }
    public List<Person> people(String county,int population){
        List<Person> result=new ArrayList<>();for(int i:List.copyOf(roster(county,population)))result.add(person(county,i,population));return List.copyOf(result);
    }
    public void reconcile(String village,int population,List<Workplaces.Post> posts){
        Map<String,Workplaces.Post> valid=new LinkedHashMap<>();for(var p:posts)valid.put(p.id(),p);
        Set<String> used=new HashSet<>();List<Integer> fresh=new ArrayList<>();
        for(int slot:roster(village,population)){
            String id=village+"#"+slot,post=assigned.get(id);if(post==null){fresh.add(slot);continue;}
            if(post.isEmpty()){choices.put(id,Job.UNEMPLOYED);continue;}
            var p=valid.get(post);if(p==null||!used.add(post)){assigned.remove(id);choices.remove(id);fresh.add(slot);}else choices.put(id,p.job());
        }
        for(int slot:fresh){String id=village+"#"+slot;Job preferred=slot==0?Job.BUILDER:slot==1?Job.FARMER:slot==2?Job.GUARD:slot==3?Job.HAULER:Job.UNEMPLOYED;
            Workplaces.Post next=posts.stream().filter(p->p.job()==preferred&&!used.contains(p.id())).findFirst().orElse(null);
            if(next==null&&slot>=3)next=posts.stream().filter(p->!used.contains(p.id())).findFirst().orElse(null);
            if(next==null){choices.put(id,Job.UNEMPLOYED);assigned.put(id,"");}else{assigned.put(id,next.id());choices.put(id,next.job());used.add(next.id());}
        }
    }
    public boolean assignPost(String village,int slot,int population,String post,List<Workplaces.Post> posts){
        reconcile(village,population,posts);Person p=person(village,slot,population);if(p==null||post==null)return false;
        if(post.isEmpty()){assigned.put(p.id(),"");choices.put(p.id(),Job.UNEMPLOYED);duties.remove(p.id());return true;}
        var q=posts.stream().filter(x->x.id().equals(post)).findFirst().orElse(null);
        if(q==null||people(village,population).stream().anyMatch(other->other.slot()!=slot&&post.equals(other.post())))return false;
        assigned.put(p.id(),post);choices.put(p.id(),q.job());duties.remove(p.id());return true;
    }
    public void hunger(Person p,int delta){hunger.put(p.id(),Math.max(0,Math.min(100,hunger.getOrDefault(p.id(),100)+delta)));}
    public int wear(Person p,String material){return wear.getOrDefault(p.id()+"|"+material,0);}
    public void wear(Person p,String material,int damage){String key=p.id()+"|"+material;if(damage<=0)wear.remove(key);else wear.put(key,damage);}
    public void energy(Person p,int delta){stamina.put(p.id(),Math.max(0,Math.min(100,stamina.getOrDefault(p.id(),100)+delta)));}
    public void duty(Person p,String duty){duties.put(p.id(),duty);}
    public String duty(Person p){return duties.getOrDefault(p.id(),"未加载 / 日常生活");}
    public Output output(String county,int population){
        int[] o=new int[6];int n=count(population);if(n==0)return new Output(0,0,0,0,0,0);
        for(Person p:people(county,population)){
            // Aptitude changes productivity; exhaustion reduces available work even in the aggregate simulation.
            double skill=(.65+p.aptitude(p.job())*.0075)*(.60+.40*p.stamina()/100.0)*(.40+.60*p.hunger()/100.0);
            int weight=Math.max(1,(int)Math.round(10*skill));
            switch(p.job()){
                case FARMER -> o[0]+=weight;case WOODCUTTER -> o[1]+=weight;
                case MINER -> o[2]+=weight;case HAULER -> o[3]+=weight;
                case BUILDER -> o[4]+=weight;case GUARD -> o[5]+=weight;case UNEMPLOYED -> {}
            }
        }
        for(int i=0;i<6;i++)o[i]=(int)Math.min(100000,(long)o[i]*population/n);
        return new Output(o[0],o[1],o[2],o[3],o[4],o[5]);
    }
    public void save(Properties p){
        living.forEach((id,list)->p.setProperty("resident.living."+id,String.join(",",list.stream().map(String::valueOf).toList())));
        nextSlot.forEach((id,n)->p.setProperty("resident.next."+id,String.valueOf(n)));
        choices.forEach((id,j)->p.setProperty("resident.job."+id,j.name()));
        stamina.forEach((id,v)->p.setProperty("resident.stamina."+id,String.valueOf(v)));
        hunger.forEach((id,v)->p.setProperty("resident.hunger."+id,String.valueOf(v)));
        assigned.forEach((id,v)->p.setProperty("resident.post."+id,v));
        wear.forEach((id,v)->p.setProperty("resident.wear."+id,String.valueOf(v)));
        packs.forEach((id,b)->{if(!b.empty())p.setProperty("resident.pack."+id,b.encode());});
    }
    public void load(Properties p){
        for(String k:p.stringPropertyNames())if(k.startsWith("resident.living.")){List<Integer> list=new ArrayList<>();for(String x:p.getProperty(k).split(","))if(!x.isEmpty())list.add(Integer.parseInt(x));living.put(k.substring(16),list);}
        else if(k.startsWith("resident.next.")){nextSlot.put(k.substring(14),Integer.parseInt(p.getProperty(k)));}
        else if(k.startsWith("resident.job.")){try{choices.put(k.substring(13),Job.valueOf(p.getProperty(k)));}catch(IllegalArgumentException ignored){}}
        else if(k.startsWith("resident.post.")){assigned.put(k.substring(14),p.getProperty(k));}
        else if(k.startsWith("resident.hunger.")){hunger.put(k.substring(16),Math.max(0,Math.min(100,Integer.parseInt(p.getProperty(k)))));}
        else if(k.startsWith("resident.wear.")){wear.put(k.substring(14),Math.max(0,Integer.parseInt(p.getProperty(k))));}
        else if(k.startsWith("resident.pack.")){packs.put(k.substring(14),Backpack.decode(p.getProperty(k)));}
        else if(k.startsWith("resident.stamina.")){stamina.put(k.substring(17),Math.max(0,Math.min(100,Integer.parseInt(p.getProperty(k)))));}
    }
}
