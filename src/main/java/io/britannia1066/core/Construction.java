package io.britannia1066.core;

import java.util.*;

/** Original modest medieval structures; inventories are checked by the server before each block is placed. */
public final class Construction {
    public enum Type{
        COTTAGE("民居"), GRANARY("粮仓"), WORKSHOP("工匠作坊"), SMITHY("铁匠铺"), GUARDHOUSE("卫兵岗亭"), STOREHOUSE("仓库"), MARKET("市场"), FARM("农田");
        public final String label;Type(String label){this.label=label;}
    }
    public enum Style{
        THATCH("木骨茅草"), TIMBER("北部木构"), STONE("石砌板岩");
        public final String label;Style(String label){this.label=label;}
    }
    public record Placement(int dx,int dy,int dz,String block,String cost){}
    public record Order(int id,Type type,Style style,int x,int y,int z,int progress,String status){
        public int total(){return blueprint(type,style).size();}
        public boolean complete(){return progress>=total();}
        public Order step(){int next=progress+1;return new Order(id,type,style,x,y,z,next,next>=total()?"已完工":"建造中");}
        public Order status(String s){return new Order(id,type,style,x,y,z,progress,s);}
        String encode(){return id+","+type+","+style+","+x+","+y+","+z+","+progress+","+status;}
        static Order decode(String s){String[] a=s.split(",",8);return new Order(Integer.parseInt(a[0]),Type.valueOf(a[1]),Style.valueOf(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),a[7]);}
    }
    private final Map<String,List<Order>> queues=new HashMap<>();
    private int nextId=1;
    private static final Map<Type,List<Placement>> PLANS=new EnumMap<>(Type.class);
    static{for(Type t:Type.values())PLANS.put(t,make(t));}
    private static void add(List<Placement> p,int x,int y,int z,String m){p.add(new Placement(x,y,z,m,m));}
    private static List<Placement> make(Type type){
        List<Placement> p=new ArrayList<>();
        if(type==Type.FARM){
            for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++){
                if(x==0)p.add(new Placement(x,0,z,"WATER","WATER_BUCKET"));
                else p.add(new Placement(x,0,z,"FARMLAND","DIRT"));
            }
            for(int x=-3;x<=3;x++)for(int z=-4;z<=4;z++)if(x!=0)p.add(new Placement(x,1,z,"WHEAT","WHEAT_SEEDS"));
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
            case WORKSHOP -> {add(p,-2,1,-2,"CRAFTING_TABLE");add(p,2,1,-2,"STONECUTTER");}
            case SMITHY -> {add(p,-2,1,-2,"SMITHING_TABLE");add(p,2,1,-2,"FURNACE");}
            case GUARDHOUSE -> {add(p,-2,1,-2,"BARREL");add(p,2,1,-2,"FLETCHING_TABLE");}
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
        if(t!=Type.FARM){
            String gable=s==Style.STONE?"STONE_BRICKS":s==Style.TIMBER?"SPRUCE_PLANKS":"OAK_PLANKS";
            for(int x:new int[]{-3,3})for(int z=-4;z<=4;z++){
                int top=4+Math.max(0,4-Math.abs(z))/(s==Style.TIMBER?1:s==Style.STONE?3:2);
                for(int y=4;y<top;y++)result.add(new Placement(x,y,z,gable,gable));
            }
        }
        STYLES.put(t.name()+s.name(),List.copyOf(result));
    }}
    public static List<Placement> blueprint(Type t,Style s){return STYLES.get(t.name()+s.name());}
    public static Map<String,Integer> cost(Type t){return cost(t,Style.THATCH);}
    public static Map<String,Integer> cost(Type t,Style s){
        Map<String,Integer> out=new TreeMap<>();for(Placement p:blueprint(t,s))if(!p.cost().isEmpty())out.merge(p.cost(),1,Integer::sum);return out;
    }
    public List<Order> orders(String c){return List.copyOf(queues.getOrDefault(c,List.of()));}
    public Order current(String c){return orders(c).stream().filter(o->!o.complete()).findFirst().orElse(null);}
    public boolean enqueue(String c,Type t,int x,int y,int z){return enqueue(c,t,Style.THATCH,x,y,z);}
    public boolean enqueue(String c,Type t,Style style,int x,int y,int z){
        List<Order> list=queues.computeIfAbsent(c,k->new ArrayList<>());
        if(list.stream().filter(o->!o.complete()).count()>=5||list.stream().anyMatch(o->Math.abs(o.x()-x)<=9&&Math.abs(o.z()-z)<=11))return false;
        if(list.size()>=64)return false;list.add(new Order(nextId++,t,style,x,y,z,0,"等待工匠"));return true;
    }
    public void replace(String c,Order o){List<Order> list=queues.get(c);if(list==null)return;for(int i=0;i<list.size();i++)if(list.get(i).id()==o.id()){list.set(i,o);return;}}
    public boolean cancel(String c,int id){List<Order> list=queues.get(c);return list!=null&&list.removeIf(o->o.id()==id&&!o.complete());}
    public void save(Properties p){p.setProperty("construction.next",String.valueOf(nextId));queues.forEach((id,list)->p.setProperty("construction."+id,String.join(";",list.stream().map(Order::encode).toList())));}
    public void load(Properties p){nextId=Integer.parseInt(p.getProperty("construction.next","1"));for(String k:p.stringPropertyNames())if(k.startsWith("construction.")&&!k.equals("construction.next")){
        List<Order> list=new ArrayList<>();for(String v:p.getProperty(k).split(";"))if(!v.isEmpty())list.add(Order.decode(v));queues.put(k.substring(13),list);
    }}
}
