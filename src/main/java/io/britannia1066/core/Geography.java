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
        county("c_wessex","温彻斯特","k_england","britain",51.063,-1.31);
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
        county("c_perth","珀斯","k_scotland","britain",56.4,-3.44);
        county("c_aberdeen","阿伯丁","d_alba","britain",57.15,-2.1);
        county("c_moray","马里","d_alba","britain",57.65,-3.32);
        county("c_highlands","高地","d_alba","britain",57.48,-4.23);
        county("c_caithness","凯斯内斯","d_alba","britain",58.43,-3.55);
        county("c_hebrides","赫布里底","d_isles","hebrides",58.21,-6.39);
        county("c_orkney","奥克尼","d_isles","orkney",58.98,-2.96);
        county("c_man","马恩","d_isles","man",54.19,-4.55);
        county("c_gwynedd","圭内斯","k_wales","britain",53.14,-4.27);
        county("c_powys","波伊斯","d_gwynedd","britain",52.66,-3.14);
        county("c_dyfed","迪费德","d_deheubarth","britain",51.86,-4.31);
        county("c_gwent","格温特","d_deheubarth","britain",51.81,-2.72);
        county("c_antrim","安特里姆","d_ulster","ireland",54.72,-6.22);
        county("c_donegal","多尼戈尔","d_ulster","ireland",54.65,-8.11);
        county("c_armagh","阿马","d_ulster","ireland",54.35,-6.65);
        county("c_mayo","梅奥","d_connacht","ireland",53.86,-9.3);
        county("c_galway","戈尔韦","d_connacht","ireland",53.27,-9.05);
        county("c_roscommon","罗斯康芒","d_connacht","ireland",53.63,-8.19);
        county("c_dublin","都柏林","k_ireland","ireland",53.35,-6.26);
        county("c_meath","米斯","d_leinster","ireland",53.65,-6.68);
        county("c_kildare","基尔代尔","d_leinster","ireland",53.16,-6.91);
        county("c_wexford","韦克斯福德","d_leinster","ireland",52.34,-6.46);
        county("c_limerick","利默里克","d_munster","ireland",52.66,-8.62);
        county("c_cork","科克","d_munster","ireland",51.9,-8.47);
        county("c_kerry","凯里","d_munster","ireland",52.26,-9.7);
        for (County c : counties) {
            if (!c.land.equals(landAt(c.x(),c.z()))) throw new IllegalStateException("County seed is offshore: "+c.id);
            addSettlement(new Settlement(c.id(),c.id(),title(c.id()).name().replace("伯爵领","")+"领主府 ("+englishSeat(c.id())+")",c.x(),c.z(),true));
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
                    addSettlement(new Settlement("v_"+c.id().substring(2)+"_"+(n+1),c.id(),localName(c.id(),n),x,z,false));break;
                }
            }
        }
        for(Settlement site:settlements)layouts.put(site.id(),SettlementLayout.plan(this,site));
    }
    // Local-name pools are drawn from regional toponyms; compressed-map placement is approximate.
    private static String englishSeat(String id){return switch(id){
        case "c_wessex"->"Winchester";case "c_northumberland"->"Northumberland";case "c_highlands"->"Highlands";case "c_man"->"Man";default->{String q=id.substring(2);yield q.substring(0,1).toUpperCase(Locale.ROOT)+q.substring(1);}
    };}
    private static String localName(String county,int n){
        String pool=switch(county){
            case "c_london"->"威斯敏斯特|Westminster;哈克尼|Hackney;伊斯灵顿|Islington";
            case "c_kent"->"坎特伯雷|Canterbury;费弗舍姆|Faversham;桑威奇|Sandwich";
            case "c_sussex"->"刘易斯|Lewes;奇切斯特|Chichester;佩特沃斯|Petworth";
            case "c_wessex"->"罗姆西|Romsey;奥尔顿|Alton;安多弗|Andover";
            case "c_devon"->"托特尼斯|Totnes;蒂弗顿|Tiverton;锡德茅斯|Sidmouth";
            case "c_cornwall"->"博德明|Bodmin;洛斯特威西尔|Lostwithiel;法尔茅斯|Falmouth";
            case "c_gloucester"->"图克斯伯里|Tewkesbury;斯特劳德|Stroud;温奇科姆|Winchcombe";
            case "c_oxford"->"阿宾登|Abingdon;伍德斯托克|Woodstock;威特尼|Witney";
            case "c_warwick"->"凯尼尔沃思|Kenilworth;斯特拉特福|Stratford;阿瑟斯通|Atherstone";
            case "c_shrewsbury"->"奥斯沃斯特里|Oswestry;拉德洛|Ludlow;布里奇诺斯|Bridgnorth";
            case "c_chester"->"弗罗德舍姆|Frodsham;塔彭利|Tarporley;南特威奇|Nantwich";
            case "c_lincoln"->"斯坦福|Stamford;霍恩卡斯尔|Horncastle;斯利福德|Sleaford";
            case "c_norfolk"->"怀蒙德姆|Wymondham;艾尔舍姆|Aylsham;迪勒姆|Dereham";
            case "c_suffolk"->"贝里圣埃德蒙兹|Bury St Edmunds;萨德伯里|Sudbury;伍德布里奇|Woodbridge";
            case "c_york"->"塞尔比|Selby;里彭|Ripon;皮克林|Pickering";
            case "c_durham"->"切斯特勒街|Chester-le-Street;毕晓普奥克兰|Bishop Auckland;塞奇菲尔德|Sedgefield";
            case "c_northumberland"->"阿尼克|Alnwick;赫克瑟姆|Hexham;莫珀斯|Morpeth";
            case "c_cumberland"->"彭里斯|Penrith;布兰普顿|Brampton;凯西克|Keswick";
            case "c_berwick"->"邓斯|Duns;科尔德斯特里姆|Coldstream;艾茅斯|Eyemouth";
            case "c_edinburgh"->"达尔基斯|Dalkeith;林利斯戈|Linlithgow;马瑟尔堡|Musselburgh";
            case "c_galloway"->"柯库布里|Kirkcudbright;惠特霍恩|Whithorn;威格敦|Wigtown";
            case "c_perth"->"邓凯尔德|Dunkeld;斯昆|Scone;克里夫|Crieff";
            case "c_aberdeen"->"因弗鲁里|Inverurie;班科里|Banchory;埃隆|Ellon";
            case "c_moray"->"埃尔金|Elgin;福里斯|Forres;法赫伯斯|Fochabers";
            case "c_highlands"->"因弗内斯|Inverness;丁沃尔|Dingwall;比尤利|Beauly";
            case "c_caithness"->"瑟索|Thurso;威克|Wick;利布斯特|Lybster";
            case "c_hebrides"->"斯托诺韦|Stornoway;塔伯特|Tarbert;巴拉瓦斯|Barvas";
            case "c_orkney"->"柯克沃尔|Kirkwall;斯特罗姆内斯|Stromness;费恩斯敦|Finstown";
            case "c_man"->"皮尔|Peel;拉姆齐|Ramsey;拉克西|Laxey";
            case "c_gwynedd"->"班戈|Bangor;康威|Conwy;兰贝里斯|Llanberis";
            case "c_powys"->"韦尔什浦|Welshpool;马汉莱斯|Machynlleth;兰德林多德|Llandrindod";
            case "c_dyfed"->"卡迪根|Cardigan;卡马森|Carmarthen;滕比|Tenby";
            case "c_gwent"->"阿伯加文尼|Abergavenny;凯尔利昂|Caerleon;蒙茅斯|Monmouth";
            case "c_antrim"->"巴利米纳|Ballymena;拉恩|Larne;兰德尔斯敦|Randalstown";
            case "c_donegal"->"拉福|Raphoe;巴利香农|Ballyshannon;基利贝格斯|Killybegs";
            case "c_armagh"->"基迪|Keady;坦德拉吉|Tandragee;马克特希尔|Markethill";
            case "c_mayo"->"韦斯特波特|Westport;卡斯尔巴|Castlebar;巴利纳|Ballina";
            case "c_galway"->"图阿姆|Tuam;阿森赖|Athenry;洛里亚|Loughrea";
            case "c_roscommon"->"博伊尔|Boyle;斯特罗克斯敦|Strokestown;埃尔芬|Elphin";
            case "c_dublin"->"索兹|Swords;马拉海德|Malahide;拉斯法纳姆|Rathfarnham";
            case "c_meath"->"特里姆|Trim;纳文|Navan;凯尔斯|Kells";
            case "c_kildare"->"内斯|Naas;阿赛|Athy;基尔科克|Kilcock";
            case "c_wexford"->"恩尼斯科西|Enniscorthy;戈里|Gorey;纽罗斯|New Ross";
            case "c_limerick"->"阿迪尔|Adare;基尔马洛克|Kilmallock;阿斯基顿|Askeaton";
            case "c_cork"->"金塞尔|Kinsale;班登|Bandon;马洛|Mallow";
            case "c_kerry"->"基拉尼|Killarney;特拉利|Tralee;丁格尔|Dingle";
            default->englishSeat(county)+"|"+englishSeat(county);
        };
        String[] names=pool.split(";"),pair=names[n%names.length].split("\\|");int variant=n/names.length;
        return switch(variant){case 0->pair[0]+" ("+pair[1]+")";case 1->"上"+pair[0]+" (Upper "+pair[1]+")";default->pair[0]+"溪村 ("+pair[1]+" Brook)";};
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
    public Title kingdom(String county){Title t=title(county);while(t!=null&&t.rank()!=Rank.KINGDOM)t=title(t.parent());return t;}
    public String capital(String title){if("d_kent".equals(title))return "c_kent";return counties.stream().filter(c->Objects.equals(title,c.id())||Objects.equals(title,title(c.id()).parent())).map(County::id).findFirst().orElse("");}
    public static final Set<String> OPENING_DUCHIES=Set.of("d_wessex","d_mercia","d_northumbria","d_gwynedd");
    public boolean initialTitle(String id){Title t=title(id);return t!=null&&(t.rank()==Rank.COUNTY||OPENING_DUCHIES.contains(id));}
    public String capitalLord(String county){Title t=title(county);return t!=null&&Objects.equals(capital(t.parent()),county)?t.parent():county;}
    public Construction.Style regionalStyle(String county){return Construction.Style.regional(kingdom(county).id());}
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
