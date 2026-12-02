package areahint.classic;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 服务端和锁定语言的客户端共用资源表，兼容早期的地区代码大小写和原版 lang 格式。 */
public final class ClassicLanguage {
    private static final Map<String,Map<String,String>> languages = new HashMap<>();
    private static volatile String serverLanguage = "zh_cn";
    private static final List<String> BUNDLED=Arrays.asList("de_de","en_pt","en_us","es_es","fr_fr","ja_jp","ko_kr","ru_ru","zh_cn","zh_cn_neko","zh_tw");
    private static final Map<String,Map<String,String>> clientTables=new HashMap<>();
    private static Path clientFolder;
    private ClassicLanguage() {}

    /** 同步自带语言文件，额外安装的 JSON 语言保留在玩家目录中并可直接选择。 */
    public static synchronized void initClient(File game) throws IOException {
        clientFolder=game.toPath().resolve("areas-hint/lang");
        clientTables.clear();
        Files.createDirectories(clientFolder);
        for (String locale : BUNDLED) {
            String name=locale+".json";
            try (InputStream stream=ClassicLanguage.class.getResourceAsStream("/assets/areas-hint/lang/"+name)) {
                if (stream==null) continue;
                ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                byte[] chunk=new byte[8192];
                for (int n; (n=stream.read(chunk))!=-1;) buffer.write(chunk,0,n);
                byte[] bundled=buffer.toByteArray();
                Path target=clientFolder.resolve(name);
                if (Files.isRegularFile(target) && Arrays.equals(Files.readAllBytes(target),bundled)) continue;
                Path temporary=Files.createTempFile(clientFolder,"lang-",".tmp");
                try {
                    Files.write(temporary,bundled);
                    try { Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
                    catch (AtomicMoveNotSupportedException e) { Files.move(temporary,target,StandardCopyOption.REPLACE_EXISTING); }
                } finally { Files.deleteIfExists(temporary); }
            }
        }
    }

    public static List<String> clientLocales() {
        Set<String> values=new TreeSet<>(BUNDLED);
        if (clientFolder!=null) try (DirectoryStream<Path> files=Files.newDirectoryStream(clientFolder,"*.json")) {
            for (Path file : files) if (Files.isRegularFile(file)) {
                String code=file.getFileName().toString().replaceFirst("\\.json$","");
                if (code.matches("[a-z0-9][a-z0-9_-]{0,63}")) values.add(code);
            }
        } catch (IOException ignored) { /* 目录不可读时仍可使用内置翻译。 */ }
        return new ArrayList<>(values);
    }

    public static synchronized String client(String locale,String key) {
        if (locale==null || !locale.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")) return null;
        String code=locale.toLowerCase(Locale.ROOT);
        Map<String,String> table=clientTables.get(code);
        if (table==null) {
            table=new HashMap<>();
            Path file=clientFolder==null ? null : clientFolder.resolve(code+".json");
            if (file!=null && Files.isRegularFile(file)) try (Reader input=Files.newBufferedReader(file,StandardCharsets.UTF_8)) {
                for (Map.Entry<String,JsonElement> entry : new JsonParser().parse(input).getAsJsonObject().entrySet())
                    if (entry.getValue().isJsonPrimitive()) table.put(entry.getKey(),entry.getValue().getAsString());
            } catch (IOException | RuntimeException invalid) { ClassicIntegrations.LOG.warning(file+" "+invalid); }
            clientTables.put(code,table);
        }
        String value=table.get(key);
        return value!=null ? value : lookup(code,key);
    }

    public static void setServer(String locale) throws IOException {
        if (lookup(locale,"command.success.serverlanguage")==null) throw new IOException("vizedit.error.invalid");
        serverLanguage = locale.toLowerCase(Locale.ROOT);
    }
    public static String server(String key,Object... args) {
        String text = lookup(serverLanguage,key);
        if (text == null) text = lookup("en_us",key);
        if (text == null) return key;
        return format(text,args);
    }

    public static String format(String text,Object... args) {
        for (int i=0; i<args.length; i++) text=text.replace("{"+i+"}",String.valueOf(args[i]));
        try { return args.length==0 ? text : String.format(Locale.ROOT,text,args); }
        catch (IllegalFormatException ignored) { return text; }
    }
    public static synchronized String lookup(String locale,String key) {
        if (locale==null || !locale.matches("[a-zA-Z]{2}_[a-zA-Z]{2}(_[a-zA-Z]+)?")) return null;
        String code = locale.toLowerCase(Locale.ROOT);
        Map<String,String> table = languages.get(code);
        if (table==null) {
            table=load(code);
            languages.put(code,table);
        }
        return table.get(key);
    }
    private static Map<String,String> load(String code) {
        String legacy = code.substring(0,3)+code.substring(3,5).toUpperCase(Locale.ROOT)+code.substring(5);
        for (String file : Arrays.asList(code+".json",code+".lang",legacy+".lang")) {
            InputStream stream = ClassicLanguage.class.getResourceAsStream("/assets/areas-hint/lang/"+file);
            if (stream==null) continue;
            Map<String,String> table = new HashMap<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))) {
                if (file.endsWith(".json")) {
                    for (Map.Entry<String,JsonElement> entry : new JsonParser().parse(reader).getAsJsonObject().entrySet())
                        table.put(entry.getKey(),entry.getValue().getAsString());
                } else {
                    String line;
                    while ((line=reader.readLine())!=null) {
                        int equals=line.indexOf('=');
                        if (equals>0) table.put(line.substring(0,equals),line.substring(equals+1));
                    }
                }
                return table;
            } catch (IOException | RuntimeException e) {
                ClassicIntegrations.LOG.warning(file+" "+e);
            }
        }
        return Collections.emptyMap();
    }
}
