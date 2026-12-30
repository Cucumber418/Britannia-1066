package io.britannia1066.core;

import java.util.*;
import static java.lang.Math.*;
import io.britannia1066.core.Geography.*;

/** A deterministic, terrain-aware cluster of individually graded buildings, not a flattened square. */
public final class SettlementLayout {
    public enum Kind { FARMSTEAD, HAMLET, VILLAGE, MANOR, TOWN }
    public record Building(int x,int z,int rx,int rz,int floor,int rotation,boolean hall,boolean stone,int beds) {
        public int halfX(){return rotation%2==0?rx:rz;}
        public int halfZ(){return rotation%2==0?rz:rx;}
        public Rect bounds(){return new Rect(x-halfX()-1,z-halfZ()-1,x+halfX()+1,z+halfZ()+1);}
        public boolean contains(int a,int b){return bounds().contains(a,b);}
        public Point door(){
            int step=rz+2;return switch(rotation){case 0->new Point(x,z+step);case 1->new Point(x-step,z);case 2->new Point(x,z-step);default->new Point(x+step,z);};
        }
    }
    public record Field(int x1,int z1,int x2,int z2,int floor) {
        public Rect bounds(){return new Rect(x1,z1,x2,z2);}
        public int irrigation(){return (z1+z2)/2;}
        public int plots(){return (x2-x1+1)*(z2-z1);}
        public Point approach(){return new Point((x1+x2)/2,z1-1);}
    }
    private record Pad(Rect rect,int y){}
    private final Settlement site;
    private final Kind kind;
    private final int prosperity;
    private final List<Building> buildings=new ArrayList<>();
    private final List<Field> fields=new ArrayList<>();
    private final List<Pad> pads=new ArrayList<>();
    private final Set<Long> paths=new HashSet<>(), lights=new HashSet<>(), clear=new HashSet<>();
    private Building manor;
    private final Construction.Style style;
    private final Construction.Type manorType;
    private final int manorHeight;
    private static final Set<String> MARKET=Set.of("c_london","c_york","c_wessex","c_kent","c_dublin","c_chester","c_gloucester","c_lincoln");
    private SettlementLayout(Geography g,Settlement s){
        site=s;style=g.regionalStyle(s.county());String lord=g.capitalLord(s.county());boolean royal=g.initialTitle(lord)&&g.title(lord).rank()==Rank.KINGDOM,ducal=g.initialTitle(lord)&&g.title(lord).rank()==Rank.DUCHY;
        manorType=royal||ducal?Construction.Type.CASTLE_KEEP:Construction.Type.CASTLE;manorHeight=royal?5:ducal?4:3;Random rng=new Random(Terrain.hash(s.x(),s.id().hashCode(),s.z()));
        int h=Terrain.naturalHeight(g,s.x(),s.z());
        double fertility=1-max(0,min(1,(h-71)/85.0));
        prosperity=(int)round(20+fertility*35+rng.nextInt(30)+(MARKET.contains(s.county())?15:0));
        int roll=rng.nextInt(100);
        if(s.primary())kind=MARKET.contains(s.id())?Kind.TOWN:Kind.MANOR;
        else kind=roll<78?Kind.FARMSTEAD:roll<96?Kind.HAMLET:Kind.VILLAGE;
        int target=switch(kind){case FARMSTEAD->1+(rng.nextInt(4)==0?1:0);case HAMLET->2+rng.nextInt(2);case VILLAGE->3+rng.nextInt(2);case MANOR->2+prosperity/40;case TOWN->4+prosperity/30;};
        // Small irregular public clearing, enough for the sign, chest and birth point; no town-wide platform.
        Rect square=new Rect(s.x()-5,s.z()-5,s.x()+5,s.z()+6);
        pads.add(new Pad(square,h));
        for(int x=-5;x<=5;x++)for(int z=-5;z<=6;z++)if(abs(x)+abs(z)<=8)paths.add(key(s.x()+x,s.z()+z));
        if(s.primary()){
            manor=placeBuilding(g,rng,royal?9:ducal?7:5,royal?8:ducal?6:4,true,0,true,14);
            if(manor==null)manor=placeBuilding(g,rng,4,3,true,0,prosperity>=65,12);
            if(manor==null)throw new IllegalStateException("No manor site "+s.id());
        }
        for(int i=0;i<target;i++){
            int rx=2+rng.nextInt(kind==Kind.FARMSTEAD?2:3),rz=3+rng.nextInt(2);
            int beds=kind==Kind.TOWN&&rx>=3?2:1;
            Building b=placeBuilding(g,rng,rx,rz,false,beds,prosperity>=70&&rng.nextInt(3)==0,kind==Kind.FARMSTEAD?9:11);
            if(b==null&&i==0)b=placeBuilding(g,rng,2,3,false,1,false,8);
            if(b==null&&i==0)throw new IllegalStateException("No cottage site "+s.id());
        }
        int fieldCount=kind==Kind.TOWN?3:kind==Kind.MANOR||kind==Kind.VILLAGE?2:1;
        for(int i=0;i<fieldCount;i++)placeField(g,rng,kind==Kind.TOWN?5:kind==Kind.FARMSTEAD?3:4,kind==Kind.TOWN?4:3);
        // Natural settlements start with exactly one resident and one available post per bed.
        // One initial builder, guard and warehouse worker, plus each actual field.
        int extra=Math.max(0,Math.max(1,fields.size())+3-houses());
        for(int i=0;i<buildings.size();i++){
            Building b=buildings.get(i);if(b.hall())continue;
            int beds=1+Math.min(3,extra);extra-=beds-1;
            buildings.set(i,new Building(b.x(),b.z(),b.rx(),b.rz(),b.floor(),b.rotation(),false,b.stone(),beds));
        }
        for(Building b:buildings){
            var raw=b.hall()?Construction.castlePlan(manorType,b.rx(),b.rz(),manorHeight):Construction.housePlan(b.rx(),b.rz(),b.beds());
            blueprints.put(b,Construction.rotate(Construction.styled(raw,style),b.rotation()));
        }
        for(Field f:fields)farmBlueprints.put(f,Construction.farmPlan(fieldType(f),(f.x2()-f.x1())/2,(f.z2()-f.z1())/2));
        // Branching narrow tracks run to each actual entrance and cultivated patch, never across water.
        for(Building b:buildings)track(g,b.door(),rng);
        for(Field f:fields)track(g,f.approach(),rng);
        // Torches placed outside building footprints, beside occupied paths.
        for(Building b:buildings){Point d=b.door();int dx=d.x(),dz=d.z();
            for(int[] o:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                int a=dx+o[0],c=dz+o[1];if(dry(g,a,c,0)&&buildingAt(a,c)==null&&fieldAt(a,c)==null&&abs(a-s.x())+abs(c-s.z())>8){lights.add(key(a,c));break;}
            }
        }
        for(long k:paths){int x=(int)(k>>32),z=(int)k;for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)clear.add(key(x+dx,z+dz));}
        // Do not carve the entire surrounding forest. Leave a narrow gap around individual roofs and fields.
        for(Pad p:pads)for(int x=p.rect.x1()-3;x<=p.rect.x2()+3;x++)for(int z=p.rect.z1()-3;z<=p.rect.z2()+3;z++)clear.add(key(x,z));
        clear.addAll(lights);
    }
    static SettlementLayout plan(Geography g,Settlement s){return new SettlementLayout(g,s);}
    public Kind kind(){return kind;}
    public int prosperity(){return prosperity;}
    public List<Building> buildings(){return List.copyOf(buildings);}
    public List<Field> fields(){return List.copyOf(fields);}
    public Building manor(){return manor;}
    public Construction.Type manorType(){return manorType;}
    public Construction.Style style(){return style;}
    private final Map<Building,List<Construction.Placement>> blueprints=new HashMap<>();
    private final Map<Field,List<Construction.Placement>> farmBlueprints=new HashMap<>();
    public List<Construction.Placement> blueprint(Building b){return blueprints.getOrDefault(b,List.of());}
    public List<Construction.Placement> blueprint(Field f){return farmBlueprints.getOrDefault(f,List.of());}
    public Construction.Type fieldType(Field f){return prosperity<52&&Math.floorMod(f.x1(),3)==0?Construction.Type.CARROT_FARM:Construction.Type.FARM;}

    public int houses(){return (int)buildings.stream().filter(b->!b.hall).count();}
    public int beds(){return buildings.stream().mapToInt(Building::beds).sum();}
    public int plots(){return fields.stream().mapToInt(Field::plots).sum();}
    public int population(){return beds();}
    public Building buildingAt(int x,int z){for(Building b:buildings)if(b.contains(x,z))return b;return null;}
    public Field fieldAt(int x,int z){for(Field f:fields)if(f.bounds().contains(x,z))return f;return null;}
    public boolean path(int x,int z){return paths.contains(key(x,z));}
    public boolean light(int x,int z){return lights.contains(key(x,z));}
    public boolean cleared(int x,int z){return clear.contains(key(x,z));}
    public boolean entranceOrPlot(int x,int z){return path(x,z)||light(x,z)||buildingAt(x,z)!=null||fieldAt(x,z)!=null;}
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    static boolean dry(Geography g,int x,int z,int margin){
        if(g.landAt(x,z)==null||Terrain.naturalHeight(g,x,z)<65||Terrain.lake(g,x,z)!=null||Terrain.riverDistance(x,z)<4+margin)return false;
        return true;
    }
    private boolean available(Geography g,Rect r,int maxSlope){
        int min=300,max=0;
        for(Pad p:pads)if(r.x1()<=p.rect.x2()+2&&r.x2()>=p.rect.x1()-2&&r.z1()<=p.rect.z2()+2&&r.z2()>=p.rect.z1()-2)return false;
        for(int x=r.x1()-1;x<=r.x2()+1;x++)for(int z=r.z1()-1;z<=r.z2()+1;z++){
            if(!dry(g,x,z,1))return false;
            var c=g.countyAt(x,z);if(c==null||!c.id().equals(site.county()))return false;
            int h=Terrain.naturalHeight(g,x,z);min=min(min,h);max=max(max,h);if(max-min>maxSlope)return false;
        }
        return true;
    }
    private Building placeBuilding(Geography g,Random rng,int rx,int rz,boolean hall,int beds,boolean stone,int minDistance){
        int tries=0;
        for(int limit:new int[]{2,4,6})for(int attempt=0;attempt<220;attempt++){
            int rot=rng.nextInt(4);double angle=rng.nextDouble()*2*PI;
            int distance=minDistance+rng.nextInt(max(1,(kind==Kind.FARMSTEAD?23:34)-minDistance));
            int x=site.x()+(int)round(cos(angle)*distance),z=site.z()+(int)round(sin(angle)*distance);
            int hx=rot%2==0?rx:rz,hz=rot%2==0?rz:rx;
            Rect r=new Rect(x-hx-1,z-hz-1,x+hx+1,z+hz+1);
            if(!available(g,r,limit))continue;
            int y=Terrain.naturalHeight(g,x,z);Building b=new Building(x,z,rx,rz,y,rot,hall,stone,beds);
            Point door=b.door();if(!dry(g,door.x(),door.z(),0))continue;
            buildings.add(b);pads.add(new Pad(r,y));return b;
        }return null;
    }
    private void placeField(Geography g,Random rng,int rx,int rz){
        for(int limit:new int[]{2,4})for(int attempt=0;attempt<160;attempt++){
            double angle=rng.nextDouble()*2*PI;int distance=13+rng.nextInt(kind==Kind.FARMSTEAD?13:24);
            int x=site.x()+(int)round(cos(angle)*distance),z=site.z()+(int)round(sin(angle)*distance);
            Rect r=new Rect(x-rx,z-rz,x+rx,z+rz);
            if(!available(g,r,limit))continue;
            Field field=new Field(r.x1(),r.z1(),r.x2(),r.z2(),Terrain.naturalHeight(g,x,z));fields.add(field);pads.add(new Pad(r,field.floor()));return;
        }
    }
    private void track(Geography g,Point end,Random rng){
        int px=site.x(),pz=site.z(),mx=(px+end.x())/2+rng.nextInt(7)-3,mz=(pz+end.z())/2+rng.nextInt(7)-3;
        segment(g,px,pz,mx,mz);segment(g,mx,mz,end.x(),end.z());
    }
    private void segment(Geography g,int a,int b,int c,int d){
        int n=max(abs(c-a),abs(d-b));if(n==0)return;
        for(int i=0;i<=n;i++){int x=a+(int)round((c-a)*i/(double)n),z=b+(int)round((d-b)*i/(double)n);
            if(dry(g,x,z,0)&&buildingAt(x,z)==null&&fieldAt(x,z)==null)paths.add(key(x,z));
        }
    }
    /** Grade only foundations; smooth three-direction transitions with the existing terrain. */
    double grade(int x,int z,double base){
        double weighted=base,total=1;
        for(Pad p:pads){
            int d=max(max(p.rect.x1()-x,x-p.rect.x2()),max(p.rect.z1()-z,z-p.rect.z2()));
            if(d<=0)return p.y;
            if(d>=12)continue;double t=1-d/12.0,taper=t*t*(3-2*t),w=taper/max(.001,1-taper);
            weighted+=w*p.y;total+=w;
        }
        return weighted/total;
    }
}
