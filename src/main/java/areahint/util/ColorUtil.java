package areahint.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 颜色工具类
 * 提供颜色验证、转换和预定义颜色常量
 */
public class ColorUtil {
    
    // 特殊闪烁颜色模式常量
    public static final String FLASH_BW_ALL = "FLASH_BW_ALL";           // 整体黑白闪烁
    public static final String FLASH_RAINBOW_ALL = "FLASH_RAINBOW_ALL"; // 整体彩虹闪烁
    public static final String FLASH_BW_CHAR = "FLASH_BW_CHAR";         // 单字黑白闪烁
    public static final String FLASH_RAINBOW_CHAR = "FLASH_RAINBOW_CHAR"; // 单字彩虹闪烁

    // 顺序沿用 EasyAdd 的四列布局，单色取原版文字 §0～§f，动态色保存模式名而非某一帧的 RGB。
    public enum Preset {
        WHITE("白色", "#FFFFFF", "§f"),
        GRAY("灰色", "#AAAAAA", "§7"),
        DARK_GRAY("深灰色", "#555555", "§8"),
        BLACK("黑色", "#000000", "§0"),
        DARK_RED("深红色", "#AA0000", "§4"),
        RED("红色", "#FF5555", "§c"),
        PINK("粉红色", "#FF55FF", "§d"),
        GOLD("金色", "#FFAA00", "§6"),
        YELLOW("黄色", "#FFFF55", "§e"),
        GREEN("绿色", "#55FF55", "§a"),
        DARK_GREEN("深绿色", "#00AA00", "§2"),
        AQUA("青色", "#55FFFF", "§b"),
        DARK_AQUA("深青色", "#00AAAA", "§3"),
        BLUE("蓝色", "#5555FF", "§9"),
        DARK_BLUE("深蓝色", "#0000AA", "§1"),
        PURPLE("紫色", "#AA00AA", "§5"),
        FLASH_BW_ALL(null, ColorUtil.FLASH_BW_ALL, "§7"),
        FLASH_RAINBOW_ALL(null, ColorUtil.FLASH_RAINBOW_ALL, "§b"),
        FLASH_BW_CHAR(null, ColorUtil.FLASH_BW_CHAR, "§8"),
        FLASH_RAINBOW_CHAR(null, ColorUtil.FLASH_RAINBOW_CHAR, "§d");

        private final String key = name().toLowerCase(Locale.ROOT);
        private final String inputName;
        private final String value;
        private final String code;
        private final int rgb;

        Preset(String inputName, String value, String code) {
            this.inputName = inputName;
            this.value = value;
            this.code = code;
            this.rgb = value.startsWith("#") ? Integer.parseInt(value.substring(1), 16) : -1;
        }

        public String key() { return key; }
        public String value() { return value; }
        public String code() { return code; }
        public int rgb() { return rgb; }
    }

    public static final List<Preset> PRESETS = Collections.unmodifiableList(Arrays.asList(Preset.values()));
    private static final Set<String> FLASH_MODES = new HashSet<>();
    private static final Map<String, String> COLOR_MAP = new HashMap<>();
    private static final Map<String, String> MINECRAFT_CODES = new HashMap<>();

    static {
        for (Preset preset : PRESETS) {
            if (preset.rgb < 0) {
                FLASH_MODES.add(preset.value);
            } else {
                COLOR_MAP.put(preset.inputName, preset.value);
                MINECRAFT_CODES.put(preset.value, preset.code);
            }
        }
        // 兼容旧版的中文输入名称，棕色没有对应的原版文字色，保留其自定义 RGB。
        COLOR_MAP.put("橙色", Preset.GOLD.value);
        COLOR_MAP.put("浅绿色", Preset.GREEN.value);
        COLOR_MAP.put("浅蓝色", Preset.AQUA.value);
        COLOR_MAP.put("天蓝色", Preset.AQUA.value);
        COLOR_MAP.put("湖蓝色", Preset.DARK_AQUA.value);
        COLOR_MAP.put("浅紫色", Preset.PINK.value);
        COLOR_MAP.put("棕色", "#8B4513");
    }

    /**
     * 判断是否为特殊闪烁颜色模式
     */
    public static boolean isFlashColor(String color) {
        return color != null && FLASH_MODES.contains(color);
    }

    /**
     * 验证颜色格式是否正确
     * @param color 颜色字符串
     * @return 是否有效
     */
    public static boolean isValidColor(String color) {
        if (color == null) {
            return false;
        }
        return isFlashColor(color) || isHexColor(color);
    }
    
    /**
     * 判断是否为#RRGGBB格式的十六进制颜色
     * 手写校验等价于正则"^#[0-9A-Fa-f]{6}$"，避免热路径反复编译正则
     * @param color 颜色字符串
     * @return 是否符合#RRGGBB格式
     */
    private static boolean isHexColor(String color) {
        if (color == null || color.length() != 7 || color.charAt(0) != '#') {
            return false;
        }
        for (int i = 1; i < 7; i++) {
            char c = color.charAt(i);
            boolean hexDigit = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f');
            if (!hexDigit) {
                return false;
            }
        }
        return true;
    }
    
    /**
     * 将颜色名称转换为十六进制代码
     * @param colorName 颜色名称
     * @return 十六进制颜色代码，如果不存在返回null
     */
    public static String getColorHex(String colorName) {
        return COLOR_MAP.get(colorName);
    }
    
    /**
     * 获取所有可用的颜色名称
     * @return 颜色名称集合
     */
    public static Set<String> getAvailableColorNames() {
        return Collections.unmodifiableSet(COLOR_MAP.keySet());
    }
    
    /**
     * 验证并标准化颜色代码
     * @param color 输入的颜色
     * @return 标准化的颜色代码，如果无效返回白色
     */
    public static String normalizeColor(String color) {
        if (color == null || color.trim().isEmpty()) {
            return "#FFFFFF";
        }

        color = color.trim();
        // 如果是闪烁颜色模式，直接返回
        if (isFlashColor(color)) {
            return color;
        }

        // 如果是颜色名称，转换为十六进制
        String hexColor = getColorHex(color);
        if (hexColor != null) {
            return hexColor;
        }

        // 如果是十六进制代码，验证格式
        String trimmedColor = color.toUpperCase(Locale.ROOT);
        if (!trimmedColor.startsWith("#")) {
            trimmedColor = "#" + trimmedColor;
        }

        if (isValidColor(trimmedColor)) {
            return trimmedColor;
        }

        // 默认返回白色
        return "#FFFFFF";
    }
    
    /**
     * 将十六进制颜色转换为Minecraft颜色代码
     * @param hexColor 十六进制颜色
     * @return Minecraft颜色代码
     */
    public static String hexToMinecraftColor(String hexColor) {
        if (!isHexColor(hexColor)) {
            return "§f"; // 默认白色
        }
        return mapToMinecraftColorCode(hexColor);
    }
    
    /**
     * 将已通过校验的颜色转换为Minecraft颜色代码
     * @param hexColor 已通过校验的颜色
     * @return Minecraft颜色代码
     */
    private static String mapToMinecraftColorCode(String hexColor) {
        String code = MINECRAFT_CODES.get(hexColor.toUpperCase(Locale.ROOT));
        return code != null ? code : findClosestMinecraftColor(hexColor);
    }
    
    /**
     * 找到最接近的Minecraft颜色
     * @param hexColor 十六进制颜色
     * @return 最接近的Minecraft颜色代码
     */
    private static String findClosestMinecraftColor(String hexColor) {
        // 解析RGB值
        int rgb = Integer.parseInt(hexColor.substring(1), 16);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        
        // 简化的颜色匹配算法
        if (r > 200 && g > 200 && b > 200) return "§f"; // 白色
        if (r < 100 && g < 100 && b < 100) return "§0"; // 黑色
        if (r > g && r > b) return "§c"; // 红色
        if (g > r && g > b) return "§a"; // 绿色
        if (b > r && b > g) return "§9"; // 蓝色
        if (r > 150 && g > 150) return "§e"; // 黄色
        
        return "§f"; // 默认白色
    }
    
    /**
     * 创建带颜色的文本
     * @param text 文本内容
     * @param hexColor 十六进制颜色（可以为null，默认使用白色）
     * @return 带颜色代码的文本
     */
    public static String colorText(String text, String hexColor) {
        // 闪烁颜色直接返回原文本（可能为null），与旧实现完全一致
        if (isFlashColor(hexColor)) {
            return text;
        }
        StringBuilder builder = new StringBuilder();
        appendColorText(builder, text, hexColor);
        return builder.toString();
    }
    
    /**
     * 将带颜色的文本追加到StringBuilder
     * 输出与colorText逐字符一致，供渲染热路径避免中间字符串拼接
     * @param builder 目标StringBuilder
     * @param text 文本内容
     * @param hexColor 十六进制颜色（可以为null，默认使用白色）
     */
    public static void appendColorText(StringBuilder builder, String text, String hexColor) {
        // 如果颜色为null或空字符串，使用默认白色
        if (hexColor == null || hexColor.trim().isEmpty()) {
            builder.append("§f").append(text).append("§r");
            return;
        }
        // 闪烁颜色由渲染器动态处理，不嵌入§颜色代码（null文本不追加任何内容）
        if (isFlashColor(hexColor)) {
            if (text != null) {
                builder.append(text);
            }
            return;
        }
        // 此处已排除闪烁颜色，isValidColor等同于isHexColor，直接复用判定结果避免重复解析
        builder.append(isHexColor(hexColor) ? mapToMinecraftColorCode(hexColor) : "§f").append(text).append("§r");
    }
    
    /**
     * 解析十六进制颜色为RGB数组
     * @param hexColor 十六进制颜色（如 #FF0000）
     * @return RGB数组 [r, g, b]，范围0-255
     */
    public static int[] parseColor(String hexColor) {
        if (!isHexColor(hexColor)) {
            return new int[]{255, 255, 255}; // 默认白色
        }

        try {
            int rgb = Integer.parseInt(hexColor.substring(1), 16);
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            return new int[]{r, g, b};
        } catch (Exception e) {
            return new int[]{255, 255, 255}; // 默认白色
        }
    }
}
