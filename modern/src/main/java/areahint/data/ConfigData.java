package areahint.data;

import areahint.titleeditor.TitleProject;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 配置数据模型类
 * 用于表示模组的配置选项
 */
public class ConfigData {
    public static final float CUSTOM_SIZE_MIN = 0.1f;
    public static final float CUSTOM_SIZE_MAX = 8.0f;
    public static final float SOUND_PITCH_MIN = 0.5f;
    public static final float SOUND_PITCH_MAX = 2.0f;
    public static final float SOUND_LEVEL_MIN = 0.0f;
    public static final float SOUND_LEVEL_MAX = 1.0f;
    public static final String SOUND_EVENT_NONE = "none";
    public static final int DIMENSION_NAME_MAX_LENGTH = 50;
    public static final Map<String, String> DEFAULT_DIMENSION_NAMES;
    static {
        // 使用固定顺序，让配置面板和新存档都按主世界、下界、末地排列。
        Map<String, String> names = new LinkedHashMap<>();
        names.put("minecraft:overworld", "蛮荒大陆");
        names.put("minecraft:the_nether", "恶堕之域");
        names.put("minecraft:the_end", "终末之地");
        DEFAULT_DIMENSION_NAMES = Collections.unmodifiableMap(names);
    }
    private static final String CUSTOM_SIZE_PREFIX = "custom:";
    private static final Pattern SOUND_EVENT_ID_PATTERN = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    // 检测频率，每秒检测的最大次数，支持小数以便在配置界面做更细调节
    private double frequency;
    
    // 提示文字渲染方式：CPU、OpenGL、Vulkan
    private String hintRender;
    
    // 域名标题样式：full、simple、mixed
    private String titleStyle;

    // 返回同一层级链上的上级域名时隐藏跳字，默认关闭。
    private boolean hideParentTitleOnReturn;
    
    // 模组启用状态：true为开启，false为关闭
    private boolean enabled;

    // 记录顶点的按键代码（GLFW键码）
    private int recordKey;

    // 域名标题大小：预设档位，或 custom:倍率 形式的自定义缩放倍率
    private String titleSize;

    // 副字幕大小：auto 表示始终比域名标题小一级，也可以手动使用预设档位或 custom:倍率
    @SerializedName(value = "subtitlesize", alternate = {"subtitleSize"})
    private String subtitleSize;

    // 未应用时此项缺省，读取或打开草稿不会启动新播放器。
    private JsonElement titleProject;

    // 生效快照独立于本地工程文件。旧配置未指定字体时继续使用 title-font.ttf。
    private String titleProjectId, titleProjectName, titleFontId;
    private List<String> titleImages;

    public String getTitleProjectId() { return titleProjectId == null ? "" : titleProjectId; }
    public String getTitleProjectName() { return titleProjectName == null ? "" : titleProjectName; }
    public String getTitleFontId() { return titleFontId == null ? "" : titleFontId; }
    public List<String> getTitleImages() {
        return titleImages == null ? Collections.emptyList() : Collections.unmodifiableList(titleImages);
    }

    public void setTitleProjectId(String id) { titleProjectId = id == null || id.isEmpty() ? null : id; }
    public void setTitleProjectName(String name) { titleProjectName = name == null || name.isEmpty() ? null : name; }
    public void setTitleFontId(String id) { titleFontId = id == null || id.isEmpty() ? null : id; }
    public void setTitleImages(List<String> images) {
        titleImages = images == null || images.isEmpty() ? null : new ArrayList<>(images);
    }

    public TitleProject getTitleProject() {
        return TitleProject.read(titleProject);
    }

    // “自定义”仅用于显示，不更改三种合法标题样式及公共字号。
    public boolean isCustomTitleStyle() {
        TitleProject project = getTitleProject();
        return project != null && !project.legacyLayout && project.hasCustomLayout();
    }

    // 字体覆盖和旧标题样式各自切换，恢复公共字体时保留每一层引用。
    public boolean isCustomTitleFont() {
        TitleProject project = getTitleProject();
        return project != null && !project.legacyLayout && !project.legacyFont && project.hasCustomFonts();
    }

    public void useLegacyTitleFont(boolean legacy) {
        TitleProject project = getTitleProject();
        if (project != null && project.hasCustomFonts()) {
            project.legacyFont = legacy;
            setTitleProject(project);
        }
    }

    public void useLegacyTitleStyle(boolean legacy) {
        TitleProject project = getTitleProject();
        if (project != null && project.hasCustomLayout()) {
            project.legacyLayout = legacy;
            setTitleProject(project);
        }
    }

    public boolean customTitleSound() {
        TitleProject project = getTitleProject();
        return project != null && !project.legacySound && project.hasCustomSound();
    }

    // 仅切换声音来源，保留原工程的音轨、淡化和音量曲线。
    public void useLegacySound() {
        TitleProject project = getTitleProject();
        if (project != null && project.hasCustomSound()) {
            project.legacySound = true;
            setTitleProject(project);
        }
    }

    public void setTitleProject(TitleProject project) {
        titleProject = project == null ? null : project.toJson();
    }

    // 对外不暴露可变的 JSON 树，旧指令保存配置时也能原样保留未知版本的工程。
    public String titleProjectJson() {
        return titleProject == null || titleProject.isJsonNull() ? null : titleProject.toString();
    }

    // 边界可视化开关：true为开启，false为关闭
    private boolean boundVizEnabled;

    // Xaero 小地图域名覆盖层开关：缺少配置字段时默认开启
    private boolean xaeroMinimapOverlayEnabled;

    // Xaero 世界地图域名覆盖层开关：缺少配置字段时默认开启
    private boolean xaeroWorldMapOverlayEnabled;

    // 语言设置
    private String language;

    // 语言锁定状态：true 为已锁定，false 为未锁定
    private boolean languageLocked;

    // 传送命令头
    private String teleportFormat;

    // 保留 JSON 类型，手动编辑出错时只回退对应的维度，不影响其余配置。
    private JsonElement singleplayerDimensionNames = new JsonObject();

    // 域名切换时播放的声音事件 ID，none 表示关闭声音
    private String soundEvent;

    // 域名切换声音的播放音高，音符盒使用 0.5 到 2.0 的原版范围
    private float soundPitch;

    // 域名切换声音的播放音量，使用 0.0 到 1.0 的有效范围
    private float soundLevel;

    /**
     * 默认构造方法，使用默认配置
     */
    public ConfigData() {
        // 默认配置
        this.frequency = 1;
        this.hintRender = "OpenGL";
        this.titleStyle = "mixed";
        this.enabled = true; // 默认开启模组
        this.recordKey = 88; // 默认为X键 (GLFW_KEY_X = 88)
        this.titleSize = "medium"; // 默认为中等大小
        this.subtitleSize = "auto"; // 默认比当前域名标题小一级
        this.boundVizEnabled = false; // 默认关闭边界可视化
        this.xaeroMinimapOverlayEnabled = true; // 默认开启小地图域名覆盖层
        this.xaeroWorldMapOverlayEnabled = true; // 默认开启世界地图域名覆盖层
        this.language = "zh_cn"; // 默认中文
        this.languageLocked = false; // 默认不上锁
        this.teleportFormat = "tp"; // 默认传送命令头
        this.soundEvent = SOUND_EVENT_NONE; // 默认不播放域名切换声音
        this.soundPitch = 1.0f; // 默认音高
        this.soundLevel = 1.0f; // 默认使用完整音量
    }
    
    /**
     * 构造方法
     * @param frequency 检测频率
     * @param hintRender 提示文字渲染方式
     * @param titleStyle 域名标题样式
     */
    public ConfigData(double frequency, String hintRender, String titleStyle) {
        this.frequency = frequency;
        this.hintRender = hintRender;
        this.titleStyle = titleStyle;
        this.enabled = true; // 默认开启模组
        this.recordKey = 88; // 默认为X键
        this.titleSize = "medium"; // 默认为中等大小
        this.subtitleSize = "auto"; // 默认比当前域名标题小一级
        this.boundVizEnabled = false; // 默认关闭边界可视化
        this.xaeroMinimapOverlayEnabled = true; // 默认开启小地图域名覆盖层
        this.xaeroWorldMapOverlayEnabled = true; // 默认开启世界地图域名覆盖层
        this.language = "zh_cn"; // 默认中文
        this.languageLocked = false; // 默认不上锁
        this.teleportFormat = "tp"; // 默认传送命令头
        this.soundEvent = SOUND_EVENT_NONE; // 默认不播放域名切换声音
        this.soundPitch = 1.0f; // 默认音高
        this.soundLevel = 1.0f; // 默认使用完整音量
    }

    /**
     * 完整构造方法
     * @param frequency 检测频率
     * @param hintRender 提示文字渲染方式
     * @param titleStyle 域名标题样式
     * @param enabled 模组启用状态
     */
    public ConfigData(double frequency, String hintRender, String titleStyle, boolean enabled) {
        this.frequency = frequency;
        this.hintRender = hintRender;
        this.titleStyle = titleStyle;
        this.enabled = enabled;
        this.recordKey = 88; // 默认为X键
        this.titleSize = "medium"; // 默认为中等大小
        this.subtitleSize = "auto"; // 默认比当前域名标题小一级
        this.boundVizEnabled = false; // 默认关闭边界可视化
        this.xaeroMinimapOverlayEnabled = true; // 默认开启小地图域名覆盖层
        this.xaeroWorldMapOverlayEnabled = true; // 默认开启世界地图域名覆盖层
        this.language = "zh_cn"; // 默认中文
        this.languageLocked = false; // 默认不上锁
        this.teleportFormat = "tp"; // 默认传送命令头
        this.soundEvent = SOUND_EVENT_NONE; // 默认不播放域名切换声音
        this.soundPitch = 1.0f; // 默认音高
        this.soundLevel = 1.0f; // 默认使用完整音量
    }
    
    /**
     * 复制当前配置，用于界面草稿等一次性提交场景。
     * @return 独立的配置副本
     */
    public ConfigData copy() {
        ConfigData copy = new ConfigData();
        copy.setFrequency(this.frequency);
        copy.setHintRender(normalizeRenderMode(this.hintRender));
        copy.setTitleStyle(normalizeStyleMode(this.titleStyle));
        copy.setHideParentTitleOnReturn(this.hideParentTitleOnReturn);
        copy.setEnabled(this.enabled);
        copy.setRecordKey(this.recordKey);
        copy.setTitleSize(normalizeSize(this.titleSize));
        copy.setSubtitleSize(normalizeSubtitleSize(this.subtitleSize));
        copy.titleProject = titleProject;
        copy.setTitleProjectId(titleProjectId);
        copy.setTitleProjectName(titleProjectName);
        copy.setTitleFontId(titleFontId);
        copy.setTitleImages(titleImages);
        copy.setBoundVizEnabled(this.boundVizEnabled);
        copy.setXaeroMinimapOverlayEnabled(this.xaeroMinimapOverlayEnabled);
        copy.setXaeroWorldMapOverlayEnabled(this.xaeroWorldMapOverlayEnabled);
        copy.setLanguage(this.language != null && !this.language.isEmpty() ? this.language : "zh_cn");
        copy.setLanguageLocked(this.languageLocked);
        copy.setTeleportFormat(this.teleportFormat);
        for (String dimensionId : DEFAULT_DIMENSION_NAMES.keySet()) {
            copy.setSingleplayerDimensionName(dimensionId, getSingleplayerDimensionName(dimensionId));
        }
        copy.setSoundEvent(this.soundEvent);
        copy.setSoundPitch(this.soundPitch);
        copy.setSoundLevel(this.soundLevel);
        return copy;
    }

    /**
     * 获取检测频率
     * @return 检测频率
     */
    public double getFrequency() {
        return frequency;
    }
    
    /**
     * 设置检测频率
     * @param frequency 检测频率
     */
    public void setFrequency(double frequency) {
        if (frequency <= 0) {
            frequency = 1; // 确保频率至少为1
        }
        this.frequency = frequency;
    }
    
    /**
     * 获取提示文字渲染方式
     * @return 提示文字渲染方式
     */
    public String getHintRender() {
        return hintRender;
    }
    
    /**
     * 设置提示文字渲染方式
     * @param hintRender 提示文字渲染方式
     */
    public void setHintRender(String hintRender) {
        if (isValidRenderMode(hintRender)) {
            this.hintRender = hintRender;
        }
    }
    
    /**
     * 获取域名标题样式
     * @return 域名标题样式
     */
    public String getTitleStyle() {
        return titleStyle;
    }
    
    /**
     * 设置域名标题样式
     * @param titleStyle 域名标题样式
     */
    public void setTitleStyle(String titleStyle) {
        if (isValidStyleMode(titleStyle)) {
            this.titleStyle = titleStyle;
        }
    }

    public boolean shouldHideParentTitleOnReturn() {
        return hideParentTitleOnReturn;
    }

    public void setHideParentTitleOnReturn(boolean hideParentTitleOnReturn) {
        this.hideParentTitleOnReturn = hideParentTitleOnReturn;
    }
    
    /**
     * 获取模组启用状态
     * @return 模组是否启用
     */
    public boolean isEnabled() {
        return enabled;
    }
    
    /**
     * 设置模组启用状态
     * @param enabled 模组启用状态
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取记录按键代码
     * @return 记录按键代码（GLFW键码）
     */
    public int getRecordKey() {
        return recordKey;
    }

    /**
     * 设置记录按键代码
     * @param recordKey 记录按键代码（GLFW键码）
     */
    public void setRecordKey(int recordKey) {
        this.recordKey = recordKey;
    }

    /**
     * 获取域名标题大小
     * @return 域名标题大小
     */
    public String getTitleSize() {
        return titleSize;
    }

    /**
     * 设置域名标题大小
     * @param titleSize 域名标题大小
     */
    public void setTitleSize(String titleSize) {
        if (isValidSize(titleSize)) {
            this.titleSize = titleSize;
        }
    }

    /**
     * 获取副字幕大小
     * @return 副字幕大小
     */
    public String getSubtitleSize() {
        return subtitleSize;
    }

    /**
     * 设置副字幕大小
     * @param subtitleSize 副字幕大小，auto 表示跟随主标题并小一级
     */
    public void setSubtitleSize(String subtitleSize) {
        if (isValidSubtitleSize(subtitleSize)) {
            this.subtitleSize = subtitleSize;
        }
    }

    /**
     * 获取边界可视化开关状态
     * @return 边界可视化是否启用
     */
    public boolean isBoundVizEnabled() {
        return boundVizEnabled;
    }

    /**
     * 设置边界可视化开关状态
     * @param boundVizEnabled 边界可视化开关状态
     */
    public void setBoundVizEnabled(boolean boundVizEnabled) {
        this.boundVizEnabled = boundVizEnabled;
    }

    public boolean isXaeroMinimapOverlayEnabled() {
        return xaeroMinimapOverlayEnabled;
    }

    public void setXaeroMinimapOverlayEnabled(boolean xaeroMinimapOverlayEnabled) {
        this.xaeroMinimapOverlayEnabled = xaeroMinimapOverlayEnabled;
    }

    public boolean isXaeroWorldMapOverlayEnabled() {
        return xaeroWorldMapOverlayEnabled;
    }

    public void setXaeroWorldMapOverlayEnabled(boolean xaeroWorldMapOverlayEnabled) {
        this.xaeroWorldMapOverlayEnabled = xaeroWorldMapOverlayEnabled;
    }

    /**
     * 获取语言设置
     * @return 语言代码
     */
    public String getLanguage() {
        return language;
    }

    /**
     * 设置语言
     * @param language 语言代码
     */
    public void setLanguage(String language) {
        if (language != null && !language.isEmpty()) {
            this.language = language;
        }
    }

    /**
     * 获取语言锁定状态
     * @return 语言是否已锁定
     */
    public boolean isLanguageLocked() {
        return languageLocked;
    }

    /**
     * 设置语言锁定状态
     * @param languageLocked 语言锁定状态
     */
    public void setLanguageLocked(boolean languageLocked) {
        this.languageLocked = languageLocked;
    }

    public String getTeleportFormat() {
        return isValidTeleportFormat(teleportFormat) ? teleportFormat : "tp";
    }

    public void setTeleportFormat(String teleportFormat) {
        this.teleportFormat = isValidTeleportFormat(teleportFormat) ? teleportFormat.trim() : "tp";
    }

    public String getSingleplayerDimensionName(String dimensionId) {
        String fallback = DEFAULT_DIMENSION_NAMES.get(dimensionId);
        if (fallback == null) return dimensionId;
        JsonElement value = singleplayerDimensionNames != null && singleplayerDimensionNames.isJsonObject()
                ? singleplayerDimensionNames.getAsJsonObject().get(dimensionId) : null;
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return fallback;
        return normalizeDimensionName(value.getAsString(), fallback);
    }

    public void setSingleplayerDimensionName(String dimensionId, String value) {
        String fallback = DEFAULT_DIMENSION_NAMES.get(dimensionId);
        if (fallback == null) return;
        if (singleplayerDimensionNames == null || !singleplayerDimensionNames.isJsonObject()) {
            singleplayerDimensionNames = new JsonObject();
        }
        singleplayerDimensionNames.getAsJsonObject().addProperty(dimensionId, normalizeDimensionName(value, fallback));
    }

    public Map<String, String> getSingleplayerDimensionNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (String dimensionId : DEFAULT_DIMENSION_NAMES.keySet()) {
            names.put(dimensionId, getSingleplayerDimensionName(dimensionId));
        }
        return names;
    }

    private static String normalizeDimensionName(String value, String fallback) {
        String name = value == null ? "" : value.trim();
        // 中文输入法也可输入全角空格，整项留白时采用该维度内置名。
        return name.length() > DIMENSION_NAME_MAX_LENGTH || name.chars().allMatch(Character::isWhitespace) ? fallback : name;
    }

    /**
     * 获取域名切换声音事件 ID。
     * @return 声音事件 ID，未配置时返回 none
     */
    public String getSoundEvent() {
        return isValidSoundEventId(soundEvent)
                ? soundEvent.trim().toLowerCase(Locale.ROOT)
                : SOUND_EVENT_NONE;
    }

    /**
     * 设置域名切换声音事件 ID。
     * @param soundEvent 声音事件 ID，none 表示关闭
     */
    public void setSoundEvent(String soundEvent) {
        if (isValidSoundEventId(soundEvent)) {
            String normalized = soundEvent.trim().toLowerCase(Locale.ROOT);
            this.soundEvent = normalized;
        } else {
            this.soundEvent = SOUND_EVENT_NONE;
        }
    }

    /**
     * 获取域名切换声音音高。
     * @return 规范化后的音高
     */
    public float getSoundPitch() {
        return clampSoundPitch(soundPitch);
    }

    /**
     * 设置域名切换声音音高。
     * @param soundPitch 音高，限制在原版音符盒范围内
     */
    public void setSoundPitch(float soundPitch) {
        this.soundPitch = clampSoundPitch(soundPitch);
    }

    /**
     * 获取域名切换声音音量。
     * @return 规范化后的音量
     */
    public float getSoundLevel() {
        return normalizeSoundLevel(soundLevel);
    }

    /**
     * 设置域名切换声音音量。
     * @param soundLevel 音量，按 0.01 精度规范化到 0.0 到 1.0 的有效范围内
     */
    public void setSoundLevel(float soundLevel) {
        this.soundLevel = normalizeSoundLevel(soundLevel);
    }

    /**
     * 验证声音事件 ID 是否符合命名空间格式。
     * @param soundEvent 声音事件 ID
     * @return 是否有效
     */
    public static boolean isValidSoundEventId(String soundEvent) {
        if (soundEvent == null) {
            return false;
        }
        String normalized = soundEvent.trim().toLowerCase(Locale.ROOT);
        return SOUND_EVENT_NONE.equals(normalized) || SOUND_EVENT_ID_PATTERN.matcher(normalized).matches();
    }

    /**
     * 将声音音高限制在原版音符盒支持的范围内。
     * @param soundPitch 原始音高
     * @return 限制后的音高
     */
    public static float clampSoundPitch(float soundPitch) {
        if (!Float.isFinite(soundPitch)) {
            return 1.0f;
        }
        return Math.max(SOUND_PITCH_MIN, Math.min(SOUND_PITCH_MAX, soundPitch));
    }

    /**
     * 将声音音量限制在有效范围内，仅负责范围钳制。
     * @param soundLevel 原始音量
     * @return 限制后的音量
     */
    public static float clampSoundLevel(float soundLevel) {
        return Math.max(SOUND_LEVEL_MIN, Math.min(SOUND_LEVEL_MAX, soundLevel));
    }

    /**
     * 将 double 音量恢复默认值或限制范围后，再按 0.01 精度四舍五入。
     * @param soundLevel 原始音量
     * @return 规范化后的音量
     */
    public static float normalizeSoundLevel(double soundLevel) {
        if (!Double.isFinite(soundLevel)) {
            return 1.0f;
        }
        double clamped = Math.max(SOUND_LEVEL_MIN, Math.min(SOUND_LEVEL_MAX, soundLevel));
        // 使用十进制半入舍入，避免 0.145 等边界值受 double 二进制尾差影响而向下量化。
        return BigDecimal.valueOf(clamped).setScale(2, RoundingMode.HALF_UP).floatValue();
    }

    /**
     * 将 float 音量按其十进制文本语义规范化，避免二进制尾差改变半入舍入结果。
     * @param soundLevel 原始音量
     * @return 规范化后的音量
     */
    public static float normalizeSoundLevel(float soundLevel) {
        if (!Float.isFinite(soundLevel)) {
            return 1.0f;
        }
        return normalizeSoundLevel(Double.parseDouble(Float.toString(soundLevel)));
    }

    /**
     * 将声音音量稳定格式化为最多两位小数，避免界面和配置文件出现浮点尾数。
     * @param soundLevel 原始音量
     * @return 去除多余尾零后的音量文本
     */
    public static String formatSoundLevel(float soundLevel) {
        String formatted = String.format(Locale.ROOT, "%.2f", normalizeSoundLevel(soundLevel));
        while (formatted.contains(".") && formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        if (formatted.endsWith(".")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    public static boolean isValidTeleportFormat(String teleportFormat) {
        if (teleportFormat == null) {
            return false;
        }
        String normalized = teleportFormat.trim().toLowerCase();
        return "tp".equals(normalized)
                || "minecraft:tp".equals(normalized)
                || "teleport".equals(normalized)
                || "minecraft:teleport".equals(normalized);
    }

    /**
     * 验证渲染方式是否有效
     * @param mode 渲染方式
     * @return 是否有效
     */
    public static boolean isValidRenderMode(String mode) {
        return "CPU".equals(mode) || "OpenGL".equals(mode) || "Vulkan".equals(mode);
    }
    
    /**
     * 验证样式是否有效
     * @param style 样式
     * @return 是否有效
     */
    public static boolean isValidStyleMode(String style) {
        return "full".equals(style) || "simple".equals(style) || "mixed".equals(style);
    }

    /**
     * 验证域名标题大小是否有效
     * @param size 域名标题大小
     * @return 是否有效
     */
    public static boolean isValidSize(String size) {
        return isPresetSize(size) || isCustomSize(size);
    }

    /**
     * 验证副字幕大小是否有效
     * @param size 副字幕大小
     * @return 是否有效
     */
    public static boolean isValidSubtitleSize(String size) {
        return "auto".equals(size) || isValidSize(size);
    }

    public static boolean isPresetSize(String size) {
        return "extra_large".equals(size) || "large".equals(size) || "medium_large".equals(size) ||
               "medium".equals(size) || "medium_small".equals(size) || "small".equals(size) ||
               "extra_small".equals(size);
    }

    public static boolean isCustomSize(String size) {
        return getCustomSizeScale(size) != null;
    }

    public static String formatCustomSize(float scale) {
        float clamped = clampCustomSizeScale(scale);
        String formatted = String.format(Locale.ROOT, "%.2f", clamped);
        while (formatted.contains(".") && formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        if (formatted.endsWith(".")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return CUSTOM_SIZE_PREFIX + formatted;
    }

    public static String formatFrequency(double frequency) {
        double safeFrequency = Double.isFinite(frequency) && frequency > 0 ? frequency : 1.0;
        String formatted = String.format(Locale.ROOT, "%.2f", safeFrequency);
        while (formatted.contains(".") && formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        if (formatted.endsWith(".")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    public static Float getPresetSizeScale(String size) {
        if (size == null) {
            return null;
        }

        switch (size) {
            case "extra_large":
                return 3.0f;
            case "large":
                return 2.5f;
            case "medium_large":
                return 2.0f;
            case "medium":
                return 1.5f;
            case "medium_small":
                return 1.2f;
            case "small":
                return 1.0f;
            case "extra_small":
                return 0.8f;
            default:
                return null;
        }
    }

    public static float getSizeScale(String size) {
        Float customScale = getCustomSizeScale(size);
        if (customScale != null) {
            return customScale;
        }

        Float presetScale = getPresetSizeScale(size);
        return presetScale != null ? presetScale : 1.5f;
    }

    public static Float getCustomSizeScale(String size) {
        if (size == null) {
            return null;
        }

        String trimmed = size.trim().toLowerCase(Locale.ROOT);
        if (!trimmed.startsWith(CUSTOM_SIZE_PREFIX)) {
            return null;
        }

        try {
            float scale = Float.parseFloat(trimmed.substring(CUSTOM_SIZE_PREFIX.length()));
            if (!Float.isFinite(scale) || scale < CUSTOM_SIZE_MIN || scale > CUSTOM_SIZE_MAX) {
                return null;
            }
            return scale;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static float clampCustomSizeScale(float scale) {
        if (!Float.isFinite(scale)) {
            return 1.5f;
        }
        return Math.max(CUSTOM_SIZE_MIN, Math.min(CUSTOM_SIZE_MAX, scale));
    }

    /**
     * 根据命令行输入转换为合适的渲染模式
     * @param input 命令行输入
     * @return 标准的渲染模式字符串
     */
    public static String normalizeRenderMode(String input) {
        if (input == null) {
            return "OpenGL"; // 默认值
        }
        
        String normalized = input.toLowerCase();
        switch (normalized) {
            case "cpu":
                return "CPU";
            case "opengl":
                return "OpenGL";
            case "vulkan":
                return "Vulkan";
            default:
                return "OpenGL"; // 默认值
        }
    }
    
    /**
     * 根据命令行输入转换为合适的样式模式
     * @param input 命令行输入
     * @return 标准的样式模式字符串
     */
    public static String normalizeStyleMode(String input) {
        if (input == null) {
            return "mixed"; // 默认值
        }

        String normalized = input.toLowerCase();
        switch (normalized) {
            case "full":
                return "full";
            case "simple":
                return "simple";
            case "mixed":
                return "mixed";
            default:
                return "mixed"; // 默认值
        }
    }

    /**
     * 根据命令行输入转换为合适的域名标题大小
     * @param input 命令行输入
     * @return 标准的域名标题大小字符串
     */
    public static String normalizeSize(String input) {
        if (input == null) {
            return "medium"; // 默认值
        }

        String normalized = input.trim().toLowerCase(Locale.ROOT);
        Float customScale = getCustomSizeScale(normalized);
        if (customScale != null) {
            return formatCustomSize(customScale);
        }

        switch (normalized) {
            case "extra_large":
                return "extra_large";
            case "large":
                return "large";
            case "medium_large":
                return "medium_large";
            case "medium":
                return "medium";
            case "medium_small":
                return "medium_small";
            case "small":
                return "small";
            case "extra_small":
                return "extra_small";
            default:
                return "medium"; // 默认值
        }
    }

    /**
     * 根据命令行输入转换为合适的副字幕大小
     * @param input 命令行输入
     * @return 标准的副字幕大小字符串
     */
    public static String normalizeSubtitleSize(String input) {
        if (input == null) {
            return "auto"; // 默认跟随主标题小一级
        }

        String normalized = input.trim().toLowerCase(Locale.ROOT);
        if ("auto".equals(normalized)) {
            return "auto";
        }
        return normalizeSize(normalized);
    }
} 
