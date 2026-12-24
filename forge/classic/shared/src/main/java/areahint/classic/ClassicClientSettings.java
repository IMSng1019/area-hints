package areahint.classic;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject;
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
    static areahint.font.TitleFontStore titleFonts;
    // 集成服首次创建世界时读取客户端已保存的配置快照。
    private static volatile ConfigData current = new ConfigData();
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
        titleFonts = new areahint.font.TitleFontStore(file.getParent());
        JsonObject json = read();
        current = GSON.fromJson(json, ConfigData.class).copy();
        ClassicLanguage.initClient(gameDir);
        ClassicClientLog.init(gameDir);
        if (Files.notExists(file)) save(current);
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

    static Path configDir() { return file.getParent(); }

    static areahint.font.TitleFont titleFont() {
        return titleFonts.resolve(current.getTitleFontId(),titleFonts.current());
    }

    public static void followLanguage(String gameLocale) {
        if (current.isLanguageLocked() || gameLocale==null) return;
        String locale=gameLocale.toLowerCase(Locale.ROOT);
        if (!ClassicLanguage.clientLocales().contains(locale)) locale="en_us";
        if (locale.equals(current.getLanguage())) return;
        ConfigData next=current.copy();
        next.setLanguage(locale);
        try { save(next); }
        catch (IOException e) { ClassicIntegrations.LOG.warning("更新客户端语言失败："+e); }
    }

    public static String translate(String key) {
        String value=ClassicLanguage.client(current.getLanguage(),key);
        return value!=null ? value : ClassicLanguage.client("en_us",key);
    }

    public static void enabled(boolean value) throws IOException {
        if (current.isEnabled()==value) return;
        ConfigData next=current.copy();
        next.setEnabled(value);
        save(next);
    }

    public static void bounds(boolean value) throws IOException {
        if (current.isBoundVizEnabled()==value) return;
        ConfigData next=current.copy();
        next.setBoundVizEnabled(value);
        save(next);
    }

    public static void recordKey(int value) throws IOException {
        if (current.getRecordKey()==value) return;
        ConfigData next=current.copy();
        next.setRecordKey(value);
        save(next);
    }
    public static boolean supports(String command) { return FIELDS.containsKey(command); }

    public static String apply(String[] args) throws IOException {
        String cmd = args[0], field = FIELDS.get(cmd);
        if (field == null) throw new IllegalArgumentException(cmd);
        if (args.length == 1 || "cancel".equals(args[1])) return GSON.toJsonTree(current).getAsJsonObject().get(field).getAsString();
        JsonObject data = read();
        update(data,args);
        persist(data);
        return GSON.toJsonTree(current).getAsJsonObject().get(field).getAsString();
    }

    /** 配置窗口先在独立副本中校验，按“完成”后才更新文件和运行状态。 */
    public static ConfigData change(ConfigData draft,String[] args) {
        JsonObject values = GSON.toJsonTree(draft).getAsJsonObject();
        update(values,args);
        return GSON.fromJson(values,ConfigData.class).copy();
    }

    public static void save(ConfigData draft) throws IOException {
        JsonObject data = read();
        // 恢复默认时 Gson 会略过空字段，先移除旧工程，再合并草稿中保留的原始工程或新工程。
        data.remove("titleProject");
        data.remove("titleProjectId");
        data.remove("titleProjectName");
        data.remove("titleFontId");
        data.remove("titleImages");
        for (Map.Entry<String,JsonElement> entry : GSON.toJsonTree(draft.copy()).getAsJsonObject().entrySet())
            data.add(entry.getKey(),entry.getValue());
        data.remove("subtitleSize");
        persist(data);
    }

    private static void update(JsonObject data,String[] args) {
        String cmd = args[0], field = FIELDS.get(cmd);
        if (field == null || args.length<2) throw new IllegalArgumentException(cmd);
        int index = "select".equals(args[1]) || "set".equals(args[1]) ? 2 : 1;
        if (index >= args.length) throw new IllegalArgumentException(cmd);
        String value = args[index].trim().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "frequency": data.addProperty(field, number(value,1,60)); break;
            case "soundlevel": data.addProperty(field, number(value,0,1)); break;
            case "replacesoundevent":
                if (!"none".equals(value) && !value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException(value);
                data.addProperty(field,value);
                if (!"none".equals(value)) data.addProperty("soundPitch", number(args.length > index+1 ? args[index+1] : "1", .5,2));
                // 选回单一提示音仅旁路多轨方案，音量指令仍只修改公共音量。
                TitleProject audio = TitleProject.read(data.get("titleProject"));
                if (audio != null && audio.hasCustomSound()) {
                    audio.legacySound = true;
                    data.add("titleProject",audio.toJson());
                }
                break;
            case "settp":
                if (!ConfigData.isValidTeleportFormat(value)) throw new IllegalArgumentException(value);
                data.addProperty(field,value); break;
            case "titlestyle":
                if (!ConfigData.isValidStyleMode(value)) throw new IllegalArgumentException(value);
                // 仅暂时覆盖自定义排版，保留每条规则的时长、播放模式和可恢复的图层。
                TitleProject project = TitleProject.read(data.get("titleProject"));
                if (project != null && project.hasCustomLayout()) {
                    project.legacyLayout = true;
                    data.add("titleProject",project.toJson());
                }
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
                    if (!ClassicLanguage.clientLocales().contains(value)) throw new IllegalArgumentException(value);
                    data.addProperty(field,value); data.addProperty("languageLocked",true);
                }
                break;
            default: throw new IllegalArgumentException(cmd);
        }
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
        return scale(current.getTitleSize(), subtitle ? current.getSubtitleSize() : current.getTitleSize());
    }

    static float scale(String titleSize,String size) {
        if (!"auto".equals(size)) return ConfigData.getSizeScale(size);
        Float custom = ConfigData.getCustomSizeScale(titleSize);
        if (custom != null) return Math.max(ConfigData.CUSTOM_SIZE_MIN,custom*.8f);
        float title = ConfigData.getSizeScale(titleSize);
        for (float preset : new float[]{3,2.5f,2,1.5f,1.2f,1,.8f}) if (preset < title) return preset;
        return .8f;
    }

}
