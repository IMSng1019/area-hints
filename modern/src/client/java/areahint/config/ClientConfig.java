package areahint.config;

import areahint.AreashintClient;
import areahint.data.ConfigData;
import areahint.file.FileManager;
import areahint.font.TitleFont;
import areahint.font.TitleFontStore;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleDraft;
import areahint.render.VulkanModCompat;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 客户端配置类
 * 用于读写和管理客户端配置
 */
public class ClientConfig {
    // 当前配置
    private static ConfigData config = new ConfigData();
    // 配置是否已经加载
    private static boolean loaded = false;
    // 配置替换时才解析工程，检测热路径只读取生效快照，编辑器另从 copy() 建草稿。
    private static TitleProject activeTitleProject;
    private static TitleFontStore titleFonts;

    public static TitleFontStore titleFonts() {
        if (titleFonts == null) titleFonts = new TitleFontStore(AreashintClient.getConfigDir());
        return titleFonts;
    }
    
    /**
     * 初始化配置
     */
    public static void init() {
        Path configFile = AreashintClient.getConfigFile();
        try {
            // 如果配置文件不存在，创建默认配置
            FileManager.createDefaultConfigFile(configFile);
        } catch (IOException e) {
            AreashintClient.LOGGER.error("创建配置文件失败: " + e.getMessage());
        }
        
        // 加载配置
        load();
    }
    
    /**
     * 加载配置
     */
    public static void load() {
        Path configFile = AreashintClient.getConfigFile();
        config = FileManager.readConfigData(configFile);
        areahint.soundevent.TitleAudioClient.changed();
        activeTitleProject = config.getTitleProject();
        titleFonts = new TitleFontStore(configFile.getParent());
        loaded = true;
        AreashintClient.LOGGER.info("已加载配置: 频率={}, 渲染方式={}, 域名标题样式={}, 域名标题大小={}, 副字幕大小={}",
                config.getFrequency(), config.getHintRender(), config.getTitleStyle(), config.getTitleSize(), config.getSubtitleSize());
    }

    /**
     * 按当前运行环境修正提示文字渲染方式配置。
     * 规则：
     * - 已加载 VulkanMod -> 强制使用 Vulkan
     * - 未加载 VulkanMod 且当前为 Vulkan -> 改回 OpenGL
     * - 未加载 VulkanMod 且当前为 OpenGL/CPU -> 保持不变
     */
    public static void correctHintRenderForEnvironment() {
        if (!loaded) {
            return;
        }

        String currentMode = ConfigData.normalizeRenderMode(config.getHintRender());
        String targetMode = currentMode;

        if (VulkanModCompat.isLoaded()) {
            targetMode = "Vulkan";
        } else if ("Vulkan".equals(currentMode)) {
            targetMode = "OpenGL";
        }

        if (targetMode.equals(currentMode)) {
            return;
        }

        config.setHintRender(targetMode);
        save();
        AreashintClient.LOGGER.info("已按运行环境修正提示文字渲染方式: {} -> {}", currentMode, targetMode);
    }
    
    /**
     * 获取当前配置副本。
     * @return 当前配置的独立副本
     */
    public static ConfigData copy() {
        return config.copy();
    }

    // 工程引用库中的独立文件，旧配置继续沿用原公共字体。
    public static TitleFont titleFont() {
        TitleFontStore store = titleFonts();
        return store.resolve(config.getTitleFontId(), store.current());
    }

    public static TitleProject getTitleProject() {
        return activeTitleProject;
    }

    public static boolean isCustomTitleStyle() {
        return config.isCustomTitleStyle();
    }

    // 仅提交跳字编辑项，失败时继续使用原配置，避免重载世界索引或再次触发提示音。
    public static boolean applyTitle(TitleDraft draft) {
        ConfigData next = copy();
        draft.mergeInto(next);
        if (!loaded || !FileManager.writeConfigData(AreashintClient.getConfigFile(), next)) return false;
        // 跨工程应用时同时清理静音队列，保留本次连接的到访历史和可见性判断。
        if (draft.switched() && AreashintClient.getRenderManager() != null)
            AreashintClient.getRenderManager().clearAreaTitle();
        areahint.soundevent.TitleAudioClient.changed();
        config = next;
        activeTitleProject = config.getTitleProject();
        return true;
    }

    /**
     * 一次性应用新的客户端配置。
     * @param newConfig 新配置
     */
    public static void apply(ConfigData newConfig) {
        if (newConfig == null) {
            return;
        }

        if (!java.util.Objects.equals(config.titleProjectJson(), newConfig.titleProjectJson()))
            areahint.soundevent.TitleAudioClient.changed();
        config = newConfig.copy();
        activeTitleProject = config.getTitleProject();
        save();
    }

    /**
     * 保存配置
     */
    public static void save() {
        if (!loaded) {
            return;
        }
        
        Path configFile = AreashintClient.getConfigFile();
        boolean success = FileManager.writeConfigData(configFile, config);
        if (success) {
            AreashintClient.LOGGER.info("已保存配置");
        } else {
            AreashintClient.LOGGER.error("保存配置失败");
        }
    }
    
    /**
     * 获取检测频率
     * @return 检测频率
     */
    public static double getFrequency() {
        return config.getFrequency();
    }
    
    /**
     * 设置检测频率
     * @param frequency 检测频率
     */
    public static void setFrequency(double frequency) {
        config.setFrequency(frequency);
        save();
    }
    
    /**
     * 获取提示文字渲染方式
     * @return 提示文字渲染方式
     */
    public static String getHintRender() {
        return config.getHintRender();
    }
    
    /**
     * 设置提示文字渲染方式
     * @param hintRender 提示文字渲染方式
     */
    public static void setHintRender(String hintRender) {
        String normalizedRender = ConfigData.normalizeRenderMode(hintRender);
        config.setHintRender(normalizedRender);
        save();
    }
    
    /**
     * 获取域名标题样式
     * @return 域名标题样式
     */
    public static String getTitleStyle() {
        return config.getTitleStyle();
    }

    public static boolean shouldHideParentTitleOnReturn() {
        return config.shouldHideParentTitleOnReturn();
    }
    
    /**
     * 设置域名标题样式
     * @param titleStyle 域名标题样式
     */
    public static void setTitleStyle(String titleStyle) {
        String normalizedStyle = ConfigData.normalizeStyleMode(titleStyle);
        config.setTitleStyle(normalizedStyle);
        config.useLegacyTitleStyle(true);
        activeTitleProject = config.getTitleProject();
        save();
    }

    /**
     * 获取模组启用状态
     * @return 模组是否启用
     */
    public static boolean isEnabled() {
        return config.isEnabled();
    }
    
    /**
     * 设置模组启用状态
     * @param enabled 模组启用状态
     */
    public static void setEnabled(boolean enabled) {
        config.setEnabled(enabled);
        save(); // 立即保存配置
    }

    /**
     * 获取记录按键代码
     * @return 记录按键代码（GLFW键码）
     */
    public static int getRecordKey() {
        return config.getRecordKey();
    }

    /**
     * 设置记录按键代码
     * @param recordKey 记录按键代码（GLFW键码）
     */
    public static void setRecordKey(int recordKey) {
        config.setRecordKey(recordKey);
        save(); // 立即保存配置
    }

    /**
     * 获取域名标题大小
     * @return 域名标题大小
     */
    public static String getTitleSize() {
        return config.getTitleSize();
    }

    /**
     * 设置域名标题大小
     * @param titleSize 域名标题大小
     */
    public static void setTitleSize(String titleSize) {
        String normalizedSize = ConfigData.normalizeSize(titleSize);
        config.setTitleSize(normalizedSize);
        save();
    }

    /**
     * 获取副字幕大小
     * @return 副字幕大小，auto 表示跟随主标题并小一级
     */
    public static String getSubtitleSize() {
        return config.getSubtitleSize();
    }

    /**
     * 设置副字幕大小
     * @param subtitleSize 副字幕大小
     */
    public static void setSubtitleSize(String subtitleSize) {
        String normalizedSize = ConfigData.normalizeSubtitleSize(subtitleSize);
        config.setSubtitleSize(normalizedSize);
        save();
    }

    /**
     * 获取语言设置
     * @return 语言代码
     */
    public static String getLanguage() {
        String lang = config.getLanguage();
        return lang != null ? lang : "zh_cn";
    }

    /**
     * 设置语言
     * @param language 语言代码
     */
    public static void setLanguage(String language) {
        config.setLanguage(language);
        save();
    }

    /**
     * 获取语言锁定状态
     * @return 语言是否已锁定
     */
    public static boolean isLanguageLocked() {
        return config.isLanguageLocked();
    }

    /**
     * 设置语言锁定状态
     * @param locked 是否锁定语言
     */
    public static void setLanguageLocked(boolean locked) {
        config.setLanguageLocked(locked);
        save();
    }

    /**
     * 获取边界可视化开关状态
     * @return 边界可视化是否启用
     */
    public static boolean isBoundVizEnabled() {
        return config.isBoundVizEnabled();
    }

    /**
     * 设置边界可视化开关状态
     * @param enabled 边界可视化开关状态
     */
    public static void setBoundVizEnabled(boolean enabled) {
        config.setBoundVizEnabled(enabled);
        save();
    }

    public static boolean isXaeroMinimapOverlayEnabled() {
        return config.isXaeroMinimapOverlayEnabled();
    }

    public static void setXaeroMinimapOverlayEnabled(boolean enabled) {
        config.setXaeroMinimapOverlayEnabled(enabled);
        save();
    }

    public static boolean isXaeroWorldMapOverlayEnabled() {
        return config.isXaeroWorldMapOverlayEnabled();
    }

    public static void setXaeroWorldMapOverlayEnabled(boolean enabled) {
        config.setXaeroWorldMapOverlayEnabled(enabled);
        save();
    }

    public static String getTeleportFormat() {
        return config.getTeleportFormat();
    }

    public static void setTeleportFormat(String teleportFormat) {
        config.setTeleportFormat(teleportFormat);
        save();
    }

    /**
     * 获取域名切换声音事件 ID。
     * @return 声音事件 ID，none 表示关闭
     */
    public static String getSoundEvent() {
        return config.getSoundEvent();
    }

    /**
     * 获取域名切换声音音高。
     * @return 声音音高
     */
    public static float getSoundPitch() {
        return config.getSoundPitch();
    }

    /**
     * 获取域名切换声音音量。
     * @return 规范化后的声音音量
     */
    public static float getSoundLevel() {
        return config.getSoundLevel();
    }

    /**
     * 设置并立即保存域名切换声音音量。
     * @param soundLevel 声音音量，限制在 0.0 到 1.0 的有效范围内
     */
    public static void setSoundLevel(float soundLevel) {
        config.setSoundLevel(soundLevel);
        save();
    }

    /**
     * 一次性保存声音事件和音高，避免选择音效时写入两次配置文件。
     * @param soundEvent 声音事件 ID
     * @param soundPitch 声音音高
     */
    public static void setSoundSelection(String soundEvent, float soundPitch) {
        config.setSoundEvent(soundEvent);
        config.setSoundPitch(soundPitch);
        if (config.customTitleSound()) {
            config.useLegacySound();
            activeTitleProject = config.getTitleProject();
            areahint.soundevent.TitleAudioClient.changed();
        }
        save();
    }
}
