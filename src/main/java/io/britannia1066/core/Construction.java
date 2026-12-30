package io.britannia1066.core;

import java.util.*;

/** Original modest medieval structures; inventories are checked by the server before each block is placed. */
public final class Construction {
    public enum Type{
        COTTAGE("民居"), GRANARY("粮仓"), WORKSHOP("建造部门"), SMITHY("铁匠铺"), GUARDHOUSE("卫兵营地"), STOREHOUSE("仓库"), MARKET("市场"), FARM("小麦农田"), WALL("东西城墙"), WALL_NS("南北城墙"), WOODCAMP("伐木营地"), MINE("矿井"), CARROT_FARM("胡萝卜农田"), POTATO_FARM("马铃薯农田"), BEET_FARM("甜菜农田"), PUMPKIN_FARM("南瓜农场"), MELON_FARM("西瓜农场"), CANE_FARM("甘蔗农场"), BERRY_FARM("甜浆果农场"), CASTLE("方形围城"), CASTLE_KEEP("主塔城堡"), CASTLE_RING("圆环城堡"), CASTLE_OVAL("椭圆城堡"), WALL_CORNER("城墙转角"), WALL_ARC("弧形城墙"), CHAPEL("礼拜堂"), INN("客栈"), STABLE("马厩"), WELL("水井");
        public final String label;Type(String label){this.label=label;}
        public Crop crop(){return switch(this){case FARM->Crop.WHEAT;case CARROT_FARM->Crop.CARROT;case POTATO_FARM->Crop.POTATO;case BEET_FARM->Crop.BEET;case PUMPKIN_FARM->Crop.PUMPKIN;case MELON_FARM->Crop.MELON;case CANE_FARM->Crop.CANE;case BERRY_FARM->Crop.BERRY;default->null;};}
        public boolean farm(){return crop()!=null;}
        public boolean castle(){return this==CASTLE||this==CASTLE_KEEP||this==CASTLE_RING||this==CASTLE_OVAL;}
        public boolean wall(){return this==WALL||this==WALL_NS||this==WALL_CORNER||this==WALL_ARC;}
    }
    public enum Crop{
        WHEAT("WHEAT_SEEDS","WHEAT","WHEAT"),CARROT("CARROT","CARROTS","CARROT"),POTATO("POTATO","POTATOES","POTATO"),BEET("BEETROOT_SEEDS","BEETROOTS","BEETROOT"),
        PUMPKIN("PUMPKIN_SEEDS","PUMPKIN_STEM","PUMPKIN"),MELON("MELON_SEEDS","MELON_STEM","MELON_SLICE"),CANE("SUGAR_CANE","SUGAR_CANE","SUGAR_CANE"),BERRY("SWEET_BERRIES","SWEET_BERRY_BUSH","SWEET_BERRIES");
        public final String seed,plant,output;Crop(String seed,String plant,String output){this.seed=seed;this.plant=plant;this.output=output;}
        public boolean fruit(){return this==PUMPKIN||this==MELON;}
        public boolean farmland(){return this!=CANE&&this!=BERRY;}
        public boolean plantingCell(int dx,int dz){return this==CANE?Math.abs(dx)+Math.abs(dz)==1:this==BERRY?(dx%2==0&&dz%2==0):fruit()?Math.abs(dx)==1:!(dx==0&&dz==0);}

    }
    public enum Style{
        THATCH("橡木简屋"), TIMBER("北部木构"), STONE("粗石木顶"), ENGLISH("英格兰 · 橡木框架"), SCOTTISH("苏格兰 · 石砌长屋"), IRISH("爱尔兰 · 草顶粗石"), WELSH("威尔士 · 深色石木");
        public final String label;Style(String label){this.label=label;}
        public boolean allowed(String kingdom){return switch(this){case ENGLISH->kingdom.equals("k_england");case SCOTTISH->kingdom.equals("k_scotland");case IRISH->kingdom.equals("k_ireland");case WELSH->kingdom.equals("k_wales");default->true;};}
        public static Style regional(String kingdom){return switch(kingdom){case "k_scotland"->SCOTTISH;case "k_ireland"->IRISH;case "k_wales"->WELSH;default->ENGLISH;};}
    }
    public record Placement(int dx,int dy,int dz,String block,String cost){}
    /** A custom upgrade plan mixes visible construction with material-consuming improvements. */
    public record Order(int id,Type type,Style style,int x,int y,int z,int progress,String status,String target,int tier,List<Placement> custom,int claimX,int claimZ,int rotation){
        public Order(int id,Type type,Style style,int x,int y,int z,int progress,String status,String target,int tier,List<Placement> custom){this(id,type,style,x,y,z,progress,status,target,tier,custom,-1,-1,0);}
        public Order(int id,Type type,Style style,int x,int y,int z,int progress,String status){this(id,type,style,x,y,z,progress,status,"",1,List.of());}
        public Order{custom=List.copyOf(custom);}
        public boolean upgrade(){return !target.isEmpty();}
        public boolean manual(){return status.startsWith("自建");}
        public List<Placement> plan(){return custom.isEmpty()?rotate(blueprint(type,style),rotation):custom;}
        public int halfX(){return claimX>=0?claimX:plan().stream().mapToInt(q->Math.abs(q.dx())).max().orElse(0);}
        public int halfZ(){return claimZ>=0?claimZ:plan().stream().mapToInt(q->Math.abs(q.dz())).max().orElse(0);}
        public int total(){return plan().size();}
        public boolean complete(){return progress>=total();}
        public Order step(){int next=progress+1;return new Order(id,type,style,x,y,z,next,next>=total()?"已完工":"建造中",target,tier,custom,claimX,claimZ,rotation);}
        public Order rewind(int n){return new Order(id,type,style,x,y,z,n,"核对图纸 · 补建",target,tier,custom,claimX,claimZ,rotation);}
        public Order status(String s){return new Order(id,type,style,x,y,z,progress,s,target,tier,custom,claimX,claimZ,rotation);}
        String encode(){return id+","+type+","+style+","+x+","+y+","+z+","+progress+","+status+","+target+","+tier+","+String.join("|",custom.stream().map(p->p.dx()+":"+p.dy()+":"+p.dz()+":"+p.block()+":"+p.cost()).toList())+","+claimX+","+claimZ+","+rotation;}
        static Order decode(String s){String[] a=s.split(",",-1);List<Placement> plan=new ArrayList<>();
            if(a.length>=11&&!a[10].isEmpty())for(String q:a[10].split("\\|")){String[] f=q.split(":",-1);plan.add(new Placement(Integer.parseInt(f[0]),Integer.parseInt(f[1]),Integer.parseInt(f[2]),f[3],f[4]));}
            return new Order(Integer.parseInt(a[0]),Type.valueOf(a[1]),Style.valueOf(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),a[7],a.length>=11?a[8]:"",a.length>=11?Integer.parseInt(a[9]):1,plan,a.length>=14?Integer.parseInt(a[11]):-1,a.length>=14?Integer.parseInt(a[12]):-1,a.length>=14?Integer.parseInt(a[13]):0);}
    }
    public record Building(String id,Type type,String name,int x,int y,int z,int rx,int rz,int rotation,int beds,int level){
        public int halfX(){return rotation%2==0?rx:rz;}
        public int halfZ(){return rotation%2==0?rz:rx;}
        public int capacity(){return beds+(type==Type.COTTAGE?level-1:0);}
        public Building nextLevel(){return new Building(id,type,name,x,y,z,rx,rz,rotation,beds,Math.min(3,level+1));}
        public String effect(){return switch(type){
            case COTTAGE->"床位 "+capacity()+" 张";
            case FARM,CARROT_FARM,POTATO_FARM,BEET_FARM,PUMPKIN_FARM,MELON_FARM,CANE_FARM,BERRY_FARM->"农民岗位 "+level+" · 作物产出 +"+(level-1)*15+"%";
            case GRANARY->"粮食储存上限 +"+level*48;
            case WORKSHOP->"建造工岗位 "+level+" · 施工间隔减少 "+(level-1)+" 轮";
            case SMITHY->"矿石与工艺产出 +"+(level-1)*15+"%";
            case STOREHOUSE->"搬运工岗位 "+Math.max(1,level)+" · 额外木桶 "+(level-1);
            case MARKET->"交易产出 +"+(level-1)*15+"%";
            case GUARDHOUSE->"卫兵岗位 "+level+" · 攻击 +"+(level-1)+" 点";case WOODCAMP->"伐木工岗位 "+level+" · 工作间隔减少 "+(level-1)+" 轮";case MINE->"矿工岗位 "+level+" · 工作间隔减少 "+(level-1)+" 轮 · 3×3竖井";case WALL,WALL_NS,WALL_CORNER,WALL_ARC->"垛口最高 "+(level+1)+" 格";case CASTLE,CASTLE_KEEP,CASTLE_RING,CASTLE_OVAL->"卫兵额外攻击 +"+level+" · 城堡垛口加固";case CHAPEL->"发展评价 +"+level*3;case INN->"发展评价 +"+level*2+" · 每日活动价值 +"+level*5;case STABLE->"搬运速度 +"+level*5+"%";case WELL->"发展评价 +"+level*2;
        };}
        private Placement local(int u,int dy,int v,String block,String cost){int dx=switch(rotation){case 0->u;case 1->-v;case 2->-u;default->v;},dz=switch(rotation){case 0->v;case 1->u;case 2->-v;default->-u;};return new Placement(dx,dy,dz,block,cost);}
        public List<Placement> upgradePlan(){
            if(level>=3)return List.of();List<Placement> p=new ArrayList<>();
            // Residence tiers expand actual bed space; other tiers invest in equipment and infrastructure.
            if(type==Type.COTTAGE){
                int index=beds+level-1;
                int u=new int[]{-1,1,-1,1,0,0}[Math.min(5,index)],v=index==0||index==1||index==5?0:-2;
                // Starter cabin has beds in the front half, and two available rear slots.
                String facing=new String[]{"SOUTH","WEST","NORTH","EAST"}[rotation];
                p.add(local(u,1,v,"BED_FOOT_"+facing,"WHITE_BED"));p.add(local(u,1,v+1,"BED_HEAD_"+facing,""));
            }
            if(type.wall())for(var cell:blueprint(type))if(cell.dy()==1&&Math.floorMod(cell.dx()+cell.dz(),2)==0)p.add(local(cell.dx(),1+level,cell.dz(),"COBBLESTONE","COBBLESTONE"));

            if(type==Type.STOREHOUSE||type==Type.GRANARY){
                // Barrels do not create double-chest inventory aliases.
                p.add(local(level==1?-1:1,1,0,"BARREL","BARREL"));
            }
            if(type==Type.CHAPEL||type==Type.INN||type==Type.STABLE)p.add(local(level==1?-1:1,1,-1,"LANTERN","LANTERN"));
            if(!type.wall()){
                if(type.farm()){
                    p.add(local(level==1?-rx:rx,1,-rz,"OAK_FENCE","OAK_FENCE"));
                    p.add(local(level==1?-rx:rx,2,-rz,"TORCH","TORCH"));
                }else if(type.castle()){
                    // Raise actual existing perimeter tops, whatever the initial castle variant.
                    p.add(local(-rx,0,0,"ROOF_STONE_BRICKS","STONE_BRICKS"));
                    p.add(local(rx,0,0,"ROOF_STONE_BRICKS","STONE_BRICKS"));
                }else if(type==Type.COTTAGE){
                    p.add(local(-rx,0,-rz,"ROOF_COBBLESTONE","COBBLESTONE"));
                }else{
                    p.add(local(-rx,0,-rz,"ROOF_OAK_LOG","OAK_LOG"));
                    p.add(local(rx,0,rz,"ROOF_OAK_LOG","OAK_LOG"));
                }
            }
            String material=switch(type){case FARM,CARROT_FARM,POTATO_FARM,BEET_FARM,PUMPKIN_FARM,MELON_FARM,CANE_FARM,BERRY_FARM->"BONE_MEAL";case SMITHY->"IRON_INGOT";case MARKET->"LEATHER";case GUARDHOUSE->"IRON_INGOT";default->"OAK_PLANKS";};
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
    public static List<Placement> housePlan(int rx,int rz,int beds){
        List<Placement> p=new ArrayList<>();
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)add(p,x,0,z,"OAK_PLANKS");
        for(int y=1;y<=2;y++)for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            if(Math.abs(x)!=rx&&Math.abs(z)!=rz)continue;
            if(x==0&&z==rz){p.add(new Placement(x,y,z,y==1?"DOOR_BOTTOM":"DOOR_TOP",y==1?"OAK_DOOR":""));continue;}
            if(y==2&&Math.abs(x)==rx&&z==0)continue;
            add(p,x,y,z,Math.abs(x)==rx&&Math.abs(z)==rz?"OAK_LOG":"OAK_PLANKS");
        }
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)add(p,x,3+Math.max(0,rx-Math.abs(x))/2,z,"OAK_PLANKS");
        for(int i=0;i<Math.min(6,beds);i++){int x=new int[]{-1,1,-1,1,0,0}[i],z=i<2||i==5?0:-2;p.add(new Placement(x,1,z,"BED_FOOT","WHITE_BED"));p.add(new Placement(x,1,z+1,"BED_HEAD",""));}
        return List.copyOf(p);
    }
    public static List<Placement> farmPlan(Type type,int rx,int rz){
        List<Placement> p=new ArrayList<>();Crop crop=type.crop();
        if(crop!=Crop.BERRY)p.add(new Placement(0,0,0,"WATER","WATER_BUCKET"));
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            if(x==0&&z==0&&crop!=Crop.BERRY)continue;
            if(x==0&&z==rz){add(p,x,0,z,"DIRT");add(p,x,1,z,"CHEST");continue;}
            boolean plant=crop.farmland()&&crop.plantingCell(x,z)&&!(Math.abs(x)==rx&&z==-rz);
            if(plant)p.add(new Placement(x,0,z,"FARMLAND","DIRT"));else add(p,x,0,z,"DIRT");
        }return List.copyOf(p);
    }
    public static List<Placement> castlePlan(Type type,int rx,int rz,int height){
        List<Placement> p=new ArrayList<>();
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            boolean ring=type==Type.CASTLE_RING||type==Type.CASTLE_OVAL;
            double dist=Math.hypot(x/(double)rx,z/(double)rz);
            boolean perimeter=ring?dist<=1.12&&dist>=.88:Math.abs(x)==rx||Math.abs(z)==rz;
            if(!perimeter)continue;
            for(int y=0;y<height;y++){if(z>=rz-1&&Math.abs(x)<=1&&y<2)continue;add(p,x,y,z,"COBBLESTONE");}
            if((x+z)%2==0)add(p,x,height,z,"STONE_BRICKS");
        }
        if(type==Type.CASTLE_KEEP){
            for(int xx:new int[]{-rx+1,rx-1})for(int zz:new int[]{-rz+1,rz-1})if(Math.max(Math.abs(xx),Math.abs(zz))>Math.min(3,Math.min(rx,rz)-2))for(int y=0;y<=height+1;y++)add(p,xx,y,zz,"STONE_BRICKS");
            int k=Math.min(3,Math.min(rx,rz)-2);
            for(int x=-k;x<=k;x++)for(int z=-k;z<=k;z++){
                add(p,x,0,z,"OAK_PLANKS");
                if(Math.abs(x)==k||Math.abs(z)==k){for(int y=1;y<=height+2;y++){if(x==0&&z==k&&y<=2)continue;add(p,x,y,z,"STONE_BRICKS");}}
                add(p,x,height+3,z,"SPRUCE_PLANKS");
            }
        }else for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)add(p,x,0,z,"OAK_PLANKS");
        add(p,0,1,-1,"CHEST");return List.copyOf(p);
    }
    public static List<Placement> rotate(List<Placement> plan,int rotation){
        int r=Math.floorMod(rotation,4);if(r==0)return plan;
        List<Placement> out=new ArrayList<>();String[] directions={"SOUTH","WEST","NORTH","EAST"};
        for(Placement p:plan){int x=p.dx(),z=p.dz();String block=p.block();
            if(block.startsWith("BED_")||block.startsWith("DOOR_")){
                String[] bits=block.split("_");int a=bits.length>2?Arrays.asList(directions).indexOf(bits[2]):0;
                block=bits[0]+"_"+bits[1]+"_"+directions[Math.floorMod(a+r,4)];
            }
            out.add(new Placement(switch(r){case 1->-z;case 2->-x;default->z;},p.dy(),switch(r){case 1->x;case 2->-z;default->-x;},block,p.cost()));
        }return List.copyOf(out);
    }
    public static List<Placement> styled(List<Placement> base,Style s){
        List<Placement> result=new ArrayList<>();for(Placement p:base){
            String m=p.block(),cost=p.cost();
            if(m.equals("OAK_PLANKS"))m=switch(s){case TIMBER->"SPRUCE_PLANKS";case STONE->p.dy()<3?"COBBLESTONE":"OAK_PLANKS";case ENGLISH->p.dy()>=3?"SPRUCE_PLANKS":"OAK_PLANKS";case SCOTTISH->p.dy()<3?"COBBLESTONE":"SPRUCE_PLANKS";case IRISH->p.dy()>=3?"OAK_PLANKS":p.dy()>0?"COBBLESTONE":"OAK_PLANKS";case WELSH->p.dy()<3?"STONE_BRICKS":"DARK_OAK_PLANKS";default->"OAK_PLANKS";};
            if(m.equals("OAK_LOG")&&(s==Style.SCOTTISH||s==Style.IRISH||s==Style.WELSH))m="COBBLESTONE";
            if(m.equals("OAK_PLANKS")&&s==Style.IRISH&&p.dy()>=3&&Math.abs(p.dx())%2==0)m="SPRUCE_PLANKS";
            if(m.equals("OAK_PLANKS")&&s==Style.ENGLISH&&p.dy()==1&&p.dz()%2==0)m="OAK_LOG";
            if(!m.equals(p.block())&&cost.equals(p.block()))cost=m;
            result.add(new Placement(p.dx(),p.dy(),p.dz(),m,cost));
        }return List.copyOf(result);
    }
    private static List<Placement> make(Type type){
        List<Placement> p=new ArrayList<>();
        if(type.castle())return castlePlan(type,type==Type.CASTLE?5:type==Type.CASTLE_KEEP?7:6,type==Type.CASTLE_OVAL?4:type==Type.CASTLE_KEEP?7:type==Type.CASTLE?5:6,4);
        if(type.wall()){
            for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
                boolean wall=switch(type){case WALL->z==0;case WALL_NS->x==0;case WALL_CORNER->z==0&&x<=0||x==0&&z>=0;case WALL_ARC->z>=0&&Math.abs(Math.hypot(x,z)-4)<.65;default->false;};
                if(wall)for(int y=0;y<=1;y++)add(p,x,y,z,"COBBLESTONE");
            }return List.copyOf(p);
        }
        if(type.farm())return farmPlan(type,2,3);
        if(type==Type.COTTAGE)return housePlan(2,3,2);
        if(type==Type.WELL){for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){if(x==0&&z==0)p.add(new Placement(x,0,z,"WATER","WATER_BUCKET"));else add(p,x,0,z,"COBBLESTONE");}add(p,1,1,1,"CHEST");return List.copyOf(p);}
        if(type==Type.CHAPEL||type==Type.INN||type==Type.STABLE){
            int rx=type==Type.STABLE?3:2,rz=type==Type.INN?4:3;
            p.addAll(housePlan(rx,rz,0));
            add(p,0,1,-rz+1,"CHEST");
            if(type==Type.CHAPEL){for(int y=5;y<=7;y++)add(p,0,y,0,"COBBLESTONE");add(p,-1,5,0,"COBBLESTONE");add(p,1,5,0,"COBBLESTONE");}
            if(type==Type.INN)add(p,1,1,-rz+1,"CRAFTING_TABLE");
            if(type==Type.STABLE)add(p,0,1,0,"OAK_FENCE");
            return List.copyOf(p);
        }
        // Open-sided medieval utility sheds: a small pad, four posts and a canopy.
        // Mine central 3×3 remains natural ground for future shaft excavation.
        int rx=type==Type.MINE?2:1,rz=type==Type.MINE?2:1;
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            if(type==Type.MINE&&Math.abs(x)<=1&&Math.abs(z)<=1)continue;
            add(p,x,0,z,type==Type.MINE?"COBBLESTONE":"OAK_PLANKS");
        }
        for(int x:new int[]{-rx,rx})for(int z:new int[]{-rz,rz})for(int y=1;y<=2;y++)add(p,x,y,z,"OAK_PLANKS");
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            if(type==Type.MINE&&Math.abs(x)<=1&&Math.abs(z)<=1)continue;
            add(p,x,3,z,"OAK_PLANKS");
        }
        add(p,type==Type.MINE?2:0,1,0,"CHEST");
        switch(type){
            case WORKSHOP,WOODCAMP->add(p,0,1,-1,"CRAFTING_TABLE");
            case SMITHY->add(p,0,1,-1,"FURNACE");
            default->{}
        }
        return List.copyOf(p);
    }
    public static List<Placement> blueprint(Type t){return blueprint(t,Style.THATCH);}
    private static final Map<String,List<Placement>> STYLES=new HashMap<>();
    static{for(Type t:Type.values())for(Style s:Style.values()){
        STYLES.put(t.name()+s.name(),styled(PLANS.get(t),s));
    }}
    /** Grade only the claimed plot, using a median height. Each excavated cell and fill cell is an explicit job. */
    public record Column(int dx,int dz,int height){}
    public record Grade(int y,List<Placement> work){}
    public static Grade grade(List<Column> columns,int preferred,int maxRelief){
        if(columns.isEmpty())return null;
        int[] h=columns.stream().mapToInt(Column::height).sorted().toArray();
        if(h[h.length-1]-h[0]>maxRelief)return null;
        int median=h[h.length/2],lo=Math.max(h[0],h[h.length-1]-3),hi=Math.min(h[h.length-1],h[0]+3);
        if(lo>hi)return null;
        int y=Math.max(lo,Math.min(hi,(median+Math.max(lo,Math.min(hi,preferred)))/2));
        List<Placement> cuts=new ArrayList<>(),fill=new ArrayList<>();
        for(Column c:columns){
            for(int yy=c.height();yy>y;yy--)cuts.add(new Placement(c.dx(),yy-y,c.dz(),"GRADE_CUT",""));
            for(int yy=c.height()+1;yy<=y;yy++)fill.add(new Placement(c.dx(),yy-y,c.dz(),"GRADE_FILL","DIRT"));
        }
        cuts.sort(Comparator.comparingInt(Placement::dy).reversed());fill.sort(Comparator.comparingInt(Placement::dy));
        cuts.addAll(fill);return new Grade(y,List.copyOf(cuts));
    }
    public static List<Placement> blueprint(Type t,Style s){return STYLES.get(t.name()+s.name());}
    public static int halfX(Type t,Style s){return blueprint(t,s).stream().mapToInt(p->Math.abs(p.dx())).max().orElse(0);}
    public static int halfZ(Type t,Style s){return blueprint(t,s).stream().mapToInt(p->Math.abs(p.dz())).max().orElse(0);}
    public static Map<String,Integer> cost(Type t){return cost(t,Style.THATCH);}
    public static Map<String,Integer> cost(Type t,Style s){
        Map<String,Integer> out=new TreeMap<>();for(Placement p:blueprint(t,s))if(!p.cost().isEmpty())out.merge(p.cost(),1,Integer::sum);return out;
    }
    public List<Order> orders(String c){return List.copyOf(queues.getOrDefault(c,List.of()));}
    public Order current(String c){return orders(c).stream().filter(o->!o.complete()&&!o.manual()).findFirst().orElse(null);}
    public boolean enqueue(String c,Type t,int x,int y,int z){return enqueue(c,t,Style.THATCH,x,y,z);}
    public boolean enqueue(String c,Type t,Style style,int x,int y,int z){
        return enqueue(c,t,style,x,y,z,List.of());
    }
    public boolean enqueue(String c,Type t,Style style,int x,int y,int z,List<Placement> plan){
        return enqueue(c,t,style,x,y,z,plan,halfX(t,style),halfZ(t,style),0,false);
    }
    public boolean enqueue(String c,Type t,Style style,int x,int y,int z,List<Placement> plan,int rx,int rz,int rotation,boolean manual){
        List<Order> list=queues.computeIfAbsent(c,k->new ArrayList<>());
        if(rx<0||rz<0||rx>24||rz>24||list.stream().filter(o->!o.complete()).count()>=5||list.stream().anyMatch(o->!o.upgrade()&&Math.abs((long)o.x()-x)<=rx+o.halfX()&&Math.abs((long)o.z()-z)<=rz+o.halfZ()))return false;
        if(list.size()>=128)return false;
        list.add(new Order(nextId++,t,style,x,y,z,0,manual?"自建 · 等待验收":"等待建造工","",1,plan,rx,rz,rotation));return true;
    }
    public boolean manual(String c,Type t,Style style,int x,int y,int z){
        return enqueue(c,t,style,x,y,z,List.of(),halfX(t,style),halfZ(t,style),0,true);
    }
    public boolean manualUpgrade(String c,Building b){
        if(!upgrade(c,b))return false;Order q=pending(c,b.id());replace(c,q.status("自建升级 · 等待验收"));return true;
    }
    public void confirmManual(String c,Order q,List<Placement> actual){
        if(!q.manual()||q.complete())return;
        List<Placement> plan=actual.isEmpty()?q.plan():actual;
        replace(c,new Order(q.id(),q.type(),q.style(),q.x(),q.y(),q.z(),plan.size(),"自建已完工",q.target(),q.tier(),plan,q.halfX(),q.halfZ(),q.rotation()));
    }
    public record Requirement(String key,String label,int count){}
    public static List<Requirement> requirements(Type type,int level){
        List<Requirement> r=new ArrayList<>();int l=Math.max(1,Math.min(3,level));
        if(type.farm()){
            Crop c=type.crop();r.add(new Requirement("STORAGE","箱子或木桶",1));if(c!=Crop.BERRY)r.add(new Requirement("WATER","水源",1));
            r.add(new Requirement(c.farmland()?"FARMLAND":"SOIL",c.farmland()?"耕地":"种植土壤",4+4*l));return List.copyOf(r);
        }
        if(type.wall()||type.castle()){r.add(new Requirement("STONE","石质建筑方块",(type.castle()?60:12)*l));if(type.castle())r.add(new Requirement("STORAGE","箱子或木桶",1));return List.copyOf(r);}
        r.add(new Requirement("STRUCTURE","木板或石质建材",8*l));
        if(type==Type.COTTAGE){r.add(new Requirement("BED","有效床位",l+1));r.add(new Requirement("DOOR","门",1));}
        else {r.add(new Requirement("STORAGE","箱子或木桶",type==Type.STOREHOUSE||type==Type.GRANARY?l:1));
            if(type==Type.WORKSHOP||type==Type.WOODCAMP)r.add(new Requirement("CRAFTING_TABLE","工作台",1));
            if(type==Type.SMITHY)r.add(new Requirement("FURNACE","熔炉",1));if(type==Type.WELL)r.add(new Requirement("WATER","水源",1));if(type==Type.STABLE)r.add(new Requirement("OAK_FENCE","橡木栅栏",1));if(type==Type.INN)r.add(new Requirement("CRAFTING_TABLE","工作台",1));}
        return List.copyOf(r);
    }
    public int level(String c,String building){return orders(c).stream().filter(o->o.complete()&&o.upgrade()&&o.target().equals(building)).mapToInt(Order::tier).max().orElse(1);}
    public Order pending(String c,String building){return orders(c).stream().filter(o->!o.complete()&&o.target().equals(building)).findFirst().orElse(null);}
    public boolean upgrade(String c,Building b){return upgrade(c,b,b==null?List.of():b.upgradePlan());}
    public boolean upgrade(String c,Building b,List<Placement> plan){
        if(b==null||b.level()>=3||pending(c,b.id())!=null)return false;
        List<Order> list=queues.computeIfAbsent(c,k->new ArrayList<>());
        if(list.stream().filter(o->!o.complete()).count()>=5||list.size()>=128)return false;
        list.add(new Order(nextId++,b.type(),Style.THATCH,b.x(),b.y(),b.z(),0,"等待工匠",b.id(),b.level()+1,plan,b.halfX(),b.halfZ(),b.rotation()));return true;
    }
    public static List<Placement> starterPlan(){return housePlan(2,3,3);}
    public void starter(String c,int x,int y,int z){List<Placement> plan=starterPlan();queues.computeIfAbsent(c,k->new ArrayList<>()).add(new Order(nextId++,Type.COTTAGE,Style.THATCH,x,y,z,plan.size(),"已完工","",1,plan));}
    public void replace(String c,Order o){List<Order> list=queues.get(c);if(list==null)return;for(int i=0;i<list.size();i++)if(list.get(i).id()==o.id()){list.set(i,o);return;}}
    public boolean cancel(String c,int id){List<Order> list=queues.get(c);return list!=null&&list.removeIf(o->o.id()==id&&!o.complete());}
    public void save(Properties p){p.setProperty("construction.next",String.valueOf(nextId));queues.forEach((id,list)->p.setProperty("construction."+id,String.join(";",list.stream().map(Order::encode).toList())));}
    public void load(Properties p){nextId=Integer.parseInt(p.getProperty("construction.next","1"));for(String k:p.stringPropertyNames())if(k.startsWith("construction.")&&!k.equals("construction.next")){
        List<Order> list=new ArrayList<>();for(String v:p.getProperty(k).split(";"))if(!v.isEmpty())list.add(Order.decode(v));queues.put(k.substring(13),list);
    }}
}
