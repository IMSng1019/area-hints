package areahint.classic;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 服务端和锁定语言的客户端共用资源表，兼容早期的地区代码大小写和原版 lang 格式。 */
public final class ClassicLanguage {
    private static final Map<String,Map<String,String>> languages = new HashMap<>();
    private static volatile String serverLanguage = "zh_cn";
    private ClassicLanguage() {}

    public static void setServer(String locale) throws IOException {
        if (lookup(locale,"command.success.serverlanguage")==null) throw new IOException("vizedit.error.invalid");
        serverLanguage = locale.toLowerCase(Locale.ROOT);
    }
    public static String server(String key,Object... args) {
        String text = lookup(serverLanguage,key);
        if (text == null) text = lookup("en_us",key);
        if (text == null) return key;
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
