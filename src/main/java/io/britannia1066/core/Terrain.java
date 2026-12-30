package io.britannia1066.core;

import static java.lang.Math.*;
import io.britannia1066.core.Geography.Settlement;

/** Deterministic geography-informed relief, caves and clustered mineral deposits. */
public final class Terrain {
    private Terrain(){}
    public static long hash(int x,int y,int z){
        long n=x*341873128712L+y*42317861L+z*132897987541L;
        n=(n^(n>>>30))*0xbf58476d1ce4e5b9L;n=(n^(n>>>27))*0x94d049bb133111ebL;return n^(n>>>31);
    }
    private static double value(int x,int z){return (hash(x,0,z)>>>11)*0x1.0p-53*2-1;}
    private static double smooth(double t){return t*t*(3-2*t);}
    public static double noise(double x,double z){
        int a=(int)floor(x),b=(int)floor(z);double u=smooth(x-a),v=smooth(z-b);
        return (1-v)*((1-u)*value(a,b)+u*value(a+1,b))+v*((1-u)*value(a,b+1)+u*value(a+1,b+1));
    }
    private static double raw(Geography map,int x,int z){
        double base=ReliefGrid.height(x,z);
        if(map.landAt(x,z)==null)return Math.min(62.9,base);
        // Fine detail is deliberately low amplitude and fades at sea level. No per-column hash spikes.
        double detail=(noise(x/44.0,z/44.0)*1.5+noise(x/18.0,z/18.0)*.42)*Math.min(1,Math.max(0,(base-63)/10));
        return Math.max(63.1,base+detail);
    }
    public static int rawHeight(Geography map,int x,int z){return (int)round(raw(map,x,z));}
    public static int naturalHeight(Geography map,int x,int z){return (int)round(lakeHeight(x,z,raw(map,x,z)));}
    public static Settlement settlement(Geography map,int x,int z){
        for(Settlement c:map.settlementCandidates(x,z)){
            if(abs(x-c.x())>50||abs(z-c.z())>50)continue;
            SettlementLayout plan=map.layout(c.id());if(plan!=null&&plan.cleared(x,z))return c;
        }return null;
    }
    public static int height(Geography map,int x,int z){
        double h=raw(map,x,z);
        if(map.landAt(x,z)==null)return Math.min(62,(int)round(h));
        h=lakeHeight(x,z,h);
        // Rivers and lake basins are never suppressed by settlement generation.
        if(lake(map,x,z)!=null||river(x,z))return (int)round(h);
        for(Settlement c:map.settlementCandidates(x,z)){
            if(abs(x-c.x())>53||abs(z-c.z())>53)continue;
            SettlementLayout p=map.layout(c.id());if(p!=null)h=p.grade(x,z,h);
        }
        return (int)round(Math.max(14,Math.min(235,h)));
    }
    public record Lake(String name,int x,int z,int rx,int rz,double rotation,int surface,int depth){}
    private static Lake lakeAt(String name,double lat,double lon,int rx,int rz,double rotation,int surface,int depth){
        return new Lake(name,ReliefGrid.x(lon),ReliefGrid.z(lat),rx,rz,rotation,surface,depth);
    }
    public static final java.util.List<Lake> LAKES=java.util.List.of(
        lakeAt("尼斯湖",57.30,-4.48,9,128,.60,65,12),
        lakeAt("洛蒙德湖",56.10,-4.60,16,93,.32,64,8),
        lakeAt("温德米尔湖",54.36,-2.95,10,53,.20,69,6),
        lakeAt("内湖",54.62,-6.40,60,89,.25,65,7),
        lakeAt("厄恩湖",54.41,-7.74,20,68,-.80,69,7),
        lakeAt("科里布湖",53.46,-9.18,24,58,-.55,64,5)
    );
    private static double lakeDistance(Lake l,int x,int z){
        double dx=x-l.x(),dz=z-l.z(),a=cos(l.rotation()),b=sin(l.rotation());
        double d=hypot((dx*a-dz*b)/l.rx(),(dx*b+dz*a)/l.rz());
        return d+noise(x/40.0,z/40.0)*.07;
    }
    public static Lake lake(Geography g,int x,int z){
        if(g.landAt(x,z)==null)return null;
        for(Lake l:LAKES)if(abs(x-l.x())<l.rx()+l.rz()&&abs(z-l.z())<l.rx()+l.rz()&&lakeDistance(l,x,z)<1)return l;
        return null;
    }
    private static double lakeHeight(int x,int z,double base){
        for(Lake l:LAKES){
            if(abs(x-l.x())>l.rx()+l.rz()+100||abs(z-l.z())>l.rx()+l.rz()+100)continue;
            double d=lakeDistance(l,x,z);
            if(d<1)return Math.min(base,l.surface()-.65-smooth(1-d)*l.depth());
            // Continuous, gently graded bank on both sides of the shoreline.
            double width=Math.max(1.7,1+48.0/Math.min(l.rx(),l.rz()));
            if(d<width){double t=smooth((d-1)/(width-1));return Math.min(base,(l.surface()-.65)*(1-t)+base*t);}
        }return base;
    }
    /** Continuous intersecting sinuous tunnels, plus wider caverns. */
    public static boolean cave(int x,int y,int z,int surface,boolean town){
        if(y<-59||y>surface-(town?12:7)||y>175)return false;
        double a=sin(x/30.0+1.3*sin(z/48.0)+y/23.0);
        double b=sin(z/29.0+1.4*sin(x/42.0)-y/25.0);
        double width=.12+.12*(.5+.5*sin(y/16.0+x/37.0+z/39.0));
        boolean tunnel=abs(a)<width&&abs(b)<width*1.4;
        boolean chamber=sin(x/18.0+y/30.0)*sin(z/21.0-y/27.0)*sin(y/16.0+(x-z)/68.0)>.77;
        return tunnel||chamber;
    }
    /** Entrances are inclined hillside cuts, not vertical towers or shafts. */
    public static boolean entrance(int x,int y,int z,int surface,boolean town){return false;}
    // Geographic drainage corridors: simplified historic course at the shared projection.
    private static final double[][] RIVERS={
        {51.70,-2.02,51.75,-1.26,51.46,-.97,51.49,-.30,51.507,-.09,51.50,.08,51.47,.48,51.50,.83}, // Thames
        {52.47,-3.65,52.71,-2.75,52.19,-2.22,51.87,-2.24,51.63,-2.63}, // Severn
        {53.03,-2.19,52.92,-1.47,53.06,-.81,53.55,-.72,53.70,.05}, // Trent
        {55.47,-3.73,55.67,-3.98,55.86,-4.25,55.94,-4.66}, // Clyde
        {54.08,-7.95,53.95,-8.01,53.42,-8.01,53.00,-8.19,52.66,-8.62,52.63,-9.20} // Shannon
    };
    private record Segment(double x,double z,double dx,double dz,double length){}
    private static final java.util.List<Segment> CHANNELS=channels();
    private static java.util.List<Segment> channels(){
        var result=new java.util.ArrayList<Segment>();
        for(double[] river:RIVERS)for(int i=0;i+3<river.length;i+=2){
            double ax=ReliefGrid.x(river[i+1]),az=ReliefGrid.z(river[i]),dx=ReliefGrid.x(river[i+3])-ax,dz=ReliefGrid.z(river[i+2])-az;
            result.add(new Segment(ax,az,dx,dz,dx*dx+dz*dz));
        }return java.util.List.copyOf(result);
    }
    public static double riverDistance(int x,int z){
        double best=1000;
        for(Segment s:CHANNELS){
            if(x<min(s.x,s.x+s.dx)-20||x>max(s.x,s.x+s.dx)+20||z<min(s.z,s.z+s.dz)-20||z>max(s.z,s.z+s.dz)+20)continue;
            double t=max(0,min(1,((x-s.x)*s.dx+(z-s.z)*s.dz)/s.length));
            best=min(best,hypot(x-s.x-t*s.dx,z-s.z-t*s.dz));
        }return best;
    }
    public static boolean river(int x,int z){return riverDistance(x,z)<2.1+abs(noise(x/55.0,z/55.0))*1.5;}
    public enum Ore{NONE,COAL,COPPER,IRON,GOLD,LAPIS,DIAMOND}
    public static Ore ore(int x,int y,int z){
        int a=floorDiv(x,8),b=floorDiv(y,7),c=floorDiv(z,8);long h=hash(a,b,c);
        int choice=floorMod(h,100);
        Ore ore=y>30?(choice<34?Ore.COAL:choice<49?Ore.COPPER:choice<58?Ore.IRON:Ore.NONE)
            :y>0?(choice<20?Ore.IRON:choice<27?Ore.COPPER:choice<30?Ore.GOLD:choice<34?Ore.LAPIS:Ore.NONE)
            :choice<16?Ore.IRON:choice<21?Ore.GOLD:choice<25?Ore.IRON:choice<30?Ore.GOLD:choice<34?Ore.LAPIS:choice<38&&y<-24?Ore.DIAMOND:Ore.NONE;
        if(ore==Ore.NONE)return ore;
        double dx=floorMod(x,8)-(2+floorMod(h>>>8,4)),dy=floorMod(y,7)-(2+floorMod(h>>>15,3)),dz=floorMod(z,8)-(2+floorMod(h>>>22,4));
        return dx*dx+dy*dy*1.4+dz*dz<5.2?ore:Ore.NONE;
    }
}
