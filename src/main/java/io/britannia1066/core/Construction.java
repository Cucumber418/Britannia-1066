package io.britannia1066.core;

import java.util.*;

/** Original modest medieval structures; inventories are checked by the server before each block is placed. */
public final class Construction {
    public enum Type{
        COTTAGE("民居"), GRANARY("粮仓"), WORKSHOP("建造部门"), SMITHY("铁匠铺"), GUARDHOUSE("卫兵营地"), STOREHOUSE("仓库"), MARKET("市场"), FARM("农田"), WALL("东西城墙"), WALL_NS("南北城墙"), WOODCAMP("伐木营地"), MINE("矿井");
        public final String label;Type(String label){this.label=label;}
    }
    public enum Style{
        THATCH("木骨茅草"), TIMBER("北部木构"), STONE("石砌板岩");
        public final String label;Style(String label){this.label=label;}
    }
    public record Placement(int dx,int dy,int dz,String block,String cost){}
    /** A custom upgrade plan mixes visible construction with material-consuming improvements. */
    public record Order(int id,Type type,Style style,int x,int y,int z,int progress,String status,String target,int tier,List<Placement> custom){
        public Order(int id,Type type,Style style,int x,int y,int z,int progress,String status){this(id,type,style,x,y,z,progress,status,"",1,List.of());}
        public Order{custom=List.copyOf(custom);}
        public boolean upgrade(){return !target.isEmpty();}
        public List<Placement> plan(){return custom.isEmpty()?blueprint(type,style):custom;}
        public int total(){return plan().size();}
        public boolean complete(){return progress>=total();}
        public Order step(){int next=progress+1;return new Order(id,type,style,x,y,z,next,next>=total()?"已完工":"建造中",target,tier,custom);}
        public Order rewind(int n){return new Order(id,type,style,x,y,z,n,"核对图纸 · 补建",target,tier,custom);}
        public Order status(String s){return new Order(id,type,style,x,y,z,progress,s,target,tier,custom);}
        String encode(){return id+","+type+","+style+","+x+","+y+","+z+","+progress+","+status+","+target+","+tier+","+String.join("|",custom.stream().map(p->p.dx()+":"+p.dy()+":"+p.dz()+":"+p.block()+":"+p.cost()).toList());}
        static Order decode(String s){String[] a=s.split(",",-1);List<Placement> plan=new ArrayList<>();
            if(a.length>=11&&!a[10].isEmpty())for(String q:a[10].split("\\|")){String[] f=q.split(":",-1);plan.add(new Placement(Integer.parseInt(f[0]),Integer.parseInt(f[1]),Integer.parseInt(f[2]),f[3],f[4]));}
            return new Order(Integer.parseInt(a[0]),Type.valueOf(a[1]),Style.valueOf(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),a[7],a.length>=11?a[8]:"",a.length>=11?Integer.parseInt(a[9]):1,plan);}
    }
    public record Building(String id,Type type,String name,int x,int y,int z,int rx,int rz,int rotation,int beds,int level){
        public int halfX(){return rotation%2==0?rx:rz;}
        public int halfZ(){return rotation%2==0?rz:rx;}
        public int capacity(){return beds+(type==Type.COTTAGE?level-1:0);}
        public String effect(){return switch(type){
            case COTTAGE->"床位 "+capacity()+" 张";
            case FARM->"农民岗位 "+level+" · 粮食产出 +"+(level-1)*15+"%";
            case GRANARY->"粮食储存上限 +"+level*48;
            case WORKSHOP->"建造工岗位 "+level+" · 施工效率提升";
            case SMITHY->"矿石与工艺产出 +"+(level-1)*15+"%";
            case STOREHOUSE->"搬运工岗位 "+Math.max(1,level);
            case MARKET->"交易产出 +"+(level-1)*15+"%";
            case GUARDHOUSE->"卫兵岗位 "+level+" · 攻击 +"+(level-1)+" 点";case WOODCAMP->"伐木工岗位 "+level;case MINE->"矿工岗位 "+level+" · 3×3 竖井";case WALL,WALL_NS->"墙体高度 "+(level+2)+" 格";
        };}
        private Placement local(int u,int dy,int v,String block,String cost){int dx=switch(rotation){case 0->u;case 1->-v;case 2->-u;default->v;},dz=switch(rotation){case 0->v;case 1->u;case 2->-v;default->-u;};return new Placement(dx,dy,dz,block,cost);}
        public List<Placement> upgradePlan(){
            if(level>=3)return List.of();List<Placement> p=new ArrayList<>();
            // Residence tiers expand actual bed space; other tiers invest in equipment and infrastructure.
            if(type==Type.COTTAGE){
                int index=beds+level-1;
                int u=index==1?1:index==2?-1:1,v=index<=1?0:-2;
                // Starter cabin has beds in the front half, and two available rear slots.
                String facing=new String[]{"SOUTH","WEST","NORTH","EAST"}[rotation];
                p.add(local(u,1,v,"BED_FOOT_"+facing,"WHITE_BED"));p.add(local(u,1,v+1,"BED_HEAD_"+facing,""));
            }
            if(type==Type.WALL||type==Type.WALL_NS)for(int x=-4;x<=4;x+=2)p.add(new Placement(type==Type.WALL?x:0,level+3,type==Type.WALL_NS?x:0,"COBBLESTONE","COBBLESTONE"));
            String material=switch(type){case FARM->"BONE_MEAL";case SMITHY->"IRON_INGOT";case MARKET->"LEATHER";case GUARDHOUSE->"IRON_INGOT";default->"OAK_PLANKS";};
            for(int i=0;i<8*level;i++)p.add(new Placement(0,0,0,"SUPPLY",material));
            for(int i=0;i<4*level;i++)p.add(new Placement(0,0,0,"SUPPLY","COBBLESTONE"));
            p.sort(Comparator.comparingInt(q->q.block().equals("SUPPLY")?0:1));return List.copyOf(p);
        }
    }
    public static Map<String,Integer> cost(List<Placement> plan){Map<String,Integer> out=new TreeMap<>();for(Placement p:plan)if(!p.cost().isEmpty())out.merge(p.cost(),1,Integer::sum);return out;}
    private final Map<String,List<Order>> queues=new HashMap<>();
    private int nextId=1;
    private static final Map<Type,List<Placement>> PLANS=new EnumMap<>(Type.class);
    static{for(Type t:Type.values())PLANS.put(t,make(t));}
    private static void add(List<Placement> p,int x,int y,int z,String m){p.add(new Placement(x,y,z,m,m));}
    private static List<Placement> make(Type type){
        List<Placement> p=new ArrayList<>();
        if(type==Type.WALL||type==Type.WALL_NS){
            for(int x=-4;x<=4;x++)for(int y=0;y<=3;y++)add(p,type==Type.WALL?x:0,y,type==Type.WALL_NS?x:0,"COBBLESTONE");
            return List.copyOf(p);
        }
        if(type==Type.FARM){
            for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++){
                if(x==0)p.add(new Placement(x,0,z,"WATER","WATER_BUCKET"));
                else p.add(new Placement(x,0,z,"FARMLAND","DIRT"));
            }
            for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++)if(x!=0)p.add(new Placement(x,1,z,"WHEAT","WHEAT_SEEDS"));
            add(p,0,1,5,"CHEST");
            return List.copyOf(p);
        }
        for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++)add(p,x,0,z,"COBBLESTONE");
        for(int y=1;y<=3;y++)for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++){
            if(Math.abs(x)!=3&&Math.abs(z)!=4)continue;
            if(x==0&&z==4&&y<=2){p.add(new Placement(x,y,z,y==1?"DOOR_BOTTOM":"DOOR_TOP",y==1?"OAK_DOOR":""));continue;}
            if(y==2&&(Math.abs(x)==3&&z==0||Math.abs(z)==4&&Math.abs(x)==2))continue;
            add(p,x,y,z,Math.abs(x)==3&&Math.abs(z)==4?"OAK_LOG":type==Type.SMITHY||type==Type.GUARDHOUSE?"COBBLESTONE":"OAK_PLANKS");
        }
        for(int x=-4;x<=4;x++)for(int z=-5;z<=5;z++)add(p,x,4+Math.max(0,4-Math.abs(z))/2,z,"HAY_BLOCK");
        if(type==Type.COTTAGE)for(int x:new int[]{-1,1}){
            p.add(new Placement(x,1,0,"BED_FOOT","WHITE_BED"));p.add(new Placement(x,1,1,"BED_HEAD",""));
        }else switch(type){
            case GRANARY,STOREHOUSE -> {add(p,-2,1,-2,"BARREL");add(p,2,1,-2,"CHEST");}
            case WORKSHOP -> {add(p,-2,1,-2,"CRAFTING_TABLE");add(p,2,1,-2,"CHEST");}
            case SMITHY -> {add(p,-2,1,-2,"SMITHING_TABLE");add(p,2,1,-2,"FURNACE");}
            case GUARDHOUSE -> {add(p,-2,1,-2,"CHEST");add(p,2,1,-2,"FLETCHING_TABLE");}
            case WOODCAMP -> {add(p,-2,1,-2,"CHEST");add(p,2,1,-2,"CRAFTING_TABLE");}
            case MINE -> {add(p,-2,1,-2,"CHEST");add(p,2,1,-2,"CRAFTING_TABLE");}
            case MARKET -> {add(p,-2,1,-2,"BARREL");add(p,2,1,-2,"CARTOGRAPHY_TABLE");}
            default -> {}
        }
        return List.copyOf(p);
    }
    public static List<Placement> blueprint(Type t){return blueprint(t,Style.THATCH);}
    private static final Map<String,List<Placement>> STYLES=new HashMap<>();
    static{for(Type t:Type.values())for(Style s:Style.values()){
        List<Placement> result=new ArrayList<>();for(Placement p:PLANS.get(t)){
            String m=p.block(),cost=p.cost();
            if(s==Style.TIMBER){if(m.equals("OAK_LOG"))m="SPRUCE_LOG";else if(m.equals("OAK_PLANKS")||m.equals("HAY_BLOCK"))m="SPRUCE_PLANKS";}
            if(s==Style.STONE){if(m.equals("OAK_PLANKS")||m.equals("OAK_LOG"))m="STONE_BRICKS";else if(m.equals("HAY_BLOCK"))m="DEEPSLATE_TILES";}
            if(!m.equals(p.block())&&cost.equals(p.block()))cost=m;
            int roofY=p.dy();
            if(p.block().equals("HAY_BLOCK")&&t!=Type.FARM){
                if(s==Style.TIMBER)roofY=4+Math.max(0,4-Math.abs(p.dz()));
                else if(s==Style.STONE)roofY=4+Math.max(0,4-Math.abs(p.dz()))/3;
            }
            result.add(new Placement(p.dx(),roofY,p.dz(),m,cost));
        }
        if(t!=Type.FARM&&t!=Type.WALL&&t!=Type.WALL_NS){
            String gable=s==Style.STONE?"STONE_BRICKS":s==Style.TIMBER?"SPRUCE_PLANKS":"OAK_PLANKS";
            for(int x:new int[]{-3,3})for(int z=-4;z<=4;z++){
                int top=4+Math.max(0,4-Math.abs(z))/(s==Style.TIMBER?1:s==Style.STONE?3:2);
                for(int y=4;y<top;y++)result.add(new Placement(x,y,z,gable,gable));
            }
        }
        STYLES.put(t.name()+s.name(),List.copyOf(result));
    }}
    public static List<Placement> blueprint(Type t,Style s){return STYLES.get(t.name()+s.name());}
    public static int halfX(Type t,Style s){return blueprint(t,s).stream().mapToInt(p->Math.abs(p.dx())).max().orElse(0);}
    public static int halfZ(Type t,Style s){return blueprint(t,s).stream().mapToInt(p->Math.abs(p.dz())).max().orElse(0);}
    public static Map<String,Integer> cost(Type t){return cost(t,Style.THATCH);}
    public static Map<String,Integer> cost(Type t,Style s){
        Map<String,Integer> out=new TreeMap<>();for(Placement p:blueprint(t,s))if(!p.cost().isEmpty())out.merge(p.cost(),1,Integer::sum);return out;
    }
    public List<Order> orders(String c){return List.copyOf(queues.getOrDefault(c,List.of()));}
    public Order current(String c){return orders(c).stream().filter(o->!o.complete()).findFirst().orElse(null);}
    public boolean enqueue(String c,Type t,int x,int y,int z){return enqueue(c,t,Style.THATCH,x,y,z);}
    public boolean enqueue(String c,Type t,Style style,int x,int y,int z){
        List<Order> list=queues.computeIfAbsent(c,k->new ArrayList<>());
        if(list.stream().filter(o->!o.complete()).count()>=5||list.stream().anyMatch(o->!o.upgrade()&&Math.abs(o.x()-x)<=halfX(t,style)+halfX(o.type(),o.style())&&Math.abs(o.z()-z)<=halfZ(t,style)+halfZ(o.type(),o.style())))return false;
        if(list.size()>=64)return false;list.add(new Order(nextId++,t,style,x,y,z,0,"等待工匠"));return true;
    }
    public int level(String c,String building){return orders(c).stream().filter(o->o.complete()&&o.upgrade()&&o.target().equals(building)).mapToInt(Order::tier).max().orElse(1);}
    public Order pending(String c,String building){return orders(c).stream().filter(o->!o.complete()&&o.target().equals(building)).findFirst().orElse(null);}
    public boolean upgrade(String c,Building b){
        if(b==null||b.level()>=3||b.level()!=level(c,b.id())||pending(c,b.id())!=null)return false;
        List<Order> list=queues.computeIfAbsent(c,k->new ArrayList<>());
        if(list.stream().filter(o->!o.complete()).count()>=5||list.size()>=128)return false;
        list.add(new Order(nextId++,b.type(),Style.THATCH,b.x(),b.y(),b.z(),0,"等待工匠",b.id(),b.level()+1,b.upgradePlan()));return true;
    }
    public static List<Placement> starterPlan(){
        List<Placement> p=new ArrayList<>();
        for(int x=-2;x<=2;x++)for(int z=-3;z<=3;z++)add(p,x,0,z,"COBBLESTONE");
        for(int y=1;y<=3;y++)for(int x=-2;x<=2;x++)for(int z=-3;z<=3;z++){
            if(Math.abs(x)!=2&&Math.abs(z)!=3)continue;
            if(x==0&&z==3&&y<=2){p.add(new Placement(x,y,z,y==1?"DOOR_BOTTOM":"DOOR_TOP",y==1?"OAK_DOOR":""));continue;}
            add(p,x,y,z,"OAK_PLANKS");
        }
        for(int x=-2;x<=2;x++)for(int z=-3;z<=3;z++)add(p,x,4,z,"OAK_PLANKS");
        for(int x:new int[]{-1,1}){p.add(new Placement(x,1,0,"BED_FOOT","WHITE_BED"));p.add(new Placement(x,1,1,"BED_HEAD",""));}
        p.add(new Placement(0,1,-2,"BED_FOOT","WHITE_BED"));p.add(new Placement(0,1,-1,"BED_HEAD",""));
        return List.copyOf(p);
    }
    public void starter(String c,int x,int y,int z){List<Placement> plan=starterPlan();queues.computeIfAbsent(c,k->new ArrayList<>()).add(new Order(nextId++,Type.COTTAGE,Style.THATCH,x,y,z,plan.size(),"已完工","",1,plan));}
    public void replace(String c,Order o){List<Order> list=queues.get(c);if(list==null)return;for(int i=0;i<list.size();i++)if(list.get(i).id()==o.id()){list.set(i,o);return;}}
    public boolean cancel(String c,int id){List<Order> list=queues.get(c);return list!=null&&list.removeIf(o->o.id()==id&&!o.complete());}
    public void save(Properties p){p.setProperty("construction.next",String.valueOf(nextId));queues.forEach((id,list)->p.setProperty("construction."+id,String.join(";",list.stream().map(Order::encode).toList())));}
    public void load(Properties p){nextId=Integer.parseInt(p.getProperty("construction.next","1"));for(String k:p.stringPropertyNames())if(k.startsWith("construction.")&&!k.equals("construction.next")){
        List<Order> list=new ArrayList<>();for(String v:p.getProperty(k).split(";"))if(!v.isEmpty())list.add(Order.decode(v));queues.put(k.substring(13),list);
    }}
}
