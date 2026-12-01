package areahint.classic;

import areahint.data.ConfigData;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 沿用主版个人配置文件与选项校验，写入时合并其他版本保存的未知字段。 */
public final class ClassicClientSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, String> FIELDS = new LinkedHashMap<>();
    static {
        FIELDS.put("titlestyle","titleStyle"); FIELDS.put("titlesize","titleSize");
        FIELDS.put("replacesubtitlesize","subtitlesize"); FIELDS.put("frequency","frequency");
        FIELDS.put("hintrender","hintRender"); FIELDS.put("soundlevel","soundLevel");
        FIELDS.put("replacesoundevent","soundEvent"); FIELDS.put("language","language");
        FIELDS.put("settp","teleportFormat");
    }
    private static Path file;
    private static ConfigData current = new ConfigData();
    private static final int[] BW = {0,0x555555,0xaaaaaa,0xffffff};
    private static final int[] RAINBOW = {0xff5555,0xffaa00,0xffff55,0x55ff55,0x55ffff,0x5555ff,0xaa00aa,0xff55ff};

    public static int rgb(String color,long millis,int character) {
        if (color == null) return 0xffffff;
        if (color.startsWith("#") && color.length()==7) {
            try { return Integer.parseInt(color.substring(1),16); }
            catch (NumberFormatException e) { return 0xffffff; }
        }
        if (!color.startsWith("FLASH_")) return 0xffffff;
        boolean rainbow = color.startsWith("FLASH_RAINBOW_");
        int period = rainbow ? 3000 : 2000;
        int[] colors = rainbow ? RAINBOW : BW;
        long phase = Math.floorMod(millis+(color.endsWith("_CHAR") ? 200L*character : 0),2L*period);
        double t = (phase <= period ? phase : 2*period-phase) * (colors.length-1.0)/period;
        int i=Math.min(colors.length-2,(int)t);
        double mix=t-i;
        int result=0;
        for (int shift=0;shift<=16;shift+=8) {
            int a=(colors[i]>>shift)&255,b=(colors[i+1]>>shift)&255;
            result |= (int)(a+(b-a)*mix)<<shift;
        }
        return result;
    }

    public static String[] lines(String text) {
        return text == null ? new String[0] : text.replace("\\n","\n").replace("/n","\n").split("\\r?\\n",-1);
    }

    public static void load(File gameDir) throws IOException {
        file = gameDir.toPath().resolve("areas-hint/config.json");
        JsonObject json = read();
        current = GSON.fromJson(json, ConfigData.class).copy();
    }

    private static JsonObject read() throws IOException {
        if (file == null) throw new IOException("config.json");
        if (Files.notExists(file)) return new JsonObject();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject json=new JsonParser().parse(reader).getAsJsonObject();
            if (!json.has("subtitlesize") && json.has("subtitleSize")) json.add("subtitlesize",json.get("subtitleSize"));
            return json;
        } catch (RuntimeException e) { throw new IOException("config.json",e); }
    }

    public static ConfigData get() { return current; }
    public static boolean supports(String command) { return FIELDS.containsKey(command); }

    public static String apply(String[] args) throws IOException {
        String cmd = args[0], field = FIELDS.get(cmd);
        if (field == null) throw new IllegalArgumentException(cmd);
        if (args.length == 1 || "cancel".equals(args[1])) return GSON.toJsonTree(current).getAsJsonObject().get(field).getAsString();
        int index = "select".equals(args[1]) || "set".equals(args[1]) ? 2 : 1;
        if (index >= args.length) throw new IllegalArgumentException(cmd);
        String value = args[index].trim().toLowerCase(Locale.ROOT);
        JsonObject data = read();
        switch (cmd) {
            case "frequency": data.addProperty(field, number(value,1,60)); break;
            case "soundlevel": data.addProperty(field, number(value,0,1)); break;
            case "replacesoundevent":
                if (!"none".equals(value) && !value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException(value);
                data.addProperty(field,value);
                if (!"none".equals(value)) data.addProperty("soundPitch", number(args.length > index+1 ? args[index+1] : "1", .5,2));
                break;
            case "settp":
                if (!ConfigData.isValidTeleportFormat(value)) throw new IllegalArgumentException(value);
                data.addProperty(field,value); break;
            case "titlestyle":
                if (!ConfigData.isValidStyleMode(value)) throw new IllegalArgumentException(value);
                data.addProperty(field,value); break;
            case "titlesize": case "replacesubtitlesize":
                if (!("replacesubtitlesize".equals(cmd) && "auto".equals(value)) && !ConfigData.isValidSize(value))
                    throw new IllegalArgumentException(value);
                data.addProperty(field,value); break;
            case "hintrender":
                if (!"cpu".equals(value) && !"opengl".equals(value)) throw new IllegalArgumentException(value);
                data.addProperty(field, ConfigData.normalizeRenderMode(value)); break;
            case "language":
                if ("auto".equals(value)) data.addProperty("languageLocked",false);
                else {
                    if (!value.matches("en_us|en_pt|de_de|es_es|fr_fr|ja_jp|ko_kr|ru_ru|zh_cn|zh_tw|zh_cn_neko")) throw new IllegalArgumentException(value);
                    data.addProperty(field,value); data.addProperty("languageLocked",true);
                }
                break;
            default: throw new IllegalArgumentException(cmd);
        }
        persist(data);
        return GSON.toJsonTree(current).getAsJsonObject().get(field).getAsString();
    }

    private static double number(String text, double min, double max) {
        double number = Double.parseDouble(text);
        if (!Double.isFinite(number) || number < min || number > max) throw new IllegalArgumentException(text);
        return number;
    }

    private static void persist(JsonObject data) throws IOException {
        ConfigData next = GSON.fromJson(data, ConfigData.class).copy();
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "client-", ".tmp");
        try {
            Files.write(temp,GSON.toJson(data).getBytes(StandardCharsets.UTF_8));
            try { Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING); }
            current = next;
        } finally { Files.deleteIfExists(temp); }
    }

    public static float scale(boolean subtitle) {
        String size = subtitle ? current.getSubtitleSize() : current.getTitleSize();
        if (!"auto".equals(size)) return ConfigData.getSizeScale(size);
        float title = ConfigData.getSizeScale(current.getTitleSize());
        for (float preset : new float[]{3,2.5f,2,1.5f,1.2f,1,.8f}) if (preset < title) return preset;
        return Math.max(.1f,title*.8f);
    }

    public static String title(String original, String name, List<JsonObject> areas) {
        if (name == null || "mixed".equals(current.getTitleStyle())) return original;
        Map<String,JsonObject> index = new HashMap<>();
        for (JsonObject area : areas) index.put(ClassicArea.string(area,"name"), area);
        JsonObject area = index.get(name);
        LinkedList<String> path = new LinkedList<>();
        Set<String> seen = new HashSet<>();
        if (area == null) return original;
        String surface = ClassicArea.string(area,"surfacename");
        path.add(ClassicArea.colored(surface == null ? name : surface,ClassicArea.string(area,"color")));
        if ("simple".equals(current.getTitleStyle())) return path.getFirst();
        while (area != null && seen.add(ClassicArea.string(area,"name"))) {
            area = index.get(ClassicArea.string(area,"base-name"));
            if (area == null) break;
            surface = ClassicArea.string(area,"surfacename");
            String label = surface == null ? ClassicArea.string(area,"name") : surface;
            if (!path.getFirst().equals(label)) path.addFirst(label);
        }
        return String.join("·",path);
    }
}
