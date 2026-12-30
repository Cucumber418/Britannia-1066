package io.britannia1066.core;

import static java.lang.Math.*;
import io.britannia1066.core.Geography.County;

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
    private static double hill(double x,double z,double cx,double cz,double rx,double rz){
        return exp(-pow((x-cx)/rx,2)-pow((z-cz)/rz,2));
    }
    public static int rawHeight(Geography map,int x,int z){
        String land=map.landAt(x,z);
        double detail=noise(x/55.0,z/55.0)*3+noise(x/18.0,z/18.0)*1.5;
        if(land==null)return (int)round(43+noise(x/200.0,z/200.0)*8+detail);
        double mx=x/12.0,mz=z/12.0;
        // Separate geography transforms preserve the prototype's title/seat coordinates.
        double lat=52.5-mz*.012,lon=-3.3+mx*.024;
        if(land.equals("ireland")){lat=53.2-mz*.018;lon=-7.0+(mx+330)*.020;}
        if(land.equals("hebrides")){lat=57.4-(mz+389)*.014;lon=-6.7+(mx+194)*.017;}
        if(land.equals("orkney")){lat=59.0-(mz+540)*.01;lon=-3.0+(mx+13)*.02;}
        if(land.equals("man")){lat=54.22-(mz+78)*.012;lon=-4.55+(mx+183)*.018;}
        // Named regional belts also support deliberately schematic coastline cells and offline development.
        double relief=40;
        if(land.equals("britain")){
            relief+=720*hill(mx,mz,-88,-409,65,75)+460*hill(mx,mz,-25,-355,64,60)
                +460*hill(mx,mz,-57,-184,43,50)+290*hill(mx,mz,13,-104,29,115)
                +580*hill(mx,mz,-106,-15,33,78)+150*hill(mx,mz,-80,137,66,28);
        }else if(land.equals("ireland")){
            relief+=350*hill(mx,mz,-395,-145,45,36)+420*hill(mx,mz,-410,72,45,36)+265*hill(mx,mz,-283,24,24,42)
                +200*hill(mx,mz,-403,-39,31,41);
        }else relief+=120+130*noise(mx/11,mz/11);
        double dem=ReliefGrid.meters(lat,lon);
        double meters=Double.isFinite(dem)&&dem>0?dem*.82+relief*.18:relief;
        double rugged= (noise(x/180.0,z/180.0)*.20+noise(x/64.0,z/64.0)*.09)*meters;
        // Fade to low coastal plains; blend fine-scale ridges above the DEM grid spacing.
        double coast=1;for(int radius:new int[]{36,96,192}){
            if(map.landAt(x-radius,z)==null||map.landAt(x+radius,z)==null||map.landAt(x,z-radius)==null||map.landAt(x,z+radius)==null){
                coast=radius==36?.16:radius==96?.46:.75;break;
            }
        }
        return (int)round(max(64,min(289,64+coast*max(2,(meters+rugged)*.205)+detail+4*noise(x/100.0,z/100.0))));
    }
    public static County settlement(Geography map,int x,int z){
        for(County c:map.counties())if(abs(c.x()-x)<=34&&abs(c.z()-z)<=34)return c;return null;
    }
    public static int height(Geography map,int x,int z){
        int h=rawHeight(map,x,z);County c=settlement(map,x,z);
        if(c==null||h<63)return h;
        int d=max(abs(x-c.x()),abs(z-c.z()));double blend=1-smooth(max(0,min(1,(d-25)/9.0)));
        return (int)round(h*(1-blend)+rawHeight(map,c.x(),c.z())*blend);
    }
    /** Continuous intersecting sinuous tunnels, plus wider caverns. */
    public static boolean cave(int x,int y,int z,int surface,boolean town){
        if(y<-59||y>surface-5||y>175)return false;
        double a=sin(x/30.0+1.3*sin(z/48.0)+y/23.0);
        double b=sin(z/29.0+1.4*sin(x/42.0)-y/25.0);
        double width=.12+.12*(.5+.5*sin(y/16.0+x/37.0+z/39.0));
        boolean tunnel=abs(a)<width&&abs(b)<width*1.4;
        boolean chamber=sin(x/18.0+y/30.0)*sin(z/21.0-y/27.0)*sin(y/16.0+(x-z)/68.0)>.77;
        return tunnel||chamber;
    }
    /** Natural shaft mouths only away from towns and above sea level. */
    public static boolean entrance(int x,int y,int z,int surface,boolean town){
        if(town||surface<67||y<surface-55||y>surface)return false;
        int cx=floorDiv(x,192),cz=floorDiv(z,192);
        long h=hash(cx,11,cz);if(floorMod(h,4)!=0)return false;
        double depth=surface-y,dx=x-(cx*192+40+floorMod(h,110))+depth*.35,dz=z-(cz*192+40+floorMod(h>>>16,110))+depth*.15;
        return dx*dx+dz*dz<9+depth*.035;
    }
    /** Approximate river corridors in schematic map units, derived from the named geographic regions. */
    private static final int[][] RIVERS={
        {57,58,88,74,133,88,198,85}, // Thames
        {-77,3,-28,-8,-2,28,8,58,-48,83}, // Severn
        {12,-46,50,-30,103,-56,145,-57}, // Trent/Humber
        {-88,-265,-63,-290,-80,-316}, // Clyde
        {-350,-33,-364,3,-364,45,-405,64} // Shannon
    };
    public static boolean river(int x,int z){
        double xx=x/12.0,zz=z/12.0;double bend=noise(x/110.0,z/110.0)*2;
        for(int[] river:RIVERS)for(int i=0;i+3<river.length;i+=2){
            double ax=river[i],az=river[i+1],dx=river[i+2]-ax,dz=river[i+3]-az;
            double t=max(0,min(1,((xx-ax)*dx+(zz-az)*dz)/(dx*dx+dz*dz)));
            double dd=hypot(xx-ax-t*dx,zz-az-t*dz);
            if(dd<.6+abs(bend)*.32)return true;
        }return false;
    }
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
