package io.britannia1066.core;

import java.util.*;

/** Original, deliberately schematic 1066-inspired map. Coordinates are not copied from a game. */
public final class Geography {
    public static final int SCALE = 1;
    public enum Rank { EMPIRE, KINGDOM, DUCHY, COUNTY }
    public record Point(int x, int z) {}
    public record Title(String id, String name, Rank rank, String parent, String rulerName) {}
    public record County(String id, String land, int mapX, int mapZ) {
        public int x() { return mapX * SCALE; }
        public int z() { return mapZ * SCALE; }
    }
    public record Settlement(String id,String county,String name,int x,int z,boolean primary){}
    private final List<Settlement> settlements=new ArrayList<>();
    private final Map<String,SettlementLayout> layouts=new LinkedHashMap<>();
    public SettlementLayout layout(String id){return layouts.get(id);}
    private final Map<Long,List<Settlement>> nearbySettlements=new HashMap<>();
    public List<Settlement> settlements(){return Collections.unmodifiableList(settlements);}
    private static long cell(int x,int z){return ((long)Math.floorDiv(x,128)<<32)^(Math.floorDiv(z,128)&0xffffffffL);}
    private void addSettlement(Settlement s){
        settlements.add(s);
        for(int cx=Math.floorDiv(s.x()-95,128);cx<=Math.floorDiv(s.x()+95,128);cx++)for(int cz=Math.floorDiv(s.z()-95,128);cz<=Math.floorDiv(s.z()+95,128);cz++)
            nearbySettlements.computeIfAbsent(((long)cx<<32)^(cz&0xffffffffL),k->new ArrayList<>()).add(s);
    }
    public Settlement settlementAt(int x,int z){Settlement s=nearSettlement(x,z,34);return s;}
    public List<Settlement> settlementCandidates(int x,int z){return nearbySettlements.getOrDefault(cell(x,z),List.of());}
    public Settlement nearSettlement(int x,int z,int radius){
        Settlement best=null;double d=Double.POSITIVE_INFINITY;
        for(Settlement s:nearbySettlements.getOrDefault(cell(x,z),List.of())){int a=Math.abs(x-s.x()),b=Math.abs(z-s.z());if(a>radius||b>radius)continue;double n=(double)a*a+(double)b*b;if(n<d){best=s;d=n;}}
        return best;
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
        // A real equirectangular projection uses the same ETOPO1 field for every island.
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
        county("c_london","伦敦","d_kent","britain",51.535,-0.105);
        county("c_kent","肯特","d_kent","britain",51.28,1.08);
        county("c_sussex","苏塞克斯","d_kent","britain",50.86,-0.85);
        county("c_wessex","温彻斯特","d_wessex","britain",51.063,-1.31);
        county("c_devon","德文","d_wessex","britain",50.72,-3.53);
        county("c_cornwall","康沃尔","d_wessex","britain",50.37,-4.15);
        county("c_gloucester","格洛斯特","d_wessex","britain",51.87,-2.24);
        county("c_oxford","牛津","d_mercia","britain",51.75,-1.26);
        county("c_warwick","沃里克","d_mercia","britain",52.28,-1.59);
        county("c_shrewsbury","什鲁斯伯里","d_mercia","britain",52.71,-2.75);
        county("c_chester","切斯特","d_mercia","britain",53.19,-2.89);
        county("c_lincoln","林肯","d_mercia","britain",53.23,-0.54);
        county("c_norfolk","诺福克","d_anglia","britain",52.63,1.3);
        county("c_suffolk","萨福克","d_anglia","britain",52.06,1.15);
        county("c_york","约克","d_northumbria","britain",53.96,-1.08);
        county("c_durham","达勒姆","d_northumbria","britain",54.78,-1.57);
        county("c_northumberland","诺森伯兰","d_northumbria","britain",55.17,-1.69);
        county("c_cumberland","坎伯兰","d_northumbria","britain",54.89,-2.93);
        county("c_berwick","贝里克","d_lothian","britain",55.77,-2.01);
        county("c_edinburgh","爱丁堡","d_lothian","britain",55.95,-3.19);
        county("c_galloway","加洛韦","d_lothian","britain",54.84,-4.05);
        county("c_perth","珀斯","d_alba","britain",56.4,-3.44);
        county("c_aberdeen","阿伯丁","d_alba","britain",57.15,-2.1);
        county("c_moray","马里","d_alba","britain",57.65,-3.32);
        county("c_highlands","高地","d_alba","britain",57.48,-4.23);
        county("c_caithness","凯斯内斯","d_alba","britain",58.43,-3.55);
        county("c_hebrides","赫布里底","d_isles","hebrides",58.21,-6.39);
        county("c_orkney","奥克尼","d_isles","orkney",58.98,-2.96);
        county("c_man","马恩","d_isles","man",54.19,-4.55);
        county("c_gwynedd","圭内斯","d_gwynedd","britain",53.14,-4.27);
        county("c_powys","波伊斯","d_gwynedd","britain",52.66,-3.14);
        county("c_dyfed","迪费德","d_deheubarth","britain",51.86,-4.31);
        county("c_gwent","格温特","d_deheubarth","britain",51.81,-2.72);
        county("c_antrim","安特里姆","d_ulster","ireland",54.72,-6.22);
        county("c_donegal","多尼戈尔","d_ulster","ireland",54.65,-8.11);
        county("c_armagh","阿马","d_ulster","ireland",54.35,-6.65);
        county("c_mayo","梅奥","d_connacht","ireland",53.86,-9.3);
        county("c_galway","戈尔韦","d_connacht","ireland",53.27,-9.05);
        county("c_roscommon","罗斯康芒","d_connacht","ireland",53.63,-8.19);
        county("c_dublin","都柏林","d_leinster","ireland",53.35,-6.26);
        county("c_meath","米斯","d_leinster","ireland",53.65,-6.68);
        county("c_kildare","基尔代尔","d_leinster","ireland",53.16,-6.91);
        county("c_wexford","韦克斯福德","d_leinster","ireland",52.34,-6.46);
        county("c_limerick","利默里克","d_munster","ireland",52.66,-8.62);
        county("c_cork","科克","d_munster","ireland",51.9,-8.47);
        county("c_kerry","凯里","d_munster","ireland",52.26,-9.7);
        for (County c : counties) {
            if (!c.land.equals(landAt(c.x(),c.z()))) throw new IllegalStateException("County seed is offshore: "+c.id);
            addSettlement(new Settlement(c.id(),c.id(),title(c.id()).name().replace("伯爵领","")+"聚落",c.x(),c.z(),true));
        }
        for(County c:counties){
            int number=5+Math.floorMod(Terrain.hash(c.x(),71,c.z()),3);
            for(int n=0;n<number;n++){
                for(int attempt=0;attempt<180;attempt++){
                    long hash=Terrain.hash(c.x(),n*100+attempt,c.z());double angle=Math.floorMod(hash,360)*Math.PI/180;
                    int distance=125+Math.floorMod(hash>>>12,590),x=c.x()+(int)(Math.cos(angle)*distance),z=c.z()+(int)(Math.sin(angle)*distance);
                    County candidate=countyAt(x,z);
                    if(candidate==null||!candidate.id().equals(c.id())||!dryCenter(x,z,12))continue;
                    if(Terrain.naturalHeight(this,x,z)>140)continue;
                    if(settlements.stream().anyMatch(t->Math.abs(t.x()-x)<120&&Math.abs(t.z()-z)<120))continue;
                    String base=title(c.id()).name().replace("伯爵领","");
                    addSettlement(new Settlement("v_"+c.id().substring(2)+"_"+(n+1),c.id(),base+new String[]{"田庄","小丘村","溪畔村","柳木庄","牧场","橡林村","石溪村"}[n],x,z,false));break;
                }
            }
        }
        for(Settlement site:settlements)layouts.put(site.id(),SettlementLayout.plan(this,site));
    }
    private boolean dryCenter(int x,int z,int radius){
        int lo=300,hi=0;
        for(int a=-radius;a<=radius;a+=3)for(int b=-radius;b<=radius;b+=3){
            if(!SettlementLayout.dry(this,x+a,z+b,1))return false;int h=Terrain.naturalHeight(this,x+a,z+b);lo=Math.min(lo,h);hi=Math.max(hi,h);
        }return hi-lo<=5;
    }
    private static List<Point> points(int... a) {
        List<Point> p=new ArrayList<>(); for(int i=0;i<a.length;i+=2)p.add(new Point(a[i],a[i+1])); return List.copyOf(p);
    }
    private void add(String id,String name,Rank rank,String parent,String ruler) {
        titles.put(id,new Title(id,name,rank,parent,ruler));
    }
    private void duchy(String id,String name,String parent) { add(id,name+"公国",Rank.DUCHY,parent,name+"公爵"); }
    private void county(String id,String name,String parent,String landId,double latitude,double longitude) {
        add(id,name+"伯爵领",Rank.COUNTY,parent,name+"伯爵");
        int x=ReliefGrid.x(longitude),z=ReliefGrid.z(latitude),bx=x,bz=z;double best=Double.POSITIVE_INFINITY;
        // Historic seats may lie on an estuary or steep slope at this compressed scale.
        // Relocate only the Minecraft settlement footprint to the nearest suitable inland site.
        for(int dx=-120;dx<=120;dx+=8)for(int dz=-120;dz<=120;dz+=8){
            int a=x+dx,b=z+dz;if(!landId.equals(landAt(a,b))||!dryCenter(a,b,12))continue;
            if(id.equals("c_london")&&b>ReliefGrid.z(51.532))continue;
            boolean ok=true;double lo=Double.POSITIVE_INFINITY,hi=0;
            for(int i=-30;i<=30;i+=15)for(int j=-30;j<=30;j+=15){
                if(!landId.equals(landAt(a+i,b+j))){ok=false;break;}double h=ReliefGrid.height(a+i,b+j);lo=Math.min(lo,h);hi=Math.max(hi,h);
            }
            if(!ok)continue;
            if(counties.stream().anyMatch(c->Math.hypot(c.x()-a,c.z()-b)<84))continue;
            double score=Math.hypot(dx,dz)+(hi-lo)*1.6;if(score<best){best=score;bx=a;bz=b;}
        }
        if(!Double.isFinite(best)){
            for(int dx=-170;dx<=170;dx+=5)for(int dz=-170;dz<=170;dz+=5){int a=x+dx,b=z+dz;if(!landId.equals(landAt(a,b))||!dryCenter(a,b,12))continue;double score=Math.hypot(dx,dz);if(score<best){best=score;bx=a;bz=b;}}
        }
        if(!Double.isFinite(best))throw new IllegalStateException("No geographic seat for "+id);
        counties.add(new County(id,landId,bx,bz));
    }
    public Map<String,Title> titles(){return Collections.unmodifiableMap(titles);}
    public List<County> counties(){return Collections.unmodifiableList(counties);}
    public Map<String,List<Point>> outline(){return Collections.unmodifiableMap(land);}
    public Title title(String id){return titles.get(id);}
    public County county(String id){return counties.stream().filter(c->c.id.equals(id)).findFirst().orElse(null);}
    public String landAt(int x,int z) {return ReliefGrid.land(x,z);}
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
    public int elevation(int x,int z) {return Terrain.height(this,x,z);}
}
