import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.zip.ZipFile;

/** Small dependency-free local bootstrap; never accepts Minecraft EULA automatically. */
public final class Launcher {
    private static final String VERSION="1.21.4";
    private static final String EULA="https://www.minecraft.net/en-us/eula";
    private static final String HOME="https://github.com/Cucumber418/Britannia-1066";
    private static final String UA="Britannia1066-Playtest/0.10.0 ("+HOME+")";
    private static final URI API=URI.create("https://fill.papermc.io/v3/projects/paper/versions/"+VERSION+"/builds");
    private static final Path ROOT=Path.of("").toAbsolutePath().normalize();
    private static final Path PAPER=ROOT.resolve("paper.jar");
    private static final Path PIN=ROOT.resolve("paper-download.properties");
    private static final Path EULA_FILE=ROOT.resolve("eula.txt");
    private static final Path PLUGIN=ROOT.resolve("plugins/britannia1066-0.10.0.jar");
    private record Build(int id, URI url, String sha) {}
    public static void main(String[] args) {
        try {
            if(args.length>0&&args[0].equals("--self-test")){selfTest();return;}
            if(args.length>0&&args[0].equals("--check")){checkPackage();return;}
            if(Runtime.version().feature()<21) throw new IOException("Java 21 is required.");
            checkPackage();
            ensurePaper();
            if(args.length>0&&args[0].equals("--download-only")){System.out.println("Download verified; no server started.");return;}
            if(!acceptEula()) {System.out.println("Server not started. Read the EULA, then run again if you agree.");return;}
            String ram=System.getenv().getOrDefault("BRITANNIA_RAM","3G");
            if(!ram.matches("[1-9][0-9]?[Gg]"))throw new IOException("BRITANNIA_RAM must be in whole GB, e.g. 3G.");
            String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")?"java.exe":"java").toString();
            System.out.println("Starting Britannia 1066. Wait for Done, then connect to 127.0.0.1:25565.");
            System.out.println("Enter stop in the server console to save and exit normally.");
            Process server=new ProcessBuilder(java,"-Xms512M","-Xmx"+ram,"-jar",PAPER.toString(),"--nogui").directory(ROOT.toFile()).inheritIO().start();
            int code=server.waitFor();if(code!=0)throw new IOException("Paper exited with code "+code+". Check logs/latest.log.");
        } catch(Exception e) {
            System.err.println("Britannia launcher: "+e.getMessage());
            System.err.println("See README.txt for troubleshooting. No world files have been erased.");
            System.exit(1);
        }
    }
    private static void checkPackage() throws IOException {
        if(!Files.isRegularFile(PLUGIN))throw new IOException("Missing built plugin: "+PLUGIN);
        try(ZipFile jar=new ZipFile(PLUGIN.toFile())) {
            if(jar.getEntry("plugin.yml")==null||jar.getEntry("io/britannia1066/server/BritanniaPlugin.class")==null)throw new IOException("Invalid Britannia plugin JAR.");
        }
        if(!Files.isRegularFile(ROOT.resolve("server.properties"))||!Files.isRegularFile(ROOT.resolve("bukkit.yml")))
            throw new IOException("Missing configuration. Extract every file from the ZIP into one new directory.");
        System.out.println("Package check passed: plugin and server configuration found.");
    }
    private static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }
    private static HttpRequest request(URI url) {
        return HttpRequest.newBuilder(url).header("User-Agent",UA).timeout(Duration.ofMinutes(5)).GET().build();
    }
    private static void ensurePaper() throws Exception {
        if(Files.isRegularFile(PAPER)) {
            if(Files.isRegularFile(PIN)){
                Properties pin=new Properties();try(InputStream in=Files.newInputStream(PIN)){pin.load(in);}
                String expected=pin.getProperty("sha256","");
                if(!VERSION.equals(pin.getProperty("version"))||!expected.matches("[0-9a-fA-F]{64}")||!hash(PAPER).equalsIgnoreCase(expected))
                    throw new IOException("Saved Paper JAR does not match recorded version/checksum. Move paper.jar and paper-download.properties aside, then run again.");
                System.out.println("Using verified cached Paper "+VERSION+" build "+pin.getProperty("build"));
            } else {
                System.out.println("Using manually supplied paper.jar (not checksum-pinned). Confirm it is official Paper "+VERSION+".");
                try(ZipFile z=new ZipFile(PAPER.toFile())){if(z.getEntry("META-INF/MANIFEST.MF")==null)throw new IOException("Invalid manually supplied paper.jar");}
            }
            return;
        }
        System.out.println("Downloading official Paper "+VERSION+" (first start needs internet).");
        var http=client();
        var response=http.send(request(API),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if(response.statusCode()!=200) throw new IOException("Paper API HTTP "+response.statusCode()+"; see README for the official manual download.");
        Build b=selectBuild(response.body());
        Path part=ROOT.resolve("paper.jar.part");
        try {
            var download=http.send(request(b.url()),HttpResponse.BodyHandlers.ofFile(part));
            if(download.statusCode()!=200)throw new IOException("Paper download HTTP "+download.statusCode());
            if(!hash(part).equalsIgnoreCase(b.sha()))throw new IOException("Paper checksum mismatch; download rejected.");
            Files.move(part,PAPER,StandardCopyOption.REPLACE_EXISTING);
            Properties pin=new Properties();pin.setProperty("version",VERSION);pin.setProperty("build",Integer.toString(b.id()));pin.setProperty("sha256",b.sha());
            try(OutputStream out=Files.newOutputStream(PIN)){pin.store(out,"Official verified Paper download");}
            System.out.println("Verified and saved Paper "+VERSION+" build "+b.id());
        } finally {Files.deleteIfExists(part);}
    }
    @SuppressWarnings("unchecked")
    private static Build selectBuild(String json) throws IOException{
        Object value;
        try{value=new Json(json).read();}catch(RuntimeException e){throw new IOException("Could not parse Paper API response.",e);}
        if(!(value instanceof List<?> list))throw new IOException("Paper API returned no build list.");
        Build best=null;
        for(Object row:list) {
            if(!(row instanceof Map<?,?> map)||!"STABLE".equals(map.get("channel")))continue;
            Object id=map.get("id"),downloads=map.get("downloads");
            if(!(id instanceof Number n)||!(downloads instanceof Map<?,?> d)||!(d.get("server:default") instanceof Map<?,?> server)||!(server.get("checksums") instanceof Map<?,?> checksums))continue;
            if(!(server.get("url") instanceof String url)||!(checksums.get("sha256") instanceof String hash)||!hash.matches("[0-9a-fA-F]{64}"))continue;
            URI uri=URI.create(url);String host=uri.getHost();
            if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||!(host.equals("papermc.io")||host.endsWith(".papermc.io")))continue;
            Build candidate=new Build(n.intValue(),uri,hash);if(best==null||candidate.id()>best.id())best=candidate;
        }
        if(best==null)throw new IOException("No stable Paper "+VERSION+" build with an official URL/checksum. Download that exact version manually; never substitute a newer Minecraft version.");
        return best;
    }
    private static String hash(Path path) throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream stream=Files.newInputStream(path)){byte[] bytes=new byte[65536];int n;while((n=stream.read(bytes))!=-1)md.update(bytes,0,n);}
        return HexFormat.of().formatHex(md.digest());
    }
    private static boolean acceptEula() throws IOException {
        if(Files.isRegularFile(EULA_FILE)){
            Properties p=new Properties();try(InputStream in=Files.newInputStream(EULA_FILE)){p.load(in);}
            if("true".equalsIgnoreCase(p.getProperty("eula")))return true;
        }
        System.out.println("Minecraft server EULA: "+EULA);
        System.out.println("Please read it. If you agree, type I AGREE (otherwise press Enter).");
        BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        String answer=in.readLine();
        if(!"I AGREE".equals(answer))return false;
        Files.writeString(EULA_FILE,"# Accepted directly by the local user after reading "+EULA+"\neula=true\n",StandardCharsets.UTF_8);
        return true;
    }
    private static void selfTest() throws Exception {
        String sha="0".repeat(64);
        String stable="{\"id\":232,\"channel\":\"STABLE\",\"downloads\":{\"server:default\":{\"url\":\"https://fill-data.papermc.io/test/paper.jar\",\"checksums\":{\"sha256\":\""+sha+"\"}}}}";
        String experimental=stable.replace("STABLE","EXPERIMENTAL").replace("232","233");
        String older=stable.replace("232","231");
        if(selectBuild("["+experimental+","+older+","+stable+"]").id()!=232)throw new AssertionError("stable selection");
        try{selectBuild("["+stable.replace("fill-data.papermc.io","example.invalid")+"]");throw new AssertionError("untrusted host accepted");}catch(IOException expected){}
        try{selectBuild("["+experimental+"]");throw new AssertionError("experimental accepted");}catch(IOException expected){}
        try{selectBuild("{\"ok\":false}");throw new AssertionError("error object accepted");}catch(IOException expected){}
        if(!"a\nb".equals(new Json("\"a\\nb\"").read()))throw new AssertionError("json escape");
        System.out.println("Launcher self-test passed (5 checks).");
    }
    /** JSON decoder for the documented Paper response; no external runtime dependencies. */
    private static final class Json {
        final String s;int i;
        Json(String text){s=text;}
        void ws(){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;}
        boolean take(char c){ws();if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        void need(char c){if(!take(c))throw new IllegalArgumentException("Expected "+c);}
        Object read(){Object o=value();ws();if(i!=s.length())throw new IllegalArgumentException("Trailing data");return o;}
        Object value(){
            ws();if(i>=s.length())throw new IllegalArgumentException("End of JSON");
            char c=s.charAt(i);
            if(c=='"')return string();
            if(c=='{'){Map<String,Object> m=new LinkedHashMap<>();i++;if(take('}'))return m;do{String k=string();need(':');m.put(k,value());}while(take(','));need('}');return m;}
            if(c=='['){List<Object> list=new ArrayList<>();i++;if(take(']'))return list;do{list.add(value());}while(take(','));need(']');return list;}
            if(s.startsWith("true",i)){i+=4;return true;}if(s.startsWith("false",i)){i+=5;return false;}if(s.startsWith("null",i)){i+=4;return null;}
            int start=i;while(i<s.length()&&"-+0123456789.eE".indexOf(s.charAt(i))>=0)i++;
            if(start==i)throw new IllegalArgumentException("Unknown JSON token");
            String n=s.substring(start,i);return n.contains(".")||n.contains("e")||n.contains("E")?Double.parseDouble(n):Long.parseLong(n);
        }
        String string(){
            need('"');StringBuilder b=new StringBuilder();
            while(i<s.length()){
                char c=s.charAt(i++);if(c=='"')return b.toString();if(c!='\\'){b.append(c);continue;}
                char e=s.charAt(i++);switch(e){case '"','\\','/'->b.append(e);case 'b'->b.append('\b');case 'f'->b.append('\f');case 'n'->b.append('\n');case 'r'->b.append('\r');case 't'->b.append('\t');
                    case 'u'->{b.append((char)Integer.parseInt(s.substring(i,i+4),16));i+=4;}default->throw new IllegalArgumentException("Invalid escape");}
            }throw new IllegalArgumentException("Unterminated string");
        }
    }
}
