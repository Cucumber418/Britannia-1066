package io.britannia1066.core;

import java.util.*;

/** Original, deliberately schematic 1066-inspired map. Coordinates are not copied from a game. */
public final class Geography {
    public static final int SCALE = 12;
    public enum Rank { EMPIRE, KINGDOM, DUCHY, COUNTY }
    public record Point(int x, int z) {}
    public record Title(String id, String name, Rank rank, String parent, String rulerName) {}
    public record County(String id, String land, int mapX, int mapZ) {
        public int x() { return mapX * SCALE; }
        public int z() { return mapZ * SCALE; }
    }
    public record Rect(int x1, int z1, int x2, int z2) {
        public Rect {
            if (x1 > x2 || z1 > z2) throw new IllegalArgumentException("Invalid rectangle");
        }
        public long area() { return ((long)x2-x1+1)*((long)z2-z1+1); }
        public boolean contains(int x, int z) { return x >= x1 && x <= x2 && z >= z1 && z <= z2; }
    }

    private final Map<String,Title> titles = new LinkedHashMap<>();
    private final List<County> counties = new ArrayList<>();
    private final Map<String,List<Point>> land = new LinkedHashMap<>();
    public Geography() {
        // Hand-drawn coastal outlines in map units; a later licensed historical/GIS layer can replace these.
        land.put("britain", points(-124,-465,-75,-515,-20,-495,22,-440,53,-402,74,-346,39,-306,70,-252,111,-190,135,-122,154,-64,164,-8,199,47,211,86,178,118,133,113,85,151,35,135,-35,159,-104,185,-151,159,-114,124,-77,106,-72,70,-123,45,-149,3,-111,-28,-106,-90,-78,-131,-115,-168,-146,-225,-123,-265,-150,-315,-122,-358,-149,-404));
        land.put("ireland", points(-359,-224,-298,-202,-258,-154,-245,-91,-258,-38,-230,25,-258,87,-302,122,-370,119,-423,80,-441,17,-426,-26,-452,-76,-422,-137,-402,-180));
        land.put("hebrides", points(-212,-422,-187,-432,-164,-389,-183,-344,-207,-354,-226,-389));
        land.put("orkney", points(-41,-553,10,-556,23,-536,-3,-524,-47,-529));
        land.put("man", points(-191,-100,-172,-91,-167,-61,-187,-55,-199,-79));
        add("k_england","英格兰王国",Rank.KINGDOM,null,"英格兰国王");
        add("k_scotland","苏格兰王国",Rank.KINGDOM,null,"苏格兰国王");
        add("k_wales","威尔士诸邦",Rank.KINGDOM,null,"威尔士大领主");
        add("k_ireland","爱尔兰诸邦",Rank.KINGDOM,null,"爱尔兰大领主");
        duchy("d_wessex","韦塞克斯","k_england"); duchy("d_kent","东南诸郡","k_england");
        duchy("d_mercia","麦西亚","k_england"); duchy("d_anglia","东盎格利亚","k_england");
        duchy("d_northumbria","诺森布里亚","k_england");
        duchy("d_lothian","洛锡安","k_scotland"); duchy("d_alba","阿尔巴","k_scotland");
        duchy("d_isles","群岛","k_scotland");
        duchy("d_gwynedd","圭内斯","k_wales"); duchy("d_deheubarth","德赫巴思","k_wales");
        duchy("d_ulster","阿尔斯特","k_ireland"); duchy("d_connacht","康诺特","k_ireland");
        duchy("d_leinster","伦斯特","k_ireland"); duchy("d_munster","芒斯特","k_ireland");
        county("c_london","伦敦","d_kent","britain",133,88);
        county("c_kent","肯特","d_kent","britain",181,92);
        county("c_sussex","苏塞克斯","d_kent","britain",121,120);
        county("c_wessex","温彻斯特","d_wessex","britain",65,99);
        county("c_devon","德文","d_wessex","britain",-58,140);
        county("c_cornwall","康沃尔","d_wessex","britain",-123,155);
        county("c_gloucester","格洛斯特","d_wessex","britain",8,58);
        county("c_oxford","牛津","d_mercia","britain",60,58);
        county("c_warwick","沃里克","d_mercia","britain",50,12);
        county("c_shrewsbury","什鲁斯伯里","d_mercia","britain",-28,-8);
        county("c_chester","切斯特","d_mercia","britain",-38,-69);
        county("c_lincoln","林肯","d_mercia","britain",103,-56);
        county("c_norfolk","诺福克","d_anglia","britain",160,5);
        county("c_suffolk","萨福克","d_anglia","britain",177,44);
        county("c_york","约克","d_northumbria","britain",65,-125);
        county("c_durham","达勒姆","d_northumbria","britain",39,-189);
        county("c_northumberland","诺森伯兰","d_northumbria","britain",27,-236);
        county("c_cumberland","坎伯兰","d_northumbria","britain",-51,-185);
        county("c_berwick","贝里克","d_lothian","britain",40,-266);
        county("c_edinburgh","爱丁堡","d_lothian","britain",6,-294);
        county("c_galloway","加洛韦","d_lothian","britain",-93,-247);
        county("c_perth","珀斯","d_alba","britain",-25,-336);
        county("c_aberdeen","阿伯丁","d_alba","britain",44,-367);
        county("c_moray","马里","d_alba","britain",-22,-406);
        county("c_highlands","高地","d_alba","britain",-92,-403);
        county("c_caithness","凯斯内斯","d_alba","britain",-53,-473);
        county("c_hebrides","赫布里底","d_isles","hebrides",-194,-389);
        county("c_orkney","奥克尼","d_isles","orkney",-13,-540);
        county("c_man","马恩","d_isles","man",-183,-78);
        county("c_gwynedd","圭内斯","d_gwynedd","britain",-105,-29);
        county("c_powys","波伊斯","d_gwynedd","britain",-79,12);
        county("c_dyfed","迪费德","d_deheubarth","britain",-118,27);
        county("c_gwent","格温特","d_deheubarth","britain",-60,67);
        county("c_antrim","安特里姆","d_ulster","ireland",-298,-164);
        county("c_donegal","多尼戈尔","d_ulster","ireland",-382,-146);
        county("c_armagh","阿马","d_ulster","ireland",-302,-103);
        county("c_mayo","梅奥","d_connacht","ireland",-401,-55);
        county("c_galway","戈尔韦","d_connacht","ireland",-394,1);
        county("c_roscommon","罗斯康芒","d_connacht","ireland",-350,-33);
        county("c_dublin","都柏林","d_leinster","ireland",-270,-14);
        county("c_meath","米斯","d_leinster","ireland",-313,-39);
        county("c_kildare","基尔代尔","d_leinster","ireland",-307,17);
        county("c_wexford","韦克斯福德","d_leinster","ireland",-276,65);
        county("c_limerick","利默里克","d_munster","ireland",-364,45);
        county("c_cork","科克","d_munster","ireland",-348,95);
        county("c_kerry","凯里","d_munster","ireland",-402,74);
        for (County c : counties) {
            if (!c.land.equals(landAt(c.x(),c.z()))) throw new IllegalStateException("County seed is offshore: "+c.id);
        }
    }
    private static List<Point> points(int... a) {
        List<Point> p=new ArrayList<>(); for(int i=0;i<a.length;i+=2)p.add(new Point(a[i],a[i+1])); return List.copyOf(p);
    }
    private void add(String id,String name,Rank rank,String parent,String ruler) {
        titles.put(id,new Title(id,name,rank,parent,ruler));
    }
    private void duchy(String id,String name,String parent) { add(id,name+"公国",Rank.DUCHY,parent,name+"公爵"); }
    private void county(String id,String name,String parent,String landId,int x,int z) {
        add(id,name+"伯爵领",Rank.COUNTY,parent,name+"伯爵");
        counties.add(new County(id,landId,x,z));
    }
    public Map<String,Title> titles(){return Collections.unmodifiableMap(titles);}
    public List<County> counties(){return Collections.unmodifiableList(counties);}
    public Map<String,List<Point>> outline(){return Collections.unmodifiableMap(land);}
    public Title title(String id){return titles.get(id);}
    public County county(String id){return counties.stream().filter(c->c.id.equals(id)).findFirst().orElse(null);}
    private static boolean contains(List<Point> polygon,double x,double z) {
        boolean inside=false;
        for(int i=0,j=polygon.size()-1;i<polygon.size();j=i++){
            Point a=polygon.get(i),b=polygon.get(j);
            if((a.z>z)!=(b.z>z) && x<(double)(b.x-a.x)*(z-a.z)/(b.z-a.z)+a.x)inside=!inside;
        }
        return inside;
    }
    public String landAt(int x,int z) {
        for(var e:land.entrySet())if(contains(e.getValue(),(double)x/SCALE,(double)z/SCALE))return e.getKey();
        return null;
    }
    public County countyAt(int x,int z) {
        String l=landAt(x,z);if(l==null)return null;
        County best=null;long distance=Long.MAX_VALUE;
        for(County c:counties){if(!c.land.equals(l))continue;long dx=(long)c.x()-x,dz=(long)c.z()-z,d=dx*dx+dz*dz;if(d<distance){best=c;distance=d;}}
        return best;
    }
    public boolean containsCounty(String id,Rect r) {
        if(r.area()>128L*128L || (long)r.x2-r.x1+1>128 || (long)r.z2-r.z1+1>128)return false;
        for(long x=r.x1;x<=r.x2;x++)for(long z=r.z1;z<=r.z2;z++){County c=countyAt((int)x,(int)z);if(c==null||!c.id.equals(id))return false;}
        return true;
    }
    public int elevation(int x,int z) {
        if(landAt(x,z)==null)return 52;
        double h=69+7*Math.sin(x/350.0)+5*Math.cos(z/410.0)+3*Math.sin((x+z)/93.0);
        if(z<-3000) h+=15;
        return Math.max(66,(int)Math.round(h));
    }
}
